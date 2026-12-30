//SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.IpSecManager
import android.net.IpSecTransform
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkAgent
import android.net.NetworkAgentConfig
import android.net.NetworkCapabilities
import android.net.NetworkProvider
import android.net.NetworkRequest
import android.net.NetworkScore
import android.net.RouteInfo
import android.net.eap.EapSessionConfig
import android.net.ipsec.ike.ChildSaProposal
import android.net.ipsec.ike.ChildSessionCallback
import android.net.ipsec.ike.ChildSessionConfiguration
import android.net.ipsec.ike.IkeFqdnIdentification
import android.net.ipsec.ike.IkeRfc822AddrIdentification
import android.net.ipsec.ike.IkeSaProposal
import android.net.ipsec.ike.IkeSession
import android.net.ipsec.ike.IkeSessionCallback
import android.net.ipsec.ike.IkeSessionConfiguration
import android.net.ipsec.ike.IkeSessionParams
import android.net.ipsec.ike.SaProposal
import android.net.ipsec.ike.TunnelModeChildSessionParams
import android.net.ipsec.ike.exceptions.IkeException
import android.os.Handler
import android.os.HandlerThread
import android.system.OsConstants.AF_INET
import android.system.OsConstants.AF_INET6
import android.telephony.Rlog
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Establishes a 3GPP ePDG IKEv2 + EAP-AKA IPsec tunnel over Wi-Fi and registers
 * an internal Android NetworkAgent so SipHandler can run IMS/SIP over VoWiFi.
 */
class EpdgManager(
    private val ctxt: Context,
    private val slotId: Int,
    private val onTunnelReady: (Network, LinkProperties) -> Unit,
    private val onTunnelClosed: (String) -> Unit,
) {
    companion object {
        private const val TAG = "PHH EpdgManager"
    }

    private val cm = ctxt.getSystemService(ConnectivityManager::class.java)
    private val ipsecManager = ctxt.getSystemService(IpSecManager::class.java)
    private val handlerThread = HandlerThread("PHH-ePDG-$slotId").also { it.start() }
    private val handler = Handler(handlerThread.looper)

    @Volatile private var closed = false
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var currentWifiNetwork: Network? = null
    private var hostnameOverrideSaved: String? = null
    private var sessionGen: Long = 0
    private var retryRunnable: Runnable? = null
    private var retryAttempt: Int = 0
    private var ikeSession: IkeSession? = null
    private var tunnelIface: IpSecManager.IpSecTunnelInterface? = null
    private var networkAgent: NetworkAgent? = null
    private var networkProvider: NetworkProvider? = null
    private var imsKeepAliveCallback: ConnectivityManager.NetworkCallback? = null
    private var pcscfServers: List<InetAddress> = emptyList()

    @SuppressLint("MissingPermission")
    fun start(hostnameOverride: String? = null) {
        if (closed) return
        hostnameOverrideSaved = hostnameOverride
        Rlog.i(TAG, "slot=$slotId starting Wi-Fi monitor for ePDG")

        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Rlog.i(TAG, "slot=$slotId Wi-Fi network available: $network")
                handler.post {
                    if (closed) return@post
                    if (currentWifiNetwork == network && ikeSession != null) return@post
                    teardownSessionOnly("Wi-Fi changed")
                    retryAttempt = 0
                    currentWifiNetwork = network
                    openIkeSession(network, hostnameOverride)
                }
            }

            override fun onLost(network: Network) {
                Rlog.i(TAG, "slot=$slotId Wi-Fi network lost: $network")
                handler.post {
                    if (currentWifiNetwork == network) {
                        currentWifiNetwork = null
                        teardownSessionOnly("Wi-Fi lost")
                        onTunnelClosed("Wi-Fi lost")
                    }
                }
            }
        }
        wifiCallback = cb
        cm.registerNetworkCallback(req, cb)
    }

    @SuppressLint("MissingPermission")
    private fun openIkeSession(wifiNetwork: Network, hostnameOverride: String?) {
        val sm = ctxt.getSystemService(SubscriptionManager::class.java)
        val sub = sm.activeSubscriptionInfoList?.firstOrNull { it.simSlotIndex == slotId }
        if (sub == null) {
            Rlog.w(TAG, "slot=$slotId no active subscription for ePDG")
            onTunnelClosed("No active subscription")
            return
        }
        val subId = sub.subscriptionId
        val tm = ctxt.getSystemService(TelephonyManager::class.java).createForSubscriptionId(subId)
        val simOp = tm.simOperator
        val imsi = tm.subscriberId
        if (simOp.isNullOrEmpty() || simOp.length < 5 || imsi.isNullOrEmpty()) {
            Rlog.w(TAG, "slot=$slotId SIM operator/IMSI not ready (simOp=$simOp)")
            onTunnelClosed("SIM not ready")
            return
        }

        val mcc = simOp.substring(0, 3)
        val rawMnc = simOp.substring(3)
        val mnc = if (rawMnc.length == 2) "0$rawMnc" else rawMnc
        val epdgHost = hostnameOverride ?: "epdg.epc.mnc$mnc.mcc$mcc.pub.3gppnetwork.org"
        val nai = "0$imsi@nai.epc.mnc$mnc.mcc$mcc.pub.3gppnetwork.org"

        val gen = ++sessionGen
        Rlog.i(TAG, "slot=$slotId opening IKEv2 session gen=$gen to $epdgHost (subId=$subId, mcc=$mcc, mnc=$mnc)")

        val ikeBuilder = IkeSessionParams.Builder()
            .setNetwork(wifiNetwork)
            .setServerHostname(epdgHost)
            .setLocalIdentification(IkeRfc822AddrIdentification(nai))
            .setRemoteIdentification(IkeFqdnIdentification("ims"))
            .setAuthEap(
                null,
                EapSessionConfig.Builder()
                    .setEapAkaConfig(subId, TelephonyManager.APPTYPE_USIM)
                    .setEapIdentity(nai.toByteArray())
                    .build()
            )
            // Broad IKE SA proposals to match European / Nordic (Telenor, Telia, etc.) ePDGs
            .addIkeSaProposal(
                IkeSaProposal.Builder()
                    .addDhGroup(SaProposal.DH_GROUP_2048_BIT_MODP)
                    .addDhGroup(SaProposal.DH_GROUP_1536_BIT_MODP)
                    .addDhGroup(SaProposal.DH_GROUP_1024_BIT_MODP)
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_CBC, 256)
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_CBC, 128)
                    .addIntegrityAlgorithm(SaProposal.INTEGRITY_ALGORITHM_HMAC_SHA2_256_128)
                    .addIntegrityAlgorithm(SaProposal.INTEGRITY_ALGORITHM_HMAC_SHA1_96)
                    .addPseudorandomFunction(SaProposal.PSEUDORANDOM_FUNCTION_SHA2_256)
                    .addPseudorandomFunction(SaProposal.PSEUDORANDOM_FUNCTION_HMAC_SHA1)
                    .build()
            )
            .addIkeSaProposal(
                IkeSaProposal.Builder()
                    .addDhGroup(SaProposal.DH_GROUP_2048_BIT_MODP)
                    .addDhGroup(SaProposal.DH_GROUP_1024_BIT_MODP)
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_GCM_16, 256)
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_GCM_16, 128)
                    .addPseudorandomFunction(SaProposal.PSEUDORANDOM_FUNCTION_SHA2_256)
                    .addPseudorandomFunction(SaProposal.PSEUDORANDOM_FUNCTION_HMAC_SHA1)
                    .build()
            )
            .addIkeOption(IkeSessionParams.IKE_OPTION_ACCEPT_ANY_REMOTE_ID)
            .addIkeOption(IkeSessionParams.IKE_OPTION_EAP_ONLY_AUTH)
            .addIkeOption(IkeSessionParams.IKE_OPTION_FORCE_PORT_4500)
            .addIkeOption(IkeSessionParams.IKE_OPTION_MOBIKE)
            .addPcscfServerRequest(AF_INET6)
            .addPcscfServerRequest(AF_INET)

        val childBuilder = TunnelModeChildSessionParams.Builder()
            .addChildSaProposal(
                ChildSaProposal.Builder()
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_CBC, 256)
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_CBC, 128)
                    .addIntegrityAlgorithm(SaProposal.INTEGRITY_ALGORITHM_HMAC_SHA2_256_128)
                    .addIntegrityAlgorithm(SaProposal.INTEGRITY_ALGORITHM_HMAC_SHA1_96)
                    .build()
            )
            .addChildSaProposal(
                ChildSaProposal.Builder()
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_GCM_16, 256)
                    .addEncryptionAlgorithm(SaProposal.ENCRYPTION_ALGORITHM_AES_GCM_16, 128)
                    .build()
            )
            .addInternalAddressRequest(AF_INET6)
            .addInternalAddressRequest(AF_INET)
            .addInternalDnsServerRequest(AF_INET6)
            .addInternalDnsServerRequest(AF_INET)

        val executor = java.util.concurrent.Executor { r ->
            handler.post {
                try {
                    r.run()
                } catch (t: Throwable) {
                    Rlog.e(TAG, "slot=$slotId IKE callback failed", t)
                }
            }
        }

        try {
            ikeSession = IkeSession(
                ctxt,
                ikeBuilder.build(),
                childBuilder.build(),
                executor,
                object : IkeSessionCallback {
                    override fun onOpened(config: IkeSessionConfiguration) {
                        if (closed || gen != sessionGen) {
                            Rlog.d(TAG, "slot=$slotId ignoring stale IKE onOpened (gen=$gen, current=$sessionGen)")
                            return
                        }
                        retryAttempt = 0
                        val info = config.ikeSessionConnectionInfo
                        pcscfServers = config.pcscfServers
                        Rlog.i(
                            TAG,
                            "slot=$slotId IKE opened (gen=$gen): local=${info.localAddress} remote=${info.remoteAddress} pcscfs=$pcscfServers"
                        )
                        try {
                            tunnelIface = ipsecManager.createIpSecTunnelInterface(
                                info.localAddress,
                                info.remoteAddress,
                                wifiNetwork
                            )
                            Rlog.i(TAG, "slot=$slotId created tunnel interface ${tunnelIface?.interfaceName}")
                        } catch (t: Throwable) {
                            Rlog.e(TAG, "slot=$slotId failed to create IpSecTunnelInterface", t)
                            teardownSessionOnly("IpSecTunnelInterface error: $t")
                            onTunnelClosed("IpSecTunnelInterface error: $t")
                            scheduleRetry(wifiNetwork, "IpSecTunnelInterface error")
                        }
                    }

                    override fun onClosed() {
                        if (closed || gen != sessionGen) {
                            Rlog.d(TAG, "slot=$slotId ignoring stale IKE onClosed (gen=$gen, current=$sessionGen)")
                            return
                        }
                        Rlog.i(TAG, "slot=$slotId IKE session closed (gen=$gen)")
                        teardownSessionOnly("IKE closed")
                        onTunnelClosed("IKE closed")
                        scheduleRetry(wifiNetwork, "IKE closed")
                    }

                    override fun onClosedWithException(exception: IkeException) {
                        if (closed || gen != sessionGen) {
                            Rlog.d(TAG, "slot=$slotId ignoring stale IKE onClosedWithException (gen=$gen, current=$sessionGen): $exception")
                            return
                        }
                        Rlog.e(TAG, "slot=$slotId IKE session closed with exception (gen=$gen): $exception", exception)
                        teardownSessionOnly("IKE error: $exception")
                        onTunnelClosed("IKE error: $exception")
                        scheduleRetry(wifiNetwork, "IKE error")
                    }

                    override fun onError(exception: IkeException) {
                        if (closed || gen != sessionGen) return
                        Rlog.w(TAG, "slot=$slotId IKE recoverable error (gen=$gen): $exception", exception)
                    }
                },
                object : ChildSessionCallback {
                    override fun onIpSecTransformCreated(transform: IpSecTransform, direction: Int) {
                        if (closed || gen != sessionGen) {
                            Rlog.d(TAG, "slot=$slotId ignoring stale IPsec transform created (gen=$gen, current=$sessionGen)")
                            return
                        }
                        Rlog.i(TAG, "slot=$slotId IPsec transform created dir=$direction")
                        val iface = tunnelIface
                        if (iface == null) {
                            Rlog.e(TAG, "slot=$slotId tunnelIface null on transform created")
                            return
                        }
                        try {
                            ipsecManager.applyTunnelModeTransform(iface, direction, transform)
                        } catch (t: Throwable) {
                            Rlog.e(TAG, "slot=$slotId applyTunnelModeTransform failed dir=$direction", t)
                        }
                    }

                    override fun onIpSecTransformDeleted(transform: IpSecTransform, direction: Int) {
                        Rlog.d(TAG, "slot=$slotId IPsec transform deleted dir=$direction (gen=$gen)")
                    }

                    override fun onOpened(config: ChildSessionConfiguration) {
                        if (closed || gen != sessionGen) {
                            Rlog.d(TAG, "slot=$slotId ignoring stale Child onOpened (gen=$gen, current=$sessionGen)")
                            return
                        }
                        val iface = tunnelIface
                        if (iface == null) {
                            Rlog.e(TAG, "slot=$slotId child opened but tunnelIface is null")
                            return
                        }
                        val internalAddrs = config.internalAddresses
                        val internalDns = config.internalDnsServers
                        Rlog.i(
                            TAG,
                            "slot=$slotId Child opened (gen=$gen): iface=${iface.interfaceName} addrs=$internalAddrs dns=$internalDns pcscfs=$pcscfServers"
                        )
                        try {
                            for (addr in internalAddrs) {
                                iface.addAddress(addr.address, addr.prefixLength)
                            }
                            registerTunnelNetwork(gen, iface, internalAddrs, internalDns, pcscfServers)
                        } catch (t: Throwable) {
                            Rlog.e(TAG, "slot=$slotId failed to configure tunnel network", t)
                            teardownSessionOnly("Tunnel config error: $t")
                            onTunnelClosed("Tunnel config error: $t")
                            scheduleRetry(wifiNetwork, "Tunnel config error")
                        }
                    }

                    override fun onClosed() {
                        Rlog.i(TAG, "slot=$slotId Child session closed (gen=$gen)")
                    }

                    override fun onClosedWithException(exception: IkeException) {
                        Rlog.e(TAG, "slot=$slotId Child session closed with exception (gen=$gen): $exception", exception)
                    }
                }
            )
        } catch (t: Throwable) {
            Rlog.e(TAG, "slot=$slotId failed to create IkeSession", t)
            onTunnelClosed("IkeSession init error: $t")
        }
    }

    private fun scheduleRetry(wifiNetwork: Network, reason: String) {
        if (closed || currentWifiNetwork != wifiNetwork) return
        retryRunnable?.let { handler.removeCallbacks(it) }
        val delayMs = when (retryAttempt) {
            0 -> 3_000L
            1 -> 6_000L
            2 -> 12_000L
            else -> 30_000L
        }
        retryAttempt++
        Rlog.i(TAG, "slot=$slotId scheduling ePDG retry #$retryAttempt in ${delayMs}ms ($reason)")
        val r = Runnable {
            retryRunnable = null
            if (!closed && currentWifiNetwork == wifiNetwork && ikeSession == null) {
                openIkeSession(wifiNetwork, hostnameOverrideSaved)
            }
        }
        retryRunnable = r
        handler.postDelayed(r, delayMs)
    }

    @SuppressLint("MissingPermission")
    private fun registerTunnelNetwork(
        gen: Long,
        iface: IpSecManager.IpSecTunnelInterface,
        internalAddrs: List<LinkAddress>,
        internalDns: List<InetAddress>,
        pcscfs: List<InetAddress>,
    ) {
        val lp = LinkProperties().apply {
            interfaceName = iface.interfaceName
            setLinkAddresses(internalAddrs)
            setDnsServers(internalDns)
            mtu = 1280
            for (p in pcscfs) {
                addPcscfServer(p)
            }
            val hasV4 = internalAddrs.any { it.address is Inet4Address }
            val hasV6 = internalAddrs.any { it.address is Inet6Address }
            if (hasV4) {
                addRoute(RouteInfo(IpPrefix(InetAddress.getByName("0.0.0.0"), 0), null, iface.interfaceName, RouteInfo.RTN_UNICAST))
            }
            if (hasV6) {
                addRoute(RouteInfo(IpPrefix(InetAddress.getByName("::"), 0), null, iface.interfaceName, RouteInfo.RTN_UNICAST))
            }
        }

        val nc = NetworkCapabilities.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_IMS)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_CONGESTED)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()

        val agentConfig = NetworkAgentConfig.Builder()
            .setLegacyTypeName("MOBILE_IMS")
            .build()

        val provider = NetworkProvider(ctxt, handlerThread.looper, "PHH-VOWIFI-$slotId")
        cm.registerNetworkProvider(provider)
        networkProvider = provider

        val score = NetworkScore.Builder().build()
        val agent = object : NetworkAgent(
            ctxt,
            handlerThread.looper,
            "PHH-VOWIFI-$slotId",
            nc,
            lp,
            score,
            agentConfig,
            provider
        ) {
            override fun onNetworkUnwanted() {
                Rlog.d(TAG, "slot=$slotId NetworkAgent onNetworkUnwanted (keeping alive while WFC active)")
            }
        }

        val net = agent.register()
        agent.markConnected()
        networkAgent = agent

        // Keep the VoWiFi NetworkAgent alive while WFC is active so ConnectivityService
        // does not tear down ipsec as "unwanted" after a few seconds, and wait until
        // ConnectivityService + netd have installed routes on the tunnel network before
        // starting SIP (avoids ENETUNREACH race right after markConnected()).
        var tunnelReadyFired = false
        val keepAliveReq = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_IMS)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()
        val keepAliveCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Rlog.d(TAG, "slot=$slotId VoWiFi keep-alive bound to $network (tunnel=$net gen=$gen)")
                if (network == net && !tunnelReadyFired && !closed && gen == sessionGen) {
                    tunnelReadyFired = true
                    handler.postDelayed({
                        if (!closed && gen == sessionGen && networkAgent === agent) {
                            onTunnelReady(net, lp)
                        }
                    }, 200)
                }
            }
        }
        imsKeepAliveCallback = keepAliveCb
        cm.requestNetwork(keepAliveReq, keepAliveCb)

        Rlog.i(TAG, "slot=$slotId VoWiFi tunnel NetworkAgent connected: net=$net gen=$gen iface=${iface.interfaceName} pcscfs=$pcscfs")
        // Fallback in case onAvailable was already delivered or delayed
        handler.postDelayed({
            if (!tunnelReadyFired && !closed && gen == sessionGen && networkAgent === agent) {
                tunnelReadyFired = true
                Rlog.w(TAG, "slot=$slotId keep-alive onAvailable fallback triggered for net=$net gen=$gen")
                onTunnelReady(net, lp)
            }
        }, 1500)
    }

    private fun teardownSessionOnly(reason: String) {
        sessionGen++
        retryRunnable?.let { handler.removeCallbacks(it) }
        retryRunnable = null
        Rlog.d(TAG, "slot=$slotId teardownSessionOnly (newGen=$sessionGen): $reason")
        imsKeepAliveCallback?.let {
            try { cm.unregisterNetworkCallback(it) } catch (_: Throwable) {}
        }
        imsKeepAliveCallback = null
        networkAgent?.let {
            try { it.unregister() } catch (_: Throwable) {}
        }
        networkAgent = null
        networkProvider?.let {
            try { cm.unregisterNetworkProvider(it) } catch (_: Throwable) {}
        }
        networkProvider = null
        ikeSession?.let {
            try { it.close() } catch (_: Throwable) {}
        }
        ikeSession = null
        tunnelIface?.let {
            try { it.close() } catch (_: Throwable) {}
        }
        tunnelIface = null
        pcscfServers = emptyList()
    }

    fun stop() {
        if (closed) return
        closed = true
        wifiCallback?.let {
            try { cm.unregisterNetworkCallback(it) } catch (_: Throwable) {}
        }
        wifiCallback = null
        handler.post {
            teardownSessionOnly("stopped")
            handlerThread.quitSafely()
        }
    }
}

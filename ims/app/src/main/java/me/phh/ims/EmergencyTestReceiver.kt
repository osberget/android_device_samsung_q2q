package me.phh.ims

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlin.concurrent.thread

/**
 * Test-only hooks for building emergency (IMS SOS) support without ever placing an emergency call.
 * Protected by android.permission.DUMP, so only shell/root can trigger it:
 *   am broadcast -a me.phh.ims.EMERGENCY_TEST --es step pdn -n me.phh.ims/.EmergencyTestReceiver
 *
 * step=pdn: bring up the emergency IMS PDN (NET_CAPABILITY_EIMS), log what the network gives us
 *           (interface, addresses, emergency P-CSCFs), then release it. No SIP traffic.
 * step=register: emergency REGISTER (sos) on that PDN, then immediately de-REGISTER and release.
 *           No INVITE, no number, nothing reaches an emergency centre.
 */
class EmergencyTestReceiver : BroadcastReceiver() {
    companion object { const val TAG = "PHH EmergencyTest" }

    override fun onReceive(context: Context, intent: Intent) {
        val step = intent.getStringExtra("step") ?: "pdn"
        Log.w(TAG, "Emergency test step=$step (no call is placed)")
        when (step) {
            "pdn" -> probePdn(context.applicationContext)
            "register" -> testRegister(context.applicationContext)
            "epdg" -> testEpdg(context.applicationContext, intent.getStringExtra("host"), registerSip = false)
            "vowifi" -> testEpdg(context.applicationContext, intent.getStringExtra("host"), registerSip = true)
            else -> Log.w(TAG, "Unknown step $step")
        }
    }

    private fun testEpdg(ctxt: Context, hostOverride: String?, registerSip: Boolean) {
        val sm = ctxt.getSystemService(android.telephony.SubscriptionManager::class.java)
        val slotId = sm.activeSubscriptionInfoList?.firstOrNull()?.simSlotIndex ?: 0
        Log.w(TAG, "Starting ePDG test on slot=$slotId hostOverride=$hostOverride registerSip=$registerSip")
        var sip: me.phh.sip.SipHandler? = null
        var mgr: EpdgManager? = null
        mgr = EpdgManager(
            ctxt = ctxt,
            slotId = slotId,
            onTunnelReady = { net, lp ->
                Log.w(TAG, "EPDG TUNNEL READY! net=$net iface=${lp.interfaceName} addrs=${lp.linkAddresses} pcscf=${lp.pcscfServers} dns=${lp.dnsServers}")
                if (registerSip) {
                    val s = me.phh.sip.SipHandler(ctxt, slotId = slotId)
                    sip = s
                    s.imsReadyCallback = {
                        Log.w(TAG, "VOWIFI SIP REGISTER: 200 OK!")
                        thread {
                            Thread.sleep(5000)
                            try { s.deregister() } catch (_: Throwable) {}
                            Thread.sleep(2000)
                            s.shutdown()
                            mgr?.stop()
                            Log.w(TAG, "VoWiFi test completed cleanly")
                        }
                    }
                    s.imsFailureCallback = {
                        Log.w(TAG, "VOWIFI SIP REGISTER: FAILED (see PHH SipHandler log)")
                        s.shutdown()
                        mgr?.stop()
                    }
                    s.connectOverWifi(net, lp)
                } else {
                    thread {
                        Thread.sleep(5000)
                        mgr?.stop()
                        Log.w(TAG, "ePDG tunnel-only test completed cleanly")
                    }
                }
            },
            onTunnelClosed = { reason ->
                Log.w(TAG, "EPDG TUNNEL CLOSED: $reason")
            }
        )
        mgr.start(hostOverride)
        thread {
            Thread.sleep(45_000)
            try { sip?.shutdown() } catch (_: Throwable) {}
            try { mgr.stop() } catch (_: Throwable) {}
            Log.w(TAG, "ePDG test safety timeout reached")
        }
    }

    private fun probePdn(ctxt: Context) {
        val cm = ctxt.getSystemService(ConnectivityManager::class.java)
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_EIMS)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Log.w(TAG, "EIMS network available: $network")
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                Log.w(TAG, "EIMS caps: $caps")
            }
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                val pcscfs = try {
                    lp.javaClass.getMethod("getPcscfServers").invoke(lp)
                } catch (t: Throwable) { "?" }
                Log.w(TAG, "EIMS link: iface=${lp.interfaceName} addrs=${lp.linkAddresses} pcscf=$pcscfs dns=${lp.dnsServers} mtu=${lp.mtu}")
            }
            override fun onUnavailable() { Log.w(TAG, "EIMS network unavailable (timeout/refused)") }
            override fun onLost(network: Network) { Log.w(TAG, "EIMS network lost") }
        }
        Log.w(TAG, "Requesting EIMS network")
        cm.requestNetwork(req, cb, 30_000)
        thread {
            Thread.sleep(50_000)
            try { cm.unregisterNetworkCallback(cb) } catch (t: Throwable) {}
            Log.w(TAG, "EIMS request released")
        }
    }

    private fun testRegister(ctxt: Context) {
        val sip = me.phh.sip.SipHandler(ctxt, emergency = true)
        val okFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        val failFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        sip.imsReadyCallback = { okFlag.set(true); Log.w(TAG, "EMERGENCY REGISTER: 200 OK") }
        sip.imsFailureCallback = { failFlag.set(true); Log.w(TAG, "EMERGENCY REGISTER: failed (see PHH SipHandler log)") }
        sip.getVolteNetwork()
        thread {
            var waited = 0
            while (!okFlag.get() && !failFlag.get() && waited < 60) { Thread.sleep(1000); waited++ }
            Log.w(TAG, "Emergency register result: ok=${okFlag.get()} failed=${failFlag.get()} after ${waited}s")
            if (okFlag.get()) {
                Thread.sleep(3000)
                try { sip.deregister() } catch (t: Throwable) { Log.w(TAG, "deregister failed", t) }
                Thread.sleep(5000)
            }
            sip.shutdown()
            Log.w(TAG, "Emergency register test finished")
        }
    }
}

//SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Message
import android.telephony.Rlog
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.ims.ImsCallProfile
import android.telephony.ims.ImsCallSessionListener
import android.telephony.ims.ImsReasonInfo
import android.telephony.ims.ImsStreamMediaProfile
import android.telephony.ims.feature.ImsFeature
import android.telephony.ims.stub.ImsCallSessionImplBase
import android.telephony.ims.stub.ImsMultiEndpointImplBase
import android.telephony.ims.stub.ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN
import android.telephony.ims.stub.ImsRegistrationImplBase.REGISTRATION_TECH_LTE
import android.telephony.ims.stub.ImsSmsImplBase
import android.telephony.ims.stub.ImsUtImplBase
import me.phh.sip.SipHandler
import me.phh.sip.randomBytes
import me.phh.sip.toHex

// frameworks/base/telephony/java/android/telephony/ims/feature/MmTelFeature.java
// We extend it through java once because kotlin cannot override
// changeEnabledCapabilities that has a protected (CapabilityCallbackProxy)
// argument. See this stackoverflow link for why we cannot do it directly:
// https://stackoverflow.com/questions/49284094/inheritance-from-java-class-with-a-public-method-accepting-a-protected-class-in/49287402#49287402
class PhhMmTelFeature(val slotId: Int) : PhhMmTelFeatureProtected(slotId) {
    companion object {
        private const val TAG = "PHH MmTelFeature"
    }

    val imsSms = PhhImsSms(slotId)
    lateinit var sipHandler: SipHandler
    @Volatile private var wifiSipHandler: SipHandler? = null
    @Volatile private var epdgManager: EpdgManager? = null
    @Volatile private var wfcEnabled: Boolean = false
    @Volatile private var lteRegistered: Boolean = false
    @Volatile private var wifiRegistered: Boolean = false
    private var subscriptionsListener: SubscriptionManager.OnSubscriptionsChangedListener? = null

    private fun activeSip(): SipHandler {
        val w = wifiSipHandler
        return if (wifiRegistered && w != null) w else sipHandler
    }

    override fun createCallProfile(callSessionType: Int, callType: Int): ImsCallProfile {
        Rlog.d(TAG, "$slotId createCallProfile $callSessionType $callType")
        // check why not called
        // figure out RilHolder.INSTANCE.getRadios(mSlotId).setImsCfg ? Probably only required
        // if we leave ims to the radio...
        return ImsCallProfile(callSessionType, callType)
    }
    // Listener of whichever call (incoming or outgoing) is currently active
    @Volatile var activeCallListener: ImsCallSessionListener? = null

    override fun createCallSession(profile: ImsCallProfile): ImsCallSessionImplBase {
        Rlog.d(TAG, "$slotId createCallSession")
        return object: ImsCallSessionImplBase() {
            private val mCallId = randomBytes(12).toHex()
            lateinit var mListener: ImsCallSessionListener
            override fun getCallId(): String {
                return mCallId
            }

            override fun close() {
                Rlog.d(TAG, "Closing call")
            }

            override fun accept(callType: Int, profile: ImsStreamMediaProfile) {
                Rlog.d(TAG, "Accepting call with callType $callType profile $profile")
            }

            override fun isInCall(): Boolean {
                return true
            }

            override fun start(callee: String, profile: ImsCallProfile) {
                Rlog.d(TAG, "Starting call with $callee profile $profile (wifi=$wifiRegistered)")
                activeCallListener = mListener
                setAudioHandlerAndroid()
                val active = activeSip()
                active.onCallConnected = {
                    Rlog.d(TAG, "Outgoing call connected")
                    mListener.callSessionInitiated(profile)
                    setAudioHandlerAndroid()
                }
                active.call(callee)
            }

            override fun getState(): Int {
                return State.ESTABLISHED
            }

            override fun setListener(listener: ImsCallSessionListener) {
                Rlog.d(TAG, "Setting CallListener to $listener")
                mListener = listener
            }

            override fun reject(reason: Int) {
                Rlog.d(TAG, "Rejecting call with reason $reason")
            }

            override fun terminate(reason: Int) {
                Rlog.d(TAG, "Terminating call with reason $reason")
                activeSip().hangupOutgoingCall()
                mListener.callSessionTerminated(ImsReasonInfo(ImsReasonInfo.CODE_USER_TERMINATED, 0, "Kikoo"))
            }

            override fun sendDtmf(c: Char, result: android.os.Message?) {
                activeSip().sendDtmf(c)
                result?.sendToTarget()
            }

            override fun startDtmf(c: Char) {
                activeSip().sendDtmf(c)
            }

            override fun stopDtmf() {
                // Each digit is sent as a fixed 100 ms event
            }
        }
    }

    fun getInstance(slotId: Int): PhhMmTelFeature {
        Rlog.d(TAG, "$slotId getInstance")
        return PhhMmTelFeature(slotId)
    }

    override fun getFeatureState(): Int {
        Rlog.d(TAG, "$slotId getFeatureState")
        // always ready for now... Also STATE_INITIALIZING, STATE_UNAVAILABLE
        return ImsFeature.STATE_READY
    }

    override fun getMultiEndpoint(): ImsMultiEndpointImplBase {
        Rlog.d(TAG, "$slotId getMultiEndpoint")
        return ImsMultiEndpointImplBase()
    }

    override fun getSmsImplementation(): ImsSmsImplBase {
        Rlog.d(TAG, "$slotId getSmsImplementation")
        return imsSms
    }

    override fun getUt(): ImsUtImplBase {
        Rlog.d(TAG, "$slotId getUt")
        return ImsUtImplBase()
    }

    @SuppressLint("MissingPermission")
    override fun onFeatureReady() {
        Rlog.d(TAG, "$slotId onFeatureReady")
        startSipWhenSubscriptionIsReady()
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun startSipWhenSubscriptionIsReady() {
        if (this::sipHandler.isInitialized) return
        val imsService = PhhImsService.Companion.instance!!
        val subscriptionManager = imsService.getSystemService(SubscriptionManager::class.java)
        val subscription = subscriptionManager.activeSubscriptionInfoList
            ?.firstOrNull { it.simSlotIndex == slotId }
        val telephonyManager = imsService.getSystemService(TelephonyManager::class.java)
        val simReady = subscription?.let {
            val subTm = telephonyManager.createForSubscriptionId(it.subscriptionId)
            subTm.simState == TelephonyManager.SIM_STATE_READY &&
                (subTm.simOperator?.length ?: 0) >= 5
        } == true
        if (!simReady) {
            Rlog.d(TAG, "$slotId SIM is not ready; deferring IMS setup")
            if (subscriptionsListener == null) {
                val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
                    override fun onSubscriptionsChanged() {
                        startSipWhenSubscriptionIsReady()
                    }
                }
                subscriptionsListener = listener
                subscriptionManager.addOnSubscriptionsChangedListener(imsService.mainExecutor, listener)
            }
            return
        }
        subscriptionsListener?.let {
            subscriptionManager.removeOnSubscriptionsChangedListener(it)
            subscriptionsListener = null
        }

        // call onRegistering first and call onRegistered after SIP registration.
        sipHandler = SipHandler(imsService, slotId = slotId)
        sipHandler.imsFailureCallback = {
            lteRegistered = false
            if (!wifiRegistered) {
                imsService.getRegistration(slotId).onDeregistered(null)
            }
        }
        sipHandler.imsReadyCallback = {
            lteRegistered = true
            if (!wifiRegistered) {
                imsSms.sipHandler = sipHandler
                imsService.getRegistration(slotId).onRegistered(REGISTRATION_TECH_LTE)
                republishCapabilities()
            }
        }
        imsSms.sipHandler = sipHandler
        wireCallAndSmsCallbacks(sipHandler)

        setAudioHandlerAndroid()
        imsService.getRegistration(slotId).onRegistering(REGISTRATION_TECH_LTE)
        sipHandler.getVolteNetwork()

        if (wfcEnabled) {
            startEpdgLocked()
        }
    }

    private fun wireCallAndSmsCallbacks(handler: SipHandler) {
        handler.onSmsReceived = imsSms::onSmsReceived
        handler.onSmsStatusReportReceived = imsSms::onSmsStatusReportReceived

        var callListener: ImsCallSessionListener? = null
        handler.onIncomingCall = { handle: Object, from: String, extras: Map<String, String> ->
            val callProfile = ImsCallProfile(ImsCallProfile.SERVICE_TYPE_NORMAL, ImsCallProfile.CALL_TYPE_VOICE,
                Bundle(),
                ImsStreamMediaProfile(
                    ImsStreamMediaProfile.AUDIO_QUALITY_EVS_FB,
                    ImsStreamMediaProfile.DIRECTION_SEND_RECEIVE,
                    ImsStreamMediaProfile.VIDEO_QUALITY_NONE,
                    ImsStreamMediaProfile.DIRECTION_INACTIVE,
                    ImsStreamMediaProfile.RTT_MODE_DISABLED,
                ))

            callProfile.setCallExtra(ImsCallProfile.EXTRA_OI, from)
            callProfile.setCallExtra(ImsCallProfile.EXTRA_DISPLAY_TEXT, from)
            // Without OIR telephony treats the presentation as unknown and the dialer hides the number
            val withheld = from.isEmpty() || from.contains("anonymous", ignoreCase = true)
            callProfile.setCallExtraInt(ImsCallProfile.EXTRA_OIR,
                if (withheld) ImsCallProfile.OIR_PRESENTATION_RESTRICTED
                else ImsCallProfile.OIR_PRESENTATION_NOT_RESTRICTED)
            callProfile.setCallExtraInt(ImsCallProfile.EXTRA_CNAP,
                if (withheld) ImsCallProfile.OIR_PRESENTATION_RESTRICTED
                else ImsCallProfile.OIR_PRESENTATION_NOT_RESTRICTED)
            notifyIncomingCall(object: ImsCallSessionImplBase() {
                var mState = State.IDLE
                override fun getCallProfile(): ImsCallProfile {
                    return callProfile
                }
                override fun setListener(listener: ImsCallSessionListener) {
                    Rlog.d(TAG, "Setting CallListener to $listener")
                    callListener = listener
                    activeCallListener = listener
                }

                override fun getCallId(): String {
                    return extras["call-id"]!!
                }

                override fun getLocalCallProfile(): ImsCallProfile {
                    return callProfile
                }
                override fun getRemoteCallProfile(): ImsCallProfile {
                    return callProfile
                }
                override fun getProperty(name: String): String {
                    Rlog.d(TAG, "ImsCallSession.getProperty " + name)
                    return ""
                }

                override fun getState(): Int {
                    return mState
                }

                override fun start(callee: String, profile: ImsCallProfile) {
                    Rlog.d(TAG, "Starting call with $callee")
                }

                override fun accept(callType: Int, profile: ImsStreamMediaProfile) {
                    Rlog.d(TAG, "Accepting call with profile $profile")
                    handler.acceptCall()
                    mState = State.ESTABLISHED
                    callListener?.callSessionInitiated(callProfile)
                    setAudioHandlerAndroid()
                }

                override fun deflect(deflectNumber: String?) {
                    Rlog.d(TAG, "Deflecting call to $deflectNumber")
                }

                override fun reject(reason: Int) {
                    handler.rejectCall()
                    Rlog.d(TAG, "Rejecting call $reason")
                }

                override fun terminate(reason: Int) {
                    handler.terminateCall()
                    Rlog.d(TAG, "Terminating call")
                }
                override fun sendDtmf(c: Char, result: android.os.Message?) {
                    handler.sendDtmf(c)
                    result?.sendToTarget()
                }

                override fun startDtmf(c: Char) {
                    handler.sendDtmf(c)
                }

                override fun stopDtmf() {
                    // Each digit is sent as a fixed 100 ms event
                }

            }, Bundle())
            // Mark it VoIP-audio before it's answered, so Telecom never enters MODE_IN_CALL
            setAudioHandlerAndroid()
        }
        handler.onCancelledCall = { param: Object, s: String, map: Map<String, String> ->
            Rlog.d(TAG, "Cancelling call")
            val listener = activeCallListener ?: callListener
            val statusCode = map["statusCode"]?.toInt() ?: -1
            if (statusCode >= 400) {
                val statusMessage = map["statusString"] ?: "Kikoo"
                listener?.callSessionTerminated(ImsReasonInfo(ImsReasonInfo.CODE_NETWORK_REJECT, 0, statusMessage))
            } else {
                listener?.callSessionTerminated(
                    ImsReasonInfo(
                        ImsReasonInfo.CODE_USER_TERMINATED_BY_REMOTE,
                        0,
                        "Kikoo"
                    )
                )
            }
        }
    }

    @Synchronized
    override fun onWfcCapabilityChanged(enabled: Boolean) {
        Rlog.i(TAG, "slot=$slotId onWfcCapabilityChanged enabled=$enabled")
        wfcEnabled = enabled
        if (enabled) {
            startEpdgLocked()
        } else {
            stopEpdgLocked("WFC disabled")
        }
    }

    private fun startEpdgLocked() {
        if (epdgManager != null) return
        val imsService = PhhImsService.Companion.instance ?: return
        Rlog.i(TAG, "slot=$slotId starting EpdgManager for VoWiFi")
        epdgManager = EpdgManager(
            ctxt = imsService,
            slotId = slotId,
            onTunnelReady = { net, lp ->
                Rlog.i(TAG, "slot=$slotId ePDG tunnel ready, starting VoWiFi SIP")
                synchronized(this@PhhMmTelFeature) {
                    wifiSipHandler?.shutdown()
                    val ws = SipHandler(imsService, slotId = slotId)
                    wifiSipHandler = ws
                    ws.imsReadyCallback = {
                        synchronized(this@PhhMmTelFeature) {
                            if (wifiSipHandler !== ws) {
                                Rlog.d(TAG, "slot=$slotId ignoring stale VoWiFi SIP ready callback")
                                return@synchronized
                            }
                            Rlog.i(TAG, "slot=$slotId VoWiFi SIP registered (IWLAN)!")
                            wifiRegistered = true
                            imsSms.sipHandler = ws
                            imsService.getRegistration(slotId).onRegistered(REGISTRATION_TECH_IWLAN)
                            republishCapabilities()
                        }
                    }
                    ws.imsFailureCallback = {
                        synchronized(this@PhhMmTelFeature) {
                            if (wifiSipHandler !== ws) {
                                Rlog.d(TAG, "slot=$slotId ignoring stale VoWiFi SIP failure callback")
                                return@synchronized
                            }
                            Rlog.w(TAG, "slot=$slotId VoWiFi SIP registration failed")
                            fallbackToLteIfAvailable()
                        }
                    }
                    wireCallAndSmsCallbacks(ws)
                    ws.connectOverWifi(net, lp)
                }
            },
            onTunnelClosed = { reason ->
                Rlog.i(TAG, "slot=$slotId ePDG tunnel closed: $reason")
                synchronized(this@PhhMmTelFeature) {
                    wifiSipHandler?.shutdown()
                    wifiSipHandler = null
                    fallbackToLteIfAvailable()
                }
            }
        ).also { it.start() }
    }

    private fun stopEpdgLocked(reason: String) {
        epdgManager?.stop()
        epdgManager = null
        wifiSipHandler?.shutdown()
        wifiSipHandler = null
        Rlog.i(TAG, "slot=$slotId stopped EpdgManager: $reason")
        fallbackToLteIfAvailable()
    }

    private fun fallbackToLteIfAvailable() {
        val wasWifi = wifiRegistered
        wifiRegistered = false
        val imsService = PhhImsService.Companion.instance ?: return
        if (wasWifi) {
            if (lteRegistered && this::sipHandler.isInitialized) {
                imsSms.sipHandler = sipHandler
                imsService.getRegistration(slotId).onRegistered(REGISTRATION_TECH_LTE)
                republishCapabilities()
            } else {
                imsService.getRegistration(slotId).onDeregistered(null)
            }
        }
    }

    fun registerIfReady() {
        if (wifiRegistered && wifiSipHandler != null) {
            try { wifiSipHandler?.register() } catch (t: Throwable) {
                Rlog.w(TAG, "slot=$slotId VoWiFi re-register failed: ${t.message}")
            }
        }
        if (this::sipHandler.isInitialized) {
            try { sipHandler.register() } catch (t: Throwable) {
                Rlog.w(TAG, "slot=$slotId LTE re-register failed: ${t.message}")
            }
        } else {
            startSipWhenSubscriptionIsReady()
        }
    }

    // Call audio is ours (RTP on the AP), not the modem's: with AUDIO_HANDLER_ANDROID telephony
    // marks calls as VoIP audio mode, so Telecom uses MODE_IN_COMMUNICATION instead of
    // MODE_IN_CALL. In MODE_IN_CALL Samsung's audio HAL routes the mic to the modem voice
    // path (voicemmode1-call) and our AudioRecord hears nothing. Telephony applies this to the
    // current call, so it's (re)sent whenever a call starts.
    fun setAudioHandlerAndroid() {
        // (Android 16 names it setCallAudioHandler; earlier previews used notifyAudioHandlerChanged)
        val audioHandlerSet = listOf("setCallAudioHandler", "notifyAudioHandlerChanged").any { name ->
            try {
                android.telephony.ims.feature.MmTelFeature::class.java.getMethod(name, Int::class.javaPrimitiveType)
                    .invoke(this, 0 /* MmTelFeature.AUDIO_HANDLER_ANDROID */)
                Rlog.d(TAG, "Audio handler set to AUDIO_HANDLER_ANDROID via $name")
                true
            } catch (t: Throwable) {
                false
            }
        }
        if (!audioHandlerSet) Rlog.w(TAG, "Could not set audio handler")
    }

    override fun onFeatureRemoved() {
        Rlog.d(TAG, "$slotId onFeatureRemoved")
    }

    // ints are @MmTelCapabilities.MmTelCapability and @ImsRegistrationImplBase.ImsRegistrationTech
    override fun queryCapabilityConfiguration(capability: Int, radioTech: Int): Boolean {
        Rlog.d(TAG, "$slotId queryCapabilityConfiguration $capability $radioTech")
        return capability == MmTelCapabilities.CAPABILITY_TYPE_SMS || capability == MmTelCapabilities.CAPABILITY_TYPE_VOICE
    }

    override fun setUiTtyMode(mode: Int, onCompleteMessage: Message?) {
        Rlog.d(TAG, "$slotId setUiTtyMode $onCompleteMessage")
    }

    override fun shouldProcessCall(numbers: Array<out String>): Int {
        Rlog.d(TAG, "Should process call? ${numbers.toList()}")
        return PROCESS_CALL_IMS
    }
}

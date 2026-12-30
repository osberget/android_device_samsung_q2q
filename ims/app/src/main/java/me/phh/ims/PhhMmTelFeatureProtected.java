
package me.phh.ims;

import android.telephony.ims.feature.MmTelFeature;
import android.telephony.ims.feature.ImsFeature;
import android.telephony.ims.feature.CapabilityChangeRequest;
import android.telephony.Rlog;
import android.telephony.ims.stub.ImsRegistrationImplBase;

import java.util.List;

// intermediate class to MmTelFeature to extend
// changeEnabledCapabilities which cannot be done in kotlin
// see https://stackoverflow.com/questions/49284094/inheritance-from-java-class-with-a-public-method-accepting-a-protected-class-in/49287402#49287402
public class PhhMmTelFeatureProtected extends MmTelFeature {
	private final static String TAG = "Phh MmTelFeatureProtected";
	private int slotId;
	private int capabilities;
	private int lteCapabilities;
	private int iwlanCapabilities;
	public PhhMmTelFeatureProtected(int slotId) {
		this.slotId = slotId;
		// Set what we want to support here.
		// Android will automatically remove capabilities if
		// something is missing, so setting too many should not
		// cause errors
		this.lteCapabilities =
			MmTelCapabilities.CAPABILITY_TYPE_VOICE |
			MmTelCapabilities.CAPABILITY_TYPE_SMS;
		this.iwlanCapabilities =
			MmTelCapabilities.CAPABILITY_TYPE_VOICE |
			MmTelCapabilities.CAPABILITY_TYPE_SMS;
		this.capabilities = this.lteCapabilities | this.iwlanCapabilities;
	}

	public void changeEnabledCapabilities(CapabilityChangeRequest capabilityChangeRequest,
			ImsFeature.CapabilityCallbackProxy capabilityCallbackProxy) {
		Rlog.d(TAG, slotId + " changeEnabledCapabilities");

		List<CapabilityChangeRequest.CapabilityPair> toEnable =
			capabilityChangeRequest.getCapabilitiesToEnable();
		toEnable.forEach((pair) -> {
			int cap = pair.getCapability();
			int tech = pair.getRadioTech();
			Rlog.d(TAG, "Adding " + cap + " to " + tech);
			if(tech == ImsRegistrationImplBase.REGISTRATION_TECH_LTE) {
				this.lteCapabilities |= cap;
			}
			if(tech == ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN) {
				this.iwlanCapabilities |= cap;
			}
			if(tech == ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN &&
			   cap == MmTelCapabilities.CAPABILITY_TYPE_VOICE) {
				onWfcCapabilityChanged(true);
			}
		});

		List<CapabilityChangeRequest.CapabilityPair> toDisable =
			capabilityChangeRequest.getCapabilitiesToDisable();
		toDisable.forEach((pair) -> {
			int cap = pair.getCapability();
			int tech = pair.getRadioTech();
			Rlog.d(TAG, "Removing " + cap + " to " + tech);
			if(tech == ImsRegistrationImplBase.REGISTRATION_TECH_LTE) {
				this.lteCapabilities &= ~cap;
			}
			if(tech == ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN) {
				this.iwlanCapabilities &= ~cap;
			}
			if(tech == ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN &&
			   cap == MmTelCapabilities.CAPABILITY_TYPE_VOICE) {
				onWfcCapabilityChanged(false);
			}
		});
		this.capabilities = this.lteCapabilities | this.iwlanCapabilities;
		Rlog.d(TAG, "Final capabilities: " + this.capabilities + " (lte=" + this.lteCapabilities + " iwlan=" + this.iwlanCapabilities + ")");

		MmTelFeature.MmTelCapabilities capabilities = new MmTelFeature.MmTelCapabilities();
		capabilities.addCapabilities(this.capabilities);
		notifyCapabilitiesStatusChanged(capabilities);
	}

	protected void republishCapabilities() {
		MmTelFeature.MmTelCapabilities caps = new MmTelFeature.MmTelCapabilities();
		caps.addCapabilities(this.capabilities);
		notifyCapabilitiesStatusChanged(caps);
	}

	protected void onWfcCapabilityChanged(boolean enabled) {
	}
}

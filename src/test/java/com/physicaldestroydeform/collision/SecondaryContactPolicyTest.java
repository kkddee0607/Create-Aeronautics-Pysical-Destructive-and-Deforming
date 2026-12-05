package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SecondaryContactPolicyTest {
    @Test void positiveObservationCanBeAuditedWithoutCreditPhase(){
        assertTrue(RealFixRuntimeBridge.eligibleSecondary(NativeObservationQuality.COMPLETE,true,false,false));
        assertTrue(RealFixRuntimeBridge.eligibleSecondary(NativeObservationQuality.NATIVE_POLL_CAP,true,false,false));
        for(var quality:NativeObservationQuality.values())if(quality!=NativeObservationQuality.COMPLETE&&quality!=NativeObservationQuality.NATIVE_POLL_CAP)
            assertFalse(RealFixRuntimeBridge.eligibleSecondary(quality,true,false,false));
    }
    @Test void pendingAuthorizationSeparationAndInvalidMassCannotBecomeSecondary() {
        var q=NativeObservationQuality.COMPLETE;
        assertFalse(RealFixRuntimeBridge.eligibleSecondary(q,true,true,false));
        assertFalse(RealFixRuntimeBridge.eligibleSecondary(q,true,false,true));
        assertFalse(RealFixRuntimeBridge.eligibleSecondary(q,false,false,false));
        assertFalse(RealFixRuntimeBridge.eligibleSecondary(NativeObservationQuality.NATIVE_POLL_CAP,false,false,false));
    }
}

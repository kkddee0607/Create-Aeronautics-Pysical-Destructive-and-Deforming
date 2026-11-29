package com.physicaldestroydeform.stress;

import com.physicaldestroydeform.world.WorldCommitCore.Observation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.stress.StressPropagation.State.*;

class DuoDcrtStressGateTest {
    private static Observation state(long gen,boolean loaded,boolean air,boolean be,boolean stepping){return new Observation("d","stone",gen,"incarnation",loaded,air,be,false,false,stepping);}
    @Test void steppingAndUnloadedAreRetryableButOwnerAndSafetyDenialsAreNot(){
        assertEquals(UNAVAILABLE,StressRuntime.observationGate(null,1));
        assertEquals(UNAVAILABLE,StressRuntime.observationGate(state(1,false,false,false,false),1));
        assertEquals(UNAVAILABLE,StressRuntime.observationGate(state(1,true,false,false,true),1));
        assertEquals(SOLID,StressRuntime.observationGate(state(1,true,false,false,false),1));
        assertEquals(DENIED,StressRuntime.observationGate(state(2,true,false,false,true),1));
        assertEquals(DENIED,StressRuntime.observationGate(state(1,true,false,true,true),1));
        assertEquals(EMPTY,StressRuntime.observationGate(state(1,true,true,false,false),1));
    }
}

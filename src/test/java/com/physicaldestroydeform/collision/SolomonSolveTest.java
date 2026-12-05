package com.physicaldestroydeform.collision;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SolomonSolveTest {
    @Test void realAllocatedFractionalQReachesTheExistingDamageModel(){
        var r=DuperFixPropagationTest.plan(Set.of("0,0,0"),7,new FrameMath.Vec(1,0,0),new ArrayList<>());
        DuperFixPropagationTest.balanced(r);assertEquals(.5,r.finalQ(),1e-9);assertEquals(0,r.audit().thresholdDiscardQ(),1e-9);assertEquals(.5,r.shares().getFirst().finalQ(),1e-9);
    }
    @Test void multiFaceExactPathKeepsTheKnownWideSurface(){
        var reader=SuperFixBilateralSurfaceTest.reader(false,false);
        var frames=SuperFixBilateralSurfaceTest.contacts(false,0).stream().flatMap(c->BilateralContactSurface.exactFrames(SuperFixBilateralSurfaceTest.PAIR,c,5,List.of(),reader).stream()).toList();
        var r=BilateralContactSurface.reconstructAll(frames,reader,32768);assertFalse(r.incomplete());assertEquals(25,r.matches().size());
    }
    @Test void hashCollisionIsNotTokenIdentity(){var pair=SuperFixBilateralSurfaceTest.PAIR;assertNotEquals(0,ImpactToken.of(pair,"Aa",1,10,0).compareTo(ImpactToken.of(pair,"BB",1,10,0)));}
}

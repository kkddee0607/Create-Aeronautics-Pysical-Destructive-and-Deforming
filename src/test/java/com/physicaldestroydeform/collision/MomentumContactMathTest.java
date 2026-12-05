package com.physicaldestroydeform.collision;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
class MomentumContactMathTest {
    private static final Vec X=new Vec(1,0,0),ZERO=new Vec(0,0,0);
    private static MomentumContactMath.Witness witness(double x){return new MomentumContactMath.Witness(new Vec(x,0,0),ZERO,X,X.times(-1));}
    @Test void sweptWitnessCanMeetDuringStep(){var r=MomentumContactMath.locate(witness(1),witness(-1));assertNotNull(r);assertEquals(0,r.distance(),1e-12);assertEquals(X,r.normalBtoA());}
    @Test void distantWitnessDoesNotInventTarget(){assertNull(MomentumContactMath.locate(witness(2),witness(1)));}
    @Test void coincidentRestingWitnessIsValidGeometry(){assertNotNull(MomentumContactMath.locate(witness(0),witness(0)));assertEquals(0,MomentumContactMath.measuredForce(0,.01,.025,4e7));}
    @Test void massIndependentVelocityFloor(){assertEquals(0,MomentumContactMath.measuredForce(100,.001,.025,4e7));assertEquals(8000,MomentumContactMath.measuredForce(200,.001,.025,4e7),1e-12);}
    @Test void forceUsesActualDurationAndCap(){assertEquals(48000,MomentumContactMath.measuredForce(1200,.01,.025,4e7),1e-9);assertEquals(4e7,MomentumContactMath.measuredForce(1e9,.01,.025,4e7));}
    @Test void invalidDurationCannotIssue(){assertThrows(IllegalArgumentException.class,()->MomentumContactMath.measuredForce(1200,.01,0,4e7));}
}

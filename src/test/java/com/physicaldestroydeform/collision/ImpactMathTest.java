package com.physicaldestroydeform.collision;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.ImpactMath.*;
class ImpactMathTest {
    private static final Vec Z=new Vec(0,0,0),X=new Vec(1,0,0);
    @Test void effectiveInverseMassIncludesAngularResponse(){
        var b=new Body(false,2,.5,new Tensor(1,0,0,0,1,0,0,0,1),Z,Z,Z);
        assertTrue(b.valid());assertEquals(.5,b.inverseNormalMass(Z,X));assertEquals(1.5,b.inverseNormalMass(new Vec(0,1,0),X));
    }
    @Test void staticWorldNeverAddsInverseMass(){assertTrue(Body.staticWorld().valid());assertEquals(0,Body.staticWorld().inverseNormalMass(Z,X));}
    @Test void localTensorRotationChangesWorldAxes(){var t=new Tensor(1,0,0,0,2,0,0,0,3).rotate(new Vec(0,1,0),new Vec(-1,0,0),new Vec(0,0,1));assertEquals(2,t.m00());assertEquals(1,t.m11());assertEquals(3,t.m22());}
    @Test void mismatchedMassIsInvalid(){assertFalse(new Body(false,2,1,Tensor.zero(),Z,Z,Z).valid());}
    @Test void contactVelocityIncludesRotation(){var b=new Body(false,1,1,Tensor.zero(),Z,X,new Vec(0,0,1));assertEquals(new Vec(0,0,0),b.contactVelocity(new Vec(0,1,0)));}
}

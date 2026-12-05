package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.deform.MovePlan;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.8): candidate-interval normal and diagonal face recovery. */
class StabilizerNormalFaceTest {
    private static FrameMath.Pose pose(double x,double y,double w){return new FrameMath.Pose(new FrameMath.Vec(0,0,0),new FrameMath.Vec(0,0,0),new FrameMath.Vec(1,1,1),x,y,0,w);}
    private static MovePlan.SignedAxes ax(int x,int y,int z){return new MovePlan.SignedAxes(x,y,z,true,1);}
    private static BilateralContactSurface.Frame face(MovePlan.SignedAxes inA,MovePlan.SignedAxes inB){
        var o=new FrameMath.Vec(0,0,0);return new BilateralContactSurface.Frame(pose(0,0,1),pose(0,0,1),inA,inB,o,o);
    }
    @Test void dominantDiagonalFaceNeedsAClearMarginAndExactTiesStayAmbiguous(){
        var xFace=face(ax(-1,0,0),ax(1,0,0));var yFace=face(ax(0,-1,0),ax(0,1,0));
        double c=Math.cos(Math.toRadians(30)),s=Math.sin(Math.toRadians(30));
        // A 30 degree off-axis native normal: the +X face clearly dominates.
        var best=BilateralContactSurface.dominantFace(List.of(xFace,yFace),new FrameMath.Vec(c,s,0),new FrameMath.Vec(-c,-s,0));
        assertSame(xFace,best);
        double r=Math.sqrt(.5);
        assertNull(BilateralContactSurface.dominantFace(List.of(xFace,yFace),new FrameMath.Vec(r,r,0),new FrameMath.Vec(-r,-r,0)),
                "an exact 45 degree tie is not resolved by choosing one");
        double c2=Math.cos(Math.toRadians(44.6)),s2=Math.sin(Math.toRadians(44.6));
        assertNull(BilateralContactSurface.dominantFace(List.of(xFace,yFace),new FrameMath.Vec(c2,s2,0),new FrameMath.Vec(-c2,-s2,0)),
                "a 0.4 degree preference (score gap ~.01) is below the .02 margin");
    }
}

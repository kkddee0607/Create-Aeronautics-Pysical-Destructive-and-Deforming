package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.deform.MovePlan;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.8): candidate-interval normal and diagonal face recovery. */
class StabilizerNormalFaceTest {
    private static final String DIM="minecraft:overworld";
    private static final UUID ID=UUID.fromString("a9667991-83c3-4a18-b6e6-86844635111b");
    private static final String PLOT="PLOT:"+ID;
    private static final GameImpactCredit.Pair PAIR=GameImpactCredit.Pair.canonical("run",DIM,
            new GameImpactCredit.Owner("WORLD:"+DIM,1),new GameImpactCredit.Owner(PLOT,1));
    private static FrameMath.Pose pose(double qy,double qz,double qw){
        return new FrameMath.Pose(new FrameMath.Vec(0,0,0),new FrameMath.Vec(0,0,0),new FrameMath.Vec(1,1,1),0,qy,qz,qw);
    }
    private static NativeCollisionTelemetry.Contact contact(){
        // World floor normal +Y, Plot-local outward normal -Y, effect frame = identity.
        return new NativeCollisionTelemetry.Contact(-1,7,100,0,1,0,0,-1,0,0,0,0,0,0,0,DIM,10,null,
                new NativeCollisionTelemetry.OwnerFrame(ID,pose(0,0,1)));
    }
    private static CollisionFrame.Snapshot pre(long epoch,FrameMath.Pose p){
        var z=new FrameMath.Vec(0,0,0);
        return new CollisionFrame.Snapshot(epoch,10,DIM,CollisionFrame.Phase.PRE_SOLVER,
                List.of(new CollisionFrame.Body(ID,0,15,0,15,p,z,z,z,true,null,7)),true);
    }
    private static NativeEffectDirection.Result withMode(RootFix3Mode m,List<CollisionFrame.Snapshot> frames){
        var old=StabilizerSettings.override(StabilizerSettings.defaults(m));
        try{return NativeEffectDirection.verify(PAIR,List.of(contact()),frames);}
        finally{StabilizerSettings.override(old);}
    }
    @Test void spinAboutTheContactNormalIsVerifiedOnlyInExperimental(){
        double r=Math.sqrt(.5);
        // The Plot spins 90 degrees about +Y (the contact normal) between PRE substeps: the
        // all-PRE quaternion gate refuses, but the normal opposes at every candidate instant.
        var frames=List.of(pre(40,pose(0,0,1)),pre(41,pose(r,0,r)));
        var shadow=withMode(RootFix3Mode.SHADOW,frames);
        assertTrue(shadow.owners().isEmpty(),"SHADOW keeps the rootFix3-fix3 refusal");
        assertEquals("PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED",shadow.reason());
        var exp=withMode(RootFix3Mode.EXPERIMENTAL,frames);
        assertEquals(2,exp.owners().size());
        assertTrue(exp.reason().contains("_CANDIDATE_INTERVAL_2"),"every PRE instant was checked");
        assertEquals(1,exp.forOwner(PLOT).inward().y(),1e-9);
        assertTrue(exp.forOwner(PLOT).evidence().endsWith("_CANDIDATE_INTERVAL"));
        assertTrue(NativeEffectDirection.intervalSummary().contains("candidateIntervalVerified="));
    }
    @Test void oneDisagreeingInstantRefusesWithoutPickingTheBestOne(){
        double r=Math.sqrt(.5);
        // Instant 41 rolls the Plot 90 degrees about Z: its normal no longer opposes the floor.
        var frames=List.of(pre(40,pose(0,0,1)),pre(41,pose(0,r,r)));
        assertTrue(withMode(RootFix3Mode.EXPERIMENTAL,frames).owners().isEmpty());
        var direct=NativeEffectDirection.verifyNormalAtCandidateInterval(PAIR,List.of(contact()),frames,
                NativeEffectDirection.verify(PAIR,List.of(contact())));
        assertEquals("CANDIDATE_INTERVAL_NORMALS_DISAGREE",direct.reason());
        assertEquals("NO_PRE_SUBSTEP_FOR_TICK",NativeEffectDirection.verifyNormalAtCandidateInterval(PAIR,List.of(contact()),
                List.of(new CollisionFrame.Snapshot(40,11,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(),true)),
                NativeEffectDirection.verify(PAIR,List.of(contact()))).reason());
    }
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

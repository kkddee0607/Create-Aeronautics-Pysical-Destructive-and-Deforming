package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import com.physicaldestroydeform.collision.RootFix3Continuity.Decision;
import com.physicaldestroydeform.collision.RootFix3Continuity.Reason;
import com.physicaldestroydeform.collision.RootFix3Continuity.Verdict;
import com.physicaldestroydeform.collision.StabilizerRegionClassifier.State;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.5/§43.7): motion contract, session verification, classification. */
class StabilizerMotionTest {
    private static final UUID ID=UUID.fromString("0f8c2c8e-5c0a-4a77-9df1-3a0c27a3e001");
    private static Pose pose(double x,double qy,double qw){return new Pose(new Vec(x,0,0),new Vec(0,0,0),new Vec(1,1,1),0,qy,0,qw);}
    private static CollisionFrame.Body body(Pose p,Vec v,Vec w){return new CollisionFrame.Body(ID,0,15,0,15,p,v,w,new Vec(0,0,0),true,null,7);}

    @Test void closingUsesTheAToBNormalAndNeverGoesNegative(){
        Vec n=new Vec(1,0,0);
        assertEquals(3,StabilizerMotion.closingAlongAB(new Vec(2,0,0),new Vec(-1,0,0),n),1e-12);
        assertEquals(0,StabilizerMotion.closingAlongAB(new Vec(-2,0,0),new Vec(1,0,0),n),0,"separating is 0, never negative");
        assertEquals(3,StabilizerMotion.closingAlongAB(new Vec(2,0,0),new Vec(-1,0,0),new Vec(5,0,0)),1e-12,"normal is normalized");
        assertTrue(Double.isNaN(StabilizerMotion.closingAlongAB(new Vec(1,0,0),new Vec(0,0,0),new Vec(0,0,0))));
    }
    @Test void pureRotationGivesAContactPointApproachSpeed(){
        // A spins about +Z at 2 rad/s; its contact point at (1,0,0) moves +Y towards B above it.
        Vec vp=StabilizerMotion.pointVelocity(new Vec(0,0,0),new Vec(0,0,2),new Vec(1,0,0),new Vec(0,0,0));
        assertEquals(2,vp.y(),1e-12);
        assertEquals(2,StabilizerMotion.closingAlongAB(vp,new Vec(0,0,0),new Vec(0,1,0)),1e-12,"linear closing alone would be 0");
    }
    @Test void observedWitnessMotionIsTheAveragePoseMotion(){
        Vec v=StabilizerMotion.observedWitnessMotion(pose(0,0,1),pose(.05,0,1),new Vec(1,2,3),.025);
        assertEquals(2,v.x(),1e-9);assertEquals(0,v.y(),1e-12);
        assertNull(StabilizerMotion.observedWitnessMotion(pose(0,0,1),pose(1,0,1),new Vec(0,0,0),0));
    }
    @Test void velocityUnitIsDecidedFromTheWholeSessionOnly(){
        var e=new StabilizerMotion.VelocityUnitEvidence();
        var consistent=StabilizerMotion.compareFreeFlightMotion(body(pose(0,0,1),new Vec(2,0,0),new Vec(0,0,0)),body(pose(.05,0,1),new Vec(2,0,0),new Vec(0,0,0)),.025);
        assertNotNull(consistent);
        for(int i=0;i<StabilizerMotion.VelocityUnitEvidence.MIN_SAMPLES-1;i++)e.add(consistent);
        assertEquals(StabilizerMotion.Verdict.INSUFFICIENT_SAMPLES,e.verdict());
        e.add(consistent);assertEquals(StabilizerMotion.Verdict.CONSISTENT,e.verdict());
        var wrong=StabilizerMotion.compareFreeFlightMotion(body(pose(0,0,1),new Vec(40,0,0),new Vec(0,0,0)),body(pose(.05,0,1),new Vec(40,0,0),new Vec(0,0,0)),.025);
        for(int i=0;i<10;i++)e.add(wrong);
        assertEquals(StabilizerMotion.Verdict.INCONSISTENT,e.verdict(),"a ~14% disagreement is not hidden by picking samples");
        assertNull(StabilizerMotion.compareFreeFlightMotion(body(pose(0,0,1),new Vec(0,0,0),new Vec(0,0,0)),null,.025));
    }
    @Test void angularFrameNeedsAnOverwhelmingSessionMajority(){
        var e=new StabilizerMotion.AngularFrameEvidence();
        double h=0.05/2;
        // Rotation about Y by 0.05 rad in one step at omega=2 rad/s (world == body for a single axis from identity).
        var r=KinematicCheck.compare(body(pose(0,0,1),new Vec(0,0,0),new Vec(0,2,0)),body(pose(0,Math.sin(h),Math.cos(h)),new Vec(0,0,0),new Vec(0,2,0)),.025);
        assertEquals(KinematicCheck.AngularFit.BOTH,r.fit());
        for(int i=0;i<100;i++)e.add(r);
        assertEquals(StabilizerMotion.Verdict.INSUFFICIENT_SAMPLES,e.verdict(),"non-discriminating samples decide nothing");
    }
    @Test void preStepIsPreferredOnlyAtTheSamePose(){
        var input=body(pose(0,0,1),new Vec(1,0,0),new Vec(0,0,0));
        var stepSame=body(pose(0,0,1),new Vec(1.2,0,0),new Vec(0,0,0));
        var stepMoved=body(pose(.1,0,1),new Vec(1.2,0,0),new Vec(0,0,0));
        assertSame(stepSame,StabilizerMotion.preferPreStep(input,stepSame));
        assertSame(input,StabilizerMotion.preferPreStep(input,stepMoved));
        assertEquals(.2,StabilizerMotion.comparePreStep(input,stepSame).linearDelta(),1e-12);
        assertEquals("BODY_MISSING",StabilizerMotion.comparePreStep(null,stepSame).problem());
    }
    private static Decision d(Verdict v,Reason r){return new Decision(v,r,1,.1,0,4,0,0,2);}
    @Test void regionClassificationMatchesTheIdsTable(){
        assertEquals(State.NEW_IMPACT,StabilizerRegionClassifier.classify(d(Verdict.APPROVED,Reason.NEW_IMPACT),false,false));
        assertEquals(State.REIMPACT,StabilizerRegionClassifier.classify(d(Verdict.APPROVED,Reason.NEW_IMPACT),true,false));
        assertEquals(State.PERSISTENT_CONTACT,StabilizerRegionClassifier.classify(d(Verdict.REJECTED,Reason.EXISTING_CONTACT),false,false));
        assertEquals(State.TRANSFERRED_IMPACT,StabilizerRegionClassifier.classify(d(Verdict.REJECTED,Reason.CONTACT_BEGAN_PREVIOUS_TICK),false,true));
        assertEquals(State.CONSUMED,StabilizerRegionClassifier.classify(d(Verdict.REJECTED,Reason.EVIDENCE_ALREADY_CONSUMED),true,false));
        assertEquals(State.UNKNOWN,StabilizerRegionClassifier.classify(d(Verdict.UNCERTAIN,Reason.NATIVE_MISSING),false,true),"missing records never imply separation");
        assertEquals(State.UNKNOWN,StabilizerRegionClassifier.classify(null,false,false));
        assertTrue(StabilizerRegionClassifier.issuesBudget(State.REIMPACT));
        assertFalse(StabilizerRegionClassifier.issuesBudget(State.TRANSFERRED_IMPACT),"a transfer draws on its origin");
        assertFalse(StabilizerRegionClassifier.issuesBudget(State.PERSISTENT_CONTACT));
        var ledger=new StabilizerRegionClassifier.Ledger();ledger.count("WORLD_PLOT",State.NEW_IMPACT);ledger.count("WORLD_PLOT",State.NEW_IMPACT);
        assertEquals(2,ledger.get(State.NEW_IMPACT));
    }
    @Test void forceComponentsKeepCompressionWhenDirectionsCancel(){
        var t=new GameImpactCredit.Target("PLOT:a","0,0,0","stone");
        var right=new ForceComponent(null,t,new Vec(1,0,0),500,1);var left=new ForceComponent(null,t,new Vec(-1,0,0),500,1);
        var r=ForceComponent.resolve(List.of(right,left));
        assertEquals(1000,r.totalF(),1e-9);assertEquals(0,r.netF(),1e-9);assertEquals(1000,r.compressionF(),1e-9);
        assertNull(r.deformationDirection(),"mixed directions withhold grid deformation");
        var same=ForceComponent.resolve(List.of(right,new ForceComponent(null,t,new Vec(1,0,0),200,2)));
        assertEquals(1,same.directions());assertEquals(1,same.deformationDirection().x(),1e-12);assertEquals(0,same.compressionF(),1e-9);
        var unknown=ForceComponent.resolve(List.of(right,new ForceComponent(null,t,null,100,1)));
        assertEquals(600,unknown.totalF(),1e-9);assertNull(unknown.deformationDirection());
    }
    @Test void materialTransferWeightIsExperimentalAndElasticityFree(){
        var soft=new com.physicaldestroydeform.MaterialProperties(10,0,90);
        var hard=new com.physicaldestroydeform.MaterialProperties(200,0,10);
        var hardElastic=new com.physicaldestroydeform.MaterialProperties(200,0,90);
        double w=ForceComponent.calculateTransferWeight(soft,hard,1,1);
        assertTrue(w>.5,"a stiffer receiver attracts more load");
        assertEquals(w,ForceComponent.calculateTransferWeight(soft,hardElastic,1,1),1e-12,"elasticity is not applied twice");
        assertEquals(0,ForceComponent.calculateTransferWeight(soft,hard,0,1),0);
        assertEquals(ForceComponent.TransferPolicy.LEGACY_50_50_70_30,ForceComponent.TransferPolicy.configured());
    }
}

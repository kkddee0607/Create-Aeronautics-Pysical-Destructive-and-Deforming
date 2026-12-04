package com.physicaldestroydeform.collision;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static com.physicaldestroydeform.collision.FrameMath.*;

class DuoDcrtFixTest {
    private static final Pair PAIR=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("PLOT:b",1));
    private static final Target A=new Target("PLOT:a","0,0,0","stone"),B=new Target("PLOT:b","0,0,0","stone");
    private static final Vec ZERO=new Vec(0,0,0),ONE=new Vec(1,1,1);
    private static final AABB CUBE=new AABB(0,0,0,1,1,1);
    private static final DirectionalContactRegions.Direction DIR=new DirectionalContactRegions.Direction(new Vec(1,0,0),new Vec(-1,0,0));
    private static final DcrtSpatialFootprint.Face FA=DcrtSpatialFootprint.Face.of(A,BlockPos.ZERO,CUBE,0,-1),FB=DcrtSpatialFootprint.Face.of(B,BlockPos.ZERO,CUBE,0,1);
    private static final DcrtSpatialFootprint.Surface SURFACE=new DcrtSpatialFootprint.Surface(List.of(FA),List.of(FB),List.of(new DcrtSpatialFootprint.FacePair(FA,FB)));
    private static Frame gap(long tick){return new Frame(PAIR,tick,List.of(),true,false,null,null);}
    private static Frame impact(long tick){return new Frame(PAIR,tick,List.of(new ObservedForce(1,2,50000,0)),false,true,A,B);}
    private static Pose pose(double x,double y,double z){return new Pose(new Vec(x,y,z),ZERO,ONE,0,0,0,1);}
    private static DcrtLocalGap.Cell empty(){return new DcrtLocalGap.Cell(null,List.of());}
    private static DcrtLocalGap.Cell read(String owner,BlockPos pos){return pos.equals(BlockPos.ZERO)?new DcrtLocalGap.Cell(owner.equals(A.ownerKey())?A:B,List.of(CUBE)):empty();}
    private static DcrtLocalGap.Result prove(double x){return DcrtLocalGap.prove(SURFACE,pose(0,0,0),pose(x,0,0),DuoDcrtFixTest::read,new int[]{256});}
    @Test void capAndTransportLossNeverProveCompleteness(){
        assertEquals(NativeObservationQuality.COMPLETE,NativeObservationQuality.classify(true,false,true,true,true));
        assertEquals(NativeObservationQuality.NATIVE_POLL_CAP,NativeObservationQuality.classify(true,true,true,true,true));
        assertEquals(NativeObservationQuality.TRANSPORT_LOSS,NativeObservationQuality.classify(false,true,true,true,true));
        assertFalse(NativeObservationQuality.classify(true,false,false,true,true).complete());
        assertFalse(NativeObservationQuality.classify(true,false,true,false,true).complete());
        assertFalse(NativeObservationQuality.classify(true,false,true,true,false).complete());
    }
    @Test void saturatedArmedPairCannotSpendOldPermission(){
        var c=new GameImpactCredit(Settings.provisional());c.step(gap(1));c.step(gap(2));assertEquals(Phase.ARMED,c.phase(PAIR));
        c.observeUnknown(PAIR,3);assertEquals(Phase.OBSERVATION_UNKNOWN,c.phase(PAIR));assertEquals(0,c.evidence(PAIR).episode());
        assertFalse(c.step(impact(4)).credited());assertTrue(c.stepRegional(impact(5)).credited());assertFalse(c.stepRegional(impact(5)).credited());
    }
    @Test void unknownPreservesIssuedIdentityAndRequiresTwoNewGapSamples(){
        var c=new GameImpactCredit(Settings.provisional());var issued=c.stepRegional(impact(1));assertTrue(issued.credited());
        c.step(gap(2));c.observeUnknown(PAIR,3);
        assertEquals(issued.episodeGeneration(),c.episodeGeneration(PAIR));assertEquals(issued.episode(),c.evidence(PAIR).episode());
        c.step(gap(4));assertNotEquals(Phase.ARMED,c.phase(PAIR));c.step(gap(5));assertEquals(Phase.ARMED,c.phase(PAIR));
        var next=c.step(impact(6));assertTrue(next.credited());assertTrue(next.episodeGeneration()>issued.episodeGeneration());
    }
    @Test void incompleteRegionOnlyRetainsFreshProofRetryForUnspent(){
        var h=new DirectionalContactRegions();var t=h.newTrack(DIR,1,true);h.incomplete(2);
        assertFalse(h.eligible(t,false,false));assertTrue(h.touch(t,3,false));assertTrue(h.eligible(t,true,false));
        h.reserve(t);h.finish(t,3,true);h.incomplete(4);assertTrue(h.touch(t,5,false));assertFalse(h.eligible(t,true,false));
    }
    @Test void incompleteBreaksConsecutiveRegionalGap(){
        var h=new DirectionalContactRegions();var t=h.newTrack(DIR,1,false);h.contact(t,true);
        h.separated(t,2);h.incomplete(3);h.separated(t,4);assertFalse(h.eligible(t,false,false));
        h.separated(t,5);assertTrue(h.eligible(t,false,false));
    }
    @Test void actualBilateralGapHasConservativeBoundary(){
        assertEquals(DcrtLocalGap.Result.PROVED,prove(1.30));assertEquals(DcrtLocalGap.Result.PROVED,prove(1.251));
        assertEquals(DcrtLocalGap.Result.CONTACT_OR_NEAR,prove(1.2499));assertEquals(DcrtLocalGap.Result.CONTACT_OR_NEAR,prove(1));
    }
    @Test void sameRigidRotationAndOwnerSwapPreserveGap(){
        double h=Math.sqrt(.5);var a=new Pose(ZERO,ZERO,ONE,0,0,h,h);var b=new Pose(new Vec(0,1.3,0),ZERO,ONE,0,0,h,h);
        assertEquals(DcrtLocalGap.Result.PROVED,DcrtLocalGap.prove(SURFACE,a,b,DuoDcrtFixTest::read,new int[]{256}));
        var swapped=new DcrtSpatialFootprint.Surface(List.of(FB),List.of(FA),List.of(new DcrtSpatialFootprint.FacePair(FB,FA)));
        assertEquals(DcrtLocalGap.Result.PROVED,DcrtLocalGap.prove(swapped,b,a,DuoDcrtFixTest::read,new int[]{256}));
    }
    @Test void missingShapeAndBudgetCannotRearm(){
        assertEquals(DcrtLocalGap.Result.UNKNOWN_SHAPE,DcrtLocalGap.prove(SURFACE,pose(0,0,0),pose(1.3,0,0),(owner,pos)->pos.equals(BlockPos.ZERO)?read(owner,pos):null,new int[]{256}));
        assertEquals(DcrtLocalGap.Result.BUDGET,DcrtLocalGap.prove(SURFACE,pose(0,0,0),pose(1.3,0,0),DuoDcrtFixTest::read,new int[]{1}));
        var scaled=new Pose(ZERO,ZERO,new Vec(2,1,1),0,0,0,1);
        assertEquals(DcrtLocalGap.Result.INVALID_POSE,DcrtLocalGap.prove(SURFACE,scaled,pose(1.3,0,0),DuoDcrtFixTest::read,new int[]{256}));
    }
    @Test void neighborSlideIsNotLocalSeparation(){
        var extra=new Target(A.ownerKey(),"0,1,0","stone");
        assertNotEquals(DcrtLocalGap.Result.PROVED,DcrtLocalGap.prove(SURFACE,pose(0,0,0),pose(1,1,0),(owner,pos)->owner.equals(A.ownerKey())&&pos.equals(new BlockPos(0,1,0))?new DcrtLocalGap.Cell(extra,List.of(CUBE)):read(owner,pos),new int[]{256}));
    }
    @Test void candidateGapRejectsInvalidAndUnprovedLowerBounds(){
        assertTrue(DcrtContactBatch.positiveCandidateGap(1.1,1));assertFalse(DcrtContactBatch.positiveCandidateGap(1+1.0/32,1));
        assertFalse(DcrtContactBatch.positiveCandidateGap(Double.NaN,0));assertFalse(DcrtContactBatch.positiveCandidateGap(Double.MAX_VALUE,-Double.MAX_VALUE));
    }
    @Test void cappedIndependentRegionKeepsOnlyAnActuallyProvedGapStreak(){
        var h=new DirectionalContactRegions();var old=h.newTrack(DIR,1,false);h.contact(old,true);
        old.surface=SURFACE;
        var p=pose(0,0,0);var q=pose(1,0,0);
        var sample=new DcrtSpatialFootprint.Sample(new Vec(1,.5,.5),new Vec(0,.5,.5),p,q);
        old.probe=DcrtSpatialFootprint.Probe.of(List.of(sample));
        var support=h.newTrack(DIR,1,false);h.contact(support,true);
        var pos=new BlockPos(0,5,0);
        var a=DcrtSpatialFootprint.Face.of(new Target(A.ownerKey(),"0,5,0","stone"),pos,CUBE,0,-1);
        var b=DcrtSpatialFootprint.Face.of(new Target(B.ownerKey(),"0,5,0","stone"),pos,CUBE,0,1);
        support.surface=new DcrtSpatialFootprint.Surface(List.of(a),List.of(b),List.of(new DcrtSpatialFootprint.FacePair(a,b)));
        var unrelated=new DcrtSpatialFootprint.Sample(new Vec(1,5.5,.5),new Vec(0,5.5,.5),p,q);
        support.probe=DcrtSpatialFootprint.Probe.of(List.of(unrelated));
        var requests=new java.util.ArrayList<DirectionalContactRegions.Track>();
        // This is a request for fresh bilateral geometry, not a separation or grant.
        DcrtContactBatch.requestCappedGaps(h,2,List.of(unrelated),requests::add);
        assertEquals(List.of(old),requests);assertTrue(old.consumed);assertEquals(DirectionalContactRegions.Phase.ACTIVE_SPENT,old.phase);
        assertEquals(DirectionalContactRegions.Phase.UNKNOWN,support.phase);
        assertEquals(DcrtLocalGap.Result.PROVED,prove(1.3));
        h.separated(old,2);h.noteObservationIncomplete(support,2);
        requests.clear();DcrtContactBatch.requestCappedGaps(h,3,List.of(unrelated),requests::add);
        assertTrue(requests.contains(old));assertEquals(1,old.gaps);
        h.separated(old,3);assertEquals(DirectionalContactRegions.Phase.ARMED,old.phase);
        h.noteObservationIncomplete(support,3);assertEquals(DirectionalContactRegions.Phase.UNKNOWN,support.phase);
        requests.clear();DcrtContactBatch.requestCappedGaps(h,4,List.of(sample,unrelated),requests::add);
        assertTrue(requests.isEmpty());assertEquals(DirectionalContactRegions.Phase.UNKNOWN,old.phase);assertTrue(old.consumed);
    }
    @Test void invalidCappedSampleCannotPreservePriorRegionalGap(){
        var h=new DirectionalContactRegions();var t=h.newTrack(DIR,1,false);h.contact(t,true);t.surface=SURFACE;
        h.separated(t,2);
        DcrtContactBatch.requestCappedGaps(h,3,List.of(),v->fail("missing samples"));
        assertEquals(0,t.gaps);assertEquals(DirectionalContactRegions.Phase.UNKNOWN,t.phase);assertTrue(t.consumed);
    }
    @Test void recentBilateralRearmCanBeUsedOnlyByTheSamePairedWitness(){
        var h=new DirectionalContactRegions();var t=h.newTrack(DIR,1,false);h.contact(t,true);t.surface=SURFACE;
        var p=pose(0,0,0);var same=new DcrtSpatialFootprint.Sample(new Vec(1,.5,.5),new Vec(0,.5,.5),p,p);
        var different=new DcrtSpatialFootprint.Sample(new Vec(1,.5,.5),new Vec(0,5,.5),p,p);
        h.separated(t,2);assertFalse(DcrtContactBatch.rearmedWitness(t,3,same));
        h.separated(t,3);assertTrue(h.touch(t,4,false));
        assertTrue(DcrtContactBatch.rearmedWitness(t,4,same));
        assertFalse(DcrtContactBatch.rearmedWitness(t,4,different));
        assertFalse(DcrtContactBatch.rearmedWitness(t,5,same));
        t.ambiguousTick=4;assertFalse(DcrtContactBatch.rearmedWitness(t,4,same));
    }
    @Test void regionalFallbackStillRejectsUnknownAndUnchangedContact(){
        int[] calls={0,0};
        assertTrue(RealFixRuntimeBridge.regionalGap(()->{calls[0]++;return false;},()->{calls[1]++;return prove(1.3)==DcrtLocalGap.Result.PROVED;}));
        assertArrayEquals(new int[]{1,1},calls);
        assertFalse(RealFixRuntimeBridge.regionalGap(()->false,()->prove(1)==DcrtLocalGap.Result.PROVED));
        assertTrue(RealFixRuntimeBridge.regionalGap(()->true,()->{fail("unneeded bilateral proof");return false;}));
    }
}

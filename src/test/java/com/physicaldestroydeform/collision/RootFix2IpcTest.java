package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** IDS 1.0.11 IPC: Native poll saturation is observation quality, not a Pair veto. */
class RootFix2IpcTest {
    private static final DirectionalContactRegions.Direction FLOOR=new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0));
    private static final DirectionalContactRegions.Direction WALL=new DirectionalContactRegions.Direction(new Vec(1,0,0),new Vec(-1,0,0));
    private static NativeCollisionTelemetry.Contact record(double f,boolean capped){
        return new NativeCollisionTelemetry.Contact(7,-1,f,0,1,0,0,-1,0,0,0,0,0,0,0,"d",1,null,null,capped);
    }
    private static List<NativeCollisionTelemetry.Contact> records(int n,boolean capped){
        var out=new ArrayList<NativeCollisionTelemetry.Contact>();for(int i=0;i<n;i++)out.add(record(100+i,capped));return out;
    }

    @Test void cappedPollKeepsPairEvidenceUsableButNeverClaimsCompleteCoverage(){
        assertTrue(NativeObservationQuality.COMPLETE.pairEvidenceUsable());
        assertTrue(NativeObservationQuality.NATIVE_POLL_CAP.pairEvidenceUsable());
        assertFalse(NativeObservationQuality.NATIVE_POLL_CAP.complete());
        for(var q:NativeObservationQuality.values())
            if(q!=NativeObservationQuality.COMPLETE&&q!=NativeObservationQuality.NATIVE_POLL_CAP)
                assertFalse(q.pairEvidenceUsable(),q.name());
    }
    @Test void cappedReturnedRecordsAreAdmittedForTheirOwnPair(){
        // IPC-03: a poll of exactly 99/100 records is not an automatic veto.
        assertEquals(DcrtContactBatch.Admission.ADMIT,DcrtContactBatch.admission(true,records(100,true)));
        assertEquals(DcrtContactBatch.Admission.ADMIT,DcrtContactBatch.admission(true,records(99,false)));
        assertEquals(DcrtContactBatch.Admission.ADMIT,DcrtContactBatch.admission(true,records(1,true)));
    }
    @Test void transportCaptureAndEmptyOrOversizedInputStayClosed(){
        // IPC-04/06/07: missing or invalid evidence never becomes a Credit.
        assertEquals(DcrtContactBatch.Admission.NO_PAIR_EVIDENCE,DcrtContactBatch.admission(false,records(3,false)));
        assertEquals(DcrtContactBatch.Admission.NO_PAIR_EVIDENCE,DcrtContactBatch.admission(false,records(100,true)));
        assertEquals(DcrtContactBatch.Admission.EMPTY,DcrtContactBatch.admission(true,List.of()));
        assertEquals(DcrtContactBatch.Admission.TOO_MANY_WITNESSES,DcrtContactBatch.admission(true,records(DirectionalContactRegions.MAX_WITNESSES+1,true)));
    }
    @Test void ninetyNineFloorPlusOneWallAtTheNativeCapKeepsTheWallRegion(){
        // G-REGION-02 / IPC-08: the 100-record input is admitted and the wall
        // keeps its own direction group; floor support cannot dilute it.
        var input=records(100,true);
        assertEquals(DcrtContactBatch.Admission.ADMIT,DcrtContactBatch.admission(true,input));
        var directions=new ArrayList<DirectionalContactRegions.Direction>();
        for(int i=0;i<99;i++)directions.add(FLOOR);
        directions.add(WALL);
        var groups=DirectionalContactRegions.cluster(directions);
        assertEquals(2,groups.size());
        assertTrue(groups.stream().anyMatch(g->g.equals(List.of(99))));
    }
    @Test void restingSupportDoesNotSpendThePlotImpactBudget(){
        var h=new DirectionalContactRegions();
        // First observation of a Pair is always a new-impact candidate.
        assertTrue(DcrtContactBatch.newImpactCandidate(h,List.of(FLOOR),false));
        var floor=h.newTrack(FLOOR,1,false);h.contact(floor,true);
        // IPC-15/16: sustained, non-approaching support in a known region is not.
        assertFalse(DcrtContactBatch.newImpactCandidate(h,List.of(FLOOR,FLOOR),false));
        // IPC-19/23: a new direction or a measured approach is.
        assertTrue(DcrtContactBatch.newImpactCandidate(h,List.of(FLOOR,WALL),false));
        assertTrue(DcrtContactBatch.newImpactCandidate(h,List.of(FLOOR),true));
        // An unverified normal cannot by itself claim a new region.
        var unknown=new ArrayList<DirectionalContactRegions.Direction>();unknown.add(null);
        assertFalse(DcrtContactBatch.newImpactCandidate(h,unknown,false));
    }

    // ---- Plot per-tick new-impact budget (IPC-11..14) ----
    private static final String RUN="run",DIM="d";
    private static Owner plot(String id){return new Owner("PLOT:"+id,1);}
    private static final Owner WORLD=new Owner("WORLD:"+DIM,0);
    private static Pair pair(Owner a,Owner b){return Pair.canonical(RUN,DIM,a,b);}

    @Test void eachPlotGetsFiveNewImpactPairsPerTickAndWorldIsNotShared(){
        var s=new PlotImpactScheduler();s.begin(10);
        for(int i=0;i<PlotImpactScheduler.MAX_NEW_IMPACT_PAIRS_PER_PLOT;i++)
            assertTrue(s.tryAcquire(pair(plot("a"),plot("x"+i))),"slot "+i);
        assertFalse(s.tryAcquire(pair(plot("a"),plot("x9"))));
        // The World is not a Plot: other Plots still have their own full budget.
        for(int i=0;i<PlotImpactScheduler.MAX_NEW_IMPACT_PAIRS_PER_PLOT;i++)
            assertTrue(s.tryAcquire(pair(plot("w"+i),WORLD)));
        assertEquals(0,s.used(WORLD.stableKey()));
        s.begin(11);
        assertTrue(s.tryAcquire(pair(plot("a"),plot("x9"))));
    }
    @Test void plotPlotImpactConsumesBothSidesOrNeither(){
        var s=new PlotImpactScheduler();s.begin(1);
        for(int i=0;i<4;i++)assertTrue(s.tryAcquire(pair(plot("a"),plot("o"+i))));
        assertTrue(s.tryAcquire(pair(plot("a"),plot("b"))));
        assertEquals(5,s.used("PLOT:a"));assertEquals(1,s.used("PLOT:b"));
        // a is exhausted: the refused Pair must not consume b's slot.
        assertFalse(s.tryAcquire(pair(plot("a"),plot("c"))));
        assertEquals(0,s.used("PLOT:c"));
        assertTrue(s.tryAcquire(pair(plot("b"),plot("c"))));
        assertEquals(2,s.used("PLOT:b"));assertEquals(1,s.used("PLOT:c"));
    }
    @Test void overBudgetEvidenceWaitsBoundedAndKeepsItsOriginalImpactTick(){
        var s=new PlotImpactScheduler();s.begin(20);
        var p=pair(plot("a"),WORLD);
        var evidence=records(2,true);
        assertTrue(s.defer(new PlotImpactScheduler.Pending(p,20,19,evidence,List.of(),NativeObservationQuality.NATIVE_POLL_CAP)));
        assertTrue(s.hasPending(p));
        s.begin(21);
        var resumed=s.take(p);
        assertNotNull(resumed);assertEquals(20,resumed.originTick());assertEquals(19,resumed.nativeTick());
        assertEquals(evidence,resumed.records());assertFalse(s.hasPending(p));
        // A second deferral keeps the first observation tick, not the current one.
        assertTrue(s.defer(resumed));s.begin(22);assertEquals(20,s.take(p).originTick());
    }
    @Test void pendingEvidenceExpiresInsteadOfBecomingALateImpact(){
        var s=new PlotImpactScheduler();s.begin(30);
        var p=pair(plot("a"),WORLD);
        s.defer(new PlotImpactScheduler.Pending(p,30,30,records(1,false),List.of(),NativeObservationQuality.COMPLETE));
        s.begin(30+PlotImpactScheduler.PENDING_TTL_TICKS);
        assertNotNull(s.take(p));
        s.defer(new PlotImpactScheduler.Pending(p,30,30,records(1,false),List.of(),NativeObservationQuality.COMPLETE));
        var expired=s.begin(31+PlotImpactScheduler.PENDING_TTL_TICKS);
        assertEquals(1,expired.size());assertNull(s.take(p));
    }
    @Test void pendingQueueIsBoundedAndKeyedByOwnerGeneration(){
        var s=new PlotImpactScheduler();s.begin(1);
        for(int i=0;i<PlotImpactScheduler.MAX_PENDING;i++)
            assertTrue(s.defer(new PlotImpactScheduler.Pending(pair(plot("p"+i),WORLD),1,1,records(1,false),List.of(),NativeObservationQuality.COMPLETE)));
        assertFalse(s.defer(new PlotImpactScheduler.Pending(pair(plot("late"),WORLD),1,1,records(1,false),List.of(),NativeObservationQuality.COMPLETE)));
        // A new owner generation is a different Pair and cannot spend old evidence.
        assertNull(s.take(pair(new Owner("PLOT:p0",2),WORLD)));
        assertNotNull(s.take(pair(plot("p0"),WORLD)));
    }
    @Test void invalidPendingEvidenceIsRejected(){
        var p=pair(plot("a"),WORLD);
        assertThrows(IllegalArgumentException.class,()->new PlotImpactScheduler.Pending(p,1,1,List.of(),List.of(),NativeObservationQuality.COMPLETE));
        assertThrows(IllegalArgumentException.class,()->new PlotImpactScheduler.Pending(p,1,1,records(1,false),List.of(),NativeObservationQuality.TRANSPORT_LOSS));
    }

    // ---- Two-frame impact peak (IPC-26..29) ----
    private static final Pair PP=pair(plot("a"),plot("b"));
    private static final Target A=new Target("PLOT:a","0,0,0","stone"),B=new Target("PLOT:b","0,0,0","stone");
    private static Frame impact(long tick,double f){return new Frame(PP,tick,List.of(new ObservedForce(1,2,f,0)),false,true,A,B);}

    @Test void laterFrameOfTheSameRegionRaisesTheSealedPeakOnce(){
        var credit=new GameImpactCredit(Settings.provisional());
        var first=credit.stepRegional(impact(5,1000));assertTrue(first.credited());
        var c=new ImpactPeakCollector();
        c.park(PP,5,first,List.of(WALL));
        c.observe(PP,6,List.of(new ImpactPeakCollector.Sample(WALL,50000)));
        var due=c.due(6);assertEquals(1,due.size());
        var sealed=credit.withSealedPeak(due.getFirst().decision(),due.getFirst().peak());
        assertEquals(50000,sealed.peakForce(),1e-9);
        assertEquals(Settings.provisional().candidate(50000),sealed.issuedQ(),1e-9);
        assertEquals(first.episode(),sealed.episode());assertEquals(first.episodeGeneration(),sealed.episodeGeneration());
        assertEquals(sealed.issuedQ()/2,sealed.allocation().sideA(),1e-9);
        assertEquals(sealed.issuedQ()/2,sealed.allocation().sideB(),1e-9);
        assertTrue(sealed.credited());
        // Sealed exactly once: nothing remains to raise later.
        assertTrue(c.due(7).isEmpty());
    }
    @Test void supportInAnotherDirectionAndTheSameFrameAreNotPartOfThePeak(){
        var credit=new GameImpactCredit(Settings.provisional());
        var first=credit.stepRegional(impact(5,1000));
        var c=new ImpactPeakCollector();c.park(PP,5,first,List.of(WALL));
        // IPC-29: floor support F in a different direction never joins the wall impact.
        c.observe(PP,6,List.of(new ImpactPeakCollector.Sample(FLOOR,900000)));
        // Records of the parking frame itself are already in F0.
        c.observe(PP,5,List.of(new ImpactPeakCollector.Sample(WALL,700000)));
        assertEquals(1000,c.due(6).getFirst().peak(),1e-9);
    }
    @Test void lowerLaterFrameAndMissingFrameKeepTheFirstPeak(){
        var credit=new GameImpactCredit(Settings.provisional());
        var c=new ImpactPeakCollector();
        var first=credit.stepRegional(impact(5,1000));
        c.park(PP,5,first,List.of(WALL));
        c.observe(PP,6,List.of(new ImpactPeakCollector.Sample(WALL,10)));
        assertEquals(1000,c.due(6).getFirst().peak(),1e-9);
        var other=pair(plot("c"),plot("d"));
        var second=new GameImpactCredit(Settings.provisional()).stepRegional(new Frame(other,8,List.of(new ObservedForce(1,2,2000,0)),false,true,new Target("PLOT:c","0,0,0","stone"),null));
        c.park(other,8,second,List.of(WALL));
        // A one-frame impact is sealed with F0 on the next tick, not dropped.
        assertEquals(2000,c.due(9).getFirst().peak(),1e-9);
    }
    @Test void sealedPeakSaturatesAtTheGameCapAndNeverLowersQ(){
        var credit=new GameImpactCredit(Settings.provisional());
        var first=credit.stepRegional(impact(5,1000));
        var high=credit.withSealedPeak(first,Double.MAX_VALUE);
        assertEquals(MAX_GAME_F,high.peakForce(),1e-6);
        var lower=credit.withSealedPeak(first,10);
        assertEquals(first.peakForce(),lower.peakForce(),1e-9);assertEquals(first.issuedQ(),lower.issuedQ(),1e-9);
        // One-sided target keeps its unverified side unused.
        var oneSided=new GameImpactCredit(Settings.provisional()).stepRegional(new Frame(PP,9,List.of(new ObservedForce(1,2,1000,0)),false,true,A,null));
        var raised=credit.withSealedPeak(oneSided,4000);
        assertEquals(raised.issuedQ()/2,raised.allocation().sideA(),1e-9);
        assertEquals(0,raised.allocation().sideB(),1e-9);
        assertEquals(raised.issuedQ()/2,raised.allocation().unused(),1e-9);
    }
    @Test void uncreditedDecisionIsNeverRaised(){
        var credit=new GameImpactCredit(Settings.provisional());
        var none=credit.stepRegional(new Frame(PP,5,List.of(new ObservedForce(1,2,1000,0)),false,true,null,null));
        assertFalse(none.credited());
        assertSame(none,credit.withSealedPeak(none,50000));
        var c=new ImpactPeakCollector();
        assertThrows(IllegalArgumentException.class,()->c.park(PP,5,none,List.of(WALL)));
    }
    @Test void collectorIsBoundedAndClears(){
        var c=new ImpactPeakCollector();
        var credit=new GameImpactCredit(Settings.provisional());
        for(int i=0;i<ImpactPeakCollector.MAX_PARKED;i++){
            var p=pair(plot("q"+i),WORLD);
            var d=credit.stepRegional(new Frame(p,1,List.of(new ObservedForce(1,-1,1000,0)),false,true,new Target("PLOT:q"+i,"0,0,0","stone"),null));
            assertTrue(c.park(p,1,d,List.of(WALL)));
        }
        var p=pair(plot("overflow"),WORLD);
        var d=credit.stepRegional(new Frame(p,1,List.of(new ObservedForce(1,-1,1000,0)),false,true,new Target("PLOT:overflow","0,0,0","stone"),null));
        // Full collector: the caller must seal immediately with F0 instead.
        assertFalse(c.park(p,1,d,List.of(WALL)));
        c.clear();assertTrue(c.due(2).isEmpty());
    }
}

package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.MaterialProperties;
import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import com.physicaldestroydeform.collision.GeometricLookbackSeparation.Instant;
import com.physicaldestroydeform.collision.GeometricLookbackSeparation.Reason;
import com.physicaldestroydeform.collision.GeometricLookbackSeparation.Status;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** IDS 1.0.16 §46 (0.6.1-pleaseFix) actual-path regressions. Synthetic and server-free:
 * pure gap series, pure geometry, region state and the production ledger. The numbers are
 * scenario inputs, not calibrated physical constants. */
final class PleaseFixTest {
    private static final double SEP=RealFixBoundsEvidence.APPROACH_DELTA;
    private static final double MIN=NativeApproachEvidence.minClosingSpeed();
    private StabilizerSettings stabilizer;private PleaseFixSettings pleaseFix;
    @BeforeEach void actualMode(){
        stabilizer=StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        pleaseFix=PleaseFixSettings.override(PleaseFixSettings.defaults());
    }
    @AfterEach void restore(){StabilizerSettings.override(stabilizer);PleaseFixSettings.override(pleaseFix);}

    /** One PRE instant per tick, uniform approach of {@code speed} reaching {@code end} at the record tick. */
    private static List<Instant> uniform(long tick,double end,double speed){
        var out=new ArrayList<Instant>();
        for(int k=GeometricLookbackSeparation.LOOKBACK_TICKS;k>=0;k--)
            out.add(new Instant(tick-k,0,0,end+speed*GeometricLookbackSeparation.TICK_SECONDS*k,true));
        return out;
    }

    // ---------------- GLS pure rules ----------------
    @Test void slowApproachBelowSinglePreLimitIsProvedByLookback(){
        var series=uniform(100,.005,.2);
        assertTrue(series.getLast().gap()<=SEP,"single-instant PRE test would refuse this record");
        var proof=GeometricLookbackSeparation.evaluate(series,100,-1,MIN);
        assertEquals(Status.PROVED,proof.status(),proof.brief());
        assertEquals(97,proof.separationTick(),"newest instant above 1/32");
        // Conservative mean closing: best of (g_j - g_current)/(tickEnd - t_j) over separated instants.
        assertEquals(Math.max((.045-.005)/.25,(.035-.005)/.2),proof.closing(),1e-9);
    }
    @Test void theoreticalLookbackSpeedIsQuarterOfSinglePre(){
        assertEquals(.625,GeometricLookbackSeparation.theoreticalMinimumSpeed(1),1e-12);
        assertEquals(.15625,GeometricLookbackSeparation.theoreticalMinimumSpeed(GeometricLookbackSeparation.LOOKBACK_TICKS),1e-12);
    }
    @Test void contactInAnEarlierTickIsNeverANewImpact(){
        var series=new ArrayList<>(uniform(100,.005,.2));
        series.set(3,new Instant(99,0,0,-.001,true)); // hidden (e.g. Native-cap omitted) contact at tick 99
        var proof=GeometricLookbackSeparation.evaluate(series,100,-1,MIN);
        assertEquals(Status.REJECTED,proof.status());assertEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,proof.reason());
    }
    @Test void approachBandIsNotContact(){
        var series=uniform(100,.0,.1+.06); // every earlier instant stays in (0, separation] or above
        var proof=GeometricLookbackSeparation.evaluate(series,100,-1,MIN);
        assertNotEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,proof.reason(),proof.brief());
    }
    @Test void restingContactHasNoSeparationInLookback(){
        var series=new ArrayList<Instant>();
        for(long t=96;t<=100;t++)series.add(new Instant(t,0,0,-.002,true));
        var proof=GeometricLookbackSeparation.evaluate(series,100,-1,MIN);
        assertEquals(Reason.NO_SEPARATION_IN_LOOKBACK,proof.reason());assertFalse(proof.proved());
    }
    @Test void oneSeparationPaysOnlyOnceForARegion(){
        var proof=GeometricLookbackSeparation.evaluate(uniform(100,.005,.2),100,98,MIN);
        assertEquals(Reason.SEPARATION_NOT_AFTER_LAST_CREDIT,proof.reason());assertFalse(proof.proved());
    }
    @Test void missingTickIsUnknownNotSeparation(){
        var series=new ArrayList<>(uniform(100,.005,.2));series.remove(2); // tick 98 unobserved
        var proof=GeometricLookbackSeparation.evaluate(series,100,-1,MIN);
        assertEquals(Status.UNKNOWN,proof.status());assertEquals(Reason.TICK_MISSING_IN_WINDOW,proof.reason());
    }
    @Test void shapeChangeTruncatesHistoryAndBlocksTheCurrentTick(){
        var current=new ArrayList<>(uniform(100,.005,.2));
        current.set(4,new Instant(100,0,0,.005,false));
        assertEquals(Reason.SHAPE_CHANGED_CURRENT_TICK,GeometricLookbackSeparation.evaluate(current,100,-1,MIN).reason());
        var older=new ArrayList<>(uniform(100,.005,.2));
        older.set(1,new Instant(97,0,0,.035,false)); // ticks 96..97 are no longer evidence
        var proof=GeometricLookbackSeparation.evaluate(older,100,-1,MIN);
        assertEquals(Reason.NO_SEPARATION_IN_LOOKBACK,proof.reason(),proof.brief());
    }
    @Test void tooSlowGeometricClosingIsRefused(){
        var proof=GeometricLookbackSeparation.evaluate(uniform(100,.03,.04),100,-1,MIN);
        assertEquals(Reason.GEOMETRIC_CLOSING_TOO_LOW,proof.reason(),proof.brief());
    }
    @Test void separationInsideTheRecordTickAfterATouchIsAmbiguous(){
        var series=List.of(new Instant(99,0,0,.004,true),new Instant(100,0,0,.01,true),
                new Instant(100,1,.025,.06,true),new Instant(100,2,.0375,.01,true));
        var proof=GeometricLookbackSeparation.evaluate(series,100,-1,MIN);
        assertEquals(Reason.CONTACT_TIME_AMBIGUOUS,proof.reason(),proof.brief());
    }
    @Test void instantsOutsideTheLookbackAreIgnored(){
        var series=new ArrayList<>(uniform(100,.005,.2));
        series.add(0,new Instant(90,0,0,5,true));
        assertEquals(97,GeometricLookbackSeparation.evaluate(series,100,-1,MIN).separationTick());
        assertEquals(Reason.NO_CURRENT_TICK_PRE,GeometricLookbackSeparation.evaluate(series.subList(0,3),100,-1,MIN).reason());
    }

    // ---------------- GLS on actual witness geometry and PRE poses ----------------
    private static final String DIM="pdd:pleasefix_gls";
    private static final UUID ID=UUID.fromString("0f0f0f0f-1234-4321-abcd-0123456789ab");
    private static final String PLOT="PLOT:"+ID,WORLD="WORLD:"+DIM;
    private static final GameImpactCredit.Pair PAIR=GameImpactCredit.Pair.canonical("pleasefix",DIM,new GameImpactCredit.Owner(PLOT,1),new GameImpactCredit.Owner(WORLD,1));
    private static final Vec ZERO=new Vec(0,0,0);
    private static final AABB CUBE=new AABB(0,0,0,1,1,1);
    private static Pose lowered(double d){return new Pose(new Vec(0,-d,0),ZERO,new Vec(1,1,1),0,0,0,1);}
    private static CollisionFrame.Snapshot pre(long tick,double d){
        var body=new CollisionFrame.Body(ID,0,15,0,15,lowered(d),new Vec(0,.2,0),ZERO,ZERO,true,null,7);
        return new CollisionFrame.Snapshot(tick,tick,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(body),true,ContactBatchStamp.UNKNOWN,
                new CollisionFrame.PhysicsClock(0,1,.05),0);
    }
    private static NativeCollisionTelemetry.Contact record(long tick){
        return new NativeCollisionTelemetry.Contact(7,-1,3000,0,1,0,0,-1,0,.5,65,.5,.5,65,.5,DIM,tick,
                new NativeCollisionTelemetry.OwnerFrame(ID,lowered(0)),null,false);
    }
    @Test void lookbackProofUsesTheSameWitnessPairAtEveryPrePose(){
        var history=new ArrayList<CollisionFrame.Snapshot>();
        for(long t=96;t<=100;t++)history.add(pre(t,.005+.01*(100-t)));
        var c=record(100);
        var normal=NativeEffectDirection.verify(PAIR,List.of(c),history);
        assertEquals(2,normal.owners().size(),normal.reason());
        var plot=List.of(new DcrtContactBatch.Witness(new GameImpactCredit.Target(PLOT,"0,64,0","minecraft:stone"),new BlockPos(0,64,0),List.of(CUBE)));
        var world=List.of(new DcrtContactBatch.Witness(new GameImpactCredit.Target(WORLD,"0,65,0","minecraft:stone"),new BlockPos(0,65,0),List.of(CUBE)));
        boolean plotIsA=PAIR.a().stableKey().equals(PLOT);
        var a=plotIsA?plot:world;var b=plotIsA?world:plot;
        var proof=DcrtContactBatch.lookbackProof(PAIR,c,normal,a,b,history,-1);
        assertEquals(Status.PROVED,proof.status(),proof.brief());
        assertEquals(97,proof.separationTick());assertEquals(.035,proof.separationGap(),1e-9);
        // The same witnesses touching since tick 98 are an existing contact, never a new impact.
        var resting=new ArrayList<CollisionFrame.Snapshot>();
        for(long t=96;t<=100;t++)resting.add(pre(t,t<98?.05:-.001));
        assertEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,DcrtContactBatch.lookbackProof(PAIR,c,normal,a,b,resting,-1).reason());
    }

    // ---------------- Region isolation (§46.3) ----------------
    @Test void ambiguousRecordWithholdsOnlyThisTickAndKeepsThePhase(){
        var h=new DirectionalContactRegions();
        var t=h.newTrack(new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0)),10,false);
        h.separated(t,11);h.separated(t,12);
        assertEquals(DirectionalContactRegions.Phase.ARMED,t.phase);
        h.isolate(t,13);
        assertEquals(DirectionalContactRegions.Phase.ARMED,t.phase,"phase is not erased by an unroutable record");
        assertEquals(13,t.ambiguousTick);assertEquals(0,t.gaps);assertEquals(-1,t.lastGap);
        assertNotEquals(13,t.lastGap,"the prior two-gap re-entry certificate cannot be reused");
        h.separated(t,14);assertEquals(DirectionalContactRegions.Phase.COOLING,t.phase,"the gap chain restarts");
    }
    @Test void isolationNeverAltersAPendingReservation(){
        var h=new DirectionalContactRegions();
        var t=h.newTrack(new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0)),10,false);
        h.reserve(t);long pending=t.pendingTick;
        h.isolate(t,11);
        assertEquals(pending,t.pendingTick);assertEquals(DirectionalContactRegions.Phase.PENDING_GRANT,t.phase);
    }

    // ---------------- Native-cap ARMED retention (§46.4) ----------------
    @Test void cappedArmedPairKeepsArmedOnlyWithAPositiveGeometricGap(){
        var a=new RealFixBoundsEvidence.Box(0,0,0,1,1,1);
        assertTrue(RealFixRuntimeBridge.capArmedGap(false,a,new RealFixBoundsEvidence.Box(1.1,0,0,2,1,1),null));
        assertFalse(RealFixRuntimeBridge.capArmedGap(false,a,new RealFixBoundsEvidence.Box(1.02,0,0,2,1,1),null),"inside 1/32");
        assertFalse(RealFixRuntimeBridge.capArmedGap(false,a,new RealFixBoundsEvidence.Box(.9,0,0,2,1,1),null),"overlapping bounds");
        assertFalse(RealFixRuntimeBridge.capArmedGap(false,null,a,null),"unknown bounds are not separation");
        assertFalse(RealFixRuntimeBridge.capArmedGap(true,a,new RealFixBoundsEvidence.Box(5,5,5,6,6,6),null),"World needs its verified clearance");
    }

    // ---------------- Partial bilateral components (§46.5) ----------------
    @Test void unreadableCellKeepsVerifiedPairsAndReservesTheFrontier(){
        var found=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        assertTrue(found.incomplete());
        assertFalse(found.matches().isEmpty(),"verified pairs of the stopped component are kept");
        assertTrue(found.matches().size()<25);
        assertTrue(found.partialReservedA()>0&&found.partialReservedB()>0);
        assertTrue(found.partialComponents()>0);
        var centreB=SuperFixBilateralSurfaceTest.target(1,2,2);
        assertTrue(found.matches().stream().noneMatch(m->centreB.equals(m.b())),"an unreadable cell is never paid");
    }
    @Test void partialComponentFIsSpreadAndUnresolvedShareIsNotRedistributed(){
        var found=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        var regions=SableContactRegions.mergeBilateralPairs(SuperFixBilateralSurfaceTest.roots(),found.matches());
        var credit=new GameImpactCredit(GameImpactCredit.Settings.provisional());
        var pair=SuperFixBilateralSurfaceTest.PAIR;
        credit.step(new GameImpactCredit.Frame(pair,1,List.of(),true,false,null,null));
        credit.step(new GameImpactCredit.Frame(pair,2,List.of(),true,false,null,null));
        var decision=credit.step(new GameImpactCredit.Frame(pair,5,List.of(new GameImpactCredit.ObservedForce(7,-1,50_000,0)),false,true,
                SuperFixBilateralSurfaceTest.target(0,0,0),SuperFixBilateralSurfaceTest.target(1,0,0)));
        var ledger=new ContactCreditLedger();
        var grant=ledger.issueContactSeeds(pair,decision,ContactCreditLedger.Source.SABLE_POST_EFFECT,regions,found.partialReservedA(),found.partialReservedB(),
                (from,x,y,z)->ForcePropagation.Probe.empty(),t->new MaterialProperties(0,255,0,0,false),
                GameImpactCredit.Settings.provisional(),DamageModel.Settings.defaults(),Map.of(),null,null);
        assertTrue(grant.credited(),ledger.lastPropagationFailure());
        var seeds=grant.propagationA().shares().stream().filter(s->s.layer()==0).mapToDouble(ForcePropagation.Share::allocatedF).toArray();
        assertTrue(seeds.length>4,"more than the four Native corner records receive F");
        double max=Arrays.stream(seeds).max().orElseThrow(),mean=Arrays.stream(seeds).average().orElseThrow();
        assertTrue(max<=1.5*mean,"corner concentration "+max/mean);
        assertTrue(grant.propagationA().directUnresolvedF()>0,"the frontier share stays unresolved");
        assertEquals(grant.issuedQ(),grant.accounted(),1e-5);
    }

    // ---------------- pleaseFix2 §47.2 GLS re-arm certificate ----------------
    @Test void rearmNeedsTwoConsecutiveSeparatedTicksBeforeContact(){
        // far apart at 96 and 97, contact in 100: a real new approach from a separated state
        var fast=List.of(new Instant(96,0,0,.60,true),new Instant(97,0,0,.45,true),new Instant(98,0,0,.30,true),
                new Instant(99,0,0,.15,true),new Instant(100,0,0,-.01,true));
        var p=GeometricLookbackSeparation.evaluateRearm(fast,100,-1,MIN);
        assertEquals(Status.PROVED,p.status(),p.brief());assertEquals(Reason.PROVED_REARM,p.reason());
        assertEquals(99,p.separationTick());
    }
    @Test void rearmRefusesASingleSeparatedTick(){
        // only tick 99 is above 1/32: ordinary GLS proves, the re-arm certificate does not
        var once=List.of(new Instant(96,0,0,0,true),new Instant(97,0,0,.01,true),new Instant(98,0,0,.02,true),
                new Instant(99,0,0,.04,true),new Instant(100,0,0,-.01,true));
        assertTrue(GeometricLookbackSeparation.evaluate(once,100,-1,MIN).proved());
        var p=GeometricLookbackSeparation.evaluateRearm(once,100,-1,MIN);
        assertEquals(Reason.REARM_SINGLE_TICK_SEPARATION,p.reason(),p.brief());assertFalse(p.proved());
    }
    @Test void rearmRefusesASubstepThatTouchedBeforeTheSeparationInstant(){
        // tick 98 separated, but tick 99 touched in its first substep before separating again
        var jitter=List.of(new Instant(97,0,0,.10,true),new Instant(98,0,0,.10,true),
                new Instant(99,0,0,.01,true),new Instant(99,1,.025,.09,true),new Instant(100,0,0,-.01,true));
        var p=GeometricLookbackSeparation.evaluateRearm(jitter,100,-1,MIN);
        assertEquals(Reason.REARM_SINGLE_TICK_SEPARATION,p.reason(),p.brief());
    }
    @Test void rearmKeepsEveryOrdinaryGlsRule(){
        var fast=List.of(new Instant(96,0,0,.60,true),new Instant(97,0,0,.45,true),new Instant(98,0,0,.30,true),
                new Instant(99,0,0,.15,true),new Instant(100,0,0,-.01,true));
        // one separation pays once: a credit at/after the separation refuses the re-arm
        assertEquals(Reason.SEPARATION_NOT_AFTER_LAST_CREDIT,GeometricLookbackSeparation.evaluateRearm(fast,100,99,MIN).reason());
        // missing tick = UNKNOWN, never separation
        var gap=new ArrayList<>(fast);gap.remove(3);
        assertEquals(Status.UNKNOWN,GeometricLookbackSeparation.evaluateRearm(gap,100,-1,MIN).status());
        // resting contact never re-arms
        var resting=List.of(new Instant(96,0,0,0,true),new Instant(97,0,0,0,true),new Instant(98,0,0,0,true),
                new Instant(99,0,0,0,true),new Instant(100,0,0,-.01,true));
        assertEquals(Reason.NO_SEPARATION_IN_LOOKBACK,GeometricLookbackSeparation.evaluateRearm(resting,100,-1,MIN).reason());
        // the tick before the separation must lie inside the window
        var edge=List.of(new Instant(96,0,0,.40,true),new Instant(97,0,0,0,true),new Instant(98,0,0,0,true),
                new Instant(99,0,0,0,true),new Instant(100,0,0,-.01,true));
        assertFalse(GeometricLookbackSeparation.evaluateRearm(edge,100,-1,MIN).proved());
    }

    // ---------------- pleaseFix2 §47.1 conservative route merge ----------------
    private static final DirectionalContactRegions.Direction UPDOWN=new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0));
    @Test void mergeKeepsTheMostRecentRegionWithTheMostConservativeLatch(){
        var h=new DirectionalContactRegions();
        var ghost=h.newTrack(UPDOWN,60,false);h.reserve(ghost);h.finish(ghost,60,true);   // spent at 60
        var live=h.newTrack(UPDOWN,230,false);h.separated(live,231);h.separated(live,232); // ARMED, seen later
        assertEquals(DirectionalContactRegions.Phase.ARMED,live.phase);
        var survivor=h.merge(List.of(ghost,live),2000);
        assertSame(live,survivor,"the most recently seen region survives");
        assertEquals(1,h.tracks().size());assertFalse(h.alive(ghost));
        assertTrue(survivor.consumed,"a consumed latch is never dropped by a merge");
        assertEquals(60,survivor.lastCredit);
        assertEquals(DirectionalContactRegions.Phase.ACTIVE_SPENT,survivor.phase,"a merge never keeps ARMED unless all were ARMED");
        assertFalse(h.eligible(survivor,true,false),"a merge never creates authority");
        assertNull(survivor.footprint);
    }
    @Test void mergeOfArmedRegionsStaysArmedAndKeepsTheLatestCredit(){
        var h=new DirectionalContactRegions();
        var a=h.newTrack(UPDOWN,10,false);h.reserve(a);h.finish(a,10,true);h.separated(a,11);h.separated(a,12);
        var b=h.newTrack(UPDOWN,20,false);h.separated(b,21);h.separated(b,22);
        var survivor=h.merge(List.of(a,b),30);
        assertSame(b,survivor);assertEquals(DirectionalContactRegions.Phase.ARMED,survivor.phase);
        assertTrue(survivor.consumed);assertEquals(10,survivor.lastCredit);
    }
    @Test void selectRoutesAnOverlappingRecordIntoOneMergedRegionInsteadOfWithholdingItForever(){
        var history=new ArrayList<CollisionFrame.Snapshot>();
        for(long t=96;t<=100;t++)history.add(pre(t,.005));
        var low=new NativeCollisionTelemetry.Contact(7,-1,1,0,1,0,0,-1,0,.5,65,.5,.5,65,.5,DIM,100,
                new NativeCollisionTelemetry.OwnerFrame(ID,lowered(0)),null,false);
        var n=NativeEffectDirection.verify(PAIR,List.of(low),history);
        assertEquals(2,n.owners().size(),n.reason());
        var d=new DirectionalContactRegions.Direction(n.forOwner(PAIR.a().stableKey()).inward(),n.forOwner(PAIR.b().stableKey()).inward());
        for(boolean merge:new boolean[]{false,true}){
            PleaseFixSettings.override(new PleaseFixSettings(true,true,true,true,merge,true));
            var h=new DirectionalContactRegions();
            var ghost=h.newTrack(d,20,false);h.reserve(ghost);h.finish(ghost,20,true);
            var live=h.newTrack(d,60,false);
            // both footprints are unknown, so the record may belong to either region (the in-game deadlock)
            var batch=DcrtContactBatch.select(null,PAIR,List.of(low),history,100,100,true,false,GameImpactCredit.Settings.provisional(),h,x->{});
            if(!merge){
                assertEquals(2,h.tracks().size());
                assertTrue(batch.verdicts().containsKey("ROUTE_AMBIGUOUS_MULTIPLE_PRIOR_REGIONS"),batch.verdictSummary());
                continue;
            }
            assertEquals(1,h.tracks().size(),batch.verdictSummary());
            assertSame(live,h.tracks().getFirst());
            assertTrue(batch.verdicts().containsKey("ROUTE_MERGED_CONSERVATIVE"),batch.verdictSummary());
            assertFalse(batch.verdicts().containsKey("ROUTE_AMBIGUOUS_MULTIPLE_PRIOR_REGIONS"),batch.verdictSummary());
            assertEquals(100,live.lastSeen,"the record is routed to the surviving region in the same tick");
            assertTrue(live.consumed);assertEquals(20,live.lastCredit);
            assertFalse(batch.authorized(),"a low-F resting record never pays, merged or not");
        }
    }
    @Test void mergeNeverTouchesAPendingReservationOrAForeignTrack(){
        var h=new DirectionalContactRegions();
        var a=h.newTrack(UPDOWN,10,false);var b=h.newTrack(UPDOWN,11,false);
        h.reserve(b);
        assertNull(h.merge(List.of(a,b),12));assertEquals(2,h.tracks().size());
        var other=new DirectionalContactRegions().newTrack(UPDOWN,10,false);
        assertNull(h.merge(List.of(a,other),12),"a track of another history is never merged");
        assertNull(h.merge(List.of(a),12));
    }

    // ---------------- §46.5 EXPERIMENTAL counterparts of the LEGACY all-or-nothing contracts ----------------
    // The LEGACY methods (OriginFix/DuperFix/FinalFix/SuperFix surface tests) stay unchanged and run in the
    // LEGACY `test` JVM. In EXPERIMENTAL an interrupted component publishes ONLY pairs that the strict
    // bilateral overlap verified (a subset of the fully explored face), never an unknown/uncertain cell,
    // keeps earlier closed components and existing Native evidence, and reserves the unexplored frontier.
    private static void assertVerifiedPartial(BilateralContactSurface.Result partial,BilateralContactSurface.Result full){
        assertTrue(partial.incomplete(),partial.gate());
        assertFalse(full.incomplete(),full.gate());
        assertFalse(partial.matches().isEmpty(),"verified pairs of the interrupted component are kept");
        assertTrue(full.matches().containsAll(partial.matches()),"only individually verified pairs: "+partial.matches());
        assertTrue(partial.matches().size()<full.matches().size(),"the unexplored part is not invented");
        assertTrue(partial.partialComponents()>0);
        assertTrue(partial.partialReservedA()>=1&&partial.partialReservedB()>=1,"frontier reserved as unresolved shares");
    }
    @Test void experimentalOverflowPublishesOnlyVerifiedPairsAndReservesTheFrontier(){
        // counterpart of OriginFixSurfaceTest.overflowNeverPublishesAnIncompleteSurface
        var partial=BilateralContactSurface.reconstruct(OriginFixSurfaceTest.frame(.5,.5,0),OriginFixSurfaceTest.twoSideReader(5,5),1);
        var full=BilateralContactSurface.reconstruct(OriginFixSurfaceTest.frame(.5,.5,0),OriginFixSurfaceTest.twoSideReader(5,5),32768);
        assertEquals(5,full.matches().size());
        assertVerifiedPartial(partial,full);
    }
    @Test void experimentalFailedExpansionKeepsExistingEvidenceAndAddsOnlyVerifiedPairs(){
        // counterpart of OriginFixSurfaceTest.failedExpansionDoesNotIntroduceAnyPendingSeeds
        var a=OriginFixSurfaceTest.target(0,0,0);var b=OriginFixSurfaceTest.target(1,0,0);
        var base=List.of(new ContactCreditLedger.Region(a,b));
        var partial=BilateralContactSurface.reconstruct(OriginFixSurfaceTest.frame(.5,.5,0),OriginFixSurfaceTest.twoSideReader(5,5),1);
        var merged=SableContactRegions.mergeBilateralPairs(base,partial.matches());
        assertTrue(merged.containsAll(base));
        var verifiedA=new HashSet<GameImpactCredit.Target>();var verifiedB=new HashSet<GameImpactCredit.Target>();
        for(var m:partial.matches()){verifiedA.add(m.a());verifiedB.add(m.b());}
        verifiedA.add(a);verifiedB.add(b);
        for(var r:merged){
            if(r.a()!=null)assertTrue(verifiedA.contains(r.a()),"no pending seed outside verified pairs: "+r);
            if(r.b()!=null)assertTrue(verifiedB.contains(r.b()),"no pending seed outside verified pairs: "+r);
        }
    }
    @Test void experimentalInterruptedBudgetPaysOnlyVerifiedPairs(){
        // counterpart of DuperFixBilateralSurfaceTest.interruptedBudgetNeverPaysAPartialUnverifiedFace
        var frame=DuperFixBilateralSurfaceTest.frame(DuperFixBilateralSurfaceTest.IDENTITY);
        var partial=BilateralContactSurface.reconstruct(frame,DuperFixBilateralSurfaceTest.reader(5,5,false,false),4);
        var full=BilateralContactSurface.reconstruct(frame,DuperFixBilateralSurfaceTest.reader(5,5,false,false),32768);
        assertEquals(25,full.matches().size());
        assertVerifiedPartial(partial,full);
        assertTrue(partial.matches().size()<=4,"the pair budget still bounds the published pairs");
    }
    @Test void experimentalIncompleteFirstComponentPublishesOnlyVerifiedPairs(){
        // counterpart of FinalFixContactSurfaceTest.incompleteFirstComponentMustNotPublishPartialFace
        var frames=List.of(FinalFixContactSurfaceTest.frame(2.5),FinalFixContactSurfaceTest.frame(.5));
        var partial=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),2);
        var full=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),32);
        assertEquals(8,full.matches().size());
        assertVerifiedPartial(partial,full);
        assertTrue(partial.matches().size()<=2);
    }
    @Test void experimentalLaterOverflowKeepsTheEarlierClosedComponent(){
        // counterpart of FinalFixContactSurfaceTest.laterBudgetOverflowCannotDiscardEarlierCompleteComponent
        var frames=List.of(FinalFixContactSurfaceTest.frame(.5),FinalFixContactSurfaceTest.frame(2.5));
        var partial=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),3);
        var full=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),32);
        assertVerifiedPartial(partial,full);
        assertTrue(partial.matches().contains(new BilateralContactSurface.Match(FinalFixContactSurfaceTest.target(0,0),FinalFixContactSurfaceTest.target(1,0))),
                "the first closed face retains proof");
        assertTrue(partial.matches().size()<=3);
    }
    @Test void experimentalUncertainExteriorIsNeverPublishedOrCachedAsNoncontact(){
        // counterpart of FinalFixContactSurfaceTest.unknownExteriorCannotBeCachedAsKnownNoncontact
        var known=FinalFixContactSurfaceTest.twoComponents();
        var reader=new BilateralContactSurface.ShapeReader(){
            boolean unknown;
            public BilateralContactSurface.Cell get(int side,BlockPos p){return known.get(side,p);}
            public boolean exposed(int side,FrameMath.Vec p,com.physicaldestroydeform.deform.MovePlan.SignedAxes axis){
                if(p.x()>3&&p.x()<4){unknown=true;return false;}return true;
            }
            public boolean takeUncertainExterior(){boolean b=unknown;unknown=false;return b;}
        };
        var frames=List.of(FinalFixContactSurfaceTest.frame(.5),FinalFixContactSurfaceTest.frame(2.5),FinalFixContactSurfaceTest.frame(4.5));
        var partial=BilateralContactSurface.reconstructAll(frames,reader,32);
        var full=BilateralContactSurface.reconstructAll(frames,known,32);
        assertVerifiedPartial(partial,full);
        var uncertainA=FinalFixContactSurfaceTest.target(0,3);var uncertainB=FinalFixContactSurfaceTest.target(1,3);
        assertTrue(partial.matches().stream().noneMatch(m->m.a().equals(uncertainA)||m.b().equals(uncertainB)),
                "an uncertain exterior is neither published nor treated as known noncontact");
        assertTrue(partial.matches().contains(new BilateralContactSurface.Match(FinalFixContactSurfaceTest.target(0,0),FinalFixContactSurfaceTest.target(1,0))));
    }
    @Test void experimentalUnknownShapeKeepsTheCertifiedNativeCornerPairs(){
        // counterpart of SuperFixBilateralSurfaceTest.unknownShapeEvidenceMustNotReplaceACertifiedNativeCornerPair
        var partial=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        var full=SuperFixBilateralSurfaceTest.surface(false,false,false,0);
        assertEquals(25,full.matches().size());
        assertVerifiedPartial(partial,full);
        var unknown=SuperFixBilateralSurfaceTest.target(1,2,2);
        assertTrue(partial.matches().stream().noneMatch(m->m.b().equals(unknown)),"the unknown cell is never paired");
        var merged=SableContactRegions.mergeBilateralPairs(SuperFixBilateralSurfaceTest.roots(),partial.matches());
        assertTrue(merged.containsAll(SuperFixBilateralSurfaceTest.roots()),"certified Native corner pairs are not replaced");
        assertTrue(merged.stream().noneMatch(r->unknown.equals(r.b())));
    }

    // ---------------- Mode gating ----------------
    // ---------------- pleaseFix3 §48.1 normal-axis separation ----------------
    private static final Vec UP=new Vec(0,1,0);
    private static final Pose WORLD_POSE=new Pose(ZERO,ZERO,new Vec(1,1,1),0,0,0,1);
    private static DcrtContactBatch.Witness block(String owner,int x,int y,int z){
        return new DcrtContactBatch.Witness(new GameImpactCredit.Target(owner,x+","+y+","+z,"minecraft:stone"),new BlockPos(x,y,z),List.of(CUBE));
    }
    private static Pose shifted(double x,double y,double z){return new Pose(new Vec(x,y,z),ZERO,new Vec(1,1,1),0,0,0,1);}
    @Test void slidingOntoTheNextBlockOfTheRubbedFloorIsNotASeparation(){
        // A plot block resting flush on the floor (top y=1) slides +x towards the next floor block.
        var plot=List.of(block(PLOT,0,1,0));var nextFloor=List.of(block(WORLD,1,0,0));
        var pose=shifted(-.5,0,0);
        assertEquals(0,DcrtContactBatch.normalAxisGap(plot,nextFloor,pose,WORLD_POSE,UP),1e-9,"flush along the floor normal");
        // The legacy SAT refinement finds the tangential axis and calls it a 0.5 block separation.
        double sat=DcrtContactBatch.instantGap(plot,nextFloor,pose,WORLD_POSE,UP,new DcrtContactBatch.GeometryStats());
        assertEquals(.5,sat,1e-9,"tangential separation, the source of friction credits");
    }
    @Test void normalAxisGapKeepsRealApproachesAndRotatedFaces(){
        var plot=List.of(block(PLOT,0,1,0));
        // landing: 0.2 above the floor block below, sliding at the same time
        assertEquals(.2,DcrtContactBatch.normalAxisGap(plot,List.of(block(WORLD,0,0,0)),shifted(.3,.2,0),WORLD_POSE,UP),1e-9);
        // a wall ahead along +x (the plot side is A, so A's inward normal points from the wall to the plot)
        var wall=List.of(block(WORLD,3,1,0));
        assertEquals(1.6,DcrtContactBatch.normalAxisGap(plot,wall,shifted(.4,0,0),WORLD_POSE,new Vec(-1,0,0)),1e-9);
        // a plot rotated 20° about Z: its own face axis (within 30° of the normal) is a candidate,
        // so the gap is never smaller than the exact-normal projection
        double s=Math.sin(Math.toRadians(10)),c=Math.cos(Math.toRadians(10));
        var tilted=new Pose(new Vec(0,.5,0),new Vec(.5,1.5,.5),new Vec(1,1,1),0,0,s,c);
        var floor=List.of(block(WORLD,0,0,0));
        double normal=DcrtContactBatch.projectedGap(plot,floor,tilted,WORLD_POSE,UP);
        double best=DcrtContactBatch.normalAxisGap(plot,floor,tilted,WORLD_POSE,UP);
        assertTrue(best>=normal-1e-12,best+" vs "+normal);
    }
    private static CollisionFrame.Snapshot slid(long tick,double x){
        var body=new CollisionFrame.Body(ID,0,15,0,15,shifted(x,0,0),new Vec(2,0,0),ZERO,ZERO,true,null,7);
        return new CollisionFrame.Snapshot(tick,tick,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(body),true,ContactBatchStamp.UNKNOWN,
                new CollisionFrame.PhysicsClock(0,1,.05),0);
    }
    @Test void glsNeverProvesAnApproachFromSlidingAlongTheRubbedSurface(){
        // The plot block rubs the underside of a World block row (flush along the normal) and
        // slides +x at 2 blocks/s onto the next block of that row: tangential closing only.
        var history=new ArrayList<CollisionFrame.Snapshot>();
        for(long t=96;t<=100;t++)history.add(slid(t,-.1*(100-t)));
        var c=record(100);
        var normal=NativeEffectDirection.verify(PAIR,List.of(c),history);
        assertEquals(2,normal.owners().size(),normal.reason());
        var plot=List.of(block(PLOT,0,64,0));var next=List.of(block(WORLD,1,65,0));
        boolean plotIsA=PAIR.a().stableKey().equals(PLOT);
        var a=plotIsA?plot:next;var b=plotIsA?next:plot;
        var proof=DcrtContactBatch.lookbackProof(PAIR,c,normal,a,b,history,-1);
        assertFalse(proof.proved(),proof.brief());
        assertEquals(Reason.NO_SEPARATION_IN_LOOKBACK,proof.reason(),proof.brief());
        assertFalse(DcrtContactBatch.lookbackProof(PAIR,c,normal,a,b,history,-1,true).proved(),"nor a re-arm");
        // Rollback: the 1.0.17 SAT-refined series proves this friction as an approach.
        PleaseFixSettings.override(new PleaseFixSettings(true,true,true,true,true,true,false,true));
        assertTrue(DcrtContactBatch.lookbackProof(PAIR,c,normal,a,b,history,-1).proved(),"documents the 1.0.17 behaviour");
    }

    // ---------------- pleaseFix3 §48.2 Native-cap omitted first record ----------------
    private static List<Instant> contactSince99(){
        var series=new ArrayList<>(uniform(100,.005,.2));
        series.set(3,new Instant(99,0,0,-.001,true));
        return series;
    }
    @Test void aCapOmittedFirstRecordIsProvedOnlyWithPositiveOmissionEvidence(){
        var proof=GeometricLookbackSeparation.evaluate(contactSince99(),100,-1,MIN,t->t==99);
        assertEquals(Status.PROVED,proof.status(),proof.brief());
        assertEquals(Reason.PROVED_CAP_OMITTED_FIRST_RECORD,proof.reason());
        assertEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,GeometricLookbackSeparation.evaluate(contactSince99(),100,-1,MIN,t->false).reason());
        assertEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,GeometricLookbackSeparation.evaluate(contactSince99(),100,-1,MIN,t->t==98).reason(),
                "omission must be possible for the tick the contact began");
    }
    @Test void omissionNeedsEverySaturatedTickAndNoRecordOfThePair(){
        var capped=Set.of(98L,99L);
        var o=new DcrtContactBatch.CapOmission(capped::contains,90);
        assertTrue(o.omitted(98,100));assertTrue(o.omitted(99,100));
        assertFalse(new DcrtContactBatch.CapOmission(Set.of(99L)::contains,90).omitted(98,100),"tick 98 was fully observed");
        assertFalse(new DcrtContactBatch.CapOmission(capped::contains,98).omitted(98,100),"the Pair was seen: its record was not omitted");
        assertFalse(o.omitted(100,100),"the record's own tick is not an omission");
        assertFalse(new DcrtContactBatch.CapOmission(t->true,-1).omitted(100-GeometricLookbackSeparation.LOOKBACK_TICKS-1,100),"outside the lookback");
        assertFalse(DcrtContactBatch.CapOmission.NONE.omitted(99,100));
    }
    @Test void omissionNeverPaysTheSameSeparationTwice(){
        var proof=GeometricLookbackSeparation.evaluate(contactSince99(),100,97,MIN,t->true);
        assertEquals(Reason.SEPARATION_NOT_AFTER_LAST_CREDIT,proof.reason(),proof.brief());
        // still no new impact from a persistent contact with no separation at all
        var resting=new ArrayList<Instant>();for(long t=96;t<=100;t++)resting.add(new Instant(t,0,0,-.001,true));
        assertEquals(Reason.NO_SEPARATION_IN_LOOKBACK,GeometricLookbackSeparation.evaluate(resting,100,-1,MIN,t->true).reason());
    }
    @Test void omissionKeepsTheTwoTickRearmCertificate(){
        var proof=GeometricLookbackSeparation.evaluateRearm(contactSince99(),100,-1,MIN,t->t==99);
        assertEquals(Reason.PROVED_REARM_CAP_OMITTED,proof.reason(),proof.brief());
        // one separated instant only: the tick before it is in contact
        var single=new ArrayList<Instant>();
        single.add(new Instant(96,0,0,-.001,true));single.add(new Instant(97,0,0,.05,true));
        single.add(new Instant(98,0,0,.01,true));single.add(new Instant(99,0,0,-.001,true));single.add(new Instant(100,0,0,-.002,true));
        assertEquals(Reason.REARM_SINGLE_TICK_SEPARATION,GeometricLookbackSeparation.evaluateRearm(single,100,-1,MIN,t->true).reason());
    }
    @Test void lookbackProofTakesTheCallersOmissionEvidenceOnly(){
        var history=new ArrayList<CollisionFrame.Snapshot>();
        for(long t=96;t<=100;t++)history.add(pre(t,t<99?.05+.1*(98-t):-.001));
        var c=record(100);
        var normal=NativeEffectDirection.verify(PAIR,List.of(c),history);
        var plot=List.of(block(PLOT,0,64,0));var world=List.of(block(WORLD,0,65,0));
        boolean plotIsA=PAIR.a().stableKey().equals(PLOT);
        var a=plotIsA?plot:world;var b=plotIsA?world:plot;
        assertEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,DcrtContactBatch.lookbackProof(PAIR,c,normal,a,b,history,-1).reason(),"no select scope: no omission");
        PleaseFixSettings.override(new PleaseFixSettings(true,true,true,true,true,true,true,false));
        assertFalse(PleaseFixSettings.capOmissionActive());
    }
    @Test void everyPleaseFixPathIsActualOnlyInExperimental(){
        assertTrue(PleaseFixSettings.glsActive());assertTrue(PleaseFixSettings.regionIsolationActive());
        assertTrue(PleaseFixSettings.capArmedRetentionActive());assertTrue(PleaseFixSettings.partialComponentsActive());
        assertTrue(PleaseFixSettings.routeMergeActive());assertTrue(PleaseFixSettings.glsRearmActive());
        assertTrue(PleaseFixSettings.normalSeparationActive());assertTrue(PleaseFixSettings.capOmissionActive());
        StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.LEGACY));
        assertFalse(PleaseFixSettings.glsActive());assertFalse(PleaseFixSettings.regionIsolationActive());
        assertFalse(PleaseFixSettings.capArmedRetentionActive());assertFalse(PleaseFixSettings.partialComponentsActive());
        assertFalse(PleaseFixSettings.routeMergeActive());assertFalse(PleaseFixSettings.glsRearmActive());
        assertFalse(PleaseFixSettings.normalSeparationActive());assertFalse(PleaseFixSettings.capOmissionActive());
        // LEGACY keeps the historical discard of an incomplete component.
        var legacy=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        assertTrue(legacy.matches().isEmpty());assertEquals(0,legacy.partialReservedA());
        StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        PleaseFixSettings.override(PleaseFixSettings.disabled());
        assertFalse(PleaseFixSettings.glsActive());
        // the re-arm uses the lookback itself: it is never active without gls
        PleaseFixSettings.override(new PleaseFixSettings(false,true,true,true,true,true));
        assertFalse(PleaseFixSettings.glsRearmActive());assertTrue(PleaseFixSettings.routeMergeActive());
        assertFalse(PleaseFixSettings.capOmissionActive(),"the omission is part of the GLS proof");
        assertTrue(PleaseFixSettings.normalSeparationActive());
        assertTrue(PleaseFixSettings.summary().contains(PleaseFixSettings.REVISION));
    }
    @Test void glsWindowRetainsTheLookbackAndThePendingTtl(){
        var h=new RootFix3PreHistory();
        for(long t=90;t<=100;t++)h.append(List.of(pre(t,.01)),t);
        var w=h.lookback(DIM,100);
        assertEquals(GeometricLookbackSeparation.LOOKBACK_TICKS+1,w.size());
        assertEquals(96,w.getFirst().serverTick());assertEquals(100,w.getLast().serverTick());
        h.prune(100+PlotImpactScheduler.PENDING_TTL_TICKS);
        assertEquals(GeometricLookbackSeparation.LOOKBACK_TICKS+1,h.lookback(DIM,100).size(),"a deferred impact keeps its original window");
        assertFalse(h.lookbackIncomplete(DIM,100));
    }
}

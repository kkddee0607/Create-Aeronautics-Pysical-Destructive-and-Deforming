package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** Synthetic temporal certificates: not a real physics/JNI execution. */
class RootFix3ContinuityTest {
    private static final Pair PAIR=Pair.canonical("run","minecraft:overworld",
            new Owner("PLOT:a",1),new Owner("WORLD:minecraft:overworld",1));
    private static final RootFix3Settings READY=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,
            .02,.06,.01,.01,true,true,true,true,true);
    private static final RootFix3Continuity.Key KEY=new RootFix3Continuity.Key(PAIR,"faceA");
    private static RootFix3Continuity.Sample s(long tick,int index,long epoch,double gap,double closing) {
        return new RootFix3Continuity.Sample(tick,index,2,epoch,1,.025,gap,closing,closing,
                index==0?Double.NaN:0,index==0?Double.NaN:0);
    }
    private static List<RootFix3Continuity.Sample> good(){return List.of(s(10,0,1,.11,4),s(10,1,2,.01,4));}
    private static RootFix3Continuity.Decision eval(List<RootFix3Continuity.Sample> x){
        return new RootFix3Continuity().evaluate(KEY,x,10,READY,true);
    }
    private static void reason(RootFix3Continuity.Reason r,List<RootFix3Continuity.Sample> x){
        assertEquals(r,eval(x).reason());
    }
    @Test void firstCollisionApproves(){assertTrue(eval(good()).approved());}
    @Test void subThirtySecondGapCanApprove(){assertTrue(eval(List.of(s(10,0,1,.08,4),s(10,1,2,.02,4))).approved());}
    @Test void lowSpeedRejects(){reason(RootFix3Continuity.Reason.NOT_CLOSING,List.of(s(10,0,1,.08,.1),s(10,1,2,.01,.1)));}
    @Test void highSpeedStillNeedsSeparation(){reason(RootFix3Continuity.Reason.NO_VERIFIED_SEPARATION,List.of(s(10,0,1,-.1,20),s(10,1,2,-.2,20)));}
    @Test void samePairNewRegionIndependent(){var c=new RootFix3Continuity();c.observed(KEY,9,0,RootFix3Continuity.Decision.status(RootFix3Continuity.Verdict.REJECTED,RootFix3Continuity.Reason.NOT_CLOSING,List.of()),false);assertTrue(c.evaluate(new RootFix3Continuity.Key(PAIR,"faceB"),good(),10,READY,true).approved());}
    @Test void rotatingContactMayUsePointVelocity(){assertTrue(eval(List.of(s(10,0,1,.11,4),s(10,1,2,.01,4))).approved());}
    @Test void staticSupportRejects(){reason(RootFix3Continuity.Reason.NO_VERIFIED_SEPARATION,List.of(s(10,0,1,0,0),s(10,1,2,0,0)));}
    @Test void sustainedCompressionRejects(){reason(RootFix3Continuity.Reason.NO_VERIFIED_SEPARATION,List.of(s(10,0,1,-.03,3),s(10,1,2,-.05,3)));}
    @Test void wallSlidingRejects(){reason(RootFix3Continuity.Reason.NO_VERIFIED_SEPARATION,List.of(s(10,0,1,0,3),s(10,1,2,0,3)));}
    @Test void smallPositiveNumericalGapRejects(){reason(RootFix3Continuity.Reason.NO_VERIFIED_SEPARATION,List.of(s(10,0,1,.001,3),s(10,1,2,0,3)));}
    @Test void penetrationCorrectionOpeningIsNotClosing(){reason(RootFix3Continuity.Reason.NO_VERIFIED_SEPARATION,List.of(s(10,0,1,-.06,3),s(10,1,2,.04,3)));}
    @Test void evidenceConsumedCannotReenter(){var c=new RootFix3Continuity();var d=c.evaluate(KEY,good(),10,READY,true);assertTrue(d.approved());c.observed(KEY,10,2,d,true);assertEquals(RootFix3Continuity.Reason.EVIDENCE_ALREADY_CONSUMED,c.evaluate(KEY,good(),10,READY,true).reason());}
    @Test void freshSeparationAllowsReimpactNewTick(){var c=new RootFix3Continuity();var d=c.evaluate(KEY,good(),10,READY,true);c.observed(KEY,10,2,d,true);assertTrue(c.evaluate(KEY,List.of(s(11,0,3,.11,4),s(11,1,4,.01,4)),11,READY,true).approved());}
    @Test void expiredHistoryInsufficient(){reason(RootFix3Continuity.Reason.TOO_FEW_PRE,List.of(s(10,1,2,.01,4)));}
    @Test void missingNativeUnknown(){assertEquals(RootFix3Continuity.Reason.NATIVE_MISSING,new RootFix3Continuity().evaluate(KEY,good(),10,READY,false).reason());}
    @Test void ownerGenerationKeyCannotCoincide(){var different=Pair.canonical("run","minecraft:overworld",new Owner("PLOT:a",2),new Owner("WORLD:minecraft:overworld",1));assertNotEquals(KEY,new RootFix3Continuity.Key(different,"faceA"));}
    // rootFix3-fix contract change: the capture sequence differing between samples (an unrelated block
    // change anywhere) no longer invalidates history; only a change of a WITNESS section after the
    // instant does (shapeValid=false, computed per section by the probe).
    @Test void shapeRevisionChangesUnknown(){var changed=new RootFix3Continuity.Sample(10,1,2,2,2,.025,.01,4,4,0,0,RootFix3Continuity.Kind.PRE,false);reason(RootFix3Continuity.Reason.SHAPE_EPOCH_CHANGED,List.of(s(10,0,1,.11,4),changed));}
    @Test void missingPreSubstepUnknown(){reason(RootFix3Continuity.Reason.PRE_MISSING_OR_DUPLICATE,List.of(s(9,1,1,.11,4),s(10,1,2,.01,4)));}
    @Test void duplicateEpochUnknown(){reason(RootFix3Continuity.Reason.PRE_GAP_SEQUENCE,List.of(s(10,0,2,.11,4),s(10,1,2,.01,4)));}
    @Test void effectSubstepUnknownCannotChooseEarlierFrame(){var x=List.of(s(9,0,1,.11,4),s(9,1,2,.06,4));assertEquals(RootFix3Continuity.Reason.NO_CURRENT_PRE,new RootFix3Continuity().evaluate(KEY,x,10,READY,true).reason());}
    @Test void normalInvalidNoNative(){assertEquals(RootFix3Continuity.Verdict.UNCERTAIN,new RootFix3Continuity().evaluate(KEY,good(),10,READY,false).verdict());}
    @Test void nanGapRejects(){reason(RootFix3Continuity.Reason.NONFINITE_VALUE,List.of(s(10,0,1,Double.NaN,4),s(10,1,2,.01,4)));}
    @Test void infinitySpeedRejects(){reason(RootFix3Continuity.Reason.NONFINITE_VALUE,List.of(s(10,0,1,.11,Double.POSITIVE_INFINITY),s(10,1,2,.01,4)));}
    @Test void zeroDtRejects(){var invalid=new RootFix3Continuity.Sample(10,0,2,1,1,0,.11,4,4,Double.NaN,Double.NaN);reason(RootFix3Continuity.Reason.NONFINITE_VALUE,List.of(invalid,s(10,1,2,.01,4)));}
    @Test void timeReversalUnknown(){reason(RootFix3Continuity.Reason.PRE_GAP_SEQUENCE,List.of(s(10,0,3,.11,4),s(10,1,2,.01,4)));}
    @Test void legacyModeParserPreserved(){assertEquals(RootFix3Mode.LEGACY,RootFix3Mode.parse("legacy"));}
    @Test void actualModeDefaultAndInvalidFallsBack(){assertEquals(RootFix3Mode.EXPERIMENTAL,RootFix3Mode.parse(null));assertEquals(RootFix3Mode.LEGACY,RootFix3Mode.parse("invalid"));}
    @Test void experimentalRequiresAllAttestations(){assertFalse(new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.02,.06,.01,.01,true,true,true,true,false).experimentalReady());}
    @Test void calibrationMissingIsUnknown(){var unsafe=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,Double.NaN,Double.NaN,Double.NaN,Double.NaN,false,false,false,false,false);assertEquals(RootFix3Continuity.Reason.CALIBRATION_MISSING,new RootFix3Continuity().evaluate(KEY,good(),10,unsafe,true).reason());}
    @Test void nonfiniteMotionResidualRejects(){var x=new RootFix3Continuity.Sample(10,1,2,2,1,.025,.01,4,4,Double.POSITIVE_INFINITY,0);reason(RootFix3Continuity.Reason.NONFINITE_VALUE,List.of(s(10,0,1,.11,4),x));}
    @Test void linearResidualTooLargeUnknown(){var x=new RootFix3Continuity.Sample(10,1,2,2,1,.025,.01,4,4,.5,0);reason(RootFix3Continuity.Reason.LINEAR_MOTION_UNVERIFIED,List.of(s(10,0,1,.11,4),x));}
    @Test void angularResidualTooLargeUnknown(){var x=new RootFix3Continuity.Sample(10,1,2,2,1,.025,.01,4,4,0,.5);reason(RootFix3Continuity.Reason.ANGULAR_MOTION_UNVERIFIED,List.of(s(10,0,1,.11,4),x));}
    @Test void approachingBeyondPossibleArrivalUnknown(){reason(RootFix3Continuity.Reason.ARRIVAL_UNPROVED,List.of(s(10,0,1,.40,4),s(10,1,2,.20,4)));}
    @Test void wideningGapIsNotArrival(){reason(RootFix3Continuity.Reason.NOT_CLOSING,List.of(s(10,0,1,.11,4),s(10,1,2,.12,4)));}
    @Test void ambiguousRegionCannotBeEmpty(){assertThrows(IllegalArgumentException.class,()->new RootFix3Continuity.Key(PAIR," "));}
    @Test void thresholdIsNotInvented(){assertFalse(RootFix3Settings.fromSystemProperties().experimentalReady());}
}

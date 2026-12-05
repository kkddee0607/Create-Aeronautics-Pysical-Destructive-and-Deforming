package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import org.junit.jupiter.api.Test;
import java.util.*;
import com.physicaldestroydeform.collision.GameImpactCredit.Pair;
import com.physicaldestroydeform.collision.GameImpactCredit.Owner;
import com.physicaldestroydeform.collision.RootFix3Continuity.Decision;
import com.physicaldestroydeform.collision.RootFix3Continuity.Reason;
import com.physicaldestroydeform.collision.RootFix3Continuity.Verdict;
import com.physicaldestroydeform.collision.RootFix3Continuity.Key;
import static org.junit.jupiter.api.Assertions.*;

class SolomonSolveTest {
    private static final String DIM="minecraft:overworld";
    private static final Pair PAIR=Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("WORLD:"+DIM,1));
    private static Contact record(long poll, double bx) {
        return new Contact(7,-1,10,0,-1,0,bx,1,0,1,1,0,1,1,0,DIM,10,null,null,false,ContactBatchStamp.UNKNOWN,poll);
    }
    private static Decision decision(Verdict v) {return Decision.status(v,v==Verdict.APPROVED?Reason.NEW_IMPACT:Reason.CONTACT_TIME_AMBIGUOUS,List.of());}
    @Test void differentPollsAreNotDuplicates(){assertEquals(2,StabilizerContactBatch.canonical(List.of(record(1,0),record(2,0))).size());}
    @Test void otherSideNormalBreaksCanonicalTie(){var a=record(1,0);var b=record(1,.1);assertEquals(StabilizerContactBatch.canonical(List.of(a,b)),StabilizerContactBatch.canonical(List.of(b,a)));}
    @Test void conflictCannotLeakRecordPermission(){
        var a=record(1,0);var b=record(2,0);var c=record(3,0);var k=new Key(PAIR,"a");var j=new Key(PAIR,"b");
        var r=List.of(StabilizerContactBatch.RecordResult.decided(a,k,decision(Verdict.APPROVED)),StabilizerContactBatch.RecordResult.decided(b,k,decision(Verdict.REJECTED)),StabilizerContactBatch.RecordResult.decided(c,j,decision(Verdict.APPROVED)));
        var allowed=StabilizerContactBatch.permittedDecisions(r);assertFalse(allowed.get(a).approved());assertTrue(allowed.get(c).approved());
        assertEquals(Verdict.APPROVED,StabilizerContactBatch.aggregate(r,0).verdict());
    }
    @Test void partialReportDoesNotPayUntilSameEvidenceResumes(){var c=record(1,0);var r=new RootFix3Evaluator.Report(Map.of(c,decision(Verdict.APPROVED)),List.of(),Verdict.APPROVED,"PARTIAL",1,0,true,true,1);assertTrue(r.approved());assertFalse(r.permits(c));}
    @Test void uncalibratedExperimentalDoesNotRunContinuousProof(){var s=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,Double.NaN,Double.NaN,Double.NaN,Double.NaN,false,false,false,false,false);var e=new RootFix3Evaluator(s,false,StabilizerSettings.defaults(s.mode()));assertNull(e.thresholds());assertFalse(e.authorityThresholds());}
    @Test void attestedButNotOperatorApprovedCannotAuthorize(){var s=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.001,.04,.01,.01,true,true,true,true,false);var e=new RootFix3Evaluator(s,false,StabilizerSettings.defaults(s.mode()));assertFalse(e.authorityThresholds());}
    @Test void actualSatRetainsOriginalGapThreshold(){var axis=new FrameMath.Vec(1,0,0);assertTrue(DcrtContactBatch.positiveSatGap(new ContactGeometryProof.Result(ContactGeometryProof.Status.SEPARATED,.04,axis,1,"TEST")));assertFalse(DcrtContactBatch.positiveSatGap(new ContactGeometryProof.Result(ContactGeometryProof.Status.SEPARATED,1d/32,axis,1,"TEST")));assertFalse(DcrtContactBatch.positiveSatGap(new ContactGeometryProof.Result(ContactGeometryProof.Status.UNKNOWN,1,axis,1,"TEST")));}
    @Test void hashCollisionIsNotTokenIdentity(){var a=ImpactToken.of(PAIR,"Aa",1,10,0);var b=ImpactToken.of(PAIR,"BB",1,10,0);assertNotEquals(0,a.compareTo(b));}
    @Test void positiveMicroSharesUseExistingFixedDamageOnlyInActualMode(){var old=StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));try{assertEquals(0,ForcePropagation.minimumIssuedQ());StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.LEGACY));assertEquals(1,ForcePropagation.minimumIssuedQ());}finally{StabilizerSettings.override(old);}}
    @Test void contradictoryAngularSamplesCannotCertifyFrame(){
        var a=new StabilizerMotion.AngularFrameEvidence();
        for(int i=0;i<40;i++)a.add(new KinematicCheck.Result(.025,1,1,0,0,0,1,0,1,KinematicCheck.AngularFit.WORLD,null));
        assertEquals(StabilizerMotion.Verdict.WORLD,a.verdict());
        for(int i=0;i<40;i++)a.add(new KinematicCheck.Result(.025,1,1,0,0,0,1,1,1,KinematicCheck.AngularFit.NEITHER,null));
        assertEquals(StabilizerMotion.Verdict.AMBIGUOUS,a.verdict());
    }
    @Test void regionalConflictHasExplicitUncertainReason(){
        var k=new Key(PAIR,"a");var a=StabilizerContactBatch.RecordResult.decided(record(1,0),k,decision(Verdict.APPROVED));var b=StabilizerContactBatch.RecordResult.decided(record(2,0),k,decision(Verdict.REJECTED));
        var result=StabilizerContactBatch.aggregate(List.of(a,b),0);assertEquals(Verdict.UNCERTAIN,result.verdict());assertNotNull(result.reason());
    }
    @Test void realAllocatedFractionalQReachesTheExistingDamageModel(){
        var old=StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        try{
            var r=DuperFixPropagationTest.plan(Set.of("0,0,0"),7,new FrameMath.Vec(1,0,0),new ArrayList<>());
            DuperFixPropagationTest.balanced(r);assertEquals(.5,r.finalQ(),1e-9);assertEquals(0,r.audit().thresholdDiscardQ(),1e-9);
            assertEquals(.5,r.shares().getFirst().finalQ(),1e-9);
            StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.LEGACY));
            var legacy=DuperFixPropagationTest.plan(Set.of("0,0,0"),7,new FrameMath.Vec(1,0,0),new ArrayList<>());
            assertEquals(0,legacy.finalQ(),0);assertEquals(.5,legacy.audit().thresholdDiscardQ(),1e-9);
        }finally{StabilizerSettings.override(old);}
    }
    @Test void multiFaceExactPathKeepsTheKnownWideSurface(){
        var old=StabilizerSettings.override(StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        try{
            var reader=SuperFixBilateralSurfaceTest.reader(false,false);
            var frames=SuperFixBilateralSurfaceTest.contacts(false,0).stream().flatMap(c->BilateralContactSurface.exactFrames(SuperFixBilateralSurfaceTest.PAIR,c,5,List.of(),reader).stream()).toList();
            var r=BilateralContactSurface.reconstructAll(frames,reader,32768);assertFalse(r.incomplete());assertEquals(25,r.matches().size());
        }finally{StabilizerSettings.override(old);}
    }
    @Test void absentCalibrationDoesNotSpendIndependentProofBudget(){
        var s=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,Double.NaN,Double.NaN,Double.NaN,Double.NaN,false,false,false,false,false);
        var e=new RootFix3Evaluator(s,false,StabilizerSettings.defaults(s.mode()));
        e.begin(10,List.of());
        for(int i=0;i<100;i++){
            var r=e.evaluate(null,PAIR,List.of(record(i,0)),10,true,false,true,true);
            assertEquals("CALIBRATION_MISSING",r.reason());assertFalse(r.permits(record(i,0)));
        }
        assertEquals(0,e.ledger().get("BUDGET","INDEPENDENT_PAIR_BUDGET"));
    }
    @Test void actualCreditLogDoesNotSimulateASecondGrant(){
        var s=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,Double.NaN,Double.NaN,Double.NaN,Double.NaN,false,false,false,false,false);
        var e=new RootFix3Evaluator(s,false,StabilizerSettings.defaults(s.mode()));
        var r=e.evaluate(null,PAIR,List.of(record(1,0)),10,true,false,true,true);
        e.recordActual(null,PAIR,10,10,1,true,"VERIFIED_DCRT",r,"r");
        assertEquals(1,e.ledger().get("ACTUAL","CREDITED|CALIBRATION_MISSING"));
        assertFalse(r.permits(record(1,0)));
    }
}

package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.RootFix3Continuity.Decision;
import com.physicaldestroydeform.collision.RootFix3Continuity.Reason;
import com.physicaldestroydeform.collision.RootFix3Continuity.Verdict;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.4): record-count independence, canonical order,
 * order-independent aggregation and bounded continuations. Server-free. */
class StabilizerContactBatchTest {
    private static final String DIM="minecraft:overworld";
    private static final Pair PW=Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("WORLD:"+DIM,1));
    private static Contact rec(double f,double x){return new Contact(7,-1,f,0,-1,0,0,1,0,x,1,0,x,1,0,DIM,10,null,null);}
    private static Decision d(Verdict v,Reason r){return new Decision(v,r,v==Verdict.APPROVED?1:-1,.1,0,4,0,0,2);}
    private static RootFix3Continuity.Key key(String k){return new RootFix3Continuity.Key(PW,k);}

    @Test void exactDuplicatesMergeIndependentRecordsDoNot(){
        var a=rec(100,0);var dup=rec(100,0);var strongerDup=rec(300,0);var other=rec(100,1);
        var out=StabilizerContactBatch.deduplicateRecords(List.of(a,dup,strongerDup,other));
        assertEquals(2,out.size(),"same geometry is one record; a different point is independent");
        assertTrue(out.contains(strongerDup),"the strongest duplicate scalar is kept");
        assertTrue(out.contains(other));
    }
    @Test void canonicalOrderIsIndependentOfSableArrayOrder(){
        var list=new ArrayList<Contact>();for(int i=0;i<40;i++)list.add(rec(10+i%7,i));
        var shuffled=new ArrayList<>(list);Collections.shuffle(shuffled,new java.util.Random(7));
        assertEquals(StabilizerContactBatch.canonical(list),StabilizerContactBatch.canonical(shuffled));
        assertEquals(16,StabilizerContactBatch.canonical(list).get(0).rawImpactScalar(),"strongest first");
    }
    @Test void approvedRegionSurvivesUncertainRecordInEitherOrder(){
        var a=rec(500,0);var b=rec(400,5);
        var approved=StabilizerContactBatch.RecordResult.decided(a,key("A"),d(Verdict.APPROVED,Reason.NEW_IMPACT));
        var invalid=StabilizerContactBatch.RecordResult.invalid(b,"INVALID_NATIVE_SOURCE");
        var x=StabilizerContactBatch.aggregate(List.of(approved,invalid),0);
        var y=StabilizerContactBatch.aggregate(List.of(invalid,approved),0);
        assertEquals(Verdict.APPROVED,x.verdict());assertEquals(x,y,"A approved + B uncertain == B uncertain + A approved");
        assertEquals(1,x.approvedRegions());assertEquals(1,x.uncertainRegions());
    }
    @Test void allUncertainWithholdsAndReasonIsCanonical(){
        var a=StabilizerContactBatch.RecordResult.invalid(rec(500,0),"FIRST_STRONGEST");
        var b=StabilizerContactBatch.RecordResult.invalid(rec(100,1),"SECOND");
        var x=StabilizerContactBatch.aggregate(List.of(b,a),0);
        assertEquals(Verdict.UNCERTAIN,x.verdict());assertEquals("FIRST_STRONGEST",x.reason());
    }
    @Test void pendingWorkIsResumableBudgetNotRejection(){
        var rejected=StabilizerContactBatch.RecordResult.decided(rec(500,0),key("A"),d(Verdict.REJECTED,Reason.EXISTING_CONTACT));
        var x=StabilizerContactBatch.aggregate(List.of(rejected),3);
        assertEquals(Verdict.BUDGET_EXHAUSTED,x.verdict());assertEquals(3,x.pending());
        assertEquals(Verdict.REJECTED,StabilizerContactBatch.aggregate(List.of(rejected),0).verdict());
        assertEquals(Verdict.UNCERTAIN,StabilizerContactBatch.aggregate(List.of(),0).verdict());
    }
    @Test void contradictionInsideOneRegionWithholdsThatRegion(){
        var k=key("SAME");
        var yes=StabilizerContactBatch.RecordResult.decided(rec(500,0),k,d(Verdict.APPROVED,Reason.NEW_IMPACT));
        var no=StabilizerContactBatch.RecordResult.decided(rec(400,1),k,d(Verdict.REJECTED,Reason.EXISTING_CONTACT));
        var x=StabilizerContactBatch.aggregate(List.of(yes,no),0);
        assertEquals(Verdict.UNCERTAIN,x.verdict());assertEquals(1,x.regions());
    }
    @Test void continuationResumesSameEvidenceAndRestartsOnDifferentEvidence(){
        var batch=new StabilizerContactBatch();batch.begin(10);
        var records=List.of(rec(500,0),rec(400,1),rec(300,2));
        var c=batch.open(PW,10,records,10);
        c.done.put(c.canonical.get(0),StabilizerContactBatch.RecordResult.invalid(c.canonical.get(0),"X"));
        batch.park(PW,10,c);assertEquals(1,batch.continuationCount());
        var resumed=batch.open(PW,10,new ArrayList<>(List.of(records.get(2),records.get(0),records.get(1))),11);
        assertSame(c,resumed,"same evidence in another order resumes");
        assertEquals(2,resumed.remaining().size(),"finished records are not probed again");
        batch.park(PW,10,resumed);
        var fresh=batch.open(PW,10,List.of(rec(1,9)),11);
        assertNotSame(c,fresh);assertEquals(0,fresh.done.size());
    }
    @Test void continuationExpiresAndIsDroppedOnOwnerChange(){
        var batch=new StabilizerContactBatch();batch.begin(10);
        var c=batch.open(PW,10,List.of(rec(5,0),rec(4,1)),10);batch.park(PW,10,c);
        batch.begin(10+StabilizerContactBatch.CONTINUATION_TTL_TICKS+1);
        assertEquals(0,batch.continuationCount(),"an expired continuation is never re-read as current");
        var d=batch.open(PW,11,List.of(rec(5,0),rec(4,1)),11);batch.park(PW,11,d);
        batch.invalidateOwner("PLOT:a");assertEquals(0,batch.continuationCount());
    }
    @Test void probeBudgetIsBoundedPerTickAndPerPair(){
        var batch=new StabilizerContactBatch();batch.begin(1);
        int granted=0;
        for(int pair=0;pair<10;pair++)for(int i=0;i<200;i++)if(batch.tryProbe(i))granted++;else break;
        assertEquals(StabilizerContactBatch.MAX_RECORD_PROBES_PER_TICK,granted);
        assertFalse(new StabilizerContactBatch().tryProbe(StabilizerContactBatch.MAX_RECORD_PROBES_PER_PAIR));
        assertEquals(100,StabilizerContactBatch.MAX_RECORD_PROBES_PER_PAIR,"Sable's unchanged 100-record observation cap");
        batch.begin(2);assertTrue(batch.tryProbe(0),"budget resets per tick");
    }
    @Test void continuationStoreIsBounded(){
        var batch=new StabilizerContactBatch();batch.begin(1);
        for(int i=0;i<StabilizerContactBatch.MAX_CONTINUATIONS+5;i++){
            var p=Pair.canonical("run",DIM,new Owner("PLOT:p"+i,1),new Owner("WORLD:"+DIM,1));
            batch.park(p,1,batch.open(p,1,List.of(rec(5,0)),1));
        }
        assertEquals(StabilizerContactBatch.MAX_CONTINUATIONS,batch.continuationCount());
    }
}

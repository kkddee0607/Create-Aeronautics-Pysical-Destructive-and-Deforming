package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** rootFix3-fix2 regression: independent synthetic PRE/EFFECT timelines.
 * These tests do not simulate a running Sable solver or replace in-game evidence. */
class RootFix3Fix2RegressionTest {
    private static final String DIM="minecraft:overworld";
    private static final RootFix3Continuity.Thresholds CAL=
            new RootFix3Continuity.Thresholds(.02,.06,.01,.01,false,false);
    private static RootFix3Continuity.Sample pre(int index,double gap,double closing,long epoch){
        return new RootFix3Continuity.Sample(10,index,2,epoch,1,.025,gap,closing,closing,
                index==0?Double.NaN:0,index==0?Double.NaN:0);
    }
    private static RootFix3Continuity.Sample end(double gap){
        return new RootFix3Continuity.Sample(10,2,2,100,1,.025,gap,Double.NaN,Double.NaN,
                Double.NaN,Double.NaN,RootFix3Continuity.Kind.EFFECT,true);
    }
    private static RootFix3Continuity.Decision decide(RootFix3Continuity.Sample... steps){
        var pair=Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("WORLD:"+DIM,1));
        return new RootFix3Continuity().evaluate(new RootFix3Continuity.Key(pair,"region"),
                List.of(steps),10,CAL,true);
    }

    @Test void postImpactZeroVelocityDoesNotEraseTheActualArrival(){
        // During the first substep the solver has already set the next PRE
        // velocity to zero.  Averaging 4 and 0 predicts .05, below the .10
        // observed closure; the pre-solve 4*.025 predicts exactly .10.
        var result=decide(pre(0,.11,4,1),pre(1,.01,0,2));
        assertEquals(RootFix3Continuity.Verdict.APPROVED,result.verdict(),""+result.reason());
        assertEquals(.10,result.candidates().getFirst().reach(),1e-12);
    }
    @Test void effectAfterFirstImpactDoesNotRequireMorePreImpactTravel(){
        var result=decide(pre(0,.11,4,1),pre(1,.01,0,2),end(.01));
        assertEquals(RootFix3Continuity.Verdict.APPROVED,result.verdict(),""+result.reason());
        assertEquals(2,result.candidates().size());
        assertEquals(result.candidates().get(0).reach(),result.candidates().get(1).reach(),1e-12);
        assertEquals(result.candidates().get(0).closure(),result.candidates().get(1).closure(),1e-12);
    }
    @Test void trulyUnreachableFirstContactIsStillRejected(){
        var result=decide(pre(0,.55,4,1),pre(1,.01,0,2),end(.01));
        assertEquals(RootFix3Continuity.Reason.ARRIVAL_UNPROVED,result.reason());
        assertEquals(RootFix3Continuity.Verdict.UNCERTAIN,result.verdict());
    }
    @Test void softSeparationBandDoesNotPretendTheSolverAlreadyResolvedContact(){
        // gap=.05 is in (touch=.02, separation=.06]; no certain touch was
        // witnessed. Therefore the earlier trapezoid, not the special
        // pre-impact closing velocity, must bound its free-flight segment.
        var result=decide(pre(0,.18,4,1),pre(1,.05,0,2),end(.05));
        assertEquals(RootFix3Continuity.Reason.ARRIVAL_UNPROVED,result.reason());
        assertEquals(RootFix3Continuity.Verdict.UNCERTAIN,result.verdict());
    }
    @Test void unknownRuntimeStampSnapshotsExpireWithoutEvictingFreshOnes(){
        var history=new RootFix3PreHistory();
        var old=new CollisionFrame.Snapshot(1,1,DIM,CollisionFrame.Phase.PRE_SOLVER,
                List.of(),true,ContactBatchStamp.UNKNOWN,new CollisionFrame.PhysicsClock(0,2,.025),1);
        var fresh=new CollisionFrame.Snapshot(2,18,DIM,CollisionFrame.Phase.PRE_SOLVER,
                List.of(),true,ContactBatchStamp.UNKNOWN,new CollisionFrame.PhysicsClock(0,2,.025),1);
        history.append(List.of(old,fresh),18);
        history.prune(18);
        assertEquals(1,history.size(),"expired UNKNOWN-stamp PRE must be removed");
        assertEquals(List.of(fresh),history.window(DIM,18));
        assertEquals(0,history.dropped(),"expiration is not a ring overflow");
    }
}

package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.RootFix3Continuity.Kind;
import com.physicaldestroydeform.collision.RootFix3Continuity.Reason;
import com.physicaldestroydeform.collision.RootFix3Continuity.Verdict;
import org.junit.jupiter.api.Test;
import java.util.List;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic first-contact / unknown-substep regression, not an in-game Sable test. */
class RootFix3Fix3RegressionTest {
    private static final RootFix3Continuity.Thresholds PROV=
            RootFix3Continuity.Thresholds.provisional(RealFixBoundsEvidence.APPROACH_DELTA);
    private static final RootFix3Continuity.Thresholds CAL=
            new RootFix3Continuity.Thresholds(.02,.06,.01,.01,false,false);
    private static final RootFix3Continuity.Key KEY=new RootFix3Continuity.Key(
            Pair.canonical("run","minecraft:overworld",new Owner("PLOT:a",1),
                    new Owner("WORLD:minecraft:overworld",1)),"r");
    private static RootFix3Continuity.Sample pre(long tick,int i,long epoch,double gap,double closing){
        return new RootFix3Continuity.Sample(tick,i,2,epoch,1,.025,gap,closing,closing,
                i==0?Double.NaN:0,i==0?Double.NaN:0);
    }
    private static RootFix3Continuity.Sample effect(double gap){
        return new RootFix3Continuity.Sample(10,2,2,99,1,.025,gap,
                Double.NaN,Double.NaN,Double.NaN,Double.NaN,Kind.EFFECT,true);
    }
    private static RootFix3Continuity.Decision eval(RootFix3Continuity.Thresholds t,
                                                     RootFix3Continuity.Sample... timeline){
        return new RootFix3Continuity().evaluate(KEY,List.of(timeline),10,t,true);
    }
    @Test void unexplainedPostImpactEffectPenetrationIsNotApproved(){
        var d=eval(PROV,pre(9,0,1,.22,4),pre(9,1,2,.12,4),
                pre(10,0,3,.02,4),pre(10,1,4,0,0),effect(-.5));
        assertEquals(Verdict.UNCERTAIN,d.verdict());
        assertEquals(Reason.CONTACT_TIME_AMBIGUOUS,d.reason());
        assertTrue(d.candidates().stream().anyMatch(c->c.outcome()==Reason.NEW_IMPACT));
        assertTrue(d.candidates().stream().anyMatch(c->c.outcome()==Reason.ARRIVAL_UNPROVED));
    }
    @Test void resolvedVelocityZeroStillAllowsReachedFirstImpactAndSmallExtraPenetration(){
        var d=eval(CAL,pre(10,0,1,.11,4),pre(10,1,2,.01,0),effect(-.01));
        assertEquals(Verdict.APPROVED,d.verdict(),""+d.reason());
        assertEquals(2,d.candidates().size());
    }
    @Test void moderatelyDeeperEffectStillWithinPreImpactReachRemainsPermitted(){
        var d=eval(CAL,pre(10,0,1,.11,4),pre(10,1,2,.01,0),effect(-.04));
        assertEquals(Verdict.APPROVED,d.verdict(),""+d.reason());
    }
    @Test void impossibleEffectCannotGainApprovalFromProvisionalWideTolerance(){
        var d=eval(PROV,pre(10,0,1,.11,4),pre(10,1,2,.01,0),effect(-2));
        assertEquals(Verdict.UNCERTAIN,d.verdict());
        assertEquals(Reason.CONTACT_TIME_AMBIGUOUS,d.reason());
    }
}

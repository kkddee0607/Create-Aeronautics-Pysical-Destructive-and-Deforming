package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** Regression for defects found in the latest-main rootFix3 (339c268): approach measured at the
 * last PRE (post-impact) and no previous-tick-contact check. Both must stay fixed. */
class RootFix3LatestMainDefectTest {
    @Test void fastImpactResolvedAtFirstSubstepIsANewImpact(){
        var pair=Pair.canonical("run","minecraft:overworld",new Owner("PLOT:a",1),new Owner("PLOT:b",1));
        var ready=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.02,.06,.01,.01,true,true,true,true,true);
        // closing 20.16 blocks/s, 0.025 s/substep: 0.504 per substep. Penetrated 0.077 during the last
        // integration of tick 9; the solver resolves it in step 0 of tick 10 (post-impact closing 0).
        var samples=List.of(
            new RootFix3Continuity.Sample(9,0,2,1,1,.025,.93,20.16,20.16,Double.NaN,Double.NaN),
            new RootFix3Continuity.Sample(9,1,2,2,1,.025,.426,20.16,20.16,0,0),
            new RootFix3Continuity.Sample(10,0,2,3,1,.025,-.077,20.16,20.16,0,0),
            new RootFix3Continuity.Sample(10,1,2,4,1,.025,-.07,0,0,0,0));
        var d=new RootFix3Continuity().evaluate(new RootFix3Continuity.Key(pair,"r"),samples,10,ready,true);
        assertEquals(RootFix3Continuity.Verdict.APPROVED,d.verdict(),"reason="+d.reason());
    }
    @Test void contactThatBeganInThePreviousTickIsNotALateNewImpact(){
        var pair=Pair.canonical("run","minecraft:overworld",new Owner("PLOT:a",1),new Owner("WORLD:minecraft:overworld",1));
        var ready=new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.02,.06,.01,.01,true,true,true,true,true);
        var samples=List.of(
            new RootFix3Continuity.Sample(9,0,2,1,1,.025,.3,12,12,Double.NaN,Double.NaN),
            new RootFix3Continuity.Sample(9,1,2,2,1,.025,-.05,12,12,0,0),
            new RootFix3Continuity.Sample(10,0,2,3,1,.025,-.04,.5,.5,0,0),
            new RootFix3Continuity.Sample(10,1,2,4,1,.025,-.04,.5,.5,0,0));
        var d=new RootFix3Continuity().evaluate(new RootFix3Continuity.Key(pair,"r"),samples,10,ready,true);
        assertEquals(RootFix3Continuity.Verdict.REJECTED,d.verdict(),"reason="+d.reason());
        assertEquals(RootFix3Continuity.Reason.CONTACT_BEGAN_PREVIOUS_TICK,d.reason());
    }
}

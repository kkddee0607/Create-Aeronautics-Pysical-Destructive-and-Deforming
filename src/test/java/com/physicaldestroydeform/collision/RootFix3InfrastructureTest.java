package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** Pure bounded buffers and independent diagnostic contracts. */
class RootFix3InfrastructureTest {
    private static CollisionFrame.Snapshot snap(long epoch,long tick,int index){
        return new CollisionFrame.Snapshot(epoch,tick,"minecraft:overworld",CollisionFrame.Phase.PRE_SOLVER,
                List.of(),true,ContactBatchStamp.UNKNOWN,new CollisionFrame.PhysicsClock(index,2,.025),1);
    }
    @Test void preHistoryPreservesSubsteps(){var h=new RootFix3PreHistory();h.append(List.of(snap(2,10,1),snap(1,10,0)),10);var w=h.window("minecraft:overworld",10);assertEquals(2,w.size());assertEquals(0,w.getFirst().clock().index());}
    @Test void preHistoryDoesNotLeakToOtherDimensions(){var h=new RootFix3PreHistory();h.append(List.of(snap(1,10,0)),10);assertTrue(h.window("minecraft:the_nether",10).isEmpty());}
    @Test void preHistoryDoesNotReuseStaleTick(){var h=new RootFix3PreHistory();h.append(List.of(snap(1,1,0)),1);assertTrue(h.window("minecraft:overworld",10).isEmpty());}
    @Test void boundedHistoryNeverGrowsUnbounded(){var h=new RootFix3PreHistory();for(int i=0;i<RootFix3PreHistory.MAX_SNAPSHOTS+4;i++)h.append(List.of(snap(i,i,0)),i);assertEquals(RootFix3PreHistory.MAX_SNAPSHOTS,h.size());assertEquals(4,h.dropped());}
    @Test void realPhysicsClockHasSubstepCount(){assertTrue(new CollisionFrame.PhysicsClock(3,4,.0125).valid());assertEquals(.0375,new CollisionFrame.PhysicsClock(3,4,.0125).withinTickSeconds(),1e-12);}
    @Test void unknownPhysicsClockNeverAuthorizes(){assertFalse(CollisionFrame.PhysicsClock.UNKNOWN.valid());}
    @Test void distributionCountsEverySample(){var d=new RootFix3Distribution();for(int i=0;i<2048;i++)d.add(i,.01);assertEquals(2048,d.total());assertTrue(d.summary().contains("overwritten=1024"));}
    @Test void distributionRejectsNonfinite(){var d=new RootFix3Distribution();d.add(Double.NaN,0);assertEquals(0,d.total());assertEquals(1,d.nonfinite());}
    @Test void quantilesPreserveMedian(){assertEquals(2,RootFix3Distribution.quantile(new double[]{1,2,3},.5),1e-12);}
    @Test void modeParsingNeverEnablesExperimentalForTypo(){assertEquals(RootFix3Mode.SHADOW,RootFix3Mode.parse("EXPERMENTAL"));}
    @Test void calibratedStillNeedsVerifiedSkin(){assertFalse(new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.02,.06,.01,.01,false,true,true,true,true).experimentalReady());}
    @Test void readyConfigurationStillRequiresOptIn(){assertTrue(new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.02,.06,.01,.01,true,true,true,true,true).experimentalReady());}
    @Test void shapeRevisionMonotone(){long before=RootFix3ShapeRevision.current();RootFix3ShapeRevision.changed();assertTrue(RootFix3ShapeRevision.current()>before);}
}

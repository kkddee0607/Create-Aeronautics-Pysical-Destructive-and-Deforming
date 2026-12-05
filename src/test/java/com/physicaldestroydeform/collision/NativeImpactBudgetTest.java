package com.physicaldestroydeform.collision;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeImpactBudgetTest {
    private static NativeImpactBudget.Point point(int interval, int id, double dt, double impact) {
        return new NativeImpactBudget.Point(1,interval,17,id,dt,12,impact);
    }

    @Test void sumsUniquePointsInOneIntervalAndTakesPeakAcrossIntervals() {
        var a = point(0,0,.25,4);
        var b = point(0,1,.25,6);
        var c = point(1,0,.125,4);
        var budget = NativeImpactBudget.forSealedCause(List.of(c,a,b,a),100);
        assertEquals(40,budget.eventForce());
        assertEquals(20,budget.sideForce());
        assertEquals(1.9,budget.sideQ(),1e-10);
    }

    @Test void supportContributionAndSubthresholdCauseDoNotIssueQ() {
        assertEquals(0,NativeImpactBudget.forSealedCause(List.of(point(0,0,1,0)),100).eventForce());
        assertEquals(0,NativeImpactBudget.forSealedCause(List.of(point(0,0,1,11)),100).groupQ());
        assertEquals(1,NativeImpactBudget.forSealedCause(List.of(point(0,0,1,12)),100).groupQ());
    }

    @Test void inconsistentIntervalsAndConflictingReplayRejectOnlyTheSuppliedCause() {
        var a = point(0,0,.25,2);
        assertThrows(IllegalArgumentException.class,()->NativeImpactBudget.forSealedCause(
                List.of(a,point(0,1,.125,2)),100));
        assertThrows(IllegalArgumentException.class,()->NativeImpactBudget.forSealedCause(
                List.of(a,point(0,0,.25,3)),100));
        assertThrows(IllegalArgumentException.class,()->point(0,0,0,1));
        assertThrows(IllegalArgumentException.class,()->point(0,0,.25,13));
        assertThrows(IllegalArgumentException.class,()->point(0,0,.25,Double.NaN));
    }

    @Test void holdsGameForceAndConfiguredQCapsForFiniteExtremeInputs() {
        var budget = NativeImpactBudget.forSealedCause(List.of(point(0,0,Double.MIN_VALUE,12)),25);
        assertEquals(40_000_000,budget.eventForce());
        assertEquals(12.5,budget.sideQ());
    }
}

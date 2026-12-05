package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class MomentumPeakWindowTest {
    @Test void contiguousFramesSealOnceAtPeak() {
        var w=new MomentumPeakWindow(8);
        assertTrue(w.accept(1,Map.of("wall",10d),true).isEmpty());
        assertTrue(w.accept(2,Map.of("wall",20d),true).isEmpty());
        var events=w.accept(3,Map.of(),true);
        assertEquals(1,events.size());assertEquals(20,events.getFirst().force());
        assertTrue(w.accept(4,Map.of(),true).isEmpty());
    }
    @Test void missingObservationIsNotSeparationOrZero() {
        var w=new MomentumPeakWindow(8);
        w.accept(1,Map.of("wall",10d),true);
        assertTrue(w.accept(2,Map.of(),false).isEmpty());
        w.accept(3,Map.of("wall",20d),true);
        var e=w.accept(4,Map.of(),true).getFirst();
        assertEquals(20,e.force());assertTrue(e.hadMissingObservation());
    }
    @Test void independentFloorWallCanCoexist() {
        var w=new MomentumPeakWindow(8);
        w.accept(1,Map.of("floor",10d),true);
        var e=w.accept(2,Map.of("floor",0d,"wall",20d),true).getFirst();
        assertEquals("floor",e.patch());
        assertEquals("wall",w.accept(3,Map.of(),true).getFirst().patch());
    }
    @Test void duplicateStepCannotIssueAgain() {
        var w=new MomentumPeakWindow(8);w.accept(1,Map.of("wall",10d),true);
        assertTrue(w.accept(1,Map.of("wall",10d),true).isEmpty());
        assertThrows(IllegalArgumentException.class,()->w.accept(1,Map.of("wall",11d),true));
        assertEquals(10,w.accept(2,Map.of(),true).getFirst().force());
        assertTrue(w.accept(2,Map.of(),true).isEmpty());
    }
    @Test void skippedStepMarksUnknown() {
        var w=new MomentumPeakWindow(8);w.accept(1,Map.of("wall",10d),true);
        assertTrue(w.accept(3,Map.of(),true).getFirst().hadMissingObservation());
    }
    @Test void invalidInputDoesNotAdvanceClockOrMutateWindow() {
        var w=new MomentumPeakWindow(1);w.accept(1,Map.of("wall",10d),true);
        assertThrows(IllegalArgumentException.class,()->w.accept(2,Map.of("wall",11d,"floor",20d),true));
        assertEquals(10,w.accept(2,Map.of(),true).getFirst().force());
    }
    @Test void shutdownDoesNotPretendIncompletePeakWasSealed() {
        var w=new MomentumPeakWindow(8);w.accept(1,Map.of("wall",10d),true);
        assertEquals(1,w.clearUnsealed());assertEquals(0,w.clearUnsealed());
    }
    @Test void explicitMeasurementsSurviveUnrelatedPollCap(){
        var w=new MomentumPeakWindow(8);
        w.accept(1,Map.of("wall",10d),false);
        var e=w.accept(2,Map.of("wall",0d),false).getFirst();
        assertEquals(10,e.force());assertFalse(e.hadMissingObservation());
    }
}

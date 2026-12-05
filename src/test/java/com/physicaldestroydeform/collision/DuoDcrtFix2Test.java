package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Positive and negative authority fixtures; no Native data is fabricated in production. */
class DuoDcrtFix2Test {
    private static final Pair PAIR=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("PLOT:b",1));
    private static final Target A=new Target("PLOT:a","0,0,0","stone"),B=new Target("PLOT:b","0,0,0","stone");
    private static Frame gap(long tick){return new Frame(PAIR,tick,List.of(),true,false,null,null);}
    private static Frame impact(long tick){return new Frame(PAIR,tick,List.of(new ObservedForce(1,2,50000,0)),false,true,A,B);}
    @Test void positiveReportQualityIsSeparateFromCompleteCoverage(){
        assertTrue(NativeObservationQuality.COMPLETE.positiveRecordsUsable(true));
        assertTrue(NativeObservationQuality.NATIVE_POLL_CAP.positiveRecordsUsable(true));
        assertFalse(NativeObservationQuality.NATIVE_POLL_CAP.complete());
        assertFalse(NativeObservationQuality.NATIVE_POLL_CAP.positiveRecordsUsable(false));
        for(var q:NativeObservationQuality.values())if(q!=NativeObservationQuality.COMPLETE&&q!=NativeObservationQuality.NATIVE_POLL_CAP)
            assertFalse(q.positiveRecordsUsable(true),q.name());
    }
    @Test void independentGapCanAdvanceDuringUnrelatedCap(){
        assertTrue(NativeObservationQuality.NATIVE_POLL_CAP.independentGeometryUsable());
        var c=new GameImpactCredit(Settings.provisional());
        c.step(gap(1));c.step(gap(2));assertEquals(Phase.ARMED,c.phase(PAIR));
        assertFalse(NativeObservationQuality.NATIVE_POLL_CAP.complete());
        // A new complete input is needed; the gap itself never spends the credit.
        assertEquals(0,c.evidence(PAIR).episode());
        assertTrue(c.step(impact(3)).credited());
    }
    @Test void invalidCaptureAndTransportDoNotBecomePositiveReports(){
        assertFalse(NativeObservationQuality.INVALID_CAPTURE.independentGeometryUsable());
        assertFalse(NativeObservationQuality.TRANSPORT_LOSS.independentGeometryUsable());
    }
    @Test void regionalSeparationIsIndependentOfPairObservationPhase(){
        var h=new DirectionalContactRegions();var d=new DirectionalContactRegions.Direction(new Vec(1,0,0),new Vec(-1,0,0));
        var t=h.newTrack(d,1,false);h.contact(t,true);
        h.separated(t,2);h.separated(t,3);assertEquals(DirectionalContactRegions.Phase.ARMED,t.phase);
        h.noteObservationIncomplete(t,3);assertEquals(DirectionalContactRegions.Phase.ARMED,t.phase);assertTrue(t.consumed);
        h.noteObservationIncomplete(t,4);assertEquals(DirectionalContactRegions.Phase.UNKNOWN,t.phase);assertTrue(t.consumed);
    }
    @Test void canonicalRoundRobinRotatesIndependentOfInputOrder(){
        var a=PAIR;var b=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("PLOT:c",1));
        var c=Pair.canonical("run","d",new Owner("PLOT:b",1),new Owner("PLOT:c",1));
        var list=List.of(c,a,b);
        assertEquals(List.of(a,b,c),RealFixRuntimeBridge.gapOrder(list,null));
        assertEquals(List.of(b,c,a),RealFixRuntimeBridge.gapOrder(list,a));
        assertEquals(List.of(c,a,b),RealFixRuntimeBridge.gapOrder(List.of(b,c,a),b));
        assertEquals(List.of(a,b,c),RealFixRuntimeBridge.gapOrder(list,c));
    }
}

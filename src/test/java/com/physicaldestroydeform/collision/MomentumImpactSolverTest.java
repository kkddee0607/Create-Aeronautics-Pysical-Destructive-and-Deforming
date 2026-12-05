package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.MomentumImpactSolver.*;

class MomentumImpactSolverTest {
    private static final Vec ZERO = new Vec(0,0,0), X = new Vec(1,0,0), Y = new Vec(0,1,0);
    private static final ImpactMath.Tensor I = new ImpactMath.Tensor(100,0,0,0,100,0,0,0,100);
    private static State s(Vec v, Vec w) { return new State(100,ZERO,v,w,I); }
    private static Motion m(String id, Vec pre, Vec post) {
        return new Motion(id,s(pre,ZERO),s(post,ZERO),ZERO,ZERO);
    }
    private static Patch p(String id,String a,String b,Vec at,Vec n) { return new Patch(id,a,b,at,n); }
    // Numerical solver tolerances for synthetic exact fixtures, not game thresholds.
    private static final Options OPT = new Options(1,1e-9,1e-10,2048,128);
    private static Estimate run(List<Motion> bodies, List<Patch> patches) { return solve(bodies,patches,OPT); }
    @Test void headOnWallAndRebound() {
        var e=run(List.of(m("A",X.times(10),X.times(-2))),List.of(p("wall","A",null,ZERO,X.times(-1))));
        assertEquals(1200,e.normalImpulses().get("wall"),1e-5);
        assertEquals(48000,e.force("wall",0.025),1e-3);
        assertTrue(e.converged());
    }
    @Test void restingAndSlidingReturnZero() {
        for(Vec v:List.of(ZERO,X.times(5))) {
            var e=run(List.of(m("A",v,v)),List.of(p("floor","A",null,ZERO,Y)));
            assertEquals(0,e.normalImpulses().get("floor"),0);
        }
    }
    @Test void slideIntoWallDoesNotAssignFloor() {
        var e=run(List.of(m("A",X.times(10),ZERO)),List.of(p("floor","A",null,ZERO,Y),p("wall","A",null,ZERO,X.times(-1))));
        assertEquals(0,e.normalImpulses().get("floor"),1e-8);
        assertEquals(1000,e.normalImpulses().get("wall"),1e-5);
    }
    @Test void twoMovingBodiesOneSharedImpulse() {
        var e=run(List.of(m("A",X.times(10),X.times(5)),m("B",ZERO,X.times(5))),List.of(p("hit","A","B",ZERO,X.times(-1))));
        assertEquals(500,e.normalImpulses().get("hit"),1e-5);
    }
    @Test void groundedTargetHorizontalImpact() {
        var e=run(List.of(m("A",X.times(10),X.times(5)),m("B",ZERO,X.times(5))),List.of(p("hit","A","B",ZERO,X.times(-1)),p("floor","B",null,ZERO,Y)));
        assertEquals(500,e.normalImpulses().get("hit"),1e-5);
        assertEquals(0,e.normalImpulses().get("floor"),1e-8);
    }
    @Test void offCenterUsesAngularMomentum() {
        var a=new Motion("A",s(ZERO,ZERO),s(X.times(-1),new Vec(0,0,1)),ZERO,ZERO);
        var e=run(List.of(a),List.of(p("corner","A",null,Y,X.times(-1))));
        assertEquals(100,e.normalImpulses().get("corner"),1e-5);
    }
    @Test void identicalColumnsDoNotMultiplyBudget() {
        var e=run(List.of(m("A",X.times(10),ZERO)),List.of(p("a","A",null,ZERO,X.times(-1)),p("b","A",null,ZERO,X.times(-1))));
        assertEquals(1000,e.normalImpulses().values().stream().mapToDouble(Double::doubleValue).sum(),1e-5);
        assertFalse(e.fullColumnRank());
    }
    @Test void oppositeContactsCannotInventBalancedCompression() {
        var e=run(List.of(m("A",ZERO,ZERO)),List.of(p("left","A",null,ZERO,X),p("right","A",null,ZERO,X.times(-1))));
        assertEquals(0,e.normalImpulses().values().stream().mapToDouble(Double::doubleValue).sum(),0);
        assertFalse(e.fullColumnRank());
    }
    @Test void unmatchedMotionRetainsResidual() {
        var e=run(List.of(m("A",X.times(10),ZERO)),List.of(p("floor","A",null,ZERO,Y)));
        assertEquals(0,e.normalImpulses().get("floor"),0);
        assertEquals(1000,e.residualNorm(),1e-5);
        assertFalse(e.matchesMotion());
    }
    @Test void knownNonImpactContributionNotPaid() {
        var a=new Motion("A",s(ZERO,ZERO),s(X,ZERO),X.times(100),ZERO);
        var e=run(List.of(a),List.of(p("wall","A",null,ZERO,X)));
        assertEquals(0,e.normalImpulses().get("wall"),0);
    }
    @Test void identicalDuplicateSourceIsNotAnotherColumn() {
        var q=p("hit","A",null,ZERO,X.times(-1));
        var e=run(List.of(m("A",X.times(10),ZERO)),List.of(q,q));
        assertEquals(1,e.normalImpulses().size());
        assertEquals(1000,e.normalImpulses().get("hit"),1e-5);
    }
    @Test void conflictingDuplicateAndUnknownOwnerRejected() {
        assertThrows(IllegalArgumentException.class,()->run(List.of(m("A",ZERO,ZERO)),List.of(p("x","A",null,ZERO,X),p("x","A",null,ZERO,Y))));
        assertThrows(IllegalArgumentException.class,()->run(List.of(m("A",ZERO,ZERO)),List.of(p("x","B",null,ZERO,X))));
    }
    @Test void nonfiniteAndMassChangeRejected() {
        assertThrows(IllegalArgumentException.class,()->s(new Vec(Double.NaN,0,0),ZERO));
        assertThrows(IllegalArgumentException.class,()->new Motion("A",s(ZERO,ZERO),new State(200,ZERO,ZERO,ZERO,I),ZERO,ZERO));
    }
    @Test void zeroOrUnknownDtNeverCreatesForce() {
        var e=run(List.of(m("A",X,ZERO)),List.of(p("wall","A",null,ZERO,X.times(-1))));
        assertThrows(IllegalArgumentException.class,()->e.force("wall",0));
        assertThrows(IllegalArgumentException.class,()->e.force("wall",Double.NaN));
    }
}

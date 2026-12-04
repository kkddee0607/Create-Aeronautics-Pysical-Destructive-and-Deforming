package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.ContactGeometryProof.OrientedBox;
import com.physicaldestroydeform.collision.ContactGeometryProof.Status;
import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.6/§43.8): SAT separation certificates and bilateral patches. */
class ContactGeometryProofTest {
    private static Pose at(double x,double y,double z){return new Pose(new Vec(x,y,z),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);}
    /** Rotation about Y by {@code deg}, around the box centre (0.5,0.5,0.5). */
    private static Pose rotY(double deg,double x,double y,double z){
        double h=Math.toRadians(deg)/2;
        return new Pose(new Vec(x,y,z),new Vec(.5,.5,.5),new Vec(1,1,1),0,Math.sin(h),0,Math.cos(h));
    }
    private static OrientedBox unit(Pose p){return OrientedBox.of(new Vec(0,0,0),new Vec(1,1,1),p);}

    @Test void axisAlignedGapIsExactLowerBound(){
        var r=ContactGeometryProof.testSeparatingAxes(unit(at(0,0,0)),unit(at(1.25,0,0)));
        assertEquals(Status.SEPARATED,r.status());assertEquals(.25,r.bound(),1e-12);
        assertEquals(1,r.axis().x(),1e-12,"certificate points from A to B");
    }
    @Test void touchingOrOverlappingHasNoSeparatingAxis(){
        assertEquals(Status.NO_SEPARATING_AXIS,ContactGeometryProof.testSeparatingAxes(unit(at(0,0,0)),unit(at(1,0,0))).status());
        var r=ContactGeometryProof.testSeparatingAxes(unit(at(0,0,0)),unit(at(.9,0,0)));
        assertEquals(Status.NO_SEPARATING_AXIS,r.status());assertTrue(r.bound()<=0,"never a positive (invented) gap");
    }
    @Test void rotatedCornerApproachIsSeparatedWhereNormalProjectionOverlaps(){
        // B rotated 45 deg about Y with its corner pointing at A's +X face, 0.1 away.
        double reach=Math.sqrt(.5);
        var a=unit(at(0,0,0));var b=unit(rotY(45,1+reach+.1,.5,.5)); // pose position = rotated box centre
        var sat=ContactGeometryProof.testSeparatingAxes(a,b);
        assertEquals(Status.SEPARATED,sat.status());assertEquals(.1,sat.bound(),1e-9);
        // A misleading native normal 60 deg off the true separating direction makes the projection overlap.
        Vec skew=new Vec(Math.cos(Math.toRadians(60)),0,Math.sin(Math.toRadians(60)));
        double projected=project(b,skew)[0]-project(a,skew)[1];
        assertTrue(projected<0,"projection on the native normal cannot prove the gap");
        assertEquals(.1,ContactGeometryProof.refinedGap(projected,sat),1e-9,"SAT raises the sound lower bound");
    }
    @Test void crossedTiltedBarsAreSeparated(){
        // Two long bars crossing at different heights; one is tilted 45 degrees.
        var a=OrientedBox.of(new Vec(-2,0,-.05),new Vec(2,.1,.05),at(0,0,0));
        double h=Math.toRadians(45);
        var rot=new Pose(new Vec(0,.3,0),new Vec(0,0,0),new Vec(1,1,1),Math.sin(h/2),0,0,Math.cos(h/2)); // 45 deg about X
        var b=OrientedBox.of(new Vec(-.05,-.05,-2),new Vec(.05,.05,2),rot);
        var r=ContactGeometryProof.testSeparatingAxes(a,b);
        assertEquals(Status.SEPARATED,r.status());assertTrue(r.bound()>0);
    }
    @Test void compositeDistanceIsTheClosestComponentPairNotAMergedHull(){
        var a=List.of(unit(at(0,0,0)));
        // Two separate components of B; the near one is 0.3 away, the far one 2 away.
        var b=List.of(OrientedBox.of(new Vec(0,0,0),new Vec(1,.2,1),at(1.3,0,0)),OrientedBox.of(new Vec(0,0,0),new Vec(1,1,1),at(3,0,0)));
        var r=ContactGeometryProof.testSeparatingAxes(a,b);
        assertEquals(Status.SEPARATED,r.status());assertEquals(.3,r.bound(),1e-12);
        var touching=List.of(OrientedBox.of(new Vec(0,0,0),new Vec(1,.2,1),at(1,0,0)));
        assertEquals(Status.NO_SEPARATING_AXIS,ContactGeometryProof.testSeparatingAxes(a,touching).status());
    }
    @Test void refinedGapNeverLowersTheProjectionAndUnknownChangesNothing(){
        var sep=new ContactGeometryProof.Result(Status.SEPARATED,.05,new Vec(1,0,0),1,"x");
        assertEquals(.2,ContactGeometryProof.refinedGap(.2,sep),0);
        assertEquals(-.3,ContactGeometryProof.refinedGap(-.3,new ContactGeometryProof.Result(Status.NO_SEPARATING_AXIS,-.1,null,1,"x")),0);
        assertEquals(-.3,ContactGeometryProof.refinedGap(-.3,new ContactGeometryProof.Result(Status.UNKNOWN,Double.NaN,null,0,"x")),0);
        assertEquals(-.3,ContactGeometryProof.refinedGap(-.3,null),0);
    }
    @Test void workCapsGiveUnknownNeverAGuess(){
        var many=new ArrayList<OrientedBox>();for(int i=0;i<ContactGeometryProof.MAX_COMPONENTS_PER_SIDE+1;i++)many.add(unit(at(i*2,0,0)));
        assertEquals(Status.UNKNOWN,ContactGeometryProof.testSeparatingAxes(many,List.of(unit(at(0,5,0)))).status());
        var a=new ArrayList<OrientedBox>();var b=new ArrayList<OrientedBox>();
        for(int i=0;i<17;i++){a.add(unit(at(i*2,0,0)));b.add(unit(at(i*2,5,0)));}
        assertEquals("PAIR_WORK_CAP",ContactGeometryProof.testSeparatingAxes(a,b).reason());
        assertEquals(Status.UNKNOWN,ContactGeometryProof.testSeparatingAxes(List.of(),b).status());
        assertThrows(IllegalArgumentException.class,()->OrientedBox.of(new Vec(1,0,0),new Vec(0,1,1),at(0,0,0)));
    }
    @Test void broadPhaseIsAConservativeLowerBound(){
        assertEquals(.5,ContactGeometryProof.broadPhase(List.of(unit(at(0,0,0))),List.of(unit(at(1.5,0,0)))),1e-12);
        assertTrue(ContactGeometryProof.broadPhase(List.of(unit(at(0,0,0))),List.of(unit(at(.5,0,0))))<0);
    }
    @Test void diagonalNormalEnumeratesBothFacesWhereTheSingleAxisRuleFindsNone(){
        double r=Math.sqrt(.5);Vec n=new Vec(r,r,0);
        var faces=ContactGeometryProof.enumerateContactFaces("A",n,List.of(unit(at(0,0,0))),.5);
        assertEquals(2,faces.size(),"+X and +Y faces both face a 45 degree contact");
        assertTrue(Math.max(Math.abs(n.x()),Math.abs(n.y()))<.75,"legacy 0.75 single-axis rule rejects this normal");
        assertEquals(1,ContactGeometryProof.enumerateContactFaces("A",new Vec(1,0,0),List.of(unit(at(0,0,0))),.5).size());
        assertTrue(ContactGeometryProof.enumerateContactFaces("A",n,List.of(),.5).isEmpty());
    }
    @Test void bilateralFacesMatchByVerifiedOverlapArea(){
        var a=unit(at(0,0,0));var b=unit(at(1,.5,0)); // B shifted half a block up: 0.5 overlap
        var fa=ContactGeometryProof.enumerateContactFaces("A",new Vec(1,0,0),List.of(a),.9);
        var fb=ContactGeometryProof.enumerateContactFaces("B",new Vec(-1,0,0),List.of(b),.9);
        var m=ContactGeometryProof.matchBilateralFaces(fa,fb,new Vec(1,0,0),1e-6);
        assertEquals(1,m.size());assertEquals(.5,m.get(0).area(),1e-9);
        var far=ContactGeometryProof.matchBilateralFaces(fa,ContactGeometryProof.enumerateContactFaces("B",new Vec(-1,0,0),List.of(unit(at(1.5,0,0))),.9),new Vec(1,0,0),1e-6);
        assertTrue(far.isEmpty(),"a face beyond the plane tolerance is not a contact patch");
        assertEquals(Map.of("A",.5),Map.copyOf(ContactGeometryProof.resolvePatchArea(m)));
    }
    @Test void forceAllocationFollowsVerifiedWeightsAndNeverInventsArea(){
        var w=new LinkedHashMap<String,Double>();w.put("edge",1.0);w.put("face",3.0);
        var f=ContactGeometryProof.allocate(12000,w);
        assertEquals(3000,f.get("edge"),1e-9);assertEquals(9000,f.get("face"),1e-9);
        var four=new LinkedHashMap<String,Double>();for(int i=0;i<4;i++)four.put("b"+i,1.0);
        assertEquals(3000,ContactGeometryProof.allocate(12000,four).get("b0"),1e-9,"F/4 for four equal blocks");
        assertTrue(ContactGeometryProof.allocate(12000,Map.<String,Double>of()).isEmpty(),"no verified patch: F stays unresolved");
        var bad=new LinkedHashMap<String,Double>();bad.put("x",Double.NaN);
        assertTrue(ContactGeometryProof.allocate(100,bad).isEmpty());
    }
    @Test void convexClippingAreaIsExact(){
        var sq=List.of(new double[]{0,0},new double[]{1,0},new double[]{1,1},new double[]{0,1});
        var shifted=List.of(new double[]{.5,.5},new double[]{1.5,.5},new double[]{1.5,1.5},new double[]{.5,1.5});
        assertEquals(.25,ContactGeometryProof.overlapArea(ContactGeometryProof.convexHull(sq),ContactGeometryProof.convexHull(shifted)),1e-12);
        assertEquals(0,ContactGeometryProof.overlapArea(sq,List.of(new double[]{0,0},new double[]{1,1})),0);
    }
    private static double[] project(OrientedBox b,Vec axis){
        double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
        for(var c:b.corners()){double d=c.dot(axis);lo=Math.min(lo,d);hi=Math.max(hi,d);}
        return new double[]{lo,hi};
    }
}

package com.physicaldestroydeform.collision;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.MomentumImpactSolver.*;
import static com.physicaldestroydeform.collision.ContactGeometryProof.*;

class FixMomentumTest {
    static final Vec O=new Vec(0,0,0),X=new Vec(1,0,0),Y=new Vec(0,1,0),Z=new Vec(0,0,1),ONE=new Vec(1,1,1);
    static final Pose ID=new Pose(O,O,ONE,0,0,0,1);
    static final ImpactMath.Tensor I=new ImpactMath.Tensor(1,0,0,0,1,0,0,0,1);
    static final Options OPT=new Options(1,1e-8,1e-10,512,32);
    static final Patch FLOOR=new Patch("floor","a",null,O,Y),WALL=new Patch("wall","a",null,O,X);
    static State state(Vec v){return new State(1,O,v,O,I);}
    static Motion delta(String key,Vec v){return new Motion(key,state(O),state(v),O,O);}
    static ImpactMath.Body body(){return new ImpactMath.Body(false,1,1,I,O,O,O);}
    static double j(Vec v,Patch p){return solve(List.of(delta("a",v)),List.of(p),OPT).normalImpulses().get(p.id());}
    static OrientedBox cube(Vec v){return OrientedBox.of(v,v.plus(ONE),ID);}
    static double support(Vec dv,Patch p){return SupportSolver.solve(Map.of("a",body()),dv,List.of(p),OPT).get(p.id());}
    @Test void t01FreeFall(){var m=new Motion("a",state(O),state(Y.times(-2)),Y.times(-2),O);assertEquals(0,solve(List.of(m),List.of(),OPT).residualNorm());}
    @Test void t02RestingGravity(){for(int i=0;i<100;i++)assertEquals(0,j(Y,FLOOR)-support(Y.times(-1),FLOOR),1e-9);}
    @Test void t03SteadyPush(){assertEquals(4,support(X.times(-4),WALL),1e-9);}
    @Test void t04Slide(){assertEquals(0,j(X,FLOOR),1e-9);}
    @Test void t05WallWhileSliding(){var e=solve(List.of(delta("a",X.times(3).plus(Y))),List.of(FLOOR,WALL),OPT);assertEquals(3,e.normalImpulses().get("wall"),1e-8);}
    @Test void t06LandingOnWall(){assertEquals(2,solve(List.of(delta("a",Y.times(2))),List.of(WALL,FLOOR),OPT).normalImpulses().get("floor"),1e-9);}
    @Test void t07GroundedPair(){var c=new Patch("ab","a","b",O,X);var s=SupportSolver.solve(Map.of("a",body(),"b",body()),Y.times(-1),List.of(FLOOR,c),OPT);assertEquals(0,s.get("ab"),1e-9);assertEquals(1,s.get("floor"),1e-9);}
    @Test void t08RotatingTip(){assertEquals(8,contactVelocity(O,Z,X.times(8),O).dot(Y),1e-9);assertEquals(65,body().inverseNormalMass(X.times(8),Y),1e-8);}
    @Test void t09InterpolatedArm(){var m=new Motion("a",state(O),new State(1,X.times(4),Y,O,I),O,O);var c=new Patch("hit","a",null,X,Y,.25);assertEquals(0,c.arm(m).squareLength());assertTrue(solve(List.of(m),List.of(c),OPT).matchesMotion());}
    @Test void t10SweptEntry(){assertEquals(.45,ContactGeometryProof.entry(cube(O),cube(X.times(10)),X.times(20)),1e-9);}
    @Test void t11Plane(){var areas=new TreeMap<Integer,Double>();for(int i=0;i<100;i++){var p=new Vec(i%10,0,i/10);areas.put(i,surface(cube(p),cube(p.plus(Y)),Y,0).area());}for(double v:allocate(1000,areas).values())assertEquals(10,v,1e-8);}
    @Test void t12Hole(){assertNull(surface(cube(O),cube(Y.plus(X.times(2))),Y,0));}
    @Test void t13TwinPads(){var l=new Patch("l","a",null,X.times(-2),Y);var r=new Patch("r","a",null,X.times(2),Y);var e=solve(List.of(delta("a",Y.times(6))),List.of(l,r),OPT);assertEquals(3,e.normalImpulses().get("l"),1e-7);assertEquals(3,e.normalImpulses().get("r"),1e-7);}
    @Test void t14IncompleteDoesNotVetoObserved(){var w=window();assertEquals(7,w.accept(2,Map.of("a",0d),false).getFirst().force());}
    @Test void t15Residual(){var m=List.of(delta("a",X.plus(Y)));assertEquals(1,solve(m,List.of(FLOOR),OPT).residualNorm(),1e-9);assertTrue(solve(m,List.of(FLOOR,WALL),OPT).matchesMotion());}
    @Test void t16BalancedSqueeze(){var e=solve(List.of(delta("a",X),delta("b",O),delta("c",X.times(-1))),List.of(new Patch("ab","a","b",O,X),new Patch("bc","b","c",O,X)),OPT);assertEquals(1,e.normalImpulses().get("ab"),1e-8);assertEquals(1,e.normalImpulses().get("bc"),1e-8);}
    @Test void t17Chain(){var ab=new Patch("ab","a","b",O,X);var e=solve(List.of(delta("a",X.times(2)),delta("b",X.times(-1)),delta("c",X.times(-1))),List.of(ab,ab,new Patch("bc","b","c",O,X)),OPT);assertEquals(3,e.normalImpulses().values().stream().mapToDouble(Double::doubleValue).sum(),1e-7);}
    static MomentumPeakWindow window(){var w=new MomentumPeakWindow(2);w.accept(1,Map.of("a",7d),true);return w;}
    @Test void t18SinglePeak(){var w=window();w.accept(2,Map.of("a",12d),true);assertEquals(12,w.accept(3,Map.of("a",0d),true).getFirst().force());assertTrue(w.accept(4,Map.of(),true).isEmpty());}
    @Test void t19Missing(){var w=window();w.accept(2,Map.of(),false);assertTrue(w.accept(3,Map.of("a",0d),false).getFirst().hadMissingObservation());}
    @Test void t20Repeat(){var w=window();assertEquals(1,w.accept(2,Map.of(),true).size());w.accept(3,Map.of("a",4d),true);assertEquals(4,w.accept(4,Map.of(),true).getFirst().force());}
    @Test void t21LongPeak(){var w=window();for(int i=2;i<100;i++)w.accept(i,Map.of("a",1d),true);assertEquals(7,w.accept(100,Map.of(),true).getFirst().force());}
    @Test void t22Order(){var m=List.of(delta("a",X.plus(Y)));assertEquals(solve(m,List.of(WALL,FLOOR),OPT),solve(m,List.of(FLOOR,WALL),OPT));}
    @Test void t23Split(){var e=solve(List.of(delta("a",Y.times(8))),List.of(FLOOR,new Patch("other","a",null,O,Y)),OPT);assertEquals(4,e.normalImpulses().get("floor"),1e-9);assertEquals(4,e.normalImpulses().get("other"),1e-9);}
    @Test void t24KnownConstraintPair(){var a=new Motion("a",state(O),state(X),X,O);var b=new Motion("b",state(X),state(O),X.times(-1),O);assertEquals(0,solve(List.of(a,b),List.of(new Patch("ab","a","b",O,X)),OPT).normalImpulses().get("ab"),1e-9);}
    @Test void t27ChangedMass(){assertThrows(IllegalArgumentException.class,()->new Motion("a",state(O),new State(2,O,O,O,I),O,O));}
    @Test void t28Reinstallation(){long v=ShapeRevision.current();ShapeRevision.changed("test:replacement",7,9,4);assertTrue(ShapeRevision.changedSince("test:replacement",7,9,4,v));}
    @Test void t32PartialShape(){var f=surface(cube(O),OrientedBox.of(Y,new Vec(.5,2,1),ID),Y,0);assertEquals(.5,f.area(),1e-9);assertEquals(.25,f.center().x(),1e-9);}
    @Test void t33Substeps(){var a=new ImpactSample();var b=new ImpactSample();a.add(10,.05);b.add(10,.025);assertEquals(a.mean(),b.mean(),1e-8);assertEquals(2*a.peak(),b.peak(),1e-9);}
    @Test void t34RepeatedSeal(){var w=new MomentumPeakWindow(1);for(int i=0;i<10000;i++){w.accept(2*i,Map.of("x"+i,5d),true);assertEquals(1,w.accept(2*i+1,Map.of(),true).size());}assertEquals(0,w.clearUnsealed());}
    @Test void t35InvalidDoesNotErase(){var w=window();assertThrows(IllegalArgumentException.class,()->w.accept(2,Map.of("b",Double.NaN),false));assertEquals(7,w.accept(3,Map.of("a",0d),false).getFirst().force());}
}

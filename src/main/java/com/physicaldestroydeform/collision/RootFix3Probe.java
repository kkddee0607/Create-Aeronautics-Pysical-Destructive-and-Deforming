package com.physicaldestroydeform.collision;

import java.util.List;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Immutable result of a bounded, independently audited native-witness region. */
record RootFix3Probe(RootFix3Continuity.Key key,List<RootFix3Continuity.Sample> samples,String reason) {
    RootFix3Probe { samples=List.copyOf(samples); }
    static RootFix3Probe invalid(String reason){return new RootFix3Probe(null,List.of(),reason);}
    boolean valid(){return key!=null&&samples.size()>=2;}

    static CollisionFrame.Body body(CollisionFrame.Snapshot frame,String owner) {
        if(owner.equals("WORLD:"+frame.dimension()))return null;
        if(!owner.startsWith("PLOT:"))throw new IllegalArgumentException("unsupported owner");
        CollisionFrame.Body found=null;
        for(var body:frame.bodies())if(("PLOT:"+body.plotId()).equals(owner)) {
            if(found!=null||!body.valid())throw new IllegalArgumentException("ambiguous/invalid owner body");
            found=body;
        }
        if(found==null)throw new IllegalArgumentException("missing owner body");
        return found;
    }
    static Vec velocity(CollisionFrame.Body body,Vec contactLocal) {
        if(body==null)return new Vec(0,0,0);
        return FrameMath.contactVelocity(body.linearRaw(),body.angularRaw(),
                body.pose().toWorldPoint(contactLocal),body.pose().toWorldPoint(body.centerRaw()));
    }
    static Vec center(CollisionFrame.Body b) {
        return b==null?new Vec(0,0,0):b.pose().toWorldPoint(b.centerRaw());
    }
    private static double norm(Vec v){return Math.sqrt(v.squareLength());}
    /** For a moving COM compare actual displacement with raw v*physics dt;
     * using pose.position would mix in rotation around the Sable pivot. */
    static double linearResidual(CollisionFrame.Body previous,CollisionFrame.Body current,double dt) {
        if(previous==null&&current==null)return 0;
        if(previous==null||current==null||!(dt>0))return Double.NaN;
        return norm(center(current).minus(center(previous))
                .minus(current.linearRaw().plus(previous.linearRaw()).times(dt*0.5)));
    }
    /** rootFix3-fix: Sable/Rapier integrate x with the post-solve velocity (semi-implicit),
     * which is the NEXT PRE's raw velocity in free flight; the trapezoid is exact for a
     * constant acceleration. Both are plausible until the unit/integration convention is
     * verified in game, so the smaller residual is used and both are logged. */
    static double semiImplicitResidual(CollisionFrame.Body previous,CollisionFrame.Body current,double dt) {
        if(previous==null&&current==null)return 0;
        if(previous==null||current==null||!(dt>0))return Double.NaN;
        return norm(center(current).minus(center(previous)).minus(current.linearRaw().times(dt)));
    }
    static double bestLinearResidual(CollisionFrame.Body previous,CollisionFrame.Body current,double dt){
        double a=linearResidual(previous,current,dt),b=semiImplicitResidual(previous,current,dt);
        if(Double.isNaN(a))return b;if(Double.isNaN(b))return a;return Math.min(a,b);
    }
    static double angularResidual(CollisionFrame.Body previous,CollisionFrame.Body current,double dt) {
        if(previous==null&&current==null)return 0;
        if(previous==null||current==null||!(dt>0))return Double.NaN;
        var a=previous.pose();var b=current.pose();
        double dot=a.qx()*b.qx()+a.qy()*b.qy()+a.qz()*b.qz()+a.qw()*b.qw();
        double la=a.qx()*a.qx()+a.qy()*a.qy()+a.qz()*a.qz()+a.qw()*a.qw();
        double lb=b.qx()*b.qx()+b.qy()*b.qy()+b.qz()*b.qz()+b.qw()*b.qw();
        if(!Double.isFinite(dot)||!Double.isFinite(la)||!Double.isFinite(lb)||la<=0||lb<=0)return Double.NaN;
        double angle=2*Math.acos(Math.min(1,Math.sqrt(Math.max(0,dot*dot/(la*lb)))));
        double predicted=0.5*(norm(previous.angularRaw())+norm(current.angularRaw()))*dt;
        return Math.abs(angle-predicted);
    }
    static double elapsed(CollisionFrame.Snapshot prev,CollisionFrame.Snapshot next) {
        var a=prev.clock();var b=next.clock();
        if(!a.valid()||!b.valid()||a.count()!=b.count())return Double.NaN;
        long ticks=next.serverTick()-prev.serverTick();
        if(ticks<0||ticks>1)return Double.NaN;
        return 0.05*ticks+b.withinTickSeconds()-a.withinTickSeconds();
    }
    static double closing(CollisionFrame.Body a,CollisionFrame.Body b,Vec normal,
                          Vec witnessA,Vec witnessB,boolean points) {
        Vec va=points?velocity(a,witnessA):a==null?new Vec(0,0,0):a.linearRaw();
        Vec vb=points?velocity(b,witnessB):b==null?new Vec(0,0,0):b.linearRaw();
        return -va.minus(vb).dot(normal);
    }
}

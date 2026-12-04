package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import java.util.Locale;

/**
 * rootFix3-fix DIAGNOSTIC: are Sable's raw PRE velocities consistent with the PRE
 * pose change over one substep? Never used for authority.
 *
 * <p>Linear: the world centre-of-mass displacement {@code pose(s2).toWorld(com) -
 * pose(s1).toWorld(com)} (rotation and rotation-point offsets included) is compared
 * with {@code v1*dt}, {@code v2*dt} and the trapezoid. Semi-implicit integration
 * predicts {@code v2*dt} in free flight; contact impulses and position correction
 * make the error larger, which is exactly the information we want to measure.</p>
 *
 * <p>Angular: the world rotation vector of {@code q2*conj(q1)} is compared with the
 * two frame hypotheses {@code omega*dt} (omega in world frame) and
 * {@code R(q)*omega*dt} (omega in body frame). Which one fits decides the still
 * UNVERIFIED Sable angular-velocity convention.</p>
 */
final class KinematicCheck {
    private KinematicCheck(){}
    enum AngularFit { WORLD, BODY, BOTH, NEITHER, TOO_SMALL }
    record Result(double dt,double displacement,double speed,double errV1,double errV2,double errTrapezoid,
                  double rotationAngle,double errWorld,double errBody,AngularFit fit,String problem) {
        boolean usable(){return problem==null;}
        String linearBucket(){return bucket(errTrapezoid);}
        String brief(){
            if(problem!=null)return "problem="+problem;
            return String.format(Locale.ROOT,"dt=%.5f disp=%.6f speed=%.4f errV1=%.4f errV2=%.4f errTrap=%.4f rot=%.6f errWorld=%.4f errBody=%.4f fit=%s",
                    dt,displacement,speed,errV1,errV2,errTrapezoid,rotationAngle,errWorld,errBody,fit);
        }
    }
    /** Relative error buckets used by the ledger (diagnostic probe points only). */
    static String bucket(double relative){
        if(!Double.isFinite(relative))return "NONFINITE";
        if(relative<0.01)return "LT_1PCT";
        if(relative<0.05)return "LT_5PCT";
        if(relative<0.20)return "LT_20PCT";
        if(relative<1.00)return "LT_100PCT";
        return "GE_100PCT";
    }
    /** Minimal motion for a meaningful relative error (block, radian). */
    static final double MIN_DISPLACEMENT=1e-4,MIN_ROTATION=1e-4;

    static Result compare(CollisionFrame.Body b1,CollisionFrame.Body b2,double dt){
        if(b1==null||b2==null)return problem("BODY_MISSING");
        if(!b1.valid()||!b2.valid())return problem("BODY_INVALID");
        if(b1.runtimeId()!=b2.runtimeId()||!b1.plotId().equals(b2.plotId()))return problem("BODY_IDENTITY_CHANGED");
        if(!(dt>0)||!Double.isFinite(dt))return problem("DT_UNKNOWN");
        if(b1.pose().rotationPoint().minus(b2.pose().rotationPoint()).squareLength()>1e-12)return problem("ROTATION_POINT_CHANGED");
        if(b1.centerRaw().minus(b2.centerRaw()).squareLength()>1e-12)return problem("CENTER_OF_MASS_CHANGED");
        try{
            Vec c1=b1.pose().toWorldPoint(b1.centerRaw()),c2=b2.pose().toWorldPoint(b2.centerRaw());
            Vec d=c2.minus(c1);double disp=Math.sqrt(d.squareLength());
            double denom=Math.max(disp,MIN_DISPLACEMENT);
            Vec v1=b1.linearRaw(),v2=b2.linearRaw();
            double e1=Math.sqrt(d.minus(v1.times(dt)).squareLength())/denom;
            double e2=Math.sqrt(d.minus(v2.times(dt)).squareLength())/denom;
            double et=Math.sqrt(d.minus(v1.plus(v2).times(0.5*dt)).squareLength())/denom;
            Vec theta=rotationVector(b1.pose(),b2.pose());
            double angle=Math.sqrt(theta.squareLength());
            Vec worldPred=b2.angularRaw().times(dt);
            Vec bodyPred=rotate(b1.pose(),b2.angularRaw()).times(dt);
            double rden=Math.max(angle,MIN_ROTATION);
            double ew=Math.sqrt(theta.minus(worldPred).squareLength())/rden;
            double eb=Math.sqrt(theta.minus(bodyPred).squareLength())/rden;
            AngularFit fit;
            if(angle<MIN_ROTATION&&Math.sqrt(worldPred.squareLength())<MIN_ROTATION)fit=AngularFit.TOO_SMALL;
            else if(ew<0.2&&eb<0.2)fit=AngularFit.BOTH;
            else if(ew<0.2)fit=AngularFit.WORLD;
            else if(eb<0.2)fit=AngularFit.BODY;
            else fit=AngularFit.NEITHER;
            return new Result(dt,disp,Math.sqrt(v2.squareLength()),e1,e2,et,angle,ew,eb,fit,null);
        }catch(RuntimeException bad){return problem("EXCEPTION_"+bad.getClass().getSimpleName());}
    }
    private static Result problem(String why){return new Result(Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,AngularFit.NEITHER,why);}
    /** World rotation vector of q2*conj(q1), shortest arc. */
    static Vec rotationVector(Pose p1,Pose p2){
        double[] q1=unit(p1),q2=unit(p2);
        // r = q2 * conj(q1)
        double x1=-q1[0],y1=-q1[1],z1=-q1[2],w1=q1[3];
        double x2=q2[0],y2=q2[1],z2=q2[2],w2=q2[3];
        double rw=w2*w1-x2*x1-y2*y1-z2*z1;
        double rx=w2*x1+x2*w1+y2*z1-z2*y1;
        double ry=w2*y1-x2*z1+y2*w1+z2*x1;
        double rz=w2*z1+x2*y1-y2*x1+z2*w1;
        if(rw<0){rw=-rw;rx=-rx;ry=-ry;rz=-rz;}
        double s=Math.sqrt(rx*rx+ry*ry+rz*rz);
        if(s<1e-15)return new Vec(2*rx,2*ry,2*rz);
        double angle=2*Math.atan2(s,rw);
        return new Vec(rx/s*angle,ry/s*angle,rz/s*angle);
    }
    private static double[] unit(Pose p){
        double n=Math.sqrt(p.qx()*p.qx()+p.qy()*p.qy()+p.qz()*p.qz()+p.qw()*p.qw());
        return new double[]{p.qx()/n,p.qy()/n,p.qz()/n,p.qw()/n};
    }
    /** Rotation only (no scale): body frame -> world. */
    private static Vec rotate(Pose p,Vec v){
        var unitPose=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),p.qx(),p.qy(),p.qz(),p.qw());
        return unitPose.toWorldVector(v);
    }
}

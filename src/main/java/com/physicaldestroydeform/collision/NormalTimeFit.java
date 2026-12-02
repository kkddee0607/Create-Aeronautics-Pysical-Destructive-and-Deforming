package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import java.util.*;

/**
 * rootFix3-fix DIAGNOSTIC for IDS 1.0.12 §R3F-5 (proposal, not authority).
 *
 * <p>Rapier stores a manifold's {@code local_n1}/{@code local_n2} in each
 * collider's own frame, computed from ONE relative pose (narrow phase of the step
 * that produced the contact). Converted with the poses of that same instant the two
 * world normals are exactly opposite. The legacy check converts both with the
 * end-of-tick EFFECT pose and additionally demands that every PRE substep's
 * rotation is within ~11.46 degrees of it. For a rotating Plot that can reject a
 * genuine record only because the effect pose is not the manifold instant.</p>
 *
 * <p>This class evaluates the opposing-normal dot at every PRE substep of the
 * record's tick and at the effect pose, and reports which instants fit. It is
 * logged for legacy failures and for a sample of legacy successes so the theory can
 * be confirmed (a fitting instant should be opposite to about 1e-6). It is NOT
 * used to admit a record in any mode of this version.</p>
 */
final class NormalTimeFit {
    private NormalTimeFit(){}
    static final double OPPOSING=-0.98, EXACT=-0.999999;
    enum Fit { EFFECT_ONLY, EFFECT_AND_PRE, PRE_UNIQUE, PRE_MULTIPLE, NONE, UNAVAILABLE }
    record Sample(String instant,double dot) {}
    record Result(Fit fit,List<Sample> samples,double bestDot,String bestInstant,boolean exact,String problem) {
        String brief(){
            if(problem!=null)return "timeFit=UNAVAILABLE:"+problem;
            var j=new StringJoiner(",","[","]");for(var s:samples)j.add(s.instant()+"="+String.format(Locale.ROOT,"%.6f",s.dot()));
            return "timeFit="+fit+" best="+bestInstant+":"+String.format(Locale.ROOT,"%.7f",bestDot)+" exactOpposite="+exact+" dots="+j+" poseUsedByLegacy=EFFECT";
        }
    }
    private static final Pose WORLD=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);

    static Result evaluate(Contact c,List<CollisionFrame.Snapshot> pre){
        if(c==null)return unavailable("NO_RECORD");
        Vec la,lb;
        try{la=new Vec(c.ax(),c.ay(),c.az()).unit();lb=new Vec(c.bx(),c.by(),c.bz()).unit();}
        catch(IllegalArgumentException bad){return unavailable("NONFINITE_LOCAL_NORMAL");}
        var samples=new ArrayList<Sample>();
        if(pre!=null){
            var ordered=new ArrayList<CollisionFrame.Snapshot>();
            for(var s:pre)if(s!=null&&s.phase()==CollisionFrame.Phase.PRE_SOLVER&&s.serverTick()==c.serverTick()
                    &&c.dimension()!=null&&c.dimension().equals(s.dimension()))ordered.add(s);
            ordered.sort(Comparator.comparingLong(CollisionFrame.Snapshot::epoch));
            int index=0;
            for(var s:ordered){
                Pose pa=pose(c,true,s),pb=pose(c,false,s);
                String name="PRE"+(s.clock().valid()?s.clock().index():"?"+index);index++;
                if(pa==null||pb==null){samples.add(new Sample(name+"(noPose)",Double.NaN));continue;}
                samples.add(new Sample(name,dot(pa,pb,la,lb)));
            }
        }
        Pose ea=effect(c,true),eb=effect(c,false);
        double effectDot=ea==null||eb==null?Double.NaN:dot(ea,eb,la,lb);
        samples.add(new Sample("EFFECT",effectDot));
        int preFits=0;double best=Double.POSITIVE_INFINITY;String bestName="NONE";
        for(var s:samples){
            if(!Double.isFinite(s.dot()))continue;
            if(s.dot()<best){best=s.dot();bestName=s.instant();}
            if(!s.instant().equals("EFFECT")&&s.dot()<=OPPOSING)preFits++;
        }
        boolean effectFits=Double.isFinite(effectDot)&&effectDot<=OPPOSING;
        Fit fit=effectFits?(preFits>0?Fit.EFFECT_AND_PRE:Fit.EFFECT_ONLY):preFits==1?Fit.PRE_UNIQUE:preFits>1?Fit.PRE_MULTIPLE:Fit.NONE;
        return new Result(fit,List.copyOf(samples),Double.isFinite(best)?best:Double.NaN,bestName,Double.isFinite(best)&&best<=EXACT,null);
    }
    private static Result unavailable(String why){return new Result(Fit.UNAVAILABLE,List.of(),Double.NaN,"NONE",false,why);}
    private static double dot(Pose a,Pose b,Vec la,Vec lb){
        try{return a.toWorldNormal(la).dot(b.toWorldNormal(lb));}catch(RuntimeException bad){return Double.NaN;}
    }
    private static Pose effect(Contact c,boolean first){
        int id=first?c.idA():c.idB();if(id==-1)return WORLD;
        var f=first?c.frameA():c.frameB();return f==null?null:f.pose();
    }
    /** PRE body pose by native runtime id with the effect UUID; World is the fixed basis. */
    private static Pose pose(Contact c,boolean first,CollisionFrame.Snapshot s){
        int id=first?c.idA():c.idB();if(id==-1)return WORLD;
        var f=first?c.frameA():c.frameB();if(f==null)return null;
        CollisionFrame.Body found=null;
        for(var b:s.bodies())if(b.runtimeId()==id){if(found!=null)return null;found=b;}
        if(found==null||!f.uuid().equals(found.plotId())||found.pose()==null||!found.pose().valid())return null;
        return found.pose();
    }
}

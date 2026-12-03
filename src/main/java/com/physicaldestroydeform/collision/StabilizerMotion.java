package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import java.util.EnumMap;
import java.util.Map;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.5): contact-point motion with an explicit sign
 * contract and session-level (never per-sample) unit / angular-frame verification.
 *
 * <p><b>Normal contract.</b> {@code nAB} is the unit normal pointing FROM A TO B. The closing
 * speed is {@code max(0,(v_A - v_B) . nAB)}. The legacy helpers that use A's INWARD normal
 * ({@link RootFix3Probe#closing}) are not mixed with this one.</p>
 *
 * <p><b>Observed witness motion.</b> {@code (T1(p) - T0(p)) / dt} of one local witness point
 * is the AVERAGE motion between two poses: it needs no angular-velocity unit, but it is not
 * the instantaneous impact speed, and a segment that already contains a solver response
 * must not be used.</p>
 *
 * <p><b>Verification.</b> A hypothesis (velocity unit, WORLD vs BODY angular frame) is decided
 * only from the whole session sample set; choosing the better hypothesis per sample for an
 * approval is forbidden. The verdicts here are evidence for the operator attestation flags in
 * {@link RootFix3Settings}; they never set those flags themselves.</p> */
public final class StabilizerMotion {
    private StabilizerMotion(){}

    /** {@code v_p = v_c + w x (p - c)} (world inputs). */
    public static Vec pointVelocity(Vec linear,Vec angular,Vec point,Vec center){
        return FrameMath.contactVelocity(linear,angular,point,center);
    }
    /** {@code max(0,(vA - vB) . nAB)}, nAB from A towards B. NaN for invalid input. */
    public static double closingAlongAB(Vec velocityA,Vec velocityB,Vec normalAToB){
        if(velocityA==null||velocityB==null||normalAToB==null||!velocityA.finite()||!velocityB.finite()||!normalAToB.finite())return Double.NaN;
        double len=Math.sqrt(normalAToB.squareLength());
        if(!(len>1e-12))return Double.NaN;
        return Math.max(0,velocityA.minus(velocityB).dot(normalAToB.times(1/len)));
    }
    /** Average world motion of a body-local witness point between two poses. */
    public static Vec observedWitnessMotion(Pose previous,Pose current,Vec localPoint,double dt){
        if(previous==null||current==null||localPoint==null||!(dt>0)||!Double.isFinite(dt))return null;
        try{
            Vec d=current.toWorldPoint(localPoint).minus(previous.toWorldPoint(localPoint));
            Vec v=d.times(1/dt);
            return v.finite()?v:null;
        }catch(RuntimeException invalid){return null;}
    }
    /** Free-flight agreement of a raw velocity with the observed COM motion of one segment.
     * {@code null} when the segment is not usable (identity change, unknown dt, ...). */
    public static KinematicCheck.Result compareFreeFlightMotion(CollisionFrame.Body previous,CollisionFrame.Body current,double dt){
        var r=KinematicCheck.compare(previous,current,dt);
        return r.usable()?r:null;
    }

    public enum Verdict { INSUFFICIENT_SAMPLES, CONSISTENT, INCONSISTENT, WORLD, BODY, AMBIGUOUS }
    /** Session accumulator for the raw linear velocity unit (blocks/second hypothesis).
     * Only free-flight samples with a measurable displacement are counted. */
    public static final class VelocityUnitEvidence {
        /** Statistical decision rule for the DIAGNOSTIC verdict (not a physics threshold). */
        public static final int MIN_SAMPLES=64;public static final double MAX_RELATIVE_ERROR=0.05,REQUIRED_SHARE=0.95;
        private long samples,agree;
        public void add(KinematicCheck.Result r){
            if(r==null||!r.usable()||!(r.displacement()>=KinematicCheck.MIN_DISPLACEMENT))return;
            samples++;
            double best=Math.min(r.errV2(),r.errTrapezoid());
            if(Double.isFinite(best)&&best<=MAX_RELATIVE_ERROR)agree++;
        }
        public Verdict verdict(){
            if(samples<MIN_SAMPLES)return Verdict.INSUFFICIENT_SAMPLES;
            return agree>=REQUIRED_SHARE*samples?Verdict.CONSISTENT:Verdict.INCONSISTENT;
        }
        public long samples(){return samples;}
        public long agreeing(){return agree;}
        public void clear(){samples=agree=0;}
        public String summary(){return "samples="+samples+" agree="+agree+" verdict="+verdict();}
    }
    /** Session accumulator for the angular-velocity frame. A hypothesis wins only when the
     * discriminating samples (exactly one hypothesis fits) agree overwhelmingly. */
    public static final class AngularFrameEvidence {
        public static final int MIN_DISCRIMINATING=32;public static final double REQUIRED_SHARE=0.95;
        private final EnumMap<KinematicCheck.AngularFit,Long> fits=new EnumMap<>(KinematicCheck.AngularFit.class);
        public void add(KinematicCheck.Result r){if(r!=null&&r.usable())fits.merge(r.fit(),1L,Long::sum);}
        public Verdict verdict(){
            long w=fits.getOrDefault(KinematicCheck.AngularFit.WORLD,0L),b=fits.getOrDefault(KinematicCheck.AngularFit.BODY,0L);
            long n=w+b;
            if(n<MIN_DISCRIMINATING)return Verdict.INSUFFICIENT_SAMPLES;
            long both=fits.getOrDefault(KinematicCheck.AngularFit.BOTH,0L),neither=fits.getOrDefault(KinematicCheck.AngularFit.NEITHER,0L);
            long valid=n+both+neither;
            if(w>=REQUIRED_SHARE*n&&w+both>=REQUIRED_SHARE*valid)return Verdict.WORLD;
            if(b>=REQUIRED_SHARE*n&&b+both>=REQUIRED_SHARE*valid)return Verdict.BODY;
            return Verdict.AMBIGUOUS;
        }
        public Map<KinematicCheck.AngularFit,Long> counts(){return Map.copyOf(fits);}
        public void clear(){fits.clear();}
        public String summary(){return "fits="+fits+" verdict="+verdict();}
    }

    /** PRE_INPUT (before queued forces) vs PRE_STEP (immediately before the solver) of the
     * same body. PRE_STEP may be preferred for the pre-impact motion only when both captures
     * describe the same body at the same pose (queued forces change velocity, not pose). */
    public record PreStepComparison(boolean samePose,double linearDelta,double angularDelta,String problem) {
        public boolean usable(){return problem==null;}
    }
    public static PreStepComparison comparePreStep(CollisionFrame.Body preInput,CollisionFrame.Body preStep){
        if(preInput==null||preStep==null)return new PreStepComparison(false,Double.NaN,Double.NaN,"BODY_MISSING");
        if(!preInput.valid()||!preStep.valid())return new PreStepComparison(false,Double.NaN,Double.NaN,"BODY_INVALID");
        if(preInput.runtimeId()!=preStep.runtimeId()||!preInput.plotId().equals(preStep.plotId()))
            return new PreStepComparison(false,Double.NaN,Double.NaN,"BODY_IDENTITY_CHANGED");
        var a=preInput.pose();var b=preStep.pose();
        boolean same=a.position().minus(b.position()).squareLength()<=1e-18
                &&a.rotationPoint().minus(b.rotationPoint()).squareLength()<=1e-18
                &&a.scale().minus(b.scale()).squareLength()<=1e-18
                &&Math.abs(a.qx()-b.qx())<=1e-12&&Math.abs(a.qy()-b.qy())<=1e-12&&Math.abs(a.qz()-b.qz())<=1e-12&&Math.abs(a.qw()-b.qw())<=1e-12;
        double l=Math.sqrt(preStep.linearRaw().minus(preInput.linearRaw()).squareLength());
        double w=Math.sqrt(preStep.angularRaw().minus(preInput.angularRaw()).squareLength());
        if(!Double.isFinite(l)||!Double.isFinite(w))return new PreStepComparison(same,l,w,"NONFINITE");
        return new PreStepComparison(same,l,w,null);
    }
    /** The body whose velocity represents the pre-solver motion: PRE_STEP only with the same pose. */
    public static CollisionFrame.Body preferPreStep(CollisionFrame.Body preInput,CollisionFrame.Body preStep){
        var c=comparePreStep(preInput,preStep);
        return c.usable()&&c.samePose()?preStep:preInput;
    }
}

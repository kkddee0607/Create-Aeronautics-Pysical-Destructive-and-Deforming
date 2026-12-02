package com.physicaldestroydeform.collision;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Pure, bounded temporal certificate and separate regional consumption ledger.
 * No data here authorizes a game impact without the existing Native, R2,
 * owner-generation, Credit, and two-frame F/Q checks. */
final class RootFix3Continuity {
    enum Verdict { APPROVED, REJECTED, UNCERTAIN, BUDGET_EXHAUSTED }
    enum Reason {
        NEW_IMPACT, CALIBRATION_MISSING, TOO_FEW_PRE, PRE_GAP_SEQUENCE,
        PRE_MISSING_OR_DUPLICATE, SHAPE_EPOCH_CHANGED, NO_VERIFIED_SEPARATION,
        NOT_CLOSING, ARRIVAL_UNPROVED, ANGULAR_MOTION_UNVERIFIED,
        LINEAR_MOTION_UNVERIFIED, EXISTING_CONTACT, EVIDENCE_ALREADY_CONSUMED,
        STALE_SEPARATION, NONFINITE_VALUE, TOO_MANY_REGIONS, WORK_BUDGET,
        OWNER_OR_REGION_CHANGED, NATIVE_MISSING, NORMAL_INVALID,
        WITNESS_INVALID, NO_CURRENT_PRE, PRE_EFFECT_ORDER_UNCERTAIN
    }
    record Sample(long tick,int index,int total,long epoch,long shapeRevision,
                  double stepSeconds,double gap,double linearClosing,double pointClosing,
                  double linearMotionResidual,double angularMotionResidual) {
        boolean valid(){return tick>=0 && index>=0 && total>=1 && index<total
                && epoch>=0 && shapeRevision>=0 && Double.isFinite(stepSeconds) && stepSeconds>0
                && Math.abs(stepSeconds*total-0.05)<1e-10
                && Double.isFinite(gap)&&Double.isFinite(linearClosing)
                && Double.isFinite(pointClosing)
                && (Double.isNaN(linearMotionResidual)||(Double.isFinite(linearMotionResidual)&&linearMotionResidual>=0))
                && (Double.isNaN(angularMotionResidual)||(Double.isFinite(angularMotionResidual)&&angularMotionResidual>=0));}
        double sequenceTime(){return tick*0.05+index*stepSeconds;}
    }
    record Decision(Verdict verdict,Reason reason,long separatedEpoch,
                    double earliestGap,double latestGap,double closing,double maxLinearResidual,
                    double maxAngularResidual,int samples) {
        boolean approved(){return verdict==Verdict.APPROVED;}
        static Decision status(Verdict v,Reason r,List<Sample> s){
            return new Decision(v,r,-1,s.isEmpty()?Double.NaN:s.getFirst().gap(),
                    s.isEmpty()?Double.NaN:s.getLast().gap(),
                    s.isEmpty()?Double.NaN:s.getFirst().pointClosing(),Double.NaN,Double.NaN,s.size());
        }
    }
    record Key(GameImpactCredit.Pair pair,String region) {
        Key {Objects.requireNonNull(pair);if(region==null||region.isBlank())throw new IllegalArgumentException("unresolved region");}
    }
    private static final class State {
        long lastSeenEpoch=-1,lastConsumedEpoch=-1,lastSeenTick=-1;
    }
    private static final int MAX_REGIONS=8192;
    private final Map<Key,State> states=new HashMap<>();
    private long approvals,duplicates,uncertain,rejected;
    Decision evaluate(Key key,List<Sample> samples,long nativeTick,RootFix3Settings settings,boolean nativeValid) {
        Objects.requireNonNull(key);Objects.requireNonNull(samples);Objects.requireNonNull(settings);
        if(!nativeValid)return mark(Decision.status(Verdict.UNCERTAIN,Reason.NATIVE_MISSING,samples));
        if(!settings.evidenceReady())return mark(Decision.status(Verdict.UNCERTAIN,Reason.CALIBRATION_MISSING,samples));
        if(samples.size()<2)return mark(Decision.status(Verdict.UNCERTAIN,Reason.TOO_FEW_PRE,samples));
        if(states.size()>=MAX_REGIONS&&!states.containsKey(key))
            return mark(Decision.status(Verdict.BUDGET_EXHAUSTED,Reason.TOO_MANY_REGIONS,samples));
        long shape=-1;long previousTick=-1,previousEpoch=-1;
        int previousIndex=-1,previousCount=-1;
        double lastTime=Double.NEGATIVE_INFINITY,latestGap=Double.NaN,firstGap=samples.getFirst().gap();
        double maxLin=0,maxAng=0;boolean sawLin=false,sawAng=false;
        for(var s:samples) {
            if(!s.valid())return mark(Decision.status(Verdict.UNCERTAIN,Reason.NONFINITE_VALUE,samples));
            if(shape<0)shape=s.shapeRevision();
            if(shape!=s.shapeRevision())return mark(Decision.status(Verdict.UNCERTAIN,Reason.SHAPE_EPOCH_CHANGED,samples));
            if(s.tick()>nativeTick || s.tick()<nativeTick-2)
                return mark(Decision.status(Verdict.UNCERTAIN,Reason.PRE_EFFECT_ORDER_UNCERTAIN,samples));
            double time=s.sequenceTime();
            if(!Double.isFinite(time)||time<=lastTime||s.epoch()<=previousEpoch)
                return mark(Decision.status(Verdict.UNCERTAIN,Reason.PRE_GAP_SEQUENCE,samples));
            if(previousTick>=0) {
                boolean adjacent=previousTick==s.tick()&&previousCount==s.total()&&s.index()==previousIndex+1
                        ||s.tick()==previousTick+1&&s.index()==0&&previousIndex==previousCount-1;
                if(!adjacent)return mark(Decision.status(Verdict.UNCERTAIN,Reason.PRE_MISSING_OR_DUPLICATE,samples));
            }
            previousTick=s.tick();previousIndex=s.index();previousCount=s.total();previousEpoch=s.epoch();lastTime=time;
            latestGap=s.gap();
            if(Double.isFinite(s.linearMotionResidual())) {sawLin=true;maxLin=Math.max(maxLin,s.linearMotionResidual());}
            if(Double.isFinite(s.angularMotionResidual())) {sawAng=true;maxAng=Math.max(maxAng,s.angularMotionResidual());}
        }
        if(previousTick!=nativeTick || previousIndex!=previousCount-1)
            return mark(Decision.status(Verdict.UNCERTAIN,Reason.NO_CURRENT_PRE,samples));
        if(!sawLin || maxLin>settings.linearResidualLimit())
            return mark(new Decision(Verdict.UNCERTAIN,Reason.LINEAR_MOTION_UNVERIFIED,-1,firstGap,latestGap,
                    samples.getLast().pointClosing(),maxLin,sawAng?maxAng:Double.NaN,samples.size()));
        if(!sawAng || maxAng>settings.angularResidualLimit())
            return mark(new Decision(Verdict.UNCERTAIN,Reason.ANGULAR_MOTION_UNVERIFIED,-1,firstGap,latestGap,
                    samples.getLast().pointClosing(),maxLin,maxAng,samples.size()));
        State old=states.get(key);
        long after=old==null?-1:Math.max(old.lastSeenEpoch,old.lastConsumedEpoch);
        long separation=-1;double sepGap=Double.NaN;
        double prevGap=Double.NaN;boolean approached=false,earlierContact=false;
        for(var s:samples) {
            if(s.gap()<=settings.contactTolerance()&&separation<0)earlierContact=true;
            if(separation<0 && s.gap()>settings.minimumSeparation()&&s.epoch()>after){separation=s.epoch();sepGap=s.gap();approached=false;}
            if(separation>=0&&s.epoch()>separation&&s.gap()<sepGap-settings.contactTolerance())approached=true;
            if(separation>=0&&s.epoch()>separation&&s.gap()>prevGap+settings.contactTolerance()
                    && Double.isFinite(prevGap))
                return mark(Decision.status(Verdict.UNCERTAIN,Reason.PRE_EFFECT_ORDER_UNCERTAIN,samples));
            prevGap=s.gap();
        }
        if(separation<0)return mark(Decision.status(Verdict.REJECTED,
                old!=null&&old.lastConsumedEpoch>=0?Reason.EVIDENCE_ALREADY_CONSUMED:Reason.NO_VERIFIED_SEPARATION,samples));
        if(earlierContact)return mark(Decision.status(Verdict.REJECTED,Reason.EXISTING_CONTACT,samples));
        if(!approached)return mark(Decision.status(Verdict.REJECTED,Reason.NOT_CLOSING,samples));
        var end=samples.getLast();
        double closing=settings.angularFrameVerified() ? end.pointClosing() : end.linearClosing();
        if(!Double.isFinite(closing)||closing<NativeApproachEvidence.minClosingSpeed())
            return mark(Decision.status(Verdict.REJECTED,Reason.NOT_CLOSING,samples));
        // Native record has no substep ID. We do NOT choose a favorable PRE:
        // the trajectory must be valid/closing all the way to the last PRE.
        // If last PRE is still apart, available next-step movement must be
        // sufficient under previously calibrated raw-speed and dt conventions.
        double possible=closing*end.stepSeconds()+settings.contactTolerance();
        if(!Double.isFinite(possible))return mark(Decision.status(Verdict.UNCERTAIN,Reason.ARRIVAL_UNPROVED,samples));
        if(latestGap>settings.contactTolerance() && latestGap>possible)
            return mark(Decision.status(Verdict.UNCERTAIN,Reason.ARRIVAL_UNPROVED,samples));
        if(old!=null && old.lastSeenTick>=nativeTick)
            return mark(Decision.status(Verdict.REJECTED,Reason.EVIDENCE_ALREADY_CONSUMED,samples));
        return mark(new Decision(Verdict.APPROVED,Reason.NEW_IMPACT,separation,firstGap,latestGap,closing,
                maxLin,maxAng,samples.size()));
    }
    /** Mark Native contact independently of actual/virtual Credit. Late records
     * cannot reuse an older gap, even when the prior record failed payment. */
    void observed(Key key,long nativeTick,long latestEpoch,Decision decision,boolean virtualOrRealGrant) {
        if(key==null||decision==null)return;
        State s=states.get(key);
        if(s==null){if(states.size()>=MAX_REGIONS)return;s=new State();states.put(key,s);}
        if(nativeTick<s.lastSeenTick)return;
        s.lastSeenTick=nativeTick;
        s.lastSeenEpoch=Math.max(s.lastSeenEpoch,latestEpoch);
        if(virtualOrRealGrant && decision.approved())s.lastConsumedEpoch=Math.max(s.lastConsumedEpoch,decision.separatedEpoch());
    }
    void prune(long now){states.entrySet().removeIf(e->e.getValue().lastSeenTick>=0&&e.getValue().lastSeenTick<now-20);}
    int regionCount(){return states.size();}
    String summary(){return "approvals="+approvals+" duplicates="+duplicates+" uncertain="+uncertain+
            " rejected="+rejected+" regions="+states.size();}
    private Decision mark(Decision d){
        switch(d.verdict()) {
            case APPROVED -> approvals++;
            case UNCERTAIN, BUDGET_EXHAUSTED -> uncertain++;
            case REJECTED -> {rejected++;if(d.reason()==Reason.EVIDENCE_ALREADY_CONSUMED)duplicates++;}
        }
        return d;
    }
    void clear(){states.clear();approvals=duplicates=uncertain=rejected=0;}
}

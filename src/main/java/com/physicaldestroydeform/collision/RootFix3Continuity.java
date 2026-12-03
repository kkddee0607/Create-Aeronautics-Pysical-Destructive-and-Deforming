package com.physicaldestroydeform.collision;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Pure, bounded temporal certificate and separate regional consumption ledger.
 * No data here authorizes a game impact without the existing Native, R2,
 * owner-generation, Credit, and two-frame F/Q checks.
 *
 * <p><b>rootFix3-fix decision (IDS 1.0.12 §R3F).</b> The timeline is the same
 * witness pair at every PRE substep of the previous and current tick plus, when
 * available, the end-of-tick EFFECT pose. The native record has no substep, so
 * EVERY current-tick instant whose gap is not above {@code separation} is a
 * possible contact time and the proof must hold for all of them:</p>
 * <ol>
 *   <li>walking back from the candidate, the latest instant with
 *       {@code gap > separation} is the separation evidence; it must be newer than
 *       the last contact already observed/consumed for this region key;</li>
 *   <li>a previous-tick instant with {@code gap <= touch} on that walk means the
 *       contact already began in the previous tick (for example a first record lost
 *       to the 100-record poll cap): old contact, never a late new impact;</li>
 *   <li>certain contact before the separation inside the window is a bounce/jitter;</li>
 *   <li>the approach speed is measured AT THE SEPARATION INSTANT (before the solver
 *       resolved the impact), never at the last PRE, and must reach the unchanged
 *       0.15 gate;</li>
 *   <li>free-flight segments from the separation to the first certain contact must
 *       pass the linear/angular motion residual limits (impact segments are not
 *       free flight and are not gated);</li>
 *   <li>the observed closure must be reachable by the measured motion.</li>
 * </ol>
 */
final class RootFix3Continuity {
    enum Verdict { APPROVED, REJECTED, UNCERTAIN, BUDGET_EXHAUSTED }
    enum Reason {
        NEW_IMPACT, CALIBRATION_MISSING, TOO_FEW_PRE, PRE_GAP_SEQUENCE,
        PRE_MISSING_OR_DUPLICATE, SHAPE_EPOCH_CHANGED, NO_VERIFIED_SEPARATION,
        NOT_CLOSING, ARRIVAL_UNPROVED, ANGULAR_MOTION_UNVERIFIED,
        LINEAR_MOTION_UNVERIFIED, EXISTING_CONTACT, EVIDENCE_ALREADY_CONSUMED,
        STALE_SEPARATION, NONFINITE_VALUE, TOO_MANY_REGIONS, WORK_BUDGET,
        OWNER_OR_REGION_CHANGED, NATIVE_MISSING, NORMAL_INVALID,
        WITNESS_INVALID, NO_CURRENT_PRE, PRE_EFFECT_ORDER_UNCERTAIN,
        // rootFix3-fix
        CONTACT_BEGAN_PREVIOUS_TICK, CONTACT_TIME_AMBIGUOUS, NO_CONTACT_COMPATIBLE_INSTANT
    }
    enum Kind { PRE, EFFECT }
    /** One instant. {@code shapeValid=false}: a witness section changed after this
     * instant, so the current shapes may not be projected with its pose. */
    record Sample(long tick,int index,int total,long epoch,long shapeRevision,
                  double stepSeconds,double gap,double linearClosing,double pointClosing,
                  double linearMotionResidual,double angularMotionResidual,Kind kind,boolean shapeValid) {
        Sample(long tick,int index,int total,long epoch,long shapeRevision,double stepSeconds,double gap,
               double linearClosing,double pointClosing,double linearMotionResidual,double angularMotionResidual){
            this(tick,index,total,epoch,shapeRevision,stepSeconds,gap,linearClosing,pointClosing,
                    linearMotionResidual,angularMotionResidual,Kind.PRE,true);
        }
        Sample { if(kind==null)kind=Kind.PRE; }
        boolean valid(){
            boolean clock=tick>=0&&total>=1&&shapeRevision>=0&&Double.isFinite(stepSeconds)&&stepSeconds>0
                    &&Math.abs(stepSeconds*total-0.05)<1e-10&&Double.isFinite(gap);
            if(kind==Kind.EFFECT)return clock&&index==total;
            return clock&&index>=0&&index<total&&epoch>=0
                && Double.isFinite(linearClosing)&&Double.isFinite(pointClosing)
                && (Double.isNaN(linearMotionResidual)||(Double.isFinite(linearMotionResidual)&&linearMotionResidual>=0))
                && (Double.isNaN(angularMotionResidual)||(Double.isFinite(angularMotionResidual)&&angularMotionResidual>=0));}
        double sequenceTime(){return tick*0.05+index*stepSeconds;}
        double closing(boolean point){return point?pointClosing:linearClosing;}
    }
    /** Decision thresholds. {@code provisional}: SHADOW comparison without calibration;
     * residuals are then reported but not gated, and the arrival tolerance is the
     * documented diagnostic default. Never used for authority. */
    record Thresholds(double touch,double separation,double linearLimit,double angularLimit,
                      boolean pointClosing,boolean provisional) {
        static final double PROVISIONAL_RELATIVE=1.0,PROVISIONAL_ABSOLUTE=1.0/64;
        static Thresholds of(RootFix3Settings s){
            return new Thresholds(s.contactTolerance(),s.minimumSeparation(),s.linearResidualLimit(),
                    s.angularResidualLimit(),s.angularFrameVerified(),false);
        }
        /** Geometric touch (0) and the legacy contract value as separation: no invented number. */
        static Thresholds provisional(double separation){return new Thresholds(0,separation,Double.NaN,Double.NaN,false,true);}
        Thresholds withSeparation(double s){return new Thresholds(touch,s,linearLimit,angularLimit,pointClosing,provisional);}
        boolean usable(){
            return Double.isFinite(touch)&&touch>=0&&Double.isFinite(separation)&&separation>touch
                    &&(provisional||Double.isFinite(linearLimit)&&linearLimit>0&&Double.isFinite(angularLimit)&&angularLimit>0);
        }
        double tolerance(double reach,int segments){
            return provisional?reach*PROVISIONAL_RELATIVE+PROVISIONAL_ABSOLUTE:touch+2*linearLimit*Math.max(1,segments);
        }
    }
    /** Per candidate contact instant: separation index, outcome, closure and reach (diagnostics). */
    record Candidate(int contact,int separation,Reason outcome,double closure,double reach) {}
    record Decision(Verdict verdict,Reason reason,long separatedEpoch,
                    double earliestGap,double latestGap,double closing,double maxLinearResidual,
                    double maxAngularResidual,int samples,List<Candidate> candidates,double maxPreContactGap) {
        Decision(Verdict verdict,Reason reason,long separatedEpoch,double earliestGap,double latestGap,double closing,
                 double maxLinearResidual,double maxAngularResidual,int samples){
            this(verdict,reason,separatedEpoch,earliestGap,latestGap,closing,maxLinearResidual,maxAngularResidual,samples,List.of(),Double.NaN);
        }
        Decision { candidates=candidates==null?List.of():List.copyOf(candidates); }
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

    /** Authority entry: every calibration value and attestation must be present. */
    Decision evaluate(Key key,List<Sample> samples,long nativeTick,RootFix3Settings settings,boolean nativeValid) {
        Objects.requireNonNull(settings);
        if(!nativeValid)return mark(Decision.status(Verdict.UNCERTAIN,Reason.NATIVE_MISSING,Objects.requireNonNull(samples)));
        if(!settings.evidenceReady())return mark(Decision.status(Verdict.UNCERTAIN,Reason.CALIBRATION_MISSING,Objects.requireNonNull(samples)));
        return evaluate(key,samples,nativeTick,Thresholds.of(settings),true);
    }
    Decision evaluate(Key key,List<Sample> samples,long nativeTick,Thresholds t,boolean nativeValid){
        return mark(decide(key,samples,nativeTick,t,nativeValid,true));
    }
    /** Read-only decision (diagnostic ladder): never touches counters or the ledger. */
    Decision peek(Key key,List<Sample> samples,long nativeTick,Thresholds t){
        return decide(key,samples,nativeTick,t,true,false);
    }
    private Decision decide(Key key,List<Sample> input,long nativeTick,Thresholds t,boolean nativeValid,boolean counted) {
        Objects.requireNonNull(key);Objects.requireNonNull(input);Objects.requireNonNull(t);
        if(!nativeValid)return Decision.status(Verdict.UNCERTAIN,Reason.NATIVE_MISSING,input);
        if(!t.usable())return Decision.status(Verdict.UNCERTAIN,Reason.CALIBRATION_MISSING,input);
        if(input.size()<2)return Decision.status(Verdict.UNCERTAIN,Reason.TOO_FEW_PRE,input);
        if(counted&&states.size()>=MAX_REGIONS&&!states.containsKey(key))
            return Decision.status(Verdict.BUDGET_EXHAUSTED,Reason.TOO_MANY_REGIONS,input);
        // 1. Clock, order and contiguity of the whole supplied timeline.
        long previousTick=-1,previousEpoch=-1;int previousIndex=-1,previousCount=-1;
        double lastTime=Double.NEGATIVE_INFINITY;boolean effectSeen=false;
        for(var s:input){
            if(!s.valid())return Decision.status(Verdict.UNCERTAIN,Reason.NONFINITE_VALUE,input);
            if(effectSeen)return Decision.status(Verdict.UNCERTAIN,Reason.PRE_GAP_SEQUENCE,input);
            if(s.tick()>nativeTick||s.tick()<nativeTick-2)
                return Decision.status(Verdict.UNCERTAIN,Reason.PRE_EFFECT_ORDER_UNCERTAIN,input);
            double time=s.sequenceTime();
            if(s.kind()==Kind.EFFECT){
                if(s.tick()!=nativeTick||previousTick!=nativeTick||previousIndex!=previousCount-1||s.total()!=previousCount)
                    return Decision.status(Verdict.UNCERTAIN,Reason.PRE_EFFECT_ORDER_UNCERTAIN,input);
                effectSeen=true;lastTime=time;continue;
            }
            if(!Double.isFinite(time)||time<=lastTime||s.epoch()<=previousEpoch)
                return Decision.status(Verdict.UNCERTAIN,Reason.PRE_GAP_SEQUENCE,input);
            if(previousTick>=0) {
                boolean adjacent=previousTick==s.tick()&&previousCount==s.total()&&s.index()==previousIndex+1
                        ||s.tick()==previousTick+1&&s.index()==0&&previousIndex==previousCount-1;
                if(!adjacent)return Decision.status(Verdict.UNCERTAIN,Reason.PRE_MISSING_OR_DUPLICATE,input);
            }
            previousTick=s.tick();previousIndex=s.index();previousCount=s.total();previousEpoch=s.epoch();lastTime=time;
        }
        if(previousTick!=nativeTick || previousIndex!=previousCount-1)
            return Decision.status(Verdict.UNCERTAIN,Reason.NO_CURRENT_PRE,input);
        // 2. Lookback = previous tick only; a shape change truncates older history.
        var s=new ArrayList<Sample>(input.size());
        for(var x:input)if(x.tick()>=nativeTick-1)s.add(x);
        int firstValid=0;
        for(int i=0;i<s.size();i++)if(!s.get(i).shapeValid())firstValid=i+1;
        for(var x:s)if(x.tick()==nativeTick&&!x.shapeValid())return Decision.status(Verdict.UNCERTAIN,Reason.SHAPE_EPOCH_CHANGED,input);
        if(firstValid>0)s=new ArrayList<>(s.subList(firstValid,s.size()));
        if(s.isEmpty())return Decision.status(Verdict.UNCERTAIN,Reason.SHAPE_EPOCH_CHANGED,input);
        State old=states.get(key);
        long after=old==null?-1:Math.max(old.lastSeenEpoch,old.lastConsumedEpoch);
        boolean consumedBefore=old!=null&&old.lastConsumedEpoch>=0;
        // 3. Every current-tick instant that is not separated is a possible contact time.
        var contacts=new ArrayList<Integer>();
        for(int i=0;i<s.size();i++)if(s.get(i).tick()==nativeTick&&s.get(i).gap()<=t.separation())contacts.add(i);
        var checks=new ArrayList<Candidate>();
        if(contacts.isEmpty()){
            // No observed contact instant: with an EFFECT pose this contradicts the record.
            if(effectSeen)return decision(Verdict.UNCERTAIN,Reason.NO_CONTACT_COMPATIBLE_INSTANT,s,checks,-1,Double.NaN,t);
            // Without an EFFECT pose the contact must fall inside the final substep.
            checks.add(finalStep(s,t,after));
        }else for(int c:contacts)checks.add(candidate(s,c,t,after));
        int ok=0;Reason firstFail=null;boolean allReject=true;long separationEpoch=-1;
        for(var c:checks){
            if(c.outcome()==Reason.NEW_IMPACT){ok++;separationEpoch=Math.max(separationEpoch,s.get(c.separation()).epoch());continue;}
            if(firstFail==null)firstFail=c.outcome();
            if(!rejecting(c.outcome()))allReject=false;
        }
        if(ok==checks.size()){
            if(old!=null&&old.lastSeenTick>=nativeTick)
                return decision(Verdict.REJECTED,Reason.EVIDENCE_ALREADY_CONSUMED,s,checks,-1,Double.NaN,t);
            int sep=checks.getFirst().separation();
            return decision(Verdict.APPROVED,Reason.NEW_IMPACT,s,checks,separationEpoch,s.get(sep).closing(t.pointClosing()),t);
        }
        if(firstFail==Reason.NO_VERIFIED_SEPARATION&&consumedBefore)firstFail=Reason.EVIDENCE_ALREADY_CONSUMED;
        if(ok>0)return decision(Verdict.UNCERTAIN,Reason.CONTACT_TIME_AMBIGUOUS,s,checks,-1,Double.NaN,t);
        return decision(allReject?Verdict.REJECTED:Verdict.UNCERTAIN,firstFail,s,checks,-1,Double.NaN,t);
    }
    private static boolean rejecting(Reason r){
        return r==Reason.NO_VERIFIED_SEPARATION||r==Reason.CONTACT_BEGAN_PREVIOUS_TICK||r==Reason.EXISTING_CONTACT
                ||r==Reason.NOT_CLOSING||r==Reason.EVIDENCE_ALREADY_CONSUMED;
    }
    /** Walk back from contact candidate {@code c} to its separation evidence and check the span. */
    private static Candidate candidate(List<Sample> s,int c,Thresholds t,long after){
        int i=c-1;
        while(i>=0){
            var p=s.get(i);
            if(p.gap()>t.separation())break;
            if(p.tick()<s.get(c).tick()&&p.gap()<=t.touch())return new Candidate(c,-1,Reason.CONTACT_BEGAN_PREVIOUS_TICK,Double.NaN,Double.NaN);
            i--;
        }
        if(i<0)return new Candidate(c,-1,Reason.NO_VERIFIED_SEPARATION,Double.NaN,Double.NaN);
        if(s.get(i).epoch()<=after)return new Candidate(c,i,Reason.NO_VERIFIED_SEPARATION,Double.NaN,Double.NaN);
        return span(s,i,c,t);
    }
    /** Contact inside the final substep (no EFFECT pose): the last PRE is the separation side. */
    private static Candidate finalStep(List<Sample> s,Thresholds t,long after){
        int last=s.size()-1;var end=s.get(last);
        if(last==0||s.get(last-1).gap()<=end.gap())return new Candidate(last+1,last,Reason.NOT_CLOSING,Double.NaN,Double.NaN);
        if(end.epoch()<=after)return new Candidate(last+1,last,Reason.NO_VERIFIED_SEPARATION,Double.NaN,Double.NaN);
        for(int j=0;j<last;j++)if(s.get(j).gap()<=t.touch())return new Candidate(last+1,last,Reason.EXISTING_CONTACT,Double.NaN,Double.NaN);
        double closing=end.closing(t.pointClosing());
        if(!Double.isFinite(closing)||closing<NativeApproachEvidence.minClosingSpeed())return new Candidate(last+1,last,Reason.NOT_CLOSING,Double.NaN,Double.NaN);
        Reason residual=residuals(s,Math.max(1,last-1),last,t);
        if(residual!=null)return new Candidate(last+1,last,residual,Double.NaN,Double.NaN);
        double reach=closing*end.stepSeconds();
        double closure=end.gap()-t.touch();
        if(closure>reach+t.tolerance(reach,1))return new Candidate(last+1,last,Reason.ARRIVAL_UNPROVED,closure,reach);
        return new Candidate(last+1,last,Reason.NEW_IMPACT,closure,reach);
    }
    private static Candidate span(List<Sample> s,int i,int c,Thresholds t){
        // Certain contact before the separation inside the window: bounce or jitter.
        for(int j=0;j<i;j++)if(s.get(j).gap()<=t.touch())return new Candidate(c,i,Reason.EXISTING_CONTACT,Double.NaN,Double.NaN);
        // Between i and c every gap is <= separation by construction; a rebound from
        // contact into the approach band is part of the same in-tick event.
        double approach=s.get(i).closing(t.pointClosing());
        if(!Double.isFinite(approach)||approach<NativeApproachEvidence.minClosingSpeed())
            return new Candidate(c,i,Reason.NOT_CLOSING,Double.NaN,Double.NaN);
        int firstTouch=c;
        for(int j=i+1;j<=c;j++)if(s.get(j).gap()<=t.touch()){firstTouch=j;break;}
        Reason residual=residuals(s,i+1,firstTouch,t);
        if(residual!=null)return new Candidate(c,i,residual,Double.NaN,Double.NaN);
        // The first geometrically confirmed touch is the latest point that can
        // prove arrival.  Later PRE/EFFECT instants can already contain solver
        // impulses and penetration correction; a Native record has no substep
        // number, so none may be used to extrapolate pre-impact motion.
        int arrival=firstTouch;
        boolean confirmedTouch=s.get(arrival).gap()<=t.touch();
        double closure=s.get(i).gap()-s.get(arrival).gap();double reach=0;
        for(int j=i;j<arrival;j++){
            var from=s.get(j);var to=s.get(j+1);
            double a=from.closing(t.pointClosing());
            // On the segment ENDING at first touch, to.closing() can be the
            // already-resolved velocity (zero after a high-speed impact).
            // Use the measured pre-solve velocity at the segment start.
            // Earlier free-flight segments still use the trapezoid.
            double v=to.kind()==Kind.EFFECT||(confirmedTouch&&j+1==firstTouch)
                    ?a:(a+to.closing(t.pointClosing()))*0.5;
            reach+=v*from.stepSeconds();
        }
        if(!Double.isFinite(closure)||!Double.isFinite(reach))return new Candidate(c,i,Reason.NONFINITE_VALUE,closure,reach);
        if(reach<=0)return new Candidate(c,i,Reason.NOT_CLOSING,closure,reach);
        if(closure>reach+t.tolerance(reach,arrival-i))return new Candidate(c,i,Reason.ARRIVAL_UNPROVED,closure,reach);
        // A Native record does not identify its contact substep. The first
        // confirmed touch can be reached, but a later candidate (including the
        // EFFECT pose) must not silently inherit that proof if its gap plunges
        // far beyond the available motion. Do NOT average post-impact velocity
        // into the first-touch arrival: the solver may already have stopped it.
        // Instead bound subsequent inward motion using the last independently
        // known pre-impact approach speed. This is deliberately generous: a
        // grossly inconsistent later candidate is UNCERTAIN, never authority.
        if(c>firstTouch){
            double extraClosure=s.get(firstTouch).gap()-s.get(c).gap();
            if(extraClosure>0){
                double subsequentSeconds=0;
                for(int j=firstTouch;j<c;j++)subsequentSeconds+=s.get(j).stepSeconds();
                double possibleExtra=approach*subsequentSeconds;
                if(!Double.isFinite(possibleExtra))
                    return new Candidate(c,i,Reason.NONFINITE_VALUE,extraClosure,possibleExtra);
                if(extraClosure>possibleExtra+t.tolerance(possibleExtra,c-firstTouch))
                    return new Candidate(c,i,Reason.ARRIVAL_UNPROVED,extraClosure,possibleExtra);
            }
        }
        return new Candidate(c,i,Reason.NEW_IMPACT,closure,reach);
    }
    /** Free-flight motion residuals of the segments ending at samples [from,to]. Provisional: report only. */
    private static Reason residuals(List<Sample> s,int from,int to,Thresholds t){
        if(t.provisional())return null;
        boolean sawLin=false,sawAng=false;
        for(int j=Math.max(1,from);j<=Math.min(to,s.size()-1);j++){
            var x=s.get(j);if(x.kind()==Kind.EFFECT)continue;
            if(Double.isFinite(x.linearMotionResidual())){sawLin=true;if(x.linearMotionResidual()>t.linearLimit())return Reason.LINEAR_MOTION_UNVERIFIED;}
            if(Double.isFinite(x.angularMotionResidual())){sawAng=true;if(x.angularMotionResidual()>t.angularLimit())return Reason.ANGULAR_MOTION_UNVERIFIED;}
        }
        if(!sawLin)return Reason.LINEAR_MOTION_UNVERIFIED;
        if(!sawAng)return Reason.ANGULAR_MOTION_UNVERIFIED;
        return null;
    }
    private static Decision decision(Verdict v,Reason r,List<Sample> s,List<Candidate> checks,long separationEpoch,double closing,Thresholds t){
        double maxLin=Double.NaN,maxAng=Double.NaN;
        for(var x:s){
            if(Double.isFinite(x.linearMotionResidual()))maxLin=Double.isNaN(maxLin)?x.linearMotionResidual():Math.max(maxLin,x.linearMotionResidual());
            if(Double.isFinite(x.angularMotionResidual()))maxAng=Double.isNaN(maxAng)?x.angularMotionResidual():Math.max(maxAng,x.angularMotionResidual());
        }
        int firstContact=s.size();
        for(int i=0;i<s.size();i++)if(s.get(i).tick()==s.getLast().tick()&&s.get(i).gap()<=t.separation()){firstContact=i;break;}
        double maxPre=Double.NaN;
        for(int i=0;i<firstContact;i++)maxPre=Double.isNaN(maxPre)?s.get(i).gap():Math.max(maxPre,s.get(i).gap());
        return new Decision(v,r,separationEpoch,s.getFirst().gap(),s.getLast().gap(),closing,maxLin,maxAng,s.size(),checks,maxPre);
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
    /** stabilizerFix: this region already paid (real or virtual) an earlier impact. */
    boolean consumedBefore(Key key){var st=states.get(key);return st!=null&&st.lastConsumedEpoch>=0;}
    void prune(long now){states.entrySet().removeIf(e->e.getValue().lastSeenTick>=0&&e.getValue().lastSeenTick<now-20);}
    /** Owner removed or regenerated: its ledger entries can never be presented again. */
    void invalidateOwner(String owner){states.keySet().removeIf(k->k.pair().a().stableKey().equals(owner)||k.pair().b().stableKey().equals(owner));}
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

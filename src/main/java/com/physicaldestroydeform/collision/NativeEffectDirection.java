package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sable Rapier 2.0.6 clearCollisions()[3..8] contains genuine opposing
 * local_n1/local_n2 MANIFOLD normals. These are NOT measured impulse vectors.
 * The static (-1) rigid collider uses the world basis. Plot normals are in
 * its local collider basis, independently corroborated against the Sable
 * post-effect owner pose. Distinct simultaneous contact normals are averaged
 * per owner in that owner's fixed local frame, after checking each pair's
 * opposing world normals. A degenerate average is UNKNOWN, never an axis guess.
 * Effect arrays have no per-record solver substep/point identity: this result
 * only authorizes directional F prediction, never a block move.
 */
public final class NativeEffectDirection {
    private NativeEffectDirection() {}
    private static final double MIN_OPPOSING_COS = .98;
    // A roughly symmetric multi-face impact has no defensible single inward
    // direction; leave damage non-directional rather than inventing one.
    private static final double MIN_MEAN_RESULTANT = .10;

    public record Result(Map<String, ForcePropagation.Orientation> owners,
                         String reason, int corroboratedRecords,
                         double meanResultant, double minimumAlignment) {
        public Result { owners = Map.copyOf(owners); }
        public Result(Map<String,ForcePropagation.Orientation> owners,String reason,int count) {
            this(owners,reason,count,0,0);
        }
        public ForcePropagation.Orientation forOwner(String owner) {
            return owners.getOrDefault(owner, ForcePropagation.Orientation.unknown());
        }
    }
    public static Result unknown(String reason) { return new Result(Map.of(),reason,0); }

    public static Result verify(GameImpactCredit.Pair pair,
                                List<NativeCollisionTelemetry.Contact> contacts) {
        if (pair == null || contacts == null || contacts.isEmpty()) return unknown("NO_NATIVE_WITNESSES");
        var candidates = new HashMap<String,Vec>();
        var witnesses = new HashMap<String,List<Vec>>();
        int inspected=0;
        boolean capSampled=false;
        for(var c:contacts) {
            if(c==null || !pair.dimension().equals(c.dimension()))
                return unknown("BAD_NATIVE_RECORD");
            // Rapier truncates the POST-EFFECT poll at 100 records. It is a
            // representative observation, not proof of any omitted direction.
            // Validate every available opposing pair; mark the result sampled.
            capSampled|=c.capSaturated();
            String a=owner(c.idA(),c.frameA(),c.dimension());
            String b=owner(c.idB(),c.frameB(),c.dimension());
            if(a==null || b==null || a.equals(b)
                    || !(a.equals(pair.a().stableKey())&&b.equals(pair.b().stableKey())
                    || a.equals(pair.b().stableKey())&&b.equals(pair.a().stableKey())))
                return unknown("OWNER_OR_EFFECT_POSE_UNVERIFIED");
            try {
                Vec localA=new Vec(c.ax(),c.ay(),c.az()).unit();
                Vec localB=new Vec(c.bx(),c.by(),c.bz()).unit();
                Vec worldA=world(localA,c.idA(),c.frameA());
                Vec worldB=world(localB,c.idB(),c.frameB());
                if(worldA.dot(worldB)>-MIN_OPPOSING_COS)
                    return unknown("NATIVE_OPPOSING_NORMALS_DISAGREE");
                // The source normals are collider-local, not world normals.
                // Explicitly convert each inward WORLD direction back through
                // its OWN effect-pose inverse transpose. Translation is never
                // applied to a normal; non-uniform / signed scale matters.
                Vec inA=local(worldA.times(-1),c.idA(),c.frameA());
                Vec inB=local(worldB.times(-1),c.idB(),c.frameB());
                if(inA.dot(localA.times(-1))<0.999999
                        || inB.dot(localB.times(-1))<0.999999)
                    return unknown("NATIVE_NORMAL_FRAME_ROUNDTRIP_FAILED");
                witnesses.computeIfAbsent(a,k->new ArrayList<>()).add(inA);
                witnesses.computeIfAbsent(b,k->new ArrayList<>()).add(inB);
                inspected++;
            }catch(IllegalArgumentException invalid) {
                return unknown("NONFINITE_OR_INVALID_NATIVE_NORMAL");
            }
        }
        if(inspected==0 || witnesses.size()!=2)return unknown("INCOMPLETE_NATIVE_NORMALS");
        double minResultant=1.0,minAlignment=1.0;
        for(var entry:witnesses.entrySet()) {
            Vec sum=new Vec(0,0,0);
            for(var n:entry.getValue())sum=sum.plus(n);
            double length=Math.sqrt(sum.squareLength());
            double coherence=length/entry.getValue().size();
            if(!Double.isFinite(coherence) || coherence<MIN_MEAN_RESULTANT)
                return new Result(Map.of(),"AVERAGE_NORMAL_DEGENERATE",inspected,coherence,0);
            Vec mean=sum.unit();
            for(var n:entry.getValue())minAlignment=Math.min(minAlignment,mean.dot(n));
            minResultant=Math.min(minResultant,coherence);
            candidates.put(entry.getKey(),mean);
        }
        var owners=new HashMap<String,ForcePropagation.Orientation>();
        for(var entry:candidates.entrySet())
            owners.put(entry.getKey(),new ForcePropagation.Orientation(entry.getValue(),
                    "AVERAGED_SABLE_RAPIER_LOCAL_MANIFOLD_EFFECT_PHASE"));
        String evidence=inspected>1?"AVERAGED_OPPOSING_NORMALS":"OPPOSING_NORMALS";
        if(capSampled)evidence+="_NATIVE_100_CAP_SAMPLED";
        return new Result(owners,evidence,inspected,minResultant,minAlignment);
    }
    /** Additional production gate: an effect pose must not be promoted to a
     * native world direction when any captured pre-solver substep had an
     * incompatible orientation. Collision records lack a substep index. */
    public static Result verify(GameImpactCredit.Pair pair,
                                List<NativeCollisionTelemetry.Contact> contacts,
                                List<CollisionFrame.Snapshot> preFrames) {
        Result result=verify(pair,contacts);
        if(result.owners().isEmpty())return result;
        if(preFrames==null || preFrames.isEmpty())return unknown("MISSING_PRE_SOLVER_POSE");
        // Identical effect owner frames are repeated by every manifold point.
        // A per-verification cache avoids rescanning all pre-solver bodies for
        // each of 100 native samples without weakening the all-substep gate.
        record FrameKey(int id,NativeCollisionTelemetry.OwnerFrame frame,String dimension,long tick) {}
        Map<FrameKey,Boolean> verified=new HashMap<>();
        for(var c:contacts) {
            if(c.idA()>=0 && !verified.computeIfAbsent(
                    new FrameKey(c.idA(),c.frameA(),c.dimension(),c.serverTick()),
                    k->sameLinearFrameAcrossSubsteps(k.id(),k.frame(),k.dimension(),k.tick(),preFrames)))
                return intervalFallback(pair,contacts,preFrames,result);
            if(c.idB()>=0 && !verified.computeIfAbsent(
                    new FrameKey(c.idB(),c.frameB(),c.dimension(),c.serverTick()),
                    k->sameLinearFrameAcrossSubsteps(k.id(),k.frame(),k.dimension(),k.tick(),preFrames)))
                return intervalFallback(pair,contacts,preFrames,result);
        }
        return result;
    }
    // ------------------------------------------------ stabilizerFix §43.8.1
    private static final java.util.concurrent.atomic.AtomicLong INTERVAL_VERIFIED=new java.util.concurrent.atomic.AtomicLong(),
            INTERVAL_REFUSED=new java.util.concurrent.atomic.AtomicLong();
    /** Legacy all-substep orientation gate failed. In EXPERIMENTAL the candidate-interval proof
     * may still verify the direction; in other modes the outcome is only counted. */
    private static Result intervalFallback(GameImpactCredit.Pair pair,List<NativeCollisionTelemetry.Contact> contacts,
                                           List<CollisionFrame.Snapshot> preFrames,Result effect){
        var stab=StabilizerSettings.current();
        if(!stab.evaluates()||!stab.candidateIntervalNormal())return unknown("PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED");
        var interval=verifyNormalAtCandidateInterval(pair,contacts,preFrames,effect);
        (interval.owners().isEmpty()?INTERVAL_REFUSED:INTERVAL_VERIFIED).incrementAndGet();
        if(!stab.candidateIntervalNormalAuthority()||interval.owners().isEmpty())return unknown("PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED");
        return interval;
    }
    /** stabilizerFix (IDS 1.0.13 §43.8.1): the record has no substep, so EVERY PRE instant of its
     * tick is a possible contact time. At each such instant both owner-local native normals are
     * transformed with THAT instant's poses; they must still oppose within the unchanged .98
     * bound. If every possible explanation agrees, the owner-local direction (which never depends
     * on the pose) is verified, however far the bodies rotated together. No most-favourable instant
     * is chosen: one disagreeing instant refuses. */
    static Result verifyNormalAtCandidateInterval(GameImpactCredit.Pair pair,List<NativeCollisionTelemetry.Contact> contacts,
                                                  List<CollisionFrame.Snapshot> preFrames,Result effect){
        if(effect==null||effect.owners().isEmpty())return effect==null?unknown("NO_NATIVE_WITNESSES"):effect;
        if(preFrames==null||preFrames.isEmpty())return unknown("MISSING_PRE_SOLVER_POSE");
        int instants=0;
        for(var c:contacts){
            int seen=0;
            Vec localA,localB;
            try{localA=new Vec(c.ax(),c.ay(),c.az()).unit();localB=new Vec(c.bx(),c.by(),c.bz()).unit();}
            catch(IllegalArgumentException invalid){return unknown("NONFINITE_OR_INVALID_NATIVE_NORMAL");}
            for(var s:preFrames){
                if(s==null||s.phase()!=CollisionFrame.Phase.PRE_SOLVER||s.serverTick()!=c.serverTick()||!c.dimension().equals(s.dimension()))continue;
                FrameMath.Pose pa=prePose(c.idA(),c.frameA(),s),pb=prePose(c.idB(),c.frameB(),s);
                if((c.idA()!=-1&&pa==null)||(c.idB()!=-1&&pb==null))return unknown("CANDIDATE_INTERVAL_POSE_MISSING");
                try{
                    Vec wa=c.idA()==-1?localA:pa.toWorldNormal(localA);
                    Vec wb=c.idB()==-1?localB:pb.toWorldNormal(localB);
                    if(wa.dot(wb)>-MIN_OPPOSING_COS)return unknown("CANDIDATE_INTERVAL_NORMALS_DISAGREE");
                }catch(IllegalArgumentException invalid){return unknown("CANDIDATE_INTERVAL_POSE_INVALID");}
                seen++;
            }
            if(seen==0)return unknown("NO_PRE_SUBSTEP_FOR_TICK");
            instants+=seen;
        }
        var owners=new HashMap<String,ForcePropagation.Orientation>();
        for(var e:effect.owners().entrySet())owners.put(e.getKey(),new ForcePropagation.Orientation(e.getValue().inward(),
                e.getValue().evidence()+"_CANDIDATE_INTERVAL"));
        return new Result(owners,effect.reason()+"_CANDIDATE_INTERVAL_"+instants,effect.corroboratedRecords(),effect.meanResultant(),effect.minimumAlignment());
    }
    /** The unique PRE body pose of a Plot runtime id (same UUID and scale as the effect frame). */
    private static FrameMath.Pose prePose(int id,NativeCollisionTelemetry.OwnerFrame frame,CollisionFrame.Snapshot s){
        if(id==-1)return null;
        if(frame==null||frame.pose()==null||!frame.pose().valid())return null;
        CollisionFrame.Body match=null;
        for(var b:s.bodies())if(b.runtimeId()==id){if(match!=null)return null;match=b;}
        if(match==null||!frame.uuid().equals(match.plotId())||match.pose()==null||!match.pose().valid())return null;
        var e=frame.pose().scale();var p=match.pose().scale();
        if(!sameScale(e.x(),p.x())||!sameScale(e.y(),p.y())||!sameScale(e.z(),p.z()))return null;
        return match.pose();
    }
    /** Session counters (verified/refused candidate-interval fallbacks), any mode. */
    public static String intervalSummary(){return "candidateIntervalVerified="+INTERVAL_VERIFIED.get()+" candidateIntervalRefused="+INTERVAL_REFUSED.get();}
    private static boolean sameLinearFrameAcrossSubsteps(int id,
                   NativeCollisionTelemetry.OwnerFrame frame,String dimension,long tick,
                   List<CollisionFrame.Snapshot> snapshots) {
        if(frame==null || frame.pose()==null || !frame.pose().valid())return false;
        int matching=0;
        var e=frame.pose();
        for(var s:snapshots) {
            if(s==null || s.phase()!=CollisionFrame.Phase.PRE_SOLVER
                    || s.serverTick()!=tick || !dimension.equals(s.dimension()))continue;
            CollisionFrame.Body match=null;
            for(var b:s.bodies())if(b.runtimeId()==id) {
                if(match!=null)return false;
                match=b;
            }
            if(match==null || !frame.uuid().equals(match.plotId())
                    || match.pose()==null || !match.pose().valid())return false;
            var p=match.pose();
            double dot=e.qx()*p.qx()+e.qy()*p.qy()+e.qz()*p.qz()+e.qw()*p.qw();
            double ea=e.qx()*e.qx()+e.qy()*e.qy()+e.qz()*e.qz()+e.qw()*e.qw();
            double pa=p.qx()*p.qx()+p.qy()*p.qy()+p.qz()*p.qz()+p.qw()*p.qw();
            if(!Double.isFinite(dot) || !Double.isFinite(ea) || !Double.isFinite(pa)
                    || dot*dot/(ea*pa)<.995*.995
                    || !sameScale(e.scale().x(),p.scale().x())
                    || !sameScale(e.scale().y(),p.scale().y())
                    || !sameScale(e.scale().z(),p.scale().z()))return false;
            matching++;
        }
        return matching>0;
    }
    /** rootFix-rogFix DIAGNOSTIC ONLY: replays {@link #verify(GameImpactCredit.Pair,List,List)}
     * and reports the first failing record with the measured value behind the
     * reason (opposing-normal dot, round-trip, or per-substep pose agreement).
     * Never changes or caches a verification result. */
    static String diagnose(GameImpactCredit.Pair pair,List<NativeCollisionTelemetry.Contact> contacts,
                           List<CollisionFrame.Snapshot> preFrames){
        try{
            var base=verify(pair,contacts);
            if(base.owners().isEmpty()){
                if(contacts!=null)for(int i=0;i<contacts.size();i++){
                    var c=contacts.get(i);
                    if(c==null)return "reason="+base.reason()+" record="+i+" detail=NULL_RECORD";
                    String a=owner(c.idA(),c.frameA(),c.dimension()),b=owner(c.idB(),c.frameB(),c.dimension());
                    if(a==null||b==null||a.equals(b))return "reason="+base.reason()+" record="+i+" ownerA="+a+" ownerB="+b+" idA="+c.idA()+" idB="+c.idB()+" frameA="+(c.frameA()!=null)+" frameB="+(c.frameB()!=null);
                    try{
                        Vec localA=new Vec(c.ax(),c.ay(),c.az()).unit(),localB=new Vec(c.bx(),c.by(),c.bz()).unit();
                        Vec worldA=world(localA,c.idA(),c.frameA()),worldB=world(localB,c.idB(),c.frameB());
                        double dot=worldA.dot(worldB);
                        if(dot>-MIN_OPPOSING_COS)return "reason="+base.reason()+" record="+i+" opposingDot="+fmt(dot)+" required<="+(-MIN_OPPOSING_COS)+" angleBetweenNormalsDeg="+fmt(Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,dot)))))+" worldA="+worldA+" worldB="+worldB+" F="+c.rawImpactScalar();
                        Vec inA=local(worldA.times(-1),c.idA(),c.frameA()),inB=local(worldB.times(-1),c.idB(),c.frameB());
                        double ra=inA.dot(localA.times(-1)),rb=inB.dot(localB.times(-1));
                        if(ra<0.999999||rb<0.999999)return "reason="+base.reason()+" record="+i+" roundTripA="+fmt(ra)+" roundTripB="+fmt(rb)+" required>=0.999999";
                    }catch(IllegalArgumentException invalid){return "reason="+base.reason()+" record="+i+" detail="+invalid.getMessage();}
                }
                return "reason="+base.reason()+" records="+(contacts==null?0:contacts.size())+" meanResultant="+fmt(base.meanResultant())+" required>="+MIN_MEAN_RESULTANT;
            }
            if(preFrames==null||preFrames.isEmpty())return "reason=MISSING_PRE_SOLVER_POSE preFrames=0";
            for(var c:contacts){
                if(c.idA()>=0){String d=substepDetail(c.idA(),c.frameA(),c.dimension(),c.serverTick(),preFrames);if(d!=null)return "reason=PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED side=A id="+c.idA()+" "+d;}
                if(c.idB()>=0){String d=substepDetail(c.idB(),c.frameB(),c.dimension(),c.serverTick(),preFrames);if(d!=null)return "reason=PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED side=B id="+c.idB()+" "+d;}
            }
            return "reason=VERIFIED";
        }catch(RuntimeException unexpected){return "reason=DIAGNOSE_EXCEPTION type="+unexpected.getClass().getSimpleName();}
    }
    /** null when the same check as sameLinearFrameAcrossSubsteps passes. */
    static String substepDetail(int id,NativeCollisionTelemetry.OwnerFrame frame,String dimension,long tick,
                                List<CollisionFrame.Snapshot> snapshots){
        if(frame==null||frame.pose()==null||!frame.pose().valid())return "detail=EFFECT_FRAME_MISSING_OR_INVALID";
        var e=frame.pose();int matching=0;int substeps=0;
        for(var s:snapshots){
            if(s==null||s.phase()!=CollisionFrame.Phase.PRE_SOLVER||s.serverTick()!=tick||!dimension.equals(s.dimension()))continue;
            substeps++;
            CollisionFrame.Body match=null;int found=0;
            for(var b:s.bodies())if(b.runtimeId()==id){found++;match=b;}
            if(found>1)return "detail=DUPLICATE_RUNTIME_ID epoch="+s.epoch()+" substeps="+substeps;
            if(match==null)return "detail=BODY_MISSING_IN_PRE epoch="+s.epoch()+" substeps="+substeps;
            if(!frame.uuid().equals(match.plotId()))return "detail=UUID_MISMATCH epoch="+s.epoch()+" effect="+frame.uuid()+" pre="+match.plotId();
            if(match.pose()==null||!match.pose().valid())return "detail=PRE_POSE_INVALID epoch="+s.epoch();
            var p=match.pose();
            double dot=e.qx()*p.qx()+e.qy()*p.qy()+e.qz()*p.qz()+e.qw()*p.qw();
            double ea=e.qx()*e.qx()+e.qy()*e.qy()+e.qz()*e.qz()+e.qw()*e.qw();
            double pa=p.qx()*p.qx()+p.qy()*p.qy()+p.qz()*p.qz()+p.qw()*p.qw();
            double agreement=dot*dot/(ea*pa);
            double angle=Math.toDegrees(2*Math.acos(Math.max(0,Math.min(1,Math.sqrt(Math.max(0,agreement))))));
            if(!Double.isFinite(dot)||!Double.isFinite(ea)||!Double.isFinite(pa)||agreement<.995*.995)
                return "detail=ROTATION_DIFFERS epoch="+s.epoch()+" substepIndex="+(substeps-1)+" agreement="+fmt(agreement)+" required>="+fmt(.995*.995)+" rotationDeltaDeg="+fmt(angle)+" limitDeg="+fmt(Math.toDegrees(2*Math.acos(.995)));
            if(!sameScale(e.scale().x(),p.scale().x())||!sameScale(e.scale().y(),p.scale().y())||!sameScale(e.scale().z(),p.scale().z()))
                return "detail=SCALE_DIFFERS epoch="+s.epoch()+" effectScale="+e.scale()+" preScale="+p.scale();
            matching++;
        }
        if(matching==0)return "detail=NO_PRE_SUBSTEP_FOR_TICK tick="+tick;
        return null;
    }
    private static String fmt(double v){return Double.isFinite(v)?String.format(java.util.Locale.ROOT,"%.6f",v):String.valueOf(v);}
    private static boolean sameScale(double a,double b) {
        return Double.isFinite(a) && Double.isFinite(b)
                && Math.abs(a-b)<=1.0e-5*Math.max(1.0,Math.max(Math.abs(a),Math.abs(b)));
    }
    /** Optional signed-grid witnesses for the existing direction preview.
     * Diagonal native vectors remain usable for F propagation but MUST NOT
     * be rounded into a supposedly exact block-deformation axis. */
    public static Map<String,DirectionEvidence> gridAxes(Result result,long tick,long preEpoch) {
        if(result==null || result.owners().isEmpty() || tick<0 || preEpoch<0)return Map.of();
        var out=new HashMap<String,DirectionEvidence>();
        for(var entry:result.owners().entrySet()) {
            Vec n=entry.getValue().inward();
            if(n==null)continue;
            double[] a={n.x(),n.y(),n.z()};
            int axis=0;
            for(int i=1;i<3;i++)if(Math.abs(a[i])>Math.abs(a[axis]))axis=i;
            if(Math.abs(a[axis])<.98)continue;
            int[] signed={0,0,0};signed[axis]=a[axis]>0?1:-1;
            out.put(entry.getKey(),new DirectionEvidence(entry.getKey(),
                    "SABLE_RAPIER_LOCAL_MANIFOLD_NORMAL",
                    "AVERAGED_EFFECT_NORMAL_AND_PRE_POSE_CORROBORATED_SUBSTEP_UNKNOWN",
                    tick,-1,preEpoch,signed[0],signed[1],signed[2]));
        }
        return Map.copyOf(out);
    }
    private static String owner(int id,NativeCollisionTelemetry.OwnerFrame frame,String dimension) {
        if(id==-1)return "WORLD:"+dimension;
        if(id<0 || frame==null)return null;
        return "PLOT:"+frame.uuid();
    }
    private static Vec world(Vec local,int id,NativeCollisionTelemetry.OwnerFrame frame) {
        if(id==-1)return local; // Sable Rapier fixed ground collider is world-aligned.
        if(frame==null || frame.pose()==null)
            throw new IllegalArgumentException("missing Sable effect frame");
        return frame.pose().toWorldNormal(local);
    }
    private static Vec local(Vec worldNormal,int id,NativeCollisionTelemetry.OwnerFrame frame) {
        if(id==-1)return worldNormal.unit();
        if(frame==null || frame.pose()==null)
            throw new IllegalArgumentException("missing Sable effect frame");
        return frame.pose().toLocalNormal(worldNormal);
    }
}

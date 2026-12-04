package com.physicaldestroydeform.collision;

import java.util.List;
import java.util.Objects;
import static com.physicaldestroydeform.collision.FrameMath.Vec;

/** Conservative first-impact / regional reimpact proof from Sable pre-solver
 * linear body velocities and corroborated effect-phase opposing normals.
 * No contact point, solver impulse, or post-solver velocity is reconstructed.
 */
public final class NativeApproachEvidence {
    private static final double MIN_CLOSING_SPEED = 0.15;
    private NativeApproachEvidence() {}

    /** A previously resting contact must not mint an independent credit just
     * because a preceding solver substep imparted closing velocity. */
    public static boolean independentlyApproaching(GameImpactCredit.Pair pair,
            List<CollisionFrame.Snapshot> snapshots,NativeEffectDirection.Result normals,long tick) {
        if(snapshots==null)return false;
        CollisionFrame.Snapshot first=null;
        var epochs=new java.util.HashSet<Long>();
        for(var frame:snapshots) {
            if(frame==null||frame.phase()!=CollisionFrame.Phase.PRE_SOLVER
                    ||frame.serverTick()!=tick||!pair.dimension().equals(frame.dimension()))continue;
            if(frame.epoch()<0||!epochs.add(frame.epoch()))return false;
            if(first==null||frame.epoch()<first.epoch())first=frame;
        }
        return first!=null&&approaching(pair,List.of(first),normals,tick)
                &&approaching(pair,snapshots,normals,tick);
    }

    /** Earliest compatible PRE sample only. Later rebound does not negate
     * an already-proven earlier approach. Caller validates capture and poses. */
    static CollisionFrame.Snapshot earliest(GameImpactCredit.Pair pair,List<CollisionFrame.Snapshot> snapshots,long tick){
        if(snapshots==null)return null;
        CollisionFrame.Snapshot first=null;var epochs=new java.util.HashSet<Long>();
        for(var f:snapshots){
            if(f==null||f.phase()!=CollisionFrame.Phase.PRE_SOLVER||f.serverTick()!=tick||!pair.dimension().equals(f.dimension()))continue;
            if(!f.containerAvailable()||f.epoch()<0||!epochs.add(f.epoch()))return null;
            if(first==null||f.epoch()<first.epoch())first=f;
        }
        return first;
    }
    static double earliestClosing(GameImpactCredit.Pair pair,List<CollisionFrame.Snapshot> snapshots,
                                   NativeEffectDirection.Result normal,long tick){
        var f=earliest(pair,snapshots,tick);
        if(f==null||normal==null||normal.owners().size()!=2)return Double.NaN;
        var a=body(f,pair.a().stableKey());var b=body(f,pair.b().stableKey());
        if(a==INVALID||b==INVALID)return Double.NaN;
        try{
            Vec n=normal.forOwner(pair.a().stableKey()).inward();if(n==null)return Double.NaN;
            Vec world=a==null?n:a.pose().toWorldNormal(n);
            Vec va=a==null?new Vec(0,0,0):a.linearRaw(),vb=b==null?new Vec(0,0,0):b.linearRaw();
            double closing=-va.minus(vb).dot(world);
            return Double.isFinite(closing)?closing:Double.NaN;
        }catch(RuntimeException invalid){return Double.NaN;}
    }
    static boolean regionApproach(double closing){return Double.isFinite(closing)&&closing>=MIN_CLOSING_SPEED;}
    static double minClosingSpeed(){return MIN_CLOSING_SPEED;}

    /** rootFix-rogFix DIAGNOSTIC ONLY. Recomputes {@link #earliestClosing} and says
     * why it failed or how close it came. {@code pointClosing} adds ω×r at the
     * record's owner-local contact point under the existing FrameMath.contactVelocity
     * convention (angular treated as world-frame, centre = PRE pose position). That
     * convention is UNVERIFIED and is never used for authority. */
    record ClosingDetail(String cause,double closing,double pointClosing,Vec va,Vec vb,Vec worldNormal,
                         long preEpoch,int preFramesForTick) {
        String bucket(){return closingBucket(cause,closing);}
    }
    static String closingBucket(String cause,double closing){
        if(!"OK".equals(cause))return cause;
        if(!Double.isFinite(closing))return "NONFINITE";
        if(closing>=MIN_CLOSING_SPEED)return "APPROACHING";
        if(closing<=-MIN_CLOSING_SPEED)return "SEPARATING";
        if(closing<0)return "RECEDING_SLOW";
        if(closing<0.05)return "RESTING_0_TO_0.05";
        return "SLOW_0.05_TO_0.15";
    }
    static ClosingDetail diagnose(GameImpactCredit.Pair pair,List<CollisionFrame.Snapshot> snapshots,
                                  NativeEffectDirection.Result normal,long tick,
                                  com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact record){
        int forTick=0;boolean container=true,duplicate=false;CollisionFrame.Snapshot first=null;var epochs=new java.util.HashSet<Long>();
        if(snapshots!=null)for(var f:snapshots){
            if(f==null||f.phase()!=CollisionFrame.Phase.PRE_SOLVER||f.serverTick()!=tick||!pair.dimension().equals(f.dimension()))continue;
            forTick++;
            if(!f.containerAvailable())container=false;
            if(f.epoch()<0||!epochs.add(f.epoch()))duplicate=true;
            if(first==null||f.epoch()<first.epoch())first=f;
        }
        if(forTick==0)return new ClosingDetail("NO_PRE_FRAME_FOR_TICK",Double.NaN,Double.NaN,null,null,null,-1,0);
        if(!container)return new ClosingDetail("PRE_CONTAINER_UNAVAILABLE",Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
        if(duplicate)return new ClosingDetail("PRE_EPOCH_DUPLICATE_OR_NEGATIVE",Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
        if(normal==null||normal.owners().size()!=2)return new ClosingDetail("NORMAL_UNVERIFIED",Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
        var a=body(first,pair.a().stableKey());var b=body(first,pair.b().stableKey());
        if(a==INVALID)return new ClosingDetail("PRE_BODY_A_"+bodyProblem(first,pair.a().stableKey()),Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
        if(b==INVALID)return new ClosingDetail("PRE_BODY_B_"+bodyProblem(first,pair.b().stableKey()),Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
        try{
            Vec n=normal.forOwner(pair.a().stableKey()).inward();
            if(n==null)return new ClosingDetail("NORMAL_A_MISSING",Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
            Vec world=a==null?n:a.pose().toWorldNormal(n);
            Vec va=a==null?new Vec(0,0,0):a.linearRaw(),vb=b==null?new Vec(0,0,0):b.linearRaw();
            double closing=-va.minus(vb).dot(world);
            double point=Double.NaN;
            if(record!=null){
                try{
                    Vec pa=pointVelocity(a,record,pair.a().stableKey(),pair.dimension()),pb=pointVelocity(b,record,pair.b().stableKey(),pair.dimension());
                    if(pa!=null&&pb!=null)point=-pa.minus(pb).dot(world);
                }catch(RuntimeException ignored){point=Double.NaN;}
            }
            return new ClosingDetail(Double.isFinite(closing)?"OK":"NONFINITE",closing,point,va,vb,world,first.epoch(),forTick);
        }catch(RuntimeException invalid){
            return new ClosingDetail("EXCEPTION_"+invalid.getClass().getSimpleName(),Double.NaN,Double.NaN,null,null,null,first.epoch(),forTick);
        }
    }
    private static String bodyProblem(CollisionFrame.Snapshot frame,String owner){
        if(!owner.startsWith("PLOT:"))return "UNSUPPORTED_OWNER";
        int found=0;boolean valid=true;
        for(var b:frame.bodies())if(("PLOT:"+b.plotId()).equals(owner)){found++;valid&=b.valid();}
        return found==0?"MISSING":found>1?"DUPLICATE":!valid?"INVALID_STATE":"UNKNOWN";
    }
    /** World is static (zero). Plot: v + ω×(p − position) at the record's owner-local point. */
    private static Vec pointVelocity(CollisionFrame.Body body,
            com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact record,String owner,String dimension){
        if(body==null)return new Vec(0,0,0);
        int side=SableConsumerTargets.sourceSide(owner,record,dimension);
        if(side==0)return null;
        Vec local=SableConsumerTargets.candidate(record,side==1);
        if(local==null)return null;
        return FrameMath.contactVelocity(body.linearRaw(),body.angularRaw(),body.pose().toWorldPoint(local),body.pose().position());
    }

    public static boolean approaching(GameImpactCredit.Pair pair,
                                      List<CollisionFrame.Snapshot> snapshots,
                                      NativeEffectDirection.Result normals,long tick) {
        Objects.requireNonNull(pair);
        if(snapshots==null||normals==null||normals.owners().size()!=2)return false;
        int observed=0;
        boolean closingObserved=false;
        for(var frame:snapshots) {
            if(frame==null||frame.phase()!=CollisionFrame.Phase.PRE_SOLVER
                    ||frame.serverTick()!=tick||!pair.dimension().equals(frame.dimension()))continue;
            if(!frame.containerAvailable())return false;
            var a=body(frame,pair.a().stableKey());
            var b=body(frame,pair.b().stableKey());
            if(a==INVALID||b==INVALID)return false;
            try {
                Vec n=normals.forOwner(pair.a().stableKey()).inward();
                if(n==null||!n.finite())return false;
                Vec worldNormal=a==null?n.unit():a.pose().toWorldNormal(n);
                Vec va=a==null?new Vec(0,0,0):a.linearRaw();
                Vec vb=b==null?new Vec(0,0,0):b.linearRaw();
                if(va==null||vb==null||!va.finite()||!vb.finite())return false;
                double closing=-(va.minus(vb)).dot(worldNormal);
                if(!Double.isFinite(closing) || closing<=-MIN_CLOSING_SPEED)return false;
                // Solver substeps may stop after impact: a subsequent stationary
                // pre-frame is not evidence that the earlier closing motion was false.
                if(closing>=MIN_CLOSING_SPEED)closingObserved=true;
                observed++;
            }catch(RuntimeException invalid){return false;}
        }
        return observed>0 && closingObserved;
    }
    // Distinguish the legitimate static World body (null) from invalid ownership.
    private static final CollisionFrame.Body INVALID=new CollisionFrame.Body(
            null,0,0,0,0,null,null,null,null,false);
    private static CollisionFrame.Body body(CollisionFrame.Snapshot frame,String owner) {
        if(owner.equals("WORLD:"+frame.dimension()))return null;
        if(!owner.startsWith("PLOT:"))return INVALID;
        CollisionFrame.Body found=null;
        for(var b:frame.bodies())if(("PLOT:"+b.plotId()).equals(owner)) {
            if(found!=null||!b.valid())return INVALID;
            found=b;
        }
        return found==null?INVALID:found;
    }
}

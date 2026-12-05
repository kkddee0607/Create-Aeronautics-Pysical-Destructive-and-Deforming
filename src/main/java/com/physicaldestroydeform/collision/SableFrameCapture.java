package com.physicaldestroydeform.collision;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import com.physicaldestroydeform.diagnostics.RogTrace;
import com.physicaldestroydeform.diagnostics.LogSelection;
import com.physicaldestroydeform.diagnostics.DiagnosticMode;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import org.joml.Vector3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.Collections;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.atomic.AtomicLong;

import static com.physicaldestroydeform.collision.CollisionFrame.*;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Sable 2.0.6 bridge. No mutable world access or engine mutation from callbacks. */
public final class SableFrameCapture {
    private static final Map<SubLevelPhysicsSystem,Snapshot> ACTIVE=new ConcurrentHashMap<>();
    // POST snapshots have no production consumer. Never keep a snapshot (and its
    // server/level stamp) reachable from a process-global map after the callback.
    private static final Map<SubLevelPhysicsSystem,Boolean> LAST_POST=Collections.synchronizedMap(new WeakHashMap<>());
    // All pre-solver substeps for each server tick. Native post-tick effect
    // records do not identify their originating substep; do not guess one.
    private static final int PRE_HISTORY_LIMIT = 4096;
    private static final ArrayBlockingQueue<Snapshot> PRE_HISTORY = new ArrayBlockingQueue<>(PRE_HISTORY_LIMIT);
    private static final LongAdder HISTORY_DROPPED = new LongAdder();
    private static final AtomicLong EPOCH=new AtomicLong();
    private static final LongAdder PRE=new LongAdder(),POST=new LongAdder(),CANDIDATE=new LongAdder(),
            REJECTED=new LongAdder(),NO_EPOCH=new LongAdder(),BODY_ERRORS=new LongAdder(),
            STEP_ERRORS=new LongAdder(), POST_WITHOUT_PRE=new LongAdder();
    private SableFrameCapture() {}
    private static Vec copy(Vector3dc v) { return v==null?null:new Vec(v.x(),v.y(),v.z()); }

    private static Snapshot capture(SubLevelPhysicsSystem system,long epoch,Phase phase) {
        var level=system.getLevel();
        var stamp=ContactBatchStamp.capture(level);
        ServerSubLevelContainer container=SubLevelContainer.getContainer(level);
        var bodies=new ArrayList<Body>();
        CollisionFrame.PhysicsClock clock=CollisionFrame.PhysicsClock.UNKNOWN;
        if(phase==Phase.PRE_SOLVER)try {
            int count=system.getConfig().substepsPerTick;
            double partial=system.getPartialPhysicsTick();
            double scaled=partial*count;
            if(count>0 && count<=1024 && Double.isFinite(scaled)
                    && Math.abs(scaled-Math.rint(scaled))<1e-7) {
                clock=new CollisionFrame.PhysicsClock((int)Math.rint(scaled)-1,count,0.05/count);
            }
        } catch(RuntimeException|LinkageError unavailable) { /* preserve UNKNOWN; never disturb the physics tick */ }
        long shapeRevision=RootFix3ShapeRevision.current();
        if(container!=null)for(ServerSubLevel sub:container.getAllSubLevels()) {
            if(sub==null||sub.isRemoved())continue;
            try {
                var plot=sub.getPlot();
                var min=plot.getChunkMin();
                var max=plot.getChunkMax();
                var pose=sub.logicalPose();
                Quaterniondc q=pose.orientation();
                Pose copiedPose=new Pose(copy(pose.position()),copy(pose.rotationPoint()),
                        copy(pose.scale()),q.x(),q.y(),q.z(),q.w());
                RigidBodyHandle handle=system.getPhysicsHandle(sub);
                boolean valid=handle!=null && handle.isValid();
                Vec lin=valid?copy(handle.getLinearVelocity(new Vector3d())):null;
                Vec ang=valid?copy(handle.getAngularVelocity(new Vector3d())):null;
                var mass=sub.getMassTracker();
                Vec center=mass==null?null:copy(mass.getCenterOfMass());
                bodies.add(new Body(sub.getUniqueId(),Math.multiplyExact(min.x,16),
                        Math.addExact(Math.multiplyExact(max.x,16),15),Math.multiplyExact(min.z,16),
                        Math.addExact(Math.multiplyExact(max.z,16),15),copiedPose,lin,ang,center,valid,
                        valid && mass!=null ? SableMassAdapter.snapshot(mass,copiedPose,lin,ang) : null,
                        sub.getRuntimeId()));
            }catch(RuntimeException broken) {
                BODY_ERRORS.increment();
                // Malformed bodies are not silently mapped to a world block. See per-step validity gate.
                return new Snapshot(epoch,stamp.sourceGameTick(),stamp.dimension(),phase,bodies,false,stamp,clock,shapeRevision);
            }
        }
        return new Snapshot(epoch,stamp.sourceGameTick(),stamp.dimension(),phase,bodies,container!=null,stamp,clock,shapeRevision);
    }
    /** Event is emitted by Sable after prePhysicsTick, before solver physicsTick. */
    public static void onPre(SubLevelPhysicsSystem system) {
        long epoch=EPOCH.incrementAndGet();
        try {
            Snapshot before=capture(system,epoch,Phase.PRE_SOLVER);
            ACTIVE.put(system,before);
            if (!PRE_HISTORY.offer(before)) HISTORY_DROPPED.increment();
            PRE.increment();
        } catch (RuntimeException unsafe) {
            ACTIVE.remove(system);
            STEP_ERRORS.increment();
        }
    }
    /** PRE_INPUT remains the original authority. PRE_STEP is sampled solely to
     * investigate queued-force timing; legacy effects have no substep tag. */
    // stabilizerFix §43.5: bounded PRE_INPUT vs PRE_STEP evidence (every 256th solver step).
    private static final java.util.concurrent.atomic.AtomicLong PRE_STEP_CALLS=new java.util.concurrent.atomic.AtomicLong(),
            PRE_STEP_BODIES=new java.util.concurrent.atomic.AtomicLong(),PRE_STEP_SAME_POSE=new java.util.concurrent.atomic.AtomicLong(),
            PRE_STEP_VELOCITY_CHANGED=new java.util.concurrent.atomic.AtomicLong(),PRE_STEP_POSE_CHANGED=new java.util.concurrent.atomic.AtomicLong();
    static final int PRE_STEP_SAMPLE_EVERY=256;
    public static String preStepSummary(){
        return "sampledBodies="+PRE_STEP_BODIES.get()+" samePose="+PRE_STEP_SAME_POSE.get()+" poseChanged="+PRE_STEP_POSE_CHANGED.get()
                +" velocityChangedByQueuedForces="+PRE_STEP_VELOCITY_CHANGED.get()+" preStepAuthority=NONE";
    }
    private static void samplePreStep(SubLevelPhysicsSystem system){
        if(!StabilizerSettings.current().evaluates())return;
        if(PRE_STEP_CALLS.incrementAndGet()%PRE_STEP_SAMPLE_EVERY!=0)return;
        try{
            var old=ACTIVE.get(system);if(old==null)return;
            var step=capture(system,old.epoch(),Phase.PRE_STEP);
            var prior=new java.util.HashMap<java.util.UUID,Body>();for(var body:old.bodies())prior.put(body.plotId(),body);
            for(var body:step.bodies()){
                var c=StabilizerMotion.comparePreStep(prior.get(body.plotId()),body);
                if(!c.usable())continue;
                PRE_STEP_BODIES.incrementAndGet();
                (c.samePose()?PRE_STEP_SAME_POSE:PRE_STEP_POSE_CHANGED).incrementAndGet();
                if(c.linearDelta()>0||c.angularDelta()>0)PRE_STEP_VELOCITY_CHANGED.incrementAndGet();
            }
        }catch(RuntimeException|LinkageError ignored){/* diagnostic only */}
    }
    public static void onPreStep(SubLevelPhysicsSystem system){
        samplePreStep(system);
        if(!LogSelection.enabled(LogSelection.Channel.NATIVE)||!DiagnosticMode.debug())return;
        try{
            var old=ACTIVE.get(system);if(old==null)return;
            if(!RogTrace.periodic(RogTrace.Stage.R01,"PRE_STEP_TIMING"))return;
            var step=capture(system,old.epoch(),Phase.PRE_STEP);
            var prior=new java.util.HashMap<java.util.UUID,Body>();for(var body:old.bodies())prior.put(body.plotId(),body);
            int compared=0;double linear=0,angular=0;
            for(var body:step.bodies()){
                var previous=prior.get(body.plotId());if(previous==null||!previous.valid()||!body.valid()||previous.runtimeId()!=body.runtimeId())continue;
                double l=body.linearRaw().minus(previous.linearRaw()).squareLength();double a=body.angularRaw().minus(previous.angularRaw()).squareLength();
                if(!Double.isFinite(l)||!Double.isFinite(a))continue;
                compared++;linear=Math.max(linear,Math.sqrt(l));angular=Math.max(angular,Math.sqrt(a));
            }
            RogTrace.detail(RogTrace.Stage.R01,"PRE_STEP_TIMING","dimension={} sourceTick={} epoch={} preInputBodies={} preStepBodies={} compared={} maxLinearDeltaRaw={} maxAngularDeltaRaw={} sameCapture={} legacyEffectSubstep=UNKNOWN authority=NONE",step.dimension(),step.serverTick(),step.epoch(),old.bodies().size(),step.bodies().size(),compared,linear,angular,old.runtimeStamp().sameCapture(step.runtimeStamp()));
        }catch(RuntimeException|LinkageError ignored){/* diagnostic only */}
    }
    /** Independent post snapshot is explicitly labelled; never used to reconstruct pre-impact speed. */
    public static void onPost(SubLevelPhysicsSystem system) {
        Snapshot previous=ACTIVE.remove(system);
        if(previous==null) POST_WITHOUT_PRE.increment();
        long epoch=previous==null?EPOCH.incrementAndGet():previous.epoch();
        try {
            // PRE is authoritative. Keep full POST audit available on demand,
            // but do not walk every Plot twice per substep in normal mode.
            if(com.physicaldestroydeform.diagnostics.LogSelection.enabled(com.physicaldestroydeform.diagnostics.LogSelection.Channel.NATIVE)&&com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())capture(system,epoch,Phase.POST_SOLVER);
            LAST_POST.put(system,Boolean.TRUE);
            POST.increment();
        } catch (RuntimeException unsafe) {
            LAST_POST.remove(system);
            STEP_ERRORS.increment();
        }
    }
    /** Called inside the existing observer, after original Sable callback returned. */
    public static Evidence observe(int x,int y,int z,boolean hasOther,int ox,int oy,int oz,
                                   double px,double py,double pz,double signedVelocity) {
        SubLevelPhysicsSystem system;
        try {system=SubLevelPhysicsSystem.getCurrentlySteppingSystem();}
        catch(IllegalStateException notStepping) {
            NO_EPOCH.increment();return Evidence.invalid("SABLE_NOT_STEPPING");
        }
        if(system==null) {
            NO_EPOCH.increment();return Evidence.invalid("SABLE_SYSTEM_NULL");
        }
        Snapshot snapshot=ACTIVE.get(system);
        if(snapshot==null || snapshot.phase()!=Phase.PRE_SOLVER) {
            NO_EPOCH.increment();return Evidence.invalid("NO_PRE_SOLVER_SNAPSHOT");
        }
        Evidence result=snapshot.observe(x,y,z,hasOther,ox,oy,oz,px,py,pz,signedVelocity);
        (result.quality()==Quality.INVALID?REJECTED:CANDIDATE).increment();
        return result;
    }
    public static String summary() {
        return "pre="+PRE.sum()+" post="+POST.sum()+" candidates="+CANDIDATE.sum()+
                " rejected="+REJECTED.sum()+" noEpoch="+NO_EPOCH.sum()+
                " bodyErrors="+BODY_ERRORS.sum()+" stepErrors="+STEP_ERRORS.sum()+
                " postWithoutPre="+POST_WITHOUT_PRE.sum()+" activeFrames="+ACTIVE.size()+
                " lastPostFrames="+LAST_POST.size()+" preHistoryDropped="+HISTORY_DROPPED.sum()+
                " postAudit="+(com.physicaldestroydeform.diagnostics.DiagnosticMode.debug()?"FULL":"COUNTER_ONLY");
    }
    /** Dropped snapshots make owner mapping incomplete; zero credit rather than guessing. */
    public static long preHistoryDropped() { return HISTORY_DROPPED.sum(); }
    /** Consume once, after Sable's postPhysicsTicks/clearCollisions. */
    public static List<Snapshot> drainPreHistory() {
        var frames=new ArrayList<Snapshot>();
        Snapshot frame;
        while((frame=PRE_HISTORY.poll())!=null)frames.add(frame);
        return frames;
    }
    /** Called only after this server tick's physics; failed/interrupted PRE entries
     * must never retain an old world or authorize a future callback. */
    public static void releaseEndedFrames(Object server,long tick){
        ACTIVE.entrySet().removeIf(e->endedFrame(e.getValue().runtimeStamp(),server,tick));
    }
    static boolean endedFrame(ContactBatchStamp stamp,Object server,long tick){
        return !stamp.known()||stamp.serverIdentity()!=server||stamp.captureServerTick()<=tick;
    }
    public static void clear() {ACTIVE.clear();LAST_POST.clear();PRE_HISTORY.clear();}
}

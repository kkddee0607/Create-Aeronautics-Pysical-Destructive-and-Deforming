package com.physicaldestroydeform.collision;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Immutable measurements around the actual solver invocation, after queued forces.
 * No live engine handle crosses the callback boundary. Missing data is not zero motion. */
public final class MomentumStepCapture {
    private MomentumStepCapture() {}
    public record Body(UUID uuid,int runtimeId,Pose pose,Vec localCenter,ImpactMath.Tensor localInertia,
                       MomentumImpactSolver.State state,ImpactMath.Body inverseBody) {
        public String owner(){return "PLOT:"+uuid;}
        public boolean sameBody(Body other){return other!=null&&uuid.equals(other.uuid)&&runtimeId==other.runtimeId
                &&pose.scale().equals(other.pose.scale())&&pose.rotationPoint().equals(other.pose.rotationPoint())&&state.mass()==other.state.mass()&&localCenter.equals(other.localCenter)&&localInertia.equals(other.localInertia);}
    }
    public record Frame(ContactBatchStamp stamp,long step,double dt,Map<Integer,Body> bodies,boolean complete,long shapeRevision,Vec gravity,Map<UUID,ImpulseObserver.Change> prior) {
        public Frame {bodies=Map.copyOf(bodies);prior=Map.copyOf(prior);}
    }
    public record Interval(Frame pre,Frame post,Map<UUID,ImpulseObserver.Change> external) {}
    private static final int MAX_BODIES=4096, MAX_INTERVALS=512;
    private static final Vec ZERO=new Vec(0,0,0);
    private static final ArrayBlockingQueue<Interval> QUEUE=new ArrayBlockingQueue<>(MAX_INTERVALS);
    private static final AtomicLong SEQUENCE=new AtomicLong(),DROPPED=new AtomicLong(),ERRORS=new AtomicLong();
    private static Vec copy(Vector3dc v){return new Vec(v.x(),v.y(),v.z());}
    public static Frame before(SubLevelPhysicsSystem system,PhysicsPipeline pipeline,double dt){
        var frame=capture(system,pipeline,SEQUENCE.incrementAndGet(),dt);
        ImpulseObserver.begin(pipeline);return frame;
    }
    public static void after(SubLevelPhysicsSystem system,PhysicsPipeline pipeline,Frame pre){
        var external=ImpulseObserver.end();
        if(pre==null){DROPPED.incrementAndGet();return;}
        Frame post=capture(system,pipeline,pre.step(),pre.dt());
        if(post==null||!QUEUE.offer(new Interval(pre,post,external)))DROPPED.incrementAndGet();
    }
    private static Frame capture(SubLevelPhysicsSystem system,PhysicsPipeline pipeline,long step,double dt){
        try {
            var level=system.getLevel();var stamp=ContactBatchStamp.capture(level);
            ServerSubLevelContainer container=SubLevelContainer.getContainer(level);
            if(container==null||!stamp.known()||!Double.isFinite(dt)||dt<=0)return null;
            var bodies=new TreeMap<Integer,Body>();boolean complete=true;int scanned=0;
            for(ServerSubLevel sub:container.getAllSubLevels()){
                if(sub==null||sub.isRemoved())continue;
                if(++scanned>MAX_BODIES){complete=false;break;}
                try{
                    var handle=system.getPhysicsHandle(sub);var mass=sub.getMassTracker();
                    if(handle==null||!handle.isValid()||mass==null||mass.isInvalid()||sub.getUniqueId()==null){complete=false;continue;}
                    // At POST the ordinary logicalPose is not yet updated. Seed the scratch pose
                    // with its local origin/scale, then read current Native pose into the scratch.
                    var p=pipeline.readPose(sub,new Pose3d(sub.logicalPose()));
                    var q=p.orientation();var pose=new Pose(copy(p.position()),copy(p.rotationPoint()),copy(p.scale()),q.x(),q.y(),q.z(),q.w());
                    var linear=copy(handle.getLinearVelocity(new Vector3d()));var angular=copy(handle.getAngularVelocity(new Vector3d()));
                    var inverse=SableMassAdapter.snapshot(mass,pose,linear,angular);
                    if(inverse==null){complete=false;continue;}
                    var m=mass.getInertiaTensor();
                    var local=new ImpactMath.Tensor(m.m00(),m.m10(),m.m20(),m.m01(),m.m11(),m.m21(),m.m02(),m.m12(),m.m22());
                    var inertia=local.rotate(pose.toWorldVector(new Vec(1,0,0)),pose.toWorldVector(new Vec(0,1,0)),pose.toWorldVector(new Vec(0,0,1)));
                    var state=new MomentumImpactSolver.State(mass.getMass(),inverse.centerWorld(),linear,angular,inertia);
                    var body=new Body(sub.getUniqueId(),sub.getRuntimeId(),pose,copy(mass.getCenterOfMass()),local,state,inverse);
                    if(body.runtimeId()<0||bodies.putIfAbsent(body.runtimeId(),body)!=null)complete=false;
                }catch(RuntimeException|LinkageError invalid){complete=false;ERRORS.incrementAndGet();}
            }
            return new Frame(stamp,step,dt,bodies,complete,ShapeRevision.current(),copy(dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData.getGravity(level)),ImpulseObserver.before(pipeline));
        }catch(RuntimeException|LinkageError failure){ERRORS.incrementAndGet();return null;}
    }
    public static List<Interval> drain(){var result=new ArrayList<Interval>();QUEUE.drainTo(result);return List.copyOf(result);}
    public static long dropped(){return DROPPED.get();}
    public static long errors(){return ERRORS.get();}
    public static String summary(){return "steps="+SEQUENCE.get()+" dropped="+DROPPED.get()+" errors="+ERRORS.get();}
    public static void clear(){ImpulseObserver.reset();QUEUE.clear();SEQUENCE.set(0);DROPPED.set(0);ERRORS.set(0);}
}

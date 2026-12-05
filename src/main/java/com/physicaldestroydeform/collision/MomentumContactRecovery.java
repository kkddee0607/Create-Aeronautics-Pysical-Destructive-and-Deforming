package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.OwnerFrame;
import com.physicaldestroydeform.diagnostics.RawObservation;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.AABB;
import java.util.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.MomentumStepCapture.*;

/** Bounded, read-only contact-location recovery. A reconstructed record has zero
 * native scalar and a negative poll number. It supplies geometry, never an impulse.
 * Sampled pose interpolation is approximate; a missed fast impact remains unknown. */
final class MomentumContactRecovery {
    static final int MAX_CELLS=4096,MAX_SAT=8192,MAX_WITNESSES=256,MAX_WORK=32768;
    private static final Vec ZERO=new Vec(0,0,0);
    private static final Pose WORLD=new Pose(ZERO,ZERO,new Vec(1,1,1),0,0,0,1);
    record Result(List<Contact> records,boolean exhausted,int cells,int sat){Result{records=List.copyOf(records);}}
    private record Bounds(int x,int y,int z,int X,int Y,int Z){
        boolean contains(BlockPos p){return p.getX()>=x&&p.getX()<=X&&p.getY()>=y&&p.getY()<=Y&&p.getZ()>=z&&p.getZ()<=Z;}
    }
    private record BoxKey(String owner,BlockPos pos){}
    private record Key(int a,int b,BlockPos pa,BlockPos pb,Vec na,Vec nb){}
    private final Frame pre,post;private final Map<Integer,Body> bodies;
    private final OwnerResolver.NativeAuditBatch audit;
    private final Map<Integer,Bounds> bounds=new TreeMap<>();
    private final Map<BoxKey,List<AABB>> cache=new HashMap<>();
    private record CellPair(int a,int b,BlockPos pa,BlockPos pb){}
    private final Set<CellPair> checkedPairs=new HashSet<>();
    private final Set<Key> seen=new HashSet<>();private final List<Contact> result=new ArrayList<>();
    private int cells,sat,work;private boolean exhausted;
    private MomentumContactRecovery(MinecraftServer server,Frame pre,Frame post,Map<Integer,Body> bodies){
        this.pre=pre;this.post=post;this.bodies=bodies;String dim=pre.stamp().dimension();audit=new OwnerResolver.NativeAuditBatch(server,dim);
        for(var level:server.getAllLevels())if(level.dimension().location().toString().equals(dim)){
            var container=SubLevelContainer.getContainer(level);if(container==null)break;
            for(var b:bodies.values()){
                var raw=container.getSubLevel(b.uuid());if(!(raw instanceof ServerSubLevel sub)||sub.isRemoved()||sub.getRuntimeId()!=b.runtimeId())continue;
                var box=sub.getPlot().getBoundingBox();if(box!=null&&box.minX()<=box.maxX()&&box.minY()<=box.maxY()&&box.minZ()<=box.maxZ())bounds.put(b.runtimeId(),new Bounds(box.minX(),box.minY(),box.minZ(),box.maxX(),box.maxY(),box.maxZ()));
            }break;
        }
    }
    static Result recover(MinecraftServer server,Frame pre,Frame post,Map<Integer,Body> bodies,List<RawObservation> callbacks,Set<Integer> scan){
        var r=new MomentumContactRecovery(server,pre,post,bodies);
        // The callback identifies two stored voxel positions, but the raw velocity,
        // position hypothesis and response are not treated as measured impulse.
        for(var c:callbacks){
            if(r.limit())break;var e=c.frameEvidence();
            if(c.removeCollision()||e==null||e.hit()==null||e.other()==null||e.serverTick()!=pre.stamp().sourceGameTick()||!pre.stamp().dimension().equals(e.dimension()))continue;
            int a=r.id(e.hit()),b=r.id(e.other());if(a==Integer.MIN_VALUE||b==Integer.MIN_VALUE||a==b)continue;
            r.checkPair(a,new BlockPos(e.hit().x(),e.hit().y(),e.hit().z()),b,new BlockPos(e.other().x(),e.other().y(),e.other().z()));
        }
        for(int a:new TreeSet<>(scan)){if(r.limit())break;r.scan(a);}
        return new Result(r.result,r.exhausted,r.cells,r.sat);
    }
    private int id(CollisionFrame.BlockTarget target){
        if(!target.valid())return Integer.MIN_VALUE;
        if(target.space()==CollisionFrame.Space.STATIC_WORLD)return -1;
        for(Body b:bodies.values())if(b.uuid().equals(target.stablePlotId()))return b.runtimeId();return Integer.MIN_VALUE;
    }
    private String owner(int id){return id==-1?"WORLD:"+pre.stamp().dimension():bodies.get(id).owner();}
    private boolean limit(){if(work>=MAX_WORK||cells>=MAX_CELLS||sat>=MAX_SAT||result.size()>=MAX_WITNESSES){exhausted=true;return true;}return false;}
    private List<AABB> boxes(int id,BlockPos p){
        var key=new BoxKey(owner(id),p);var existing=cache.get(key);if(existing!=null)return existing;
        if(limit())return List.of();cells++;
        if(ShapeRevision.changedSince(pre.stamp().dimension(),p.getX(),p.getY(),p.getZ(),pre.shapeRevision()))return List.of();
        var checked=audit.inspectCell(owner(id),p).result();var found=checked.verified()?audit.boxes(owner(id),p):List.<AABB>of();
        cache.put(key,found);return found;
    }
    private static double dot(Pose a,Pose b){return a.qx()*b.qx()+a.qy()*b.qy()+a.qz()*b.qz()+a.qw()*b.qw();}
    static Pose interpolate(Pose a,Pose b,double t){
        double s=dot(a,b)<0?-1:1,u=1-t;
        return new Pose(a.position().times(u).plus(b.position().times(t)),a.rotationPoint(),a.scale(),a.qx()*u+b.qx()*s*t,a.qy()*u+b.qy()*s*t,a.qz()*u+b.qz()*s*t,a.qw()*u+b.qw()*s*t);
    }
    private Pose pose(int id,double t){return id==-1?WORLD:interpolate(bodies.get(id).pose(),post.bodies().get(id).pose(),t);}
    private static Vec lo(BlockPos p,AABB b){return new Vec(p.getX()+b.minX,p.getY()+b.minY,p.getZ()+b.minZ);}
    private static Vec hi(BlockPos p,AABB b){return new Vec(p.getX()+b.maxX,p.getY()+b.maxY,p.getZ()+b.maxZ);}
    private static ContactGeometryProof.OrientedBox placed(BlockPos p,AABB b,Pose pose){return ContactGeometryProof.OrientedBox.of(lo(p,b),hi(p,b),pose);}
    /** Center of the supporting face/edge/vertex. The two support points must
     * remain close, so a broad-phase overlap is never sufficient to pay a cell. */
    static Vec support(ContactGeometryProof.OrientedBox b,Vec outward){
        double max=b.corners().stream().mapToDouble(v->v.dot(outward)).max().orElseThrow();Vec sum=ZERO;int count=0;
        for(Vec v:b.corners())if(max-v.dot(outward)<=1e-6){sum=sum.plus(v);count++;}return sum.times(1d/count);
    }
    private void checkPair(int a,BlockPos pa,int b,BlockPos pb){
        if(a==-1&&b==-1||a==b||limit())return;
        work++;
        if(a>b){int tmp=a;a=b;b=tmp;BlockPos p=pa;pa=pb;pb=p;}
        if(!checkedPairs.add(new CellPair(a,b,pa,pb)))return;
        for(AABB x:boxes(a,pa))for(AABB y:boxes(b,pb))for(double t:new double[]{0,.25,.5,.75,1}){
            if(limit())return;sat++;
            Pose ap=pose(a,t),bp=pose(b,t);var A=placed(pa,x,ap);var B=placed(pb,y,bp);
            if(ContactGeometryProof.broadPhase(List.of(A),List.of(B))>SableConsumerTargets.EPSILON)continue;
            var hit=ContactGeometryProof.testSeparatingAxes(A,B);
            if(hit.status()==ContactGeometryProof.Status.UNKNOWN||hit.axis()==null||hit.bound()>SableConsumerTargets.EPSILON)continue;
            Vec n=hit.axis();if(B.center().minus(A.center()).dot(n)<0)n=n.times(-1);
            Vec wa=support(A,n),wb=support(B,n.times(-1));
            if(wa.minus(wb).squareLength()>MomentumContactMath.WITNESS_TOLERANCE*MomentumContactMath.WITNESS_TOLERANCE)continue;
            Vec na=ap.toLocalNormal(n),nb=bp.toLocalNormal(n.times(-1));
            if(!seen.add(new Key(a,b,pa,pb,na,nb)))continue;
            Vec la=ap.toLocalPoint(wa).minus(ap.rotationPoint()),lb=bp.toLocalPoint(wb).minus(bp.rotationPoint());
            result.add(new Contact(a,b,0,na.x(),na.y(),na.z(),nb.x(),nb.y(),nb.z(),la.x(),la.y(),la.z(),lb.x(),lb.y(),lb.z(),pre.stamp().dimension(),pre.stamp().sourceGameTick(),a<0?null:new OwnerFrame(bodies.get(a).uuid(),ap),b<0?null:new OwnerFrame(bodies.get(b).uuid(),bp),false,pre.stamp(),-pre.step()));
            break;
        }
    }
    private static Bounds localBounds(ContactGeometryProof.OrientedBox a,Pose target){
        double x=Double.POSITIVE_INFINITY,y=x,z=x,X=Double.NEGATIVE_INFINITY,Y=X,Z=X;
        for(Vec world:a.corners()){Vec p=target.toLocalPoint(world);x=Math.min(x,p.x());y=Math.min(y,p.y());z=Math.min(z,p.z());X=Math.max(X,p.x());Y=Math.max(Y,p.y());Z=Math.max(Z,p.z());}
        if(x<Integer.MIN_VALUE+2||y<Integer.MIN_VALUE+2||z<Integer.MIN_VALUE+2||X>Integer.MAX_VALUE-2||Y>Integer.MAX_VALUE-2||Z>Integer.MAX_VALUE-2)return null;
        return new Bounds((int)Math.floor(x-.04),(int)Math.floor(y-.04),(int)Math.floor(z-.04),(int)Math.floor(X+.04),(int)Math.floor(Y+.04),(int)Math.floor(Z+.04));
    }
    private void scan(int id){
        Bounds area=bounds.get(id);if(area==null)return;
        // Bounded volume: no global World scan and no forced chunk loading.
        List<Integer> others=new ArrayList<>(bounds.keySet());others.remove(Integer.valueOf(id));others.add(-1);
        long scanned=0;
        for(long x=area.x();x<=area.X();x++)for(long y=area.y();y<=area.Y();y++)for(long z=area.z();z<=area.Z();z++){
            if(++scanned>MAX_CELLS||limit()){exhausted=true;return;}var p=new BlockPos((int)x,(int)y,(int)z);
            for(AABB box:boxes(id,p))for(int other:others)for(double t:new double[]{0,.5,1}){
                if(limit())return;work++;
                Bounds q=localBounds(placed(p,box,pose(id,t)),pose(other,t));if(q==null)continue;
                Bounds b=bounds.get(other);
                if(b!=null){q=new Bounds(Math.max(q.x(),b.x()),Math.max(q.y(),b.y()),Math.max(q.z(),b.z()),Math.min(q.X(),b.X()),Math.min(q.Y(),b.Y()),Math.min(q.Z(),b.Z()));}
                for(long i=q.x();i<=q.X();i++)for(long j=q.y();j<=q.Y();j++)for(long k=q.z();k<=q.Z();k++){
                    if(limit())return;checkPair(id,p,other,new BlockPos((int)i,(int)j,(int)k));
                }
            }
        }
    }
}

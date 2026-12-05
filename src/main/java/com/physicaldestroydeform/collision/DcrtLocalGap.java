package com.physicaldestroydeform.collision;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Endpoint-only bilateral clearance proof. No solver-time interpolation, no
 * whole-Plot scan, no authority from a missing native record. All connected
 * candidate faces and their opposite guard cells must be readable. */
final class DcrtLocalGap {
    private static final double EPS=1e-5, GAP=RealFixBoundsEvidence.SEPARATION_THRESHOLD;
    private static final Vec X=new Vec(1,0,0),Y=new Vec(0,1,0),Z=new Vec(0,0,1);
    private static final List<Vec> AXES=List.of(X,Y,Z);
    static final Pose WORLD=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);
    enum Result { PROVED, CONTACT_OR_NEAR, UNKNOWN_SHAPE, INVALID_POSE, BUDGET }
    /** Null is unknown; empty is verified absence. All positions use the allocated grid. */
    record Cell(GameImpactCredit.Target target,List<AABB> boxes) {
        Cell {boxes=List.copyOf(boxes);}
    }
    @FunctionalInterface interface Reader {Cell read(String owner,BlockPos pos);}
    private record Key(String owner,BlockPos pos){}
    /** Scope: one dimension, one server processing tick, no intervening mutation. */
    static final class CaptureCache {
        private final Map<Key,Cell> cells=new HashMap<>();
        private final int[] geometryBudget;
        CaptureCache(int[] geometryBudget){this.geometryBudget=Objects.requireNonNull(geometryBudget);}
    }
    private static final class Work {
        final Reader reader;final int[] budget;final CaptureCache shared;final Map<Key,Cell> cache;int geometry;
        Work(Reader reader,int[] budget,CaptureCache shared){this.reader=reader;this.budget=budget;this.shared=shared;this.cache=shared.cells;}
        Cell read(String owner,BlockPos pos){
            charge();var k=new Key(owner,pos);if(cache.containsKey(k)){var old=cache.get(k);if(old==null)throw new Unknown();return old;}
            if(budget[0]<=0)throw new Limit();budget[0]--;
            var c=reader.read(owner,pos);
            if(c==null||c.target()==null&&!c.boxes().isEmpty()||c.target()!=null&&c.boxes().isEmpty())throw new Unknown();
            if(c.boxes().size()>DcrtSpatialFootprint.LIMIT)throw new Limit();
            for(var b:c.boxes())if(!bounded(b))throw new Unknown();
            cache.put(k,c);return c;
        }
        void charge(){if(++geometry>DcrtSpatialFootprint.WORK_LIMIT||shared.geometryBudget[0]<=0)throw new Limit();shared.geometryBudget[0]--;}
    }
    private static final class Limit extends RuntimeException{@Override public synchronized Throwable fillInStackTrace(){return this;}}
    private static final class Unknown extends RuntimeException{@Override public synchronized Throwable fillInStackTrace(){return this;}}
    static boolean rigid(Pose p){return p!=null&&p.valid()&&Math.abs(p.scale().x()-1)<EPS&&Math.abs(p.scale().y()-1)<EPS&&Math.abs(p.scale().z()-1)<EPS;}
    static boolean compatible(Pose p,Pose old){return rigid(p)&&rigid(old)&&p.rotationPoint().minus(old.rotationPoint()).squareLength()<=EPS*EPS;}
    static Result prove(DcrtSpatialFootprint.Surface surface,Pose a,Pose b,Reader reader,int[] budget){
        return prove(surface,a,b,reader,budget,new CaptureCache(new int[]{DcrtSpatialFootprint.WORK_LIMIT}));
    }
    static Result prove(DcrtSpatialFootprint.Surface surface,Pose a,Pose b,Reader reader,int[] budget,CaptureCache shared){
        if(!rigid(a)||!rigid(b))return Result.INVALID_POSE;
        if(surface==null||!surface.valid())return Result.UNKNOWN_SHAPE;
        try{
            var work=new Work(reader,budget,shared);
            // Prove BOTH old contact domains have cleared all opposite geometry.
            String ownerA=surface.a().getFirst().target().ownerKey(),ownerB=surface.b().getFirst().target().ownerKey();
            if(ownerA.equals(ownerB))return Result.UNKNOWN_SHAPE;
            if(!side(surface.a(),ownerA,ownerB,a,b,work)||!side(surface.b(),ownerB,ownerA,b,a,work))return Result.CONTACT_OR_NEAR;
            return Result.PROVED;
        }catch(Limit e){return Result.BUDGET;}catch(RuntimeException e){return Result.UNKNOWN_SHAPE;}
    }
    private static boolean side(List<DcrtSpatialFootprint.Face> seeds,String owner,String other,Pose a,Pose b,Work work){
        var seen=new HashSet<DcrtSpatialFootprint.Face>();var queue=new ArrayDeque<DcrtSpatialFootprint.Face>();
        for(var f:seeds){
            if(!f.target().ownerKey().equals(owner))throw new Unknown();
            var c=work.read(owner,f.cell());
            if(!f.target().equals(c.target())||c.boxes().stream().noneMatch(box->f.equals(DcrtSpatialFootprint.Face.of(c.target(),f.cell(),box,f.axis(),f.sign()))))throw new Unknown();
            if(seen.add(f))queue.add(f);
        }
        while(!queue.isEmpty()){
            if(seen.size()>DcrtSpatialFootprint.LIMIT)throw new Limit();
            var f=queue.removeFirst();
            var points=corners(f).stream().map(a::toWorldPoint).toList();
            // Opposite local bounding range is a conservative broad phase, including a
            // one-cell guard for adjacent/protruding shapes. Encountered non-cell-local
            // boxes are unknown rather than silently clipped.
            var local=points.stream().map(b::toLocalPoint).toList();
            int[] lo=new int[3],hi=new int[3];long volume=1;
            for(int i=0;i<3;i++){
                final int axis=i;
                double min=local.stream().mapToDouble(v->v.dot(AXES.get(axis))).min().orElseThrow(),max=local.stream().mapToDouble(v->v.dot(AXES.get(axis))).max().orElseThrow();
                double pad=(GAP+EPS)/coord(b.scale(),i)+1;
                if(min-pad<=Integer.MIN_VALUE+2||max+pad>=Integer.MAX_VALUE-2||!Double.isFinite(min)||!Double.isFinite(max))throw new Unknown();
                lo[i]=(int)Math.floor(min-pad);hi[i]=(int)Math.floor(max+pad);
                long width=(long)hi[i]-lo[i]+1;if(width<=0||width>DcrtSpatialFootprint.LIMIT||volume>DcrtSpatialFootprint.LIMIT/width)throw new Limit();volume*=width;
            }
            for(int x=lo[0];x<=hi[0];x++)for(int y=lo[1];y<=hi[1];y++)for(int z=lo[2];z<=hi[2];z++){
                var pos=new BlockPos(x,y,z);var cell=work.read(other,pos);
                for(var box:cell.boxes()){
                    work.charge();if(!separated(points,a,f.axis(),boxCorners(box,pos,b),b))return false;
                }
            }
            // A contact can slide to adjacent faces; close the entire coplanar
            // connected component within the existing footprint limit. Internal
            // seams can only make this conservative, never authorize a gap.
            int axis=f.axis();
            for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
                var pos=f.cell().offset(x,y,z);int coordinate=axis==0?pos.getX():axis==1?pos.getY():pos.getZ();
                if(f.plane()<coordinate-EPS||f.plane()>coordinate+1+EPS)continue;
                var c=work.read(owner,pos);
                for(var box:c.boxes()){
                    work.charge();if(c.target()==null)throw new Unknown();
                    var next=DcrtSpatialFootprint.Face.of(c.target(),pos,box,axis,f.sign());
                    if(f.connected(next)&&seen.add(next)){if(seen.size()>DcrtSpatialFootprint.LIMIT)throw new Limit();queue.add(next);}
                }
            }
        }
        return true;
    }
    private static boolean bounded(AABB b){return Double.isFinite(b.minX)&&Double.isFinite(b.minY)&&Double.isFinite(b.minZ)&&Double.isFinite(b.maxX)&&Double.isFinite(b.maxY)&&Double.isFinite(b.maxZ)&&b.minX>=-EPS&&b.minY>=-EPS&&b.minZ>=-EPS&&b.maxX<=1+EPS&&b.maxY<=1+EPS&&b.maxZ<=1+EPS&&b.maxX>b.minX&&b.maxY>b.minY&&b.maxZ>b.minZ;}
    private static double coord(Vec p,int axis){return axis==0?p.x():axis==1?p.y():p.z();}
    static List<Vec> corners(DcrtSpatialFootprint.Face f){
        var out=new ArrayList<Vec>(4);for(double u:new double[]{f.u0(),f.u1()})for(double v:new double[]{f.v0(),f.v1()}){double[] q=new double[3];q[f.axis()]=f.plane();q[(f.axis()+1)%3]=u;q[(f.axis()+2)%3]=v;out.add(new Vec(q[0],q[1],q[2]));}return out;
    }
    private static List<Vec> boxCorners(AABB box,BlockPos pos,Pose p){
        var out=new ArrayList<Vec>(8);for(double x:new double[]{box.minX,box.maxX})for(double y:new double[]{box.minY,box.maxY})for(double z:new double[]{box.minZ,box.maxZ})out.add(p.toWorldPoint(new Vec(pos.getX()+x,pos.getY()+y,pos.getZ()+z)));return out;
    }
    /** Positive projection is a conservative Euclidean distance lower bound.
     * No proof is claimed when all projections overlap or are too small. */
    static boolean separated(List<Vec> face,Pose a,int normal,List<Vec> box,Pose b){
        var aa=AXES.stream().map(a::toWorldVector).toList();var bb=AXES.stream().map(b::toWorldVector).toList();
        if(axisGap(face,box,aa.get(normal)))return true;
        for(int i=0;i<3;i++)if(i!=normal&&axisGap(face,box,aa.get(i)))return true;
        for(var n:bb)if(axisGap(face,box,n))return true;
        for(int i=0;i<3;i++)if(i!=normal)for(var n:bb)if(axisGap(face,box,aa.get(i).cross(n)))return true;
        return false;
    }
    private static boolean axisGap(List<Vec> a,List<Vec> b,Vec n){
        if(!n.finite()||n.squareLength()<EPS*EPS)return false;n=n.unit();
        double amin=Double.POSITIVE_INFINITY,amax=Double.NEGATIVE_INFINITY,bmin=amin,bmax=amax;
        for(var p:a){double d=p.dot(n);if(!Double.isFinite(d))return false;amin=Math.min(amin,d);amax=Math.max(amax,d);}
        for(var p:b){double d=p.dot(n);if(!Double.isFinite(d))return false;bmin=Math.min(bmin,d);bmax=Math.max(bmax,d);}
        double gap=Math.max(bmin-amax,amin-bmax);
        return Double.isFinite(gap)&&gap-EPS>=GAP;
    }
}

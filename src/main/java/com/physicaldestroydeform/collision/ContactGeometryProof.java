package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.6): exact 3-D geometry proof for the witness
 * collision boxes of one contact region. Pure Java, server-free, bounded.
 *
 * <ul>
 *   <li>The legacy projected gap stays the fast first test; a positive projection is
 *       already a separation proof.</li>
 *   <li>{@link #testSeparatingAxes} runs the full 15-axis separating-axis test of two
 *       oriented boxes (3 face directions of each box + up to 9 edge cross products).
 *       A positive axis gap is a lower bound of the Euclidean distance (every axis is
 *       unit length), so the best positive axis is a sound separation certificate.</li>
 *   <li>Composite blocks are tested component by component: the distance of two unions
 *       is the minimum over component pairs, so the composite bound is the minimum of
 *       the per-pair bounds. Separate components are never merged into one hull.</li>
 *   <li>A non-positive SAT value is NOT a penetration depth and NOT Sable's contact
 *       depth; it only says that no separating axis exists (overlap or touching).</li>
 * </ul>
 *
 * <p>The face/patch helpers reconstruct the bilateral contact patch of a (possibly
 * diagonal) normal by enumerating every exposed face that faces the contact, intersecting
 * the opposing faces on the contact plane and returning the verified overlap areas as
 * weights. They never invent area for an unverified face.</p> */
public final class ContactGeometryProof {
    private ContactGeometryProof(){}
    /** Work bounds: per side components and pairs per proof (no unbounded composite search). */
    public static final int MAX_COMPONENTS_PER_SIDE=32, MAX_PAIR_TESTS=256;
    private static final double AXIS_EPS=1.0e-9;

    /** An oriented box in world space: the 8 transformed corners and its 3 unit edge axes. */
    public record OrientedBox(List<Vec> corners,List<Vec> axes,Vec min,Vec max) {
        public OrientedBox {
            corners=List.copyOf(corners);axes=List.copyOf(axes);
            if(corners.size()!=8||axes.size()!=3)throw new IllegalArgumentException("box needs 8 corners and 3 axes");
            for(var c:corners)if(c==null||!c.finite())throw new IllegalArgumentException("nonfinite corner");
        }
        /** A local axis-aligned box {@code [lo,hi]} placed by {@code pose}. */
        public static OrientedBox of(Vec lo,Vec hi,Pose pose){
            Objects.requireNonNull(lo);Objects.requireNonNull(hi);Objects.requireNonNull(pose);
            if(!lo.finite()||!hi.finite()||hi.x()<lo.x()||hi.y()<lo.y()||hi.z()<lo.z())throw new IllegalArgumentException("invalid local box");
            var corners=new ArrayList<Vec>(8);
            for(int i=0;i<8;i++)corners.add(pose.toWorldPoint(new Vec((i&1)==0?lo.x():hi.x(),(i&2)==0?lo.y():hi.y(),(i&4)==0?lo.z():hi.z())));
            var axes=List.of(pose.toWorldVector(new Vec(1,0,0)).unit(),pose.toWorldVector(new Vec(0,1,0)).unit(),pose.toWorldVector(new Vec(0,0,1)).unit());
            return new OrientedBox(corners,axes,lo,hi);
        }
        double[] project(Vec axis){
            double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
            for(var c:corners){double d=c.dot(axis);lo=Math.min(lo,d);hi=Math.max(hi,d);}
            return new double[]{lo,hi};
        }
        Vec center(){Vec s=new Vec(0,0,0);for(var c:corners)s=s.plus(c);return s.times(1.0/8);}
        /** World AABB bounds of the oriented box (broad phase). */
        double[] bounds(){
            double[] b={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
            for(var c:corners){b[0]=Math.min(b[0],c.x());b[1]=Math.min(b[1],c.y());b[2]=Math.min(b[2],c.z());
                b[3]=Math.max(b[3],c.x());b[4]=Math.max(b[4],c.y());b[5]=Math.max(b[5],c.z());}
            return b;
        }
    }
    public enum Status { SEPARATED, NO_SEPARATING_AXIS, UNKNOWN }
    /** {@code bound}: separation lower bound when SEPARATED; the least overlap over the
     * tested axes otherwise (a diagnostic only, never a penetration depth). */
    public record Result(Status status,double bound,Vec axis,int pairsTested,String reason) {
        public boolean separated(){return status==Status.SEPARATED;}
        static Result unknown(String reason,int tested){return new Result(Status.UNKNOWN,Double.NaN,null,tested,reason);}
    }

    /** Broad phase: world AABB gap of the two box sets (positive = certainly apart). */
    public static double broadPhase(List<OrientedBox> a,List<OrientedBox> b){
        if(a==null||b==null||a.isEmpty()||b.isEmpty())return Double.NaN;
        double best=Double.NEGATIVE_INFINITY;
        double[] ua=union(a),ub=union(b);
        for(int axis=0;axis<3;axis++)best=Math.max(best,Math.max(ub[axis]-ua[axis+3],ua[axis]-ub[axis+3]));
        return best;
    }
    private static double[] union(List<OrientedBox> boxes){
        double[] u={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
        for(var box:boxes){var b=box.bounds();for(int i=0;i<3;i++){u[i]=Math.min(u[i],b[i]);u[i+3]=Math.max(u[i+3],b[i+3]);}}
        return u;
    }

    /** Single pair: best SAT gap over at most 15 axes. */
    public static Result testSeparatingAxes(OrientedBox a,OrientedBox b){
        Objects.requireNonNull(a);Objects.requireNonNull(b);
        var axes=new ArrayList<Vec>(15);
        axes.addAll(a.axes());axes.addAll(b.axes());
        for(var x:a.axes())for(var y:b.axes()){
            Vec c=x.cross(y);
            if(c.squareLength()>AXIS_EPS)axes.add(c.unit());
        }
        double best=Double.NEGATIVE_INFINITY;Vec bestAxis=null;
        for(var axis:axes){
            double[] pa=a.project(axis),pb=b.project(axis);
            double gap=Math.max(pb[0]-pa[1],pa[0]-pb[1]);
            if(!Double.isFinite(gap))return Result.unknown("NONFINITE_PROJECTION",1);
            if(gap>best){best=gap;bestAxis=axis;}
        }
        if(best>0){
            // Orient the certificate from A towards B.
            if(b.center().minus(a.center()).dot(bestAxis)<0)bestAxis=bestAxis.times(-1);
            return new Result(Status.SEPARATED,best,bestAxis,1,"SAT_SEPARATING_AXIS");
        }
        return new Result(Status.NO_SEPARATING_AXIS,best,bestAxis,1,"SAT_NO_SEPARATING_AXIS");
    }

    /** Composite sides: the union distance is the minimum of the component pair bounds.
     * Any UNKNOWN pair or exhausted work makes the result UNKNOWN (never a guessed gap). */
    public static Result testSeparatingAxes(List<OrientedBox> a,List<OrientedBox> b){
        if(a==null||b==null||a.isEmpty()||b.isEmpty())return Result.unknown("EMPTY_SIDE",0);
        if(a.size()>MAX_COMPONENTS_PER_SIDE||b.size()>MAX_COMPONENTS_PER_SIDE)return Result.unknown("COMPONENT_WORK_CAP",0);
        if((long)a.size()*b.size()>MAX_PAIR_TESTS)return Result.unknown("PAIR_WORK_CAP",0);
        double broad=broadPhase(a,b);
        double min=Double.POSITIVE_INFINITY;Vec axis=null;int tested=0;boolean allSeparated=true;
        double leastOverlap=Double.NEGATIVE_INFINITY;Vec overlapAxis=null;
        for(var x:a)for(var y:b){
            var r=testSeparatingAxes(x,y);tested++;
            if(r.status()==Status.UNKNOWN)return Result.unknown(r.reason(),tested);
            if(r.separated()){if(r.bound()<min){min=r.bound();axis=r.axis();}}
            else{allSeparated=false;if(r.bound()>leastOverlap){leastOverlap=r.bound();overlapAxis=r.axis();}}
        }
        if(allSeparated){
            // The broad phase is also a valid lower bound; keep the tighter (larger) one.
            double bound=Double.isFinite(broad)&&broad>min?broad:min;
            return new Result(Status.SEPARATED,bound,axis,tested,"SAT_COMPOSITE_SEPARATED");
        }
        return new Result(Status.NO_SEPARATING_AXIS,leastOverlap,overlapAxis,tested,"SAT_COMPOSITE_CONTACT_CANDIDATE");
    }

    /** Sound separation lower bound from the legacy projected gap and the SAT result:
     * positive iff at least one of them proves separation. A non-positive projected gap
     * is returned unchanged when SAT cannot separate (no invented penetration). */
    public static double refinedGap(double projectedGap,Result sat){
        if(sat==null||!sat.separated()||!Double.isFinite(sat.bound()))return projectedGap;
        if(!Double.isFinite(projectedGap))return projectedGap;
        return Math.max(projectedGap,sat.bound());
    }

    // ------------------------------------------------------------------ faces / patch
    /** One exposed face rectangle of a box in world space. {@code owner} tags the side/target. */
    public record Face(String owner,Vec center,Vec normal,Vec u,Vec v,double halfU,double halfV) {
        public double area(){return 4*halfU*halfV;}
        List<Vec> corners(){
            return List.of(center.plus(u.times(halfU)).plus(v.times(halfV)),center.minus(u.times(halfU)).plus(v.times(halfV)),
                    center.minus(u.times(halfU)).minus(v.times(halfV)),center.plus(u.times(halfU)).minus(v.times(halfV)));
        }
    }
    /** Faces whose outward normal points along {@code outward} by at least {@code minAlignment}.
     * A 45 degree normal yields both faces (alignment ~0.707); the legacy single-axis 0.75
     * test would yield none (IDS 1.0.13 §43.8.2). */
    public static List<Face> enumerateContactFaces(String owner,Vec outward,List<OrientedBox> boxes,double minAlignment){
        Objects.requireNonNull(outward);
        if(boxes==null||boxes.isEmpty()||!(minAlignment>0)||minAlignment>1)return List.of();
        Vec n=outward.unit();
        var out=new ArrayList<Face>();
        for(var box:boxes){
            Vec c=box.center();
            Vec[] ax=box.axes().toArray(Vec[]::new);
            double[] half=new double[3];
            for(int i=0;i<3;i++){double[] p=box.project(ax[i]);half[i]=(p[1]-p[0])*0.5;}
            for(int i=0;i<3;i++)for(int sign=-1;sign<=1;sign+=2){
                Vec fn=ax[i].times(sign);
                if(fn.dot(n)<minAlignment)continue;
                int iu=(i+1)%3,iv=(i+2)%3;
                if(half[iu]<=0||half[iv]<=0)continue;
                out.add(new Face(owner,c.plus(fn.times(half[i])),fn,ax[iu],ax[iv],half[iu],half[iv]));
            }
        }
        return Collections.unmodifiableList(out);
    }
    /** One matched bilateral face pair and its verified overlap area on the contact plane. */
    public record Match(Face a,Face b,double area) {}
    /** Faces of A (facing +n) and B (facing -n) touch where both lie within {@code planeTolerance}
     * of each other along n and their projections on the contact plane overlap. */
    public static List<Match> matchBilateralFaces(List<Face> facesA,List<Face> facesB,Vec normalAToB,double planeTolerance){
        if(facesA==null||facesB==null||normalAToB==null||!(planeTolerance>=0))return List.of();
        Vec n=normalAToB.unit();
        Vec t1=perpendicular(n),t2=n.cross(t1).unit();
        var out=new ArrayList<Match>();
        for(var fa:facesA)for(var fb:facesB){
            if(fa.normal().dot(fb.normal())>-AXIS_EPS)continue; // must face each other
            double[] ra=range(fa.corners(),n),rb=range(fb.corners(),n);
            double gap=rb[0]-ra[1];
            if(gap>planeTolerance||ra[0]-rb[1]>planeTolerance)continue;
            double area=overlapArea(planar(fa.corners(),t1,t2),planar(fb.corners(),t1,t2));
            if(area>AXIS_EPS)out.add(new Match(fa,fb,area));
        }
        return Collections.unmodifiableList(out);
    }
    /** Verified area weight per tagged owner face set (A side). Empty: no verified patch. */
    public static Map<String,Double> resolvePatchArea(List<Match> matches){
        var out=new LinkedHashMap<String,Double>();
        if(matches==null)return out;
        for(var m:matches)out.merge(m.a().owner(),m.area(),Double::sum);
        return out;
    }
    /** {@code F_i = F * w_i / sum(w)}. Unverified area is never forced onto verified targets:
     * an empty/zero weight set returns an empty map (the caller keeps F unresolved). */
    public static <K> Map<K,Double> allocate(double force,Map<K,Double> weights){
        var out=new LinkedHashMap<K,Double>();
        if(!Double.isFinite(force)||force<0||weights==null)return out;
        double sum=0;
        for(var w:weights.values()){if(w==null||!Double.isFinite(w)||w<0)return new LinkedHashMap<>();sum+=w;}
        if(!(sum>0))return out;
        double assigned=0;int i=0,n=weights.size();
        for(var e:weights.entrySet()){
            double part=++i==n?Math.max(0,force-assigned):force*(e.getValue()/sum);
            assigned+=part;out.put(e.getKey(),part);
        }
        return out;
    }
    private static Vec perpendicular(Vec n){
        Vec seed=Math.abs(n.x())<0.9?new Vec(1,0,0):new Vec(0,1,0);
        return seed.minus(n.times(seed.dot(n))).unit();
    }
    private static double[] range(List<Vec> pts,Vec n){
        double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
        for(var p:pts){double d=p.dot(n);lo=Math.min(lo,d);hi=Math.max(hi,d);}
        return new double[]{lo,hi};
    }
    private static List<double[]> planar(List<Vec> pts,Vec t1,Vec t2){
        var out=new ArrayList<double[]>(pts.size());
        for(var p:pts)out.add(new double[]{p.dot(t1),p.dot(t2)});
        return convexHull(out);
    }
    /** Andrew monotone chain; counter-clockwise; degenerate input gives fewer than 3 points. */
    static List<double[]> convexHull(List<double[]> input){
        var pts=new ArrayList<>(input);
        pts.sort((p,q)->p[0]!=q[0]?Double.compare(p[0],q[0]):Double.compare(p[1],q[1]));
        if(pts.size()<3)return pts;
        var hull=new ArrayList<double[]>();
        for(int pass=0;pass<2;pass++){
            int start=hull.size();
            for(var p:pts){
                while(hull.size()>=start+2&&cross(hull.get(hull.size()-2),hull.getLast(),p)<=AXIS_EPS)hull.removeLast();
                hull.add(p);
            }
            hull.removeLast();
            Collections.reverse(pts);
        }
        return hull;
    }
    private static double cross(double[] o,double[] a,double[] b){return (a[0]-o[0])*(b[1]-o[1])-(a[1]-o[1])*(b[0]-o[0]);}
    /** Convex polygon intersection area (Sutherland-Hodgman clipping). */
    static double overlapArea(List<double[]> subject,List<double[]> clip){
        return Math.abs(area(intersection(subject,clip)));
    }
    static List<double[]> intersection(List<double[]> subject,List<double[]> clip){
        if(subject.size()<3||clip.size()<3)return List.of();
        List<double[]> out=new ArrayList<>(subject);
        for(int i=0;i<clip.size()&&!out.isEmpty();i++){
            double[] c1=clip.get(i),c2=clip.get((i+1)%clip.size());
            var in=out;out=new ArrayList<>();
            for(int j=0;j<in.size();j++){
                double[] p=in.get(j),q=in.get((j+1)%in.size());
                boolean pin=cross(c1,c2,p)>=-AXIS_EPS,qin=cross(c1,c2,q)>=-AXIS_EPS;
                if(pin)out.add(p);
                if(pin!=qin)out.add(intersect(p,q,c1,c2));
            }
        }
        return out;
    }
    record Surface(Vec center,double area){}
    static Surface surface(OrientedBox a,OrientedBox b,Vec n,double tolerance){
        var left=enumerateContactFaces("a",n,List.of(a),1-1e-8);
        var right=enumerateContactFaces("b",n.times(-1),List.of(b),1-1e-8);
        if(left.isEmpty()||right.isEmpty())return null;
        Face x=left.getFirst(),y=right.getFirst();
        if(Math.abs(x.center().minus(y.center()).dot(n))>tolerance)return null;
        Vec u=perpendicular(n),v=n.cross(u).unit(),origin=x.center().plus(y.center()).times(.5);
        var points=intersection(planar(x.corners().stream().map(q->q.minus(origin)).toList(),u,v),
                                planar(y.corners().stream().map(q->q.minus(origin)).toList(),u,v));
        double sum=0,cx=0,cy=0;
        for(int i=0;i<points.size();i++){
            double[] l=points.get(i),r=points.get((i+1)%points.size());
            double k=l[0]*r[1]-l[1]*r[0];sum+=k;cx+=(l[0]+r[0])*k;cy+=(l[1]+r[1])*k;
        }
        if(Math.abs(sum)<=AXIS_EPS)return null;
        return new Surface(origin.plus(u.times(cx/(3*sum))).plus(v.times(cy/(3*sum))),Math.abs(sum)*.5);
    }
    private static double[] intersect(double[] p,double[] q,double[] a,double[] b){
        double a1=b[1]-a[1],b1=a[0]-b[0],c1=a1*a[0]+b1*a[1];
        double a2=q[1]-p[1],b2=p[0]-q[0],c2=a2*p[0]+b2*p[1];
        double det=a1*b2-a2*b1;
        if(Math.abs(det)<1e-15)return p;
        return new double[]{(b2*c1-b1*c2)/det,(a1*c2-a2*c1)/det};
    }
    private static double area(List<double[]> poly){
        double s=0;for(int i=0;i<poly.size();i++){var p=poly.get(i);var q=poly.get((i+1)%poly.size());s+=p[0]*q[1]-q[0]*p[1];}
        return s*0.5;
    }
    // Fixed orientation: intersect the time intervals of all SAT axes.
    static double entry(ContactGeometryProof.OrientedBox a,ContactGeometryProof.OrientedBox b,Vec relative){
        var axes=new ArrayList<Vec>(a.axes());axes.addAll(b.axes());
        for(Vec x:a.axes())for(Vec y:b.axes()){
            Vec n=x.cross(y);if(n.squareLength()>1e-18)axes.add(n.unit());
        }
        double start=0,end=1;
        for(Vec n:axes){
            double[] x=a.project(n),y=b.project(n);
            double v=n.dot(relative),lo=y[0]-x[1],hi=y[1]-x[0];
            if(v==0){if(lo>0||hi<0)return Double.NaN;continue;}
            start=Math.max(start,Math.min(lo/v,hi/v));end=Math.min(end,Math.max(lo/v,hi/v));
            if(start>end)return Double.NaN;
        }
        return start;
    }
}

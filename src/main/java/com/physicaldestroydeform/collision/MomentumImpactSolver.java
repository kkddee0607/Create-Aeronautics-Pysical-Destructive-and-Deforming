package com.physicaldestroydeform.collision;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import static com.physicaldestroydeform.collision.FrameMath.*;

/**
 * Single-step inverse momentum model. Pure Java; does not issue a Credit or mutate the world.
 * Estimates NORMAL components only. A fit is not proof of a unique physical impulse.
 * All snapshots and patch moment arms must refer to one verified solver interval/world frame.
 */
public final class MomentumImpactSolver {
    private MomentumImpactSolver() {}
    private static void require(boolean ok,String why) { if(!ok)throw new IllegalArgumentException(why); }
    private static Vec finite(Vec v) { require(v!=null&&v.finite(),"invalid vector");return v; }
    private static boolean positive(double x) { return Double.isFinite(x)&&x>0; }

    // A symmetric positive-semidefinite physical tensor. Relative comparisons prevent
    // overflow in the principal-minor tests. This is input validity, not impact approval.
    private static boolean validInertia(ImpactMath.Tensor t) {
        if(t==null||!t.finite())return false;
        double max=0;
        for(double v:new double[]{t.m00(),t.m01(),t.m02(),t.m10(),t.m11(),t.m12(),t.m20(),t.m21(),t.m22()})max=Math.max(max,Math.abs(v));
        if(max==0)return true;
        double a=t.m00()/max,b=t.m11()/max,c=t.m22()/max;
        double x=t.m01()/max,y=t.m02()/max,z=t.m12()/max;
        double e=128*Math.ulp(1.0);
        if(Math.abs(x-t.m10()/max)>e||Math.abs(y-t.m20()/max)>e||Math.abs(z-t.m21()/max)>e)return false;
        return a>=0&&b>=0&&c>=0&&a*b-x*x>=-e&&a*c-y*y>=-e&&b*c-z*z>=-e
                &&a*b*c+2*x*y*z-a*z*z-b*y*y-c*x*x>=-e;
    }

    public record State(double mass, Vec centerWorld, Vec linearWorld, Vec angularWorld,
                        ImpactMath.Tensor inertiaWorld) {
        public State {
            require(positive(mass),"invalid mass");
            finite(centerWorld);finite(linearWorld);finite(angularWorld);
            require(validInertia(inertiaWorld),"invalid inertia");
        }
        Vec angularMomentum(){return finite(inertiaWorld.multiply(angularWorld));}
    }
    /** The excluded terms are independently measured NET non-impact contributions, not raw gravity. */
    public record Motion(String owner, State pre, State post, Vec excludedLinear, Vec excludedAngular) {
        public Motion {
            require(owner!=null&&!owner.isBlank(),"invalid owner");
            Objects.requireNonNull(pre);Objects.requireNonNull(post);
            require(pre.mass()==post.mass(),"mass changed across interval");
            finite(excludedLinear);finite(excludedAngular);
        }
        Vec linear(){return finite(post.linearWorld().minus(pre.linearWorld()).times(pre.mass()).minus(excludedLinear));}
        Vec angular(){return finite(post.angularMomentum().minus(pre.angularMomentum()).minus(excludedAngular));}
    }
    /** b=null denotes static World. Normal points from B toward A. Canonical id is assigned by the caller. */
    public record Patch(String id,String a,String b,Vec pointWorld,Vec normalBtoA,double fraction) {
        public Patch(String id,String a,String b,Vec point,Vec normal){this(id,a,b,point,normal,.5);}
        Vec arm(Motion m){return pointWorld.minus(m.pre().centerWorld().times(1-fraction).plus(m.post().centerWorld().times(fraction)));}
        public Patch {
            require(id!=null&&!id.isBlank()&&a!=null&&!a.isBlank()&&!a.equals(b),"invalid patch identity");
            require(fraction>=0&&fraction<=1,"contact fraction");finite(pointWorld);normalBtoA=finite(normalBtoA).unit();
        }
    }
    /** Numerical tolerances and budgets, not physical damage thresholds. */
    public record Options(double torqueLength,double residualTolerance,double convergenceTolerance,
                          int maxSweeps,int maxPatches) {
        public Options {
            require(positive(torqueLength)&&positive(residualTolerance)&&positive(convergenceTolerance),"invalid scale or tolerance");
            require(maxSweeps>0&&maxSweeps<=10000&&maxPatches>0&&maxPatches<=128,"invalid resource limit");
        }
    }
    public record Estimate(Map<String,Double> normalImpulses,double residualNorm,boolean converged,
                           boolean fullColumnRank,boolean matchesMotion,Map<String,Double> alternative) {
        public Estimate(Map<String,Double> j,double r,boolean converged,boolean rank,boolean matches){
            this(j,r,converged,rank,matches,Map.of());
        }
        public Estimate { alternative=Map.copyOf(alternative);normalImpulses=Collections.unmodifiableMap(new LinkedHashMap<>(normalImpulses)); }
        /** Diagnostic force estimate, never a Credit authority. */
        public double force(String patch,double seconds) {
            require(positive(seconds),"invalid solver duration");
            Double j=normalImpulses.get(patch);require(j!=null,"unknown patch");
            double f=j/seconds;require(Double.isFinite(f),"force overflow");return f;
        }
    }

    /** Sparse column: up to two bodies; each contributes three linear and three angular rows. */
    private record Column(String id,int a,int b,double[] va,double[] vb,double square) {
        double dot(double[] r){return dot6(va,r,a)+(b<0?0:dot6(vb,r,b));}
        void add(double[] r,double f){add6(va,r,a,f);if(b>=0)add6(vb,r,b,f);}
    }
    private static double dot6(double[] v,double[] r,int offset){double d=0;for(int i=0;i<6;i++)d+=v[i]*r[offset+i];return d;}
    private static void add6(double[] v,double[] r,int offset,double f){for(int i=0;i<6;i++)r[offset+i]+=f*v[i];}
    private static double[] vector(Vec p,Vec l,double torqueLength){
        Vec q=finite(l.times(1/torqueLength));return new double[]{p.x(),p.y(),p.z(),q.x(),q.y(),q.z()};
    }
    private static double norm(double[] v){double n=0;for(double x:v)n=Math.hypot(n,x);return n;}
    private static double square(double[] a){double q=0;for(double x:a)q+=x*x;return q;}

    public static Estimate solve(List<Motion> motions,List<Patch> observations,Options opt) {
        Objects.requireNonNull(motions);Objects.requireNonNull(observations);Objects.requireNonNull(opt);
        require(motions.size()<=2*opt.maxPatches(),"body budget exhausted");
        require(observations.size()<=4*opt.maxPatches(),"observation budget exhausted");
        var bodies=new TreeMap<String,Motion>();
        for(Motion m:motions)require(bodies.putIfAbsent(m.owner(),m)==null,"duplicate body");
        var patches=new TreeMap<String,Patch>();
        for(Patch p:observations){Patch old=patches.putIfAbsent(p.id(),p);require(old==null||old.equals(p),"conflicting patch observation");}
        require(patches.size()<=opt.maxPatches(),"patch budget exhausted");
        var offsets=new TreeMap<String,Integer>();double[] b=new double[6*bodies.size()];int i=0;
        for(Motion m:bodies.values()){
            offsets.put(m.owner(),i);double[] rows=vector(m.linear(),m.angular(),opt.torqueLength());
            System.arraycopy(rows,0,b,i,6);i+=6;
        }
        var cols=new ArrayList<Column>();
        for(Patch p:patches.values()){
            Motion a=bodies.get(p.a()),other=p.b()==null?null:bodies.get(p.b());
            require(a!=null&&(p.b()==null||other!=null),"missing dynamic owner");
            Vec n=p.normalBtoA();
            // Interpolate world COM at the witness closest approach.
            // Large pose/arm changes require more detailed solver data; no claim of exact attribution.
            double[] va=vector(n,p.arm(a).cross(n),opt.torqueLength());
            double[] vb=other==null?new double[6]:vector(n.times(-1),p.arm(other).cross(n.times(-1)),opt.torqueLength());
            double sq=square(va)+square(vb);require(positive(sq),"invalid column scale");
            cols.add(new Column(p.id(),offsets.get(p.a()),other==null?-1:offsets.get(p.b()),va,vb,sq));
        }
        return fit(cols,b,opt,false,fullRank(cols,b.length));
    }
    private static Estimate fit(List<Column> cols,double[] b,Options opt,boolean reverse,boolean rank){
        // Deterministic cyclic coordinate descent on ||A J-b||^2 with J>=0.
        // A rank-deficient problem can have multiple solutions; report the ambiguity.
        // No physical bound is invented from the residual, and no separate source issues credit.
        double[] j=new double[cols.size()],r=b.clone();
        double bNorm=norm(b);require(Double.isFinite(bNorm),"momentum overflow");
        double scale=Math.max(1,bNorm);boolean converged=cols.isEmpty();
        for(int sweep=0;sweep<opt.maxSweeps()&&!converged;sweep++){
            for(int index=0;index<cols.size();index++){
                int k=reverse?cols.size()-1-index:index;
                Column c=cols.get(k);double next=Math.max(0,j[k]+c.dot(r)/c.square());
                require(Double.isFinite(next),"nonfinite NNLS estimate");
                double change=next-j[k];if(change!=0){c.add(r,-change);j[k]=next;}
            }
            // Projected gradient/KKT condition: at J=0, a negative residual dot is allowed.
            double largest=0;
            for(int k=0;k<cols.size();k++){
                Column c=cols.get(k);double d=c.dot(r)/Math.sqrt(c.square());
                largest=Math.max(largest,j[k]>0?Math.abs(d):Math.max(0,d));
            }
            require(Double.isFinite(largest),"nonfinite NNLS residual");
            converged=largest<=opt.convergenceTolerance()*scale;
        }
        // Reconstruct the residual from scratch to avoid incremental roundoff drift.
        r=b.clone();var out=new LinkedHashMap<String,Double>();
        for(int k=0;k<cols.size();k++){cols.get(k).add(r,-j[k]);out.put(cols.get(k).id(),j[k]);}
        // Identical columns determine a sum only. Equal-area minimum-norm split
        // preserves both the resultant momentum and the already computed residual.
        for(int k=0;k<cols.size();k++){
            Column c=cols.get(k);var same=new ArrayList<String>();double total=0;
            for(Column other:cols)if(c.a()==other.a()&&c.b()==other.b()
                    &&java.util.Arrays.equals(c.va(),other.va())&&java.util.Arrays.equals(c.vb(),other.vb())){
                same.add(other.id());total+=out.get(other.id());
            }
            if(same.size()>1&&same.getFirst().equals(c.id()))for(String id:same)out.put(id,total/same.size());
        }
        double residual=norm(r);require(Double.isFinite(residual),"nonfinite momentum residual");
        if(!rank&&!reverse&&converged){
            // Compare two feasible fits, not a claim of exact min/max bounds.
            var alternative=fit(cols,b,opt,true,false);
            if(alternative.converged()&&Math.abs(alternative.residualNorm()-residual)<=opt.convergenceTolerance()*scale){
                return new Estimate(out,residual,true,false,residual<=opt.residualTolerance()*scale,alternative.normalImpulses());
            }
        }
        return new Estimate(out,residual,converged,rank,
                converged&&residual<=opt.residualTolerance()*scale);
    }

    /** Modified Gram-Schmidt on unit columns; classification is numerical, not a physics gate. */
    private static boolean fullRank(List<Column> cols,int rows){
        if(cols.size()>rows)return false;
        var basis=new ArrayList<double[]>();
        double eps=64*Math.ulp(1.0)*Math.max(1,rows);
        for(Column c:cols){
            double[] v=new double[rows];c.add(v,1/Math.sqrt(c.square()));
            for(int repeat=0;repeat<2;repeat++)for(double[] q:basis){
                double dot=0;for(int i=0;i<rows;i++)dot+=v[i]*q[i];
                for(int i=0;i<rows;i++)v[i]-=dot*q[i];
            }
            double n=norm(v);if(!(n>eps))return false;
            for(int i=0;i<rows;i++)v[i]/=n;basis.add(v);
        }
        return true;
    }
}

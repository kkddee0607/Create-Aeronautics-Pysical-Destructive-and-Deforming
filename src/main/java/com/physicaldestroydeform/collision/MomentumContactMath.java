package com.physicaldestroydeform.collision;

import static com.physicaldestroydeform.collision.FrameMath.*;

/** Pure geometry and budget conversion used by the runtime. Native F is not an input. */
public final class MomentumContactMath {
    private MomentumContactMath() {}
    /** Existing developer velocity floor, now applied to impulse-induced speed, not a separation proof. */
    public static final double SPEED_FLOOR=0.15;
    /** Previous witness correspondence tolerance (NOT an established solver skin).
     * Used only to associate untagged effect locations with a measured interval. */
    public static final double WITNESS_TOLERANCE=0.25;
    public record Witness(Vec a,Vec b,Vec inwardA,Vec inwardB) {
        public Witness {if(a==null||b==null||!a.finite()||!b.finite())throw new IllegalArgumentException("invalid points");inwardA=inwardA.unit();inwardB=inwardB.unit();}
    }
    public record Located(Vec point,Vec normalBtoA,double distance,double fraction) {}
    /** The minimum distance of the linearly swept witness difference. A geometric approximation,
     * not the original solver manifold, and not a historical separation/approach gate. */
    public static Located locate(Witness pre,Witness post) {
        Vec d0=pre.a().minus(pre.b()),d1=post.a().minus(post.b()),d=d1.minus(d0);
        double square=d.squareLength();double t=square>1e-24?Math.max(0,Math.min(1,-d0.dot(d)/square)):0;
        Vec a=pre.a().plus(post.a().minus(pre.a()).times(t)),b=pre.b().plus(post.b().minus(pre.b()).times(t));
        double distance=Math.sqrt(a.minus(b).squareLength());
        if(!Double.isFinite(distance)||distance>WITNESS_TOLERANCE)return null;
        Vec na=pre.inwardA().times(1-t).plus(post.inwardA().times(t));
        Vec nb=pre.inwardB().times(1-t).plus(post.inwardB().times(t));
        // Opposite source normals must describe a common directional column. An
        // invalid vector is unavailable, not a fabricated normal from a force value.
        if(na.squareLength()<1e-18||nb.squareLength()<1e-18)return null;
        na=na.unit();nb=nb.unit();if(na.dot(nb)>=0)return null;
        return new Located(a.plus(b).times(.5),na.minus(nb).unit(),distance,t);
    }
    public static double measuredForce(double j,double inverseNormalMass,double dt,double cap) {
        if(!Double.isFinite(j)||j<0||!Double.isFinite(inverseNormalMass)||inverseNormalMass<=0
                ||!Double.isFinite(dt)||dt<=0||!Double.isFinite(cap)||cap<0)throw new IllegalArgumentException("invalid impulse conversion");
        if(j*inverseNormalMass<SPEED_FLOOR)return 0;
        return Math.min(cap,j/dt);
    }
}

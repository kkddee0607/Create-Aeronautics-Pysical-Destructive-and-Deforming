package com.physicaldestroydeform.collision;

import static com.physicaldestroydeform.collision.FrameMath.*;

/** G-MATH-01: independent, immutable normal-impact math. No world mutation or solver impulse. */
public final class ImpactMath {
    private ImpactMath() {}
    /** One normal inverse-inertia tensor in world coordinates; matrix rows are explicit. */
    public record Tensor(double m00,double m01,double m02,
                         double m10,double m11,double m12,
                         double m20,double m21,double m22) {
        public static Tensor zero() { return new Tensor(0,0,0,0,0,0,0,0,0); }
        public boolean finite() {
            return Double.isFinite(m00)&&Double.isFinite(m01)&&Double.isFinite(m02)
                &&Double.isFinite(m10)&&Double.isFinite(m11)&&Double.isFinite(m12)
                &&Double.isFinite(m20)&&Double.isFinite(m21)&&Double.isFinite(m22);
        }
        public Vec multiply(Vec v) {
            return new Vec(m00*v.x()+m01*v.y()+m02*v.z(),
                           m10*v.x()+m11*v.y()+m12*v.z(),
                           m20*v.x()+m21*v.y()+m22*v.z());
        }
        /** A matrix tensor rotated by three world-space unit basis vectors. */
        public Tensor rotate(Vec x, Vec y, Vec z) {
            double[][] source={{m00,m01,m02},{m10,m11,m12},{m20,m21,m22}};
            double[][] b={{x.x(),y.x(),z.x()},{x.y(),y.y(),z.y()},{x.z(),y.z(),z.z()}};
            double[][] transformed=new double[3][3];
            for(int i=0;i<3;i++)for(int j=0;j<3;j++)
                for(int k=0;k<3;k++)for(int l=0;l<3;l++)
                    transformed[i][j]+=b[i][k]*source[k][l]*b[j][l];
            return new Tensor(transformed[0][0],transformed[0][1],transformed[0][2],
                    transformed[1][0],transformed[1][1],transformed[1][2],
                    transformed[2][0],transformed[2][1],transformed[2][2]);
        }
    }

    /** Infinite static world uses isStatic=true, inverse mass and inertia identically zero. */
    public record Body(boolean isStatic, double mass, double inverseMass, Tensor inverseInertiaWorld,
                       Vec centerWorld, Vec linearWorld, Vec angularWorld) {
        public static Body staticWorld() {
            return new Body(true,Double.POSITIVE_INFINITY,0,Tensor.zero(),
                    new Vec(0,0,0),new Vec(0,0,0),new Vec(0,0,0));
        }
        public boolean valid() {
            if(centerWorld==null||!centerWorld.finite()||linearWorld==null||!linearWorld.finite()
                    ||angularWorld==null||!angularWorld.finite()||inverseInertiaWorld==null
                    ||!inverseInertiaWorld.finite())return false;
            if(isStatic)return inverseMass==0;
            if(!Double.isFinite(mass)||mass<=0||!Double.isFinite(inverseMass)||inverseMass<=0)
                return false;
            return Math.abs(inverseMass*mass-1.0)<=1e-4;
        }
        public double inverseNormalMass(Vec point, Vec normal) {
            if(isStatic)return 0;
            Vec lever=point.minus(centerWorld).cross(normal);
            double q=inverseMass+lever.dot(inverseInertiaWorld.multiply(lever));
            return q;
        }
        public Vec contactVelocity(Vec point) {
            return FrameMath.contactVelocity(linearWorld,angularWorld,point,centerWorld);
        }
    }

}

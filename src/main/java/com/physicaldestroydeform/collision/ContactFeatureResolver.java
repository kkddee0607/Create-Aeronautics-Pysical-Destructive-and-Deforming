package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.deform.MovePlan;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import java.util.*;

/** Geometry-only signed face candidates, never deformation or impact authority. */
final class ContactFeatureResolver {
    private ContactFeatureResolver(){}
    static List<MovePlan.SignedAxes> axes(FrameMath.Vec outward,long tick){
        if(outward==null||!outward.finite()||tick<0)return List.of();
        double[] n={outward.x(),outward.y(),outward.z()};
        var result=new ArrayList<MovePlan.SignedAxes>(3);
        for(int i=0;i<3;i++){
            if(Math.abs(n[i])<=1e-10)continue;
            int s=n[i]>0?-1:1;
            result.add(new MovePlan.SignedAxes(i==0?s:0,i==1?s:0,i==2?s:0,true,tick));
        }
        return List.copyOf(result);
    }
    static boolean containsFace(FrameMath.Vec p,BlockPos pos,AABB box,MovePlan.SignedAxes axis,double eps){
        double[] xyz={p.x()-pos.getX(),p.y()-pos.getY(),p.z()-pos.getZ()};
        double[] lo={box.minX,box.minY,box.minZ},hi={box.maxX,box.maxY,box.maxZ};
        int[] sign={axis.x(),axis.y(),axis.z()};
        for(int i=0;i<3;i++){
            if(!Double.isFinite(xyz[i])||!Double.isFinite(lo[i])||!Double.isFinite(hi[i])||xyz[i]<lo[i]-eps||xyz[i]>hi[i]+eps)return false;
            if(sign[i]!=0&&Math.abs(xyz[i]-(sign[i]>0?lo[i]:hi[i]))>eps)return false;
        }
        return true;
    }
    static List<MovePlan.SignedAxes> axes(com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact c,boolean a){
        return axes(new FrameMath.Vec(a?c.ax():c.bx(),a?c.ay():c.by(),a?c.az():c.bz()),c.serverTick());
    }
}

package com.physicaldestroydeform.collision;

import java.util.*;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Project only the free external velocity increment on the support constraints.
 * No measured collision velocities enter the support solve. */
final class SupportSolver {
    private static final Vec ZERO=new Vec(0,0,0);
    private static final class Delta {
        final ImpactMath.Body body;
        Vec v,w=ZERO;
        Delta(ImpactMath.Body body,Vec v){this.body=body;this.v=v;}
        Vec at(Vec p){return v.plus(w.cross(p.minus(body.centerWorld())));}
        void apply(Vec p,Vec impulse){
            v=v.plus(impulse.times(body.inverseMass()));
            w=w.plus(body.inverseInertiaWorld().multiply(p.minus(body.centerWorld()).cross(impulse)));
        }
    }
    static Map<String,Double> solve(Map<String,ImpactMath.Body> bodies,Vec dv,
                                    List<MomentumImpactSolver.Patch> contacts,MomentumImpactSolver.Options options){
        var free=new HashMap<String,Vec>();bodies.keySet().forEach(key->free.put(key,dv));
        return solve(bodies,free,Map.of(),contacts,options);
    }
    static Map<String,Double> solve(Map<String,ImpactMath.Body> bodies,Map<String,Vec> free,Map<String,Vec> spin,
                                    List<MomentumImpactSolver.Patch> contacts,MomentumImpactSolver.Options options){
        var states=new HashMap<String,Delta>();
        bodies.forEach((k,b)->{
            Delta d=new Delta(b,free.get(k));d.w=spin.getOrDefault(k,ZERO);states.put(k,d);
        });
        var world=new Delta(ImpactMath.Body.staticWorld(),ZERO);
        var result=new TreeMap<String,Double>();
        var ordered=new ArrayList<>(contacts);
        ordered.sort(Comparator.comparing(MomentumImpactSolver.Patch::id));
        for(int sweep=0;sweep<options.maxSweeps();sweep++){
            double error=0;
            for(var c:ordered){
                Delta a=states.get(c.a()),b=c.b()==null?world:states.get(c.b());
                Vec p=c.pointWorld(),n=c.normalBtoA();
                double k=a.body.inverseNormalMass(p,n)+b.body.inverseNormalMass(p,n);
                double old=result.getOrDefault(c.id(),0d);
                double next=Math.max(0,old-a.at(p).minus(b.at(p)).dot(n)/k);
                if(!Double.isFinite(next))throw new IllegalArgumentException("invalid support mass");
                result.put(c.id(),next);
                double change=next-old;
                error=Math.max(error,Math.abs(change)*k);
                if(change!=0){a.apply(p,n.times(change));if(b!=world)b.apply(p,n.times(-change));}
            }
            if(error<=options.convergenceTolerance())return result;
        }
        throw new IllegalStateException("unresolved support coupling");
    }
}

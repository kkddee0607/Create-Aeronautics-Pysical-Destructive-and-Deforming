package com.physicaldestroydeform.collision;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.joml.Vector3d;
import java.util.*;
import static com.physicaldestroydeform.collision.FrameMath.Vec;

/** Observe actual changes, not requested impulse arguments. ForceTotal delegates
 * to the same pipeline; observing it separately would count one call twice. */
public final class ImpulseObserver {
    public record Change(Vec dv,Vec dw,int calls){
        Change plus(Change c){return new Change(dv.plus(c.dv),dw.plus(c.dw),calls+c.calls);}
    }
    private record Sample(UUID owner,Change start){}
    private static final class Scope {
        final Map<UUID,Change> changes=new HashMap<>();
        Sample current;
        PhysicsPipeline active;
        int depth;
    }
    private static final ThreadLocal<Scope> LOCAL=ThreadLocal.withInitial(Scope::new);
    private static Vec vec(Vector3d v){return new Vec(v.x(),v.y(),v.z());}
    private static Change read(PhysicsPipeline p,PhysicsPipelineBody body){
        return new Change(vec(p.getLinearVelocity(body,new Vector3d())),vec(p.getAngularVelocity(body,new Vector3d())),1);
    }
    public static void sample(PhysicsPipeline p,PhysicsPipelineBody body,boolean before){
        Scope s=LOCAL.get();
        if(!(body instanceof ServerSubLevel))return;
        try{
            if(before){
                if(s.depth++==0&&body instanceof ServerSubLevel sub&&!sub.isRemoved())
                    s.current=new Sample(sub.getUniqueId(),read(p,body));
            }else if(s.depth>0&&--s.depth==0){
                Sample first=s.current;s.current=null;
                if(first==null||!(body instanceof ServerSubLevel sub)||!first.owner().equals(sub.getUniqueId()))return;
                Change end=read(p,body);
                Map<UUID,Change> target=s.active==p?s.changes:prior().computeIfAbsent(p,key->new HashMap<>());
                if(target.size()>=4096&&!target.containsKey(first.owner()))return;
                target.merge(first.owner(),new Change(end.dv().minus(first.start().dv()),end.dw().minus(first.start().dw()),1),Change::plus);
            }
        }catch(RuntimeException|LinkageError ignored){s.current=null;}
    }
    private static final ThreadLocal<Map<PhysicsPipeline,Map<UUID,Change>>> PRIOR=ThreadLocal.withInitial(WeakHashMap::new);
    private static Map<PhysicsPipeline,Map<UUID,Change>> prior(){return PRIOR.get();}
    static Map<UUID,Change> before(PhysicsPipeline pipeline){
        var previous=prior().remove(pipeline);
        return previous==null?Map.of():Map.copyOf(previous);
    }
    static void reset(){LOCAL.remove();PRIOR.remove();}
    static void begin(PhysicsPipeline pipeline){Scope scope=new Scope();scope.active=pipeline;LOCAL.set(scope);}
    public static Map<UUID,Change> end(){Scope s=LOCAL.get();LOCAL.remove();return Map.copyOf(s.changes);}
}

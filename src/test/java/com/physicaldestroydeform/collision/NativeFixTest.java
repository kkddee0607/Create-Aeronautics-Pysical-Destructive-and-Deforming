package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.MaterialProperties;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

class NativeFixTest {
    @Test void unrelatedAmbiguityDoesNotPreventIndependentGapRequest() {
        var h=new DirectionalContactRegions();
        var x=new DirectionalContactRegions.Direction(new Vec(1,0,0),new Vec(-1,0,0));
        var y=new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0));
        var a=h.newTrack(x,1,false);h.contact(a,true);
        var b=h.newTrack(y,1,false);h.contact(b,true);
        a.ambiguousTick=2;h.unknown(a,2);
        var requested=new java.util.ArrayList<DirectionalContactRegions.Track>();
        DcrtContactBatch.requestUnobservedGaps(h,2,requested::add);
        assertEquals(List.of(b),requested);
        assertEquals(DirectionalContactRegions.Phase.UNKNOWN,a.phase);
        assertTrue(a.consumed);
        h.separated(b,2);h.separated(b,3);
        assertEquals(DirectionalContactRegions.Phase.ARMED,b.phase);
        assertTrue(b.consumed);
    }
    @Test void sameTickAmbiguityCannotBecomeIndependentGapRequest() {
        var h=new DirectionalContactRegions();
        var d=new DirectionalContactRegions.Direction(new Vec(1,0,0),new Vec(-1,0,0));
        var a=h.newTrack(d,1,false);h.contact(a,true);a.ambiguousTick=2;h.unknown(a,2);
        DcrtContactBatch.requestUnobservedGaps(h,2,t->fail("ambiguous region"));
        assertTrue(a.consumed);
    }
    @Test void repeatedDiagnosticStateIsBoundedButTransitionsAreImmediate() {
        var s=new RealFixRuntimeBridge.StateTrace();
        assertTrue(s.sample(1,"COOLING",100));
        assertTrue(s.sample(2,"ARMED",100));
        for(int tick=3;tick<102;tick++)assertFalse(s.sample(tick,"ARMED",100));
        assertTrue(s.sample(102,"ARMED",100));
        s.clear();assertTrue(s.sample(103,"ARMED",100));
    }
    @Test void unexpectedOptionalCrossLookupDoesNotDiscardVerifiedLocalHalf() {
        var root=new Target("PLOT:a","0,0,0","stone");
        var direction=new ForcePropagation.Orientation(new Vec(1,0,0),"TEST");
        var cross=new ForcePropagation.CrossOwnerContext(){
            public Map<String,Owner> owners(){return Map.of();}
            public List<ForcePropagation.CrossEdge> edges(Target from,ForcePropagation.Orientation n){throw new IllegalStateException("optional endpoint disappeared");}
        };
        var result=ForcePropagation.planTargets(root.ownerKey(),Map.of(root,100d),(from,x,y,z)->ForcePropagation.Probe.empty(),
                t->new MaterialProperties(40,100,20,0,false),Settings.provisional(),DamageModel.Settings.defaults(),direction,null,cross);
        assertEquals(1,result.shares().size());
        assertEquals(50,result.assignedF(),1e-9);assertEquals(50,result.unresolvedF(),1e-9);
        assertTrue(result.shares().getFirst().finalQ()>0);
        assertEquals(0,result.audit().crossEdges());
    }
    @Test void unverifiedForeignOwnerWithholdsInsteadOfErasingLocalResponse() {
        var root=new Target("PLOT:a","0,0,0","stone");var foreign=new Target("WORLD:d","1,0,0","stone");
        var direction=new ForcePropagation.Orientation(new Vec(1,0,0),"TEST");
        var cross=new ForcePropagation.CrossOwnerContext(){
            public Map<String,Owner> owners(){return Map.of();}
            public List<ForcePropagation.CrossEdge> edges(Target from,ForcePropagation.Orientation n){return List.of(new ForcePropagation.CrossEdge(foreign,direction,1));}
        };
        var result=ForcePropagation.planTargets(root.ownerKey(),Map.of(root,100d),(from,x,y,z)->ForcePropagation.Probe.empty(),
                t->new MaterialProperties(40,100,20,0,false),Settings.provisional(),DamageModel.Settings.defaults(),direction,null,cross);
        assertEquals(List.of(root),result.shares().stream().map(ForcePropagation.Share::target).toList());
        assertEquals(50,result.assignedF(),1e-9);assertEquals(50,result.unresolvedF(),1e-9);
        assertEquals(0,result.audit().crossEdges());
    }
    @Test void directResponseExistsWhenThicknessPreventsCrossTransport() {
        var root=new Target("PLOT:a","0,0,0","stone");
        var world=new Target("WORLD:d","100,0,0","stone");
        var normal=new ForcePropagation.Orientation(new Vec(1,0,0),"TEST");
        for(int thickness:new int[]{1,10}){
            var cross=new ForcePropagation.CrossOwnerContext(){
                public Map<String,Owner> owners(){return Map.of(world.ownerKey(),new Owner(world.ownerKey(),1));}
                public List<ForcePropagation.CrossEdge> edges(Target from,ForcePropagation.Orientation n){
                    return from.ownerKey().equals(root.ownerKey())&&from.localBlock().equals((thickness-1)+",0,0")?List.of(new ForcePropagation.CrossEdge(world,normal,1)):List.of();
                }
            };
            var r=ForcePropagation.planTargets(root.ownerKey(),Map.of(root,100d),(from,x,y,z)->
                    from.ownerKey().equals(root.ownerKey())&&y==0&&z==0&&x>=0&&x<thickness
                            ?ForcePropagation.Probe.present(new Target(root.ownerKey(),x+",0,0","stone")):ForcePropagation.Probe.empty(),
                    t->new MaterialProperties(40,100,20,0,false),Settings.provisional(),DamageModel.Settings.defaults(),normal,null,cross);
            assertEquals(50,r.shares().getFirst().allocatedF(),1e-9);
            assertEquals(4.8,r.shares().getFirst().finalQ(),1e-9);
            assertEquals(thickness==1,r.shares().stream().anyMatch(v->v.target().equals(world)));
            assertEquals(100,r.assignedF()+r.dampedF()+r.contactDampedF()+r.unresolvedF()+r.audit().thresholdDiscardF(),1e-8);
        }
    }
    @Test void malformedOptionalRecipientCoordinatesRemainUnresolved(){
        var root=new Target("PLOT:a","0,0,0","stone");var foreign=new Target("WORLD:d","invalid","stone");
        var normal=new ForcePropagation.Orientation(new Vec(1,0,0),"TEST");
        var graph=new ForcePropagation.CrossOwnerContext(){
            public Map<String,Owner> owners(){return Map.of(foreign.ownerKey(),new Owner(foreign.ownerKey(),1));}
            public List<ForcePropagation.CrossEdge> edges(Target from,ForcePropagation.Orientation n){return List.of(new ForcePropagation.CrossEdge(foreign,normal,1));}
        };
        var r=ForcePropagation.planTargets(root.ownerKey(),Map.of(root,100d),(from,x,y,z)->ForcePropagation.Probe.empty(),t->new MaterialProperties(40,100,20,0,false),Settings.provisional(),DamageModel.Settings.defaults(),normal,null,graph);
        assertEquals(50,r.assignedF(),1e-9);assertEquals(50,r.unresolvedF(),1e-9);assertEquals(1,r.shares().size());
    }
}

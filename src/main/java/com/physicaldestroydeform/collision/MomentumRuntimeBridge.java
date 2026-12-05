package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import com.physicaldestroydeform.diagnostics.RawObservation;
import com.physicaldestroydeform.material.MaterialRegistry;
import com.physicaldestroydeform.material.TargetMaterials;
import com.physicaldestroydeform.plot.PlotCommitService;
import com.physicaldestroydeform.world.WorldCommitService;
import net.minecraft.server.MinecraftServer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import com.physicaldestroydeform.collision.MomentumStepCapture.Frame;
import org.slf4j.Logger;
import java.util.*;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static com.physicaldestroydeform.collision.MomentumStepCapture.*;

/** 0.6.2: one measured momentum budget source, native records for
 * geometry only. The old approval machinery is not a live damage producer.
 * Solver intervals have exact dt, but legacy effect positions do not carry a
 * substep id. Their swept correspondence and the inverse solve are estimates. */
public final class MomentumRuntimeBridge {
    private static final Vec ZERO=new Vec(0,0,0);
    private static final MomentumImpactSolver.Options OPTIONS=new MomentumImpactSolver.Options(1,0.05,1e-8,256,128);
    private static final int MAX_ACTIVE=4096;
    private static final String REVISION="PDD-0.6.2-MOMENTUM-ESTIMATE";
    private final Settings forceSettings=Settings.fromSystemProperties();
    private final DamageModel.Settings damageSettings=DamageModel.Settings.fromSystemProperties();
    private final ContactCreditLedger ledger=new ContactCreditLedger();
    private final Map<String,Scene> scenes=new HashMap<>();
    private String session=UUID.randomUUID().toString();
    private WorldCommitService worldCommit;
    private PlotCommitService plotCommit;
    private long sequence, issued, unavailable, ambiguous, unresolved, omitted, recovered, recoveryExhausted, lastDropped,lastNativeDropped,lastMalformed;
    private static final class Scene {
        final MomentumPeakWindow peak=new MomentumPeakWindow(MAX_ACTIVE);
        final Map<String,Pending> pending=new HashMap<>();
        long step,lastTick=-1,lastCapture=-1;
    }
    private record LocalKey(Pair pair,long aX,long aY,long aZ,long bX,long bY,long bZ,long planeA,long planeB) {
        String id(){return pair.a().stableKey()+"@"+pair.a().generation()+"|"+pair.b().stableKey()+"@"+pair.b().generation()
                +"|"+aX+","+aY+","+aZ+","+bX+","+bY+","+bZ+"|"+planeA+","+planeB;}
    }
    private record Candidate(Pair pair,String dynamicA,String dynamicB,Vec point,Vec normal,Contact contact) {}
    private static final class Patch {
        final Pair pair;final String a,b;final List<Contact> records=new ArrayList<>();
        final Set<WitnessKey> witnesses=new HashSet<>();Vec point=ZERO,normal=ZERO;
        Patch(Candidate c){pair=c.pair();a=c.dynamicA();b=c.dynamicB();}
        void add(Candidate c){if(witnesses.add(WitnessKey.of(c.contact()))){records.add(c.contact());point=point.plus(c.point());normal=normal.plus(c.normal());}}
        Vec center(){return point.times(1d/records.size());}
        Vec unit(){return normal.unit();}
    }
    private record WitnessKey(int a,int b,double ax,double ay,double az,double bx,double by,double bz,
                              double nax,double nay,double naz,double nbx,double nby,double nbz) {
        static WitnessKey of(Contact c){return new WitnessKey(c.idA(),c.idB(),c.contactAX(),c.contactAY(),c.contactAZ(),c.contactBX(),c.contactBY(),c.contactBZ(),c.ax(),c.ay(),c.az(),c.bx(),c.by(),c.bz());}
    }
    private record Secondary(Pair pair,List<Contact> contacts){Secondary{contacts=List.copyOf(contacts);}}
    private record Pending(Pair pair,List<Contact> contacts,List<CollisionFrame.Snapshot> history,double force,long nativeTick,long captureTick,List<Secondary> secondary) {
        Pending {contacts=List.copyOf(contacts);history=List.copyOf(history);secondary=List.copyOf(secondary);}
    }
    public void setWorldCommitService(WorldCommitService service){worldCommit=service;}
    public void setPlotCommitService(PlotCommitService service){plotCommit=service;}
    public void startSession(Logger log){clear();log.info("[PDD-MOMENTUM] phase=START source=STEP_DELTA location=LEGACY_EFFECT_ESTIMATE solver=NNLS calibration=UNVERIFIED");}
    public void clear(){scenes.clear();ledger.clear();MomentumStepCapture.clear();session=UUID.randomUUID().toString();sequence=issued=unavailable=ambiguous=unresolved=omitted=recovered=recoveryExhausted=lastDropped=lastNativeDropped=lastMalformed=0;}
    public String summary(){return MomentumStepCapture.summary()+" issued="+issued+" unavailable="+unavailable+" ambiguous="+ambiguous+" unresolved="+unresolved+" missingLocation="+omitted+" recoveredWitnesses="+recovered+" recoveryExhausted="+recoveryExhausted;}
    public void mark(String label,long tick,Logger log){log.info("[PDD-MOMENTUM] phase=MARK label={} serverTick={} {}",label,tick,summary());}

    public void tick(MinecraftServer server,List<RawObservation> callbacks,List<Contact> effects,List<CollisionFrame.Snapshot> history,Logger log){
        var steps=MomentumStepCapture.drain(); // one consumer, even while mutations are halted
        long now=server.getTickCount();ledger.prune(now);
        if(plotCommit!=null)plotCommit.refreshLifecycle(now);
        Map<String,ContactBatchStamp> live=new HashMap<>();
        for(var level:server.getAllLevels()){var stamp=ContactBatchStamp.capture(level);live.put(stamp.dimension(),stamp);}
        Map<String,List<Contact>> records=new HashMap<>();
        for(Contact c:effects){if(c!=null&&c.runtimeStamp().statusAgainst(live.get(c.dimension()))==ContactBatchStamp.Status.CURRENT)
            records.computeIfAbsent(c.dimension(),k->new ArrayList<>()).add(c);}
        boolean dropped=MomentumStepCapture.dropped()!=lastDropped||NativeCollisionTelemetry.dropped()!=lastNativeDropped||NativeCollisionTelemetry.malformed()!=lastMalformed;
        lastDropped=MomentumStepCapture.dropped();lastNativeDropped=NativeCollisionTelemetry.dropped();lastMalformed=NativeCollisionTelemetry.malformed();
        // Missing intervals never seal old windows as if they measured zero.
        if(dropped)unavailable++;
        for(Interval interval:steps){
            Frame pre=interval.pre(),post=interval.post();String dim=pre.stamp().dimension();
            if(!pre.stamp().sameCapture(post.stamp())||pre.stamp().statusAgainst(live.get(dim))!=ContactBatchStamp.Status.CURRENT){unavailable++;continue;}
            Scene scene=scenes.computeIfAbsent(dim,k->new Scene());scene.lastTick=now;
            if(pre.step()<=scene.lastCapture){unavailable++;continue;}scene.lastCapture=pre.step();
            List<Contact> contacts=records.getOrDefault(dim,List.of());
            try {measure(server,scene,interval,contacts,callbacks,history,now,log,dropped);}
            catch(RuntimeException|LinkageError invalid){unavailable++;scene.peak.clearUnsealed();scene.pending.clear();scene.step=0;
                log.warn("[PDD-MOMENTUM] phase=MEASURE status=UNAVAILABLE dimension={} step={} reason={}",dim,pre.step(),invalid.toString());}
        }
        // Expire session-local data without emitting a fabricated zero or a late credit.
        scenes.entrySet().removeIf(e->!live.containsKey(e.getKey())||now-e.getValue().lastTick>600);
        if(now%100==0)log.info("[PDD-MOMENTUM] phase=SUMMARY tick={} {}",now,summary());
    }
    private void measure(MinecraftServer server,Scene scene,Interval interval,List<Contact> records,
                         List<RawObservation> callbacks,List<CollisionFrame.Snapshot> history,long now,Logger log,boolean dropped){
        Frame pre=interval.pre(),post=interval.post();String dim=pre.stamp().dimension();
        boolean complete=!dropped&&pre.complete()&&post.complete()&&pre.bodies().keySet().equals(post.bodies().keySet())&&records.stream().noneMatch(Contact::capSaturated);
        Map<Integer,Body> stable=new HashMap<>();Map<String,Body> owners=new HashMap<>();
        for(var e:pre.bodies().entrySet()){
            Body b=e.getValue();if(!b.sameBody(post.bodies().get(e.getKey()))){complete=false;continue;}
            stable.put(e.getKey(),b);owners.put(b.owner(),b);
        }
        var patches=new TreeMap<String,Patch>();
        for(Contact c:records){
            if(!pre.stamp().sameCapture(c.runtimeStamp()))continue;
            Candidate candidate=locate(server,c,pre,post,stable,now);
            if(candidate==null)continue;
            String id=key(candidate).id();
            patches.computeIfAbsent(id,k->new Patch(candidate)).add(candidate);
        }
        // Recover only contact locations where measured motion may have been omitted.
        Set<Integer> search=new TreeSet<>();boolean capped=records.stream().anyMatch(Contact::capSaturated);
        for(Body body:stable.values()){
            var end=post.bodies().get(body.runtimeId());
            Vec dv=end.state().linearWorld().minus(body.state().linearWorld());
            Vec dw=end.state().angularWorld().minus(body.state().angularWorld());
            boolean observed=patches.values().stream().anyMatch(p->body.owner().equals(p.a)||body.owner().equals(p.b));
            if((capped||!observed)&&(dv.squareLength()>1e-12||dw.squareLength()>1e-12))search.add(body.runtimeId());
        }
        if(!search.isEmpty()||!callbacks.isEmpty()){
            var recovery=MomentumContactRecovery.recover(server,pre,post,stable,callbacks,search);
            recovered+=recovery.records().size();if(recovery.exhausted()){recoveryExhausted++;complete=false;}
            for(Contact c:recovery.records()){
                Candidate candidate=locate(server,c,pre,post,stable,now);if(candidate==null)continue;
                String id=key(candidate).id();patches.computeIfAbsent(id,k->new Patch(candidate)).add(candidate);
            }
        }
        // Unlocated movement is observable as a residual, never turned into an arbitrary block hit.
        Set<String> involved=new TreeSet<>();
        for(Patch patch:patches.values()){involved.add(patch.a);if(patch.b!=null)involved.add(patch.b);}
        for(Body b:stable.values())if(!involved.contains(b.owner())&&post.bodies().get(b.runtimeId()).state().linearWorld().minus(b.state().linearWorld()).squareLength()>=MomentumContactMath.SPEED_FLOOR*MomentumContactMath.SPEED_FLOOR){omitted++;complete=false;}
        Map<String,Double> measured=new TreeMap<>();
        if(!patches.isEmpty()){
            // Partition connected dynamic bodies: an unrelated contact or ambiguous
            // island cannot veto a valid independent impact elsewhere in the scene.
            Set<String> remaining=new TreeSet<>(patches.keySet());
            while(!remaining.isEmpty()){
                String first=remaining.iterator().next();Set<String> component=new TreeSet<>(),bodyKeys=new TreeSet<>();
                component.add(first);bodyKeys.add(patches.get(first).a);if(patches.get(first).b!=null)bodyKeys.add(patches.get(first).b);
                boolean changed;
                do {changed=false;for(String id:remaining){Patch p=patches.get(id);if(!component.contains(id)&&(bodyKeys.contains(p.a)||p.b!=null&&bodyKeys.contains(p.b))){component.add(id);bodyKeys.add(p.a);if(p.b!=null)bodyKeys.add(p.b);changed=true;}}}while(changed);
                remaining.removeAll(component);
                if(component.size()>OPTIONS.maxPatches()||bodyKeys.size()>2*OPTIONS.maxPatches()){unavailable++;complete=false;continue;}
                List<MomentumImpactSolver.Motion> motions=new ArrayList<>();List<MomentumImpactSolver.Patch> columns=new ArrayList<>();
                for(String owner:bodyKeys){Body b=owners.get(owner);motions.add(new MomentumImpactSolver.Motion(owner,b.state(),post.bodies().get(b.runtimeId()).state(),ZERO,ZERO));}
                for(String id:component){Patch p=patches.get(id);columns.add(new MomentumImpactSolver.Patch(id,p.a,p.b,p.center(),p.unit()));}
                MomentumImpactSolver.Estimate estimate=MomentumImpactSolver.solve(motions,columns,OPTIONS);
                if(!estimate.fullColumnRank()||!estimate.matchesMotion())ambiguous++;
                // Project measured momentum onto the normal columns. Unexplained components remain residuals.
                if(!estimate.converged()){
                    ambiguous++;complete=false;continue;
                }
                for(String id:component){Patch p=patches.get(id);Vec n=p.unit(),point=p.center();
                    double inverse=owners.get(p.a).inverseBody().inverseNormalMass(point,n)+(p.b==null?0:owners.get(p.b).inverseBody().inverseNormalMass(point,n));
                    double f=MomentumContactMath.measuredForce(estimate.normalImpulses().get(id),inverse,pre.dt(),MAX_GAME_F);
                    if(forceSettings.candidate(f)<1)f=0;
                    measured.put(id,f);
                    if(f>0){var old=scene.pending.get(id);if(old==null||f>old.force())scene.pending.put(id,new Pending(p.pair,p.records,history.stream().filter(h->h.dimension().equals(dim)&&h.serverTick()==pre.stamp().sourceGameTick()).toList(),f,pre.stamp().sourceGameTick(),now,List.of()));}
                }
            }
        }
        // Secondary geometry is transport-only; a pair with its own measured budget
        // (including an open peak from an earlier step) cannot receive another one here.
        Set<Pair> activePairs=new HashSet<>();for(Pending p:scene.pending.values())activePairs.add(p.pair());
        List<Secondary> secondary=new ArrayList<>();
        for(var e:measured.entrySet())if(e.getValue()==0&&patches.containsKey(e.getKey())){
            Patch p=patches.get(e.getKey());if(!activePairs.contains(p.pair)&&secondary.size()<128)secondary.add(new Secondary(p.pair,p.records));
        }
        for(var e:measured.entrySet())if(e.getValue()>0){
            Pending p=scene.pending.get(e.getKey());if(p!=null&&p.captureTick()==now&&p.force()==e.getValue())
                scene.pending.put(e.getKey(),new Pending(p.pair(),p.contacts(),p.history(),p.force(),p.nativeTick(),p.captureTick(),secondary));
        }
        for(var e:scene.pending.entrySet())if(!measured.containsKey(e.getKey())){
            Pair pair=e.getValue().pair();boolean zero=true;
            for(Owner o:List.of(pair.a(),pair.b()))if(!o.stableKey().startsWith("WORLD:")){
                Body old=owners.get(o.stableKey());if(old==null){zero=false;break;}
                var end=post.bodies().get(old.runtimeId());
                if(end==null||end.state().linearWorld().minus(old.state().linearWorld()).squareLength()>1e-18||end.state().angularWorld().minus(old.state().angularWorld()).squareLength()>1e-18){zero=false;break;}
            }
            if(zero)measured.put(e.getKey(),0d);
        }
        // Even a capped batch can explicitly measure zero for an observed patch;
        // absence in an incomplete batch is never such a measurement.
        for(var peak:scene.peak.accept(++scene.step,measured,complete)){
            Pending pending=scene.pending.remove(peak.patch());
            if(pending==null){unresolved++;continue;}
            if(now-pending.captureTick()>1){unresolved++;continue;}
            dispatch(server,pending,peak.force(),now,log);
        }
        if(scene.pending.size()>MAX_ACTIVE){scene.peak.clearUnsealed();scene.pending.clear();scene.step=0;unavailable++;}
    }
    private Owner owner(MinecraftServer server,int id,NativeCollisionTelemetry.OwnerFrame effect,Map<Integer,Body> stable,String dimension,long now){
        if(id==-1)return new Owner("WORLD:"+dimension,1);
        Body body=stable.get(id);if(body==null||effect==null||!body.uuid().equals(effect.uuid())||plotCommit==null)return null;
        var binding=plotCommit.lifecycleBinding(dimension,body.uuid());
        if(!liveBody(server,dimension,body.uuid(),id))return null;
        // New Plot owners bind when their first sealed intent is offered, not before.
        if(binding==null)return new Owner(body.owner(),1);
        if(!binding.active()||binding.orphaned()||binding.runtimeId()!=id||binding.changedTick()>=now)return null;
        return new Owner(body.owner(),binding.generation());
    }
    private static MomentumContactMath.Witness witness(Contact c,Frame frame){
        Vec la=SableConsumerTargets.candidate(c,true),lb=SableConsumerTargets.candidate(c,false);
        if(la==null||lb==null)throw new IllegalArgumentException("missing local witness");
        Vec a=new Vec(c.ax(),c.ay(),c.az()).times(-1),b=new Vec(c.bx(),c.by(),c.bz()).times(-1);
        if(c.idA()>=0){var p=frame.bodies().get(c.idA()).pose();la=p.toWorldPoint(la);a=p.toWorldNormal(a);}
        if(c.idB()>=0){var p=frame.bodies().get(c.idB()).pose();lb=p.toWorldPoint(lb);b=p.toWorldNormal(b);}
        return new MomentumContactMath.Witness(la,lb,a,b);
    }
    private Candidate locate(MinecraftServer server,Contact c,Frame pre,Frame post,Map<Integer,Body> stable,long now){
        try {
            String dim=pre.stamp().dimension();Owner oa=owner(server,c.idA(),c.frameA(),stable,dim,now),ob=owner(server,c.idB(),c.frameB(),stable,dim,now);
            if(oa==null||ob==null||oa.equals(ob))return null;
            // The legacy witness is relative to the collider origin. Require the
            // same local mass origin, not the same whole-Plot orientation.
            if(c.idA()>=0&&!stable.get(c.idA()).pose().rotationPoint().equals(c.frameA().pose().rotationPoint())||
                    c.idB()>=0&&!stable.get(c.idB()).pose().rotationPoint().equals(c.frameB().pose().rotationPoint()))return null;
            var hit=MomentumContactMath.locate(witness(c,pre),witness(c,post));if(hit==null)return null;
            Pair pair=Pair.canonical(session,dim,oa,ob);
            boolean reverse=c.idA()==-1||c.idB()!=-1&&!pair.a().equals(oa);
            return new Candidate(pair,reverse?ob.stableKey():oa.stableKey(),(reverse?c.idA():c.idB())==-1?null:(reverse?oa.stableKey():ob.stableKey()),hit.point(),reverse?hit.normalBtoA().times(-1):hit.normalBtoA(),c);
        }catch(RuntimeException bad){return null;}
    }
    private static LocalKey key(Candidate v){Contact c=v.contact();boolean direct=c.idA()==-1?v.pair().a().stableKey().startsWith("WORLD:"):v.pair().a().stableKey().equals("PLOT:"+c.frameA().uuid());
        Vec n1=new Vec(c.ax(),c.ay(),c.az()).unit(),n2=new Vec(c.bx(),c.by(),c.bz()).unit();Vec p1=SableConsumerTargets.candidate(c,true),p2=SableConsumerTargets.candidate(c,false);
        if(!direct){Vec tmp=n1;n1=n2;n2=tmp;tmp=p1;p1=p2;p2=tmp;}
        // Binning affects spatial aggregation only, never the impulse direction or its magnitude.
        return new LocalKey(v.pair(),Math.round(n1.x()*1024),Math.round(n1.y()*1024),Math.round(n1.z()*1024),Math.round(n2.x()*1024),Math.round(n2.y()*1024),Math.round(n2.z()*1024),Math.round(n1.dot(p1)*32),Math.round(n2.dot(p2)*32));
    }
    private static boolean liveBody(MinecraftServer server,String dimension,UUID uuid,int runtimeId){
        for(var level:server.getAllLevels())if(level.dimension().location().toString().equals(dimension)){
            var container=SubLevelContainer.getContainer(level);if(container==null)return false;
            var raw=container.getSubLevel(uuid);
            return raw instanceof ServerSubLevel sub&&!sub.isRemoved()&&sub.getRuntimeId()==runtimeId;
        }
        return false;
    }
    private boolean ownerStillLive(MinecraftServer server,Pending pending,Owner owner){
        Pair pair=pending.pair();if(owner.stableKey().startsWith("WORLD:"))return true;
        if(plotCommit==null)return false;UUID uuid=UUID.fromString(owner.stableKey().substring(5));
        int id=-1;for(Contact c:pending.contacts()){
            if(c.frameA()!=null&&uuid.equals(c.frameA().uuid())){if(id>=0&&id!=c.idA())return false;id=c.idA();}
            if(c.frameB()!=null&&uuid.equals(c.frameB().uuid())){if(id>=0&&id!=c.idB())return false;id=c.idB();}
        }
        if(id<0||!liveBody(server,pair.dimension(),uuid,id))return false;
        var binding=plotCommit.lifecycleBinding(pair.dimension(),uuid);
        if(binding==null)return owner.generation()==1;
        return binding.active()&&!binding.orphaned()&&binding.generation()==owner.generation()&&binding.runtimeId()==id&&binding.changedTick()<pending.captureTick();
    }
    private void dispatch(MinecraftServer server,Pending pending,double f,long now,Logger log){
        Pair pair=pending.pair();if(!ownerStillLive(server,pending,pair.a())||!ownerStillLive(server,pending,pair.b())){unresolved++;return;}
        if(worldCommit==null&&plotCommit==null)return;
        double q=forceSettings.candidate(f);if(q<1)return;
        var directions=TargetDirections.forMomentum(pair,pending.contacts(),pending.history(),pending.nativeTick());
        var geometry=SableContactRegions.prepare(server,pair.dimension(),pair,pending.contacts(),directions).expand();
        if(!geometry.verified()||geometry.regions().isEmpty()){unresolved++;return;}
        long id=++sequence;
        var budget=GameImpactCredit.measured(f,id,now,forceSettings);
        var materials=MaterialRegistry.snapshot();var targets=new TargetMaterials(server,pair.dimension(),materials);
        var reader=OwnerResolver.propagationSnapshot(server,pair.dimension());
        var normal=NativeEffectDirection.verify(pair,pending.contacts());
        // Source enum describes existing owner-local geometry contract. F is exclusively measured above.
        ForcePropagation.CrossOwnerContext cross=null;
        if(!pending.secondary().isEmpty()&&!pending.contacts().isEmpty()){
            var stamp=pending.contacts().getFirst().runtimeStamp();ContactBatchStamp current=ContactBatchStamp.UNKNOWN;
            for(var level:server.getAllLevels())if(level.dimension().location().toString().equals(pair.dimension())){current=ContactBatchStamp.capture(level);break;}
            if(stamp.statusAgainst(current)==ContactBatchStamp.Status.CURRENT){
                var graph=new VerifiedContactGraph(server,pair.dimension(),pending.nativeTick(),key->{
                    if(key.startsWith("WORLD:"))return 1L;if(plotCommit==null)return -1L;
                    var binding=plotCommit.lifecycleBinding(pair.dimension(),UUID.fromString(key.substring(5)));
                    return binding==null?1L:binding.active()&&!binding.orphaned()?binding.generation():-1L;
                },new VerifiedContactGraph.History(),stamp,current,ContactBatchStamp.Status.CURRENT);
                for(Secondary other:pending.secondary())graph.observe(other.pair(),other.contacts(),pending.history(),true);
                cross=graph.planContext();
            }
        }
        var grant=ledger.issueContactSeeds(pair,budget,ContactCreditLedger.Source.MOMENTUM,geometry.regions(),geometry.reservedA(),geometry.reservedB(),reader,
                t->OwnerResolver.matchesSnapshot(reader,t)?targets.material(t):null,forceSettings,damageSettings,normal.owners(),directions::trace,cross);
        if(!grant.credited()){unresolved++;log.info("[PDD-MOMENTUM] phase=LEDGER reason={} detail={}",grant.status(),ledger.lastPropagationFailure());return;}
        directions.bind(grant,forceSettings,targets::material);targets.setDirections(directions);issued++;
        log.info("[PDD-MOMENTUM] phase=CREDIT source=STEP_MOMENTUM_ESTIMATE credit={} F={} Q={} targetsA={} targetsB={} unusedQ={} unresolvedF={}",grant.id(),f,grant.issuedQ(),grant.a().size(),grant.b().size(),grant.unused(),grant.unresolvedF());
        if(worldCommit!=null)worldCommit.offer(grant,materials,targets);
        if(plotCommit!=null)plotCommit.offer(grant,materials,targets);
    }
}

package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.stress.StressRuntime;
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
import com.physicaldestroydeform.collision.MomentumContactRecovery.FaceSample;
import static com.physicaldestroydeform.collision.FrameMath.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static com.physicaldestroydeform.collision.MomentumStepCapture.*;

/** 0.6.2-Fix: one measured momentum budget source, native records for
 * geometry only. The old approval machinery is not a live damage producer.
 * Solver intervals have exact dt, but legacy effect positions do not carry a
 * substep id. Their swept correspondence and the inverse solve are estimates. */
public final class MomentumRuntimeBridge {
    private static final Vec ZERO=new Vec(0,0,0);
    private static final MomentumImpactSolver.Options OPTIONS=new MomentumImpactSolver.Options(1,0.05,1e-8,256,128);
    private static final int MAX_ACTIVE=4096;

    private final Settings forceSettings=Settings.fromSystemProperties();
    private final DamageModel.Settings damageSettings=DamageModel.Settings.fromSystemProperties();
    private final ContactCreditLedger ledger=new ContactCreditLedger();
    private final Map<String,Scene> scenes=new HashMap<>();
    private String session=UUID.randomUUID().toString();
    private StressRuntime stress;
    public void setStress(StressRuntime value){stress=value;}
    private WorldCommitService worldCommit;
    private PlotCommitService plotCommit;
    private long sequence, issued, unavailable, ambiguous, unresolved, omitted, recovered, recoveryExhausted, lastDropped,lastNativeDropped,lastMalformed;
    private static final class Scene {
        final MomentumPeakWindow peak=new MomentumPeakWindow(MAX_ACTIVE);
        Map<UUID,ImpulseObserver.Change> previousForces=Map.of();
        Set<String> previousPatches=Set.of();
        final Map<String,Set<LocalCell>> tracks=new HashMap<>();
        final Map<String,ImpactSample> samples=new HashMap<>();
        final Map<String,Pending> pending=new HashMap<>();
        long step,lastTick=-1,lastCapture=-1;
    }
    private record LocalCell(Pair pair,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b){}
    private static LocalCell cell(Pair pair,Contact c){
        Vec a=SableConsumerTargets.candidate(c,true).minus(new Vec(c.ax(),c.ay(),c.az()).times(1e-6));
        Vec b=SableConsumerTargets.candidate(c,false).minus(new Vec(c.bx(),c.by(),c.bz()).times(1e-6));
        var x=net.minecraft.core.BlockPos.containing(a.x(),a.y(),a.z());
        var y=net.minecraft.core.BlockPos.containing(b.x(),b.y(),b.z());
        boolean forward=c.idA()<0?pair.a().stableKey().startsWith("WORLD:"):pair.a().stableKey().equals("PLOT:"+c.frameA().uuid());
        return forward?new LocalCell(pair,x,y):new LocalCell(pair,y,x);
    }
    private static Vec localNormal(Pair pair,Contact c){
        boolean forward=c.idA()<0?pair.a().stableKey().startsWith("WORLD:"):pair.a().stableKey().equals("PLOT:"+c.frameA().uuid());
        return (forward?new Vec(c.ax(),c.ay(),c.az()):new Vec(c.bx(),c.by(),c.bz())).unit();
    }
    private static TreeMap<String,Patch> track(Scene scene,TreeMap<String,Patch> input){
        var reverse=new HashMap<LocalCell,Set<String>>();
        scene.tracks.forEach((id,cells)->cells.forEach(c->reverse.computeIfAbsent(c,k->new TreeSet<>()).add(id)));
        var result=new TreeMap<String,Patch>();
        for(var entry:input.entrySet()){
            Patch patch=entry.getValue();String id=entry.getKey();
            if(!scene.pending.containsKey(id)){
                var scores=new TreeMap<String,Integer>();
                Vec normal=localNormal(patch.pair,patch.records.getFirst());
                for(Contact c:patch.records)for(String old:reverse.getOrDefault(cell(patch.pair,c),Set.of())){
                    Pending previous=scene.pending.get(old);
                    if(previous!=null&&localNormal(previous.pair(),previous.contacts().getFirst()).dot(normal)>1-1.0/1024)
                        scores.merge(old,1,Integer::sum);
                }
                int best=0;
                for(var score:scores.entrySet())if(score.getValue()>best){id=score.getKey();best=score.getValue();}
            }
            Patch target=result.putIfAbsent(id,patch);
            if(target!=null){
                target.faces.addAll(patch.faces);
                target.point=target.point.plus(patch.point);target.normal=target.normal.plus(patch.normal);
                target.time+=patch.time;target.records.addAll(patch.records);
            }
        }
        return result;
    }
    private record LocalKey(Pair pair,long aX,long aY,long aZ,long bX,long bY,long bZ,long planeA,long planeB) {
        String id(){return pair.a().stableKey()+"@"+pair.a().generation()+"|"+pair.b().stableKey()+"@"+pair.b().generation()
                +"|"+aX+","+aY+","+aZ+","+bX+","+bY+","+bZ+"|"+planeA+","+planeB;}
    }
    private record Candidate(Pair pair,String dynamicA,String dynamicB,Vec point,Vec normal,double fraction,Contact contact) {}
    private static final class Patch {
        final List<FaceSample> faces=new ArrayList<>();
        final Map<Target,Double> weights=new HashMap<>();
        final Pair pair;final String a,b;double time;final List<Contact> records=new ArrayList<>();
        final Set<WitnessKey> witnesses=new HashSet<>();Vec point=ZERO,normal=ZERO;
        Patch(Candidate c){pair=c.pair();a=c.dynamicA();b=c.dynamicB();}
        void add(Candidate c){if(witnesses.add(WitnessKey.of(c.contact()))){records.add(c.contact());time+=c.fraction();point=point.plus(c.point());normal=normal.plus(c.normal());}}
        double fraction(){return time/records.size();}
        Vec center(){return point.times(1d/records.size());}
        Vec unit(){return normal.unit();}
        // Separate disconnected contact regions for the inverse solve. Their impulses
        // are recombined before applying the nonlinear source floor and cap.
        List<Piece> pieces(String id){
            if(faces.isEmpty())return List.of(new Piece(id,center(),fraction(),List.of(),1));
            var pending=new ArrayList<>(faces);
            pending.sort(Comparator.comparing((FaceSample f)->f.a().localBlock()).thenComparing(f->f.b().localBlock()));
            var result=new ArrayList<Piece>();
            while(!pending.isEmpty()){
                var region=new ArrayList<FaceSample>();region.add(pending.removeFirst());
                double sum=0,t=0;Vec center=ZERO;
                for(int i=0;i<region.size();i++){
                    var face=region.get(i);sum+=face.area();t+=face.fraction()*face.area();
                    center=center.plus(face.center().times(face.area()));
                    for(var it=pending.iterator();it.hasNext();){
                        var q=it.next();
                        if(adjacent(face.a(),q.a())&&adjacent(face.b(),q.b())){it.remove();region.add(q);}
                    }
                }
                result.add(new Piece(id+"#"+result.size(),center.times(1/sum),t/sum,region,sum));
            }
            return result;
        }
        static boolean adjacent(Target a,Target b){
            if(!a.ownerKey().equals(b.ownerKey()))return false;
            String[] x=a.localBlock().split(","),y=b.localBlock().split(",");
            long distance=0;for(int i=0;i<3;i++)distance+=Math.abs(Long.parseLong(x[i])-Long.parseLong(y[i]));
            return distance<=1;
        }
    }
    private record Piece(String id,Vec center,double fraction,List<FaceSample> faces,double area){}
    private record WitnessKey(int a,int b,double ax,double ay,double az,double bx,double by,double bz,
                              double nax,double nay,double naz,double nbx,double nby,double nbz) {
        static WitnessKey of(Contact c){return new WitnessKey(c.idA(),c.idB(),c.contactAX(),c.contactAY(),c.contactAZ(),c.contactBX(),c.contactBY(),c.contactBZ(),c.ax(),c.ay(),c.az(),c.bx(),c.by(),c.bz());}
    }
    private record Secondary(Pair pair,List<Contact> contacts){Secondary{contacts=List.copyOf(contacts);}}
    private record Pending(Pair pair,List<Contact> contacts,List<CollisionFrame.Snapshot> history,double force,long nativeTick,long captureTick,List<Secondary> secondary,Map<Target,Double> weights,long revision,long materialGeneration) {
        Pending {weights=Map.copyOf(weights);contacts=List.copyOf(contacts);history=List.copyOf(history);secondary=List.copyOf(secondary);}
    }
    public void setWorldCommitService(WorldCommitService service){worldCommit=service;}
    public void setPlotCommitService(PlotCommitService service){plotCommit=service;}
    private PeakCheckpoint checkpoint;
    public void startSession(MinecraftServer server,Logger log){
        clear();
        try{
            checkpoint=new PeakCheckpoint(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/pdd-observations"));
            for(var row:checkpoint.recover()){
                unresolved++;log.warn("[PDD] phase=PEAK state=INVALIDATED reason=RESTART record={} reissue=false",row);
            }
        }catch(java.io.IOException failed){checkpoint=null;log.error("[PDD] peak recovery unavailable",failed);}
        log.info("[PDD-MOMENTUM] phase=START source=STEP_DELTA location=LEGACY_EFFECT_ESTIMATE solver=NNLS calibration=UNVERIFIED");}
    public void clear(){checkpoint=null;scenes.clear();ledger.clear();MomentumStepCapture.clear();session=UUID.randomUUID().toString();sequence=issued=unavailable=ambiguous=unresolved=omitted=recovered=recoveryExhausted=lastDropped=lastNativeDropped=lastMalformed=0;}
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
        if(dropped){unavailable++;for(var scene:scenes.values())scene.previousForces=Map.of();}
        for(Interval interval:steps){
            Frame pre=interval.pre(),post=interval.post();String dim=pre.stamp().dimension();
            if(!pre.stamp().sameCapture(post.stamp())||pre.stamp().statusAgainst(live.get(dim))!=ContactBatchStamp.Status.CURRENT){unavailable++;continue;}
            Scene scene=scenes.computeIfAbsent(dim,k->new Scene());scene.lastTick=now;
            if(pre.step()<=scene.lastCapture){unavailable++;continue;}scene.lastCapture=pre.step();
            List<Contact> contacts=records.getOrDefault(dim,List.of());
            try {measure(server,scene,interval,contacts,callbacks,history,now,log,dropped);}
            catch(RuntimeException|LinkageError invalid){unavailable++;
                log.warn("[PDD-MOMENTUM] phase=MEASURE status=UNAVAILABLE dimension={} step={} reason={}",dim,pre.step(),invalid.toString());}
        }
        // Expire session-local data without emitting a fabricated zero or a late credit.
        scenes.entrySet().removeIf(e->{
            if(live.containsKey(e.getKey())&&now-e.getValue().lastTick<=600)return false;
            unresolved+=e.getValue().pending.size();
            e.getValue().pending.forEach((id,p)->log.warn("[PDD] phase=PEAK patch={} F={} state=INVALIDATED reason=SCENE_END",id,p.force()));
            return true;
        });
        if(checkpoint!=null){
            var rows=new TreeMap<String,PeakCheckpoint.Row>();
            scenes.forEach((dim,scene)->scene.pending.forEach((id,p)->{
                String key=session+"/"+dim+"/"+id;
                rows.put(key,new PeakCheckpoint.Row(key,p.force(),p.captureTick(),p.revision(),p.materialGeneration(),p.contacts().size()));
            }));
            try{checkpoint.save(rows);}catch(java.io.IOException failed){log.error("[PDD] peak checkpoint failed",failed);}
        }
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
            if(candidate==null){complete=false;continue;}
            String id=key(candidate).id();
            patches.computeIfAbsent(id,k->new Patch(candidate)).add(candidate);
        }
        // Recover only contact locations where measured motion may have been omitted.
        var risks=new TreeMap<Integer,Double>();
        // Preliminary normal fit. Unmatched torque and translation both increase search priority.
        if(!patches.isEmpty()&&patches.size()<=OPTIONS.maxPatches())try{
            var probeBodies=new TreeMap<String,MomentumImpactSolver.Motion>();
            var probeColumns=new ArrayList<MomentumImpactSolver.Patch>();
            for(var entry:patches.entrySet()){
                Patch patch=entry.getValue();
                probeColumns.add(new MomentumImpactSolver.Patch(entry.getKey(),patch.a,patch.b,patch.center(),patch.unit(),patch.fraction()));
                for(String owner:new String[]{patch.a,patch.b}){
                    if(owner==null||probeBodies.containsKey(owner))continue;
                    Body body=owners.get(owner);
                    probeBodies.put(owner,motion(body,interval));
                }
            }
            var fit=MomentumImpactSolver.solve(new ArrayList<>(probeBodies.values()),probeColumns,OPTIONS);
            for(var m:probeBodies.values()){
                Vec dp=m.linear(),dl=m.angular();
                for(var col:probeColumns){
                    int sign=m.owner().equals(col.a())?1:m.owner().equals(col.b())?-1:0;
                    if(sign==0)continue;
                    Vec j=col.normalBtoA().times(sign*fit.normalImpulses().get(col.id()));
                    dp=dp.minus(j);dl=dl.minus(col.arm(m).cross(j));
                }
                risks.put(owners.get(m.owner()).runtimeId(),dp.squareLength()+dl.squareLength()/Math.pow(OPTIONS.torqueLength(),2));
            }
        }catch(RuntimeException failed){ambiguous++;}
        Set<String> waitingOwners=new HashSet<>();
        for(var open:scene.pending.values()){
            waitingOwners.add(open.pair().a().stableKey());waitingOwners.add(open.pair().b().stableKey());
        }
        Set<Integer> search=new TreeSet<>();boolean capped=records.stream().anyMatch(Contact::capSaturated);
        for(Body body:stable.values()){
            var end=post.bodies().get(body.runtimeId());
            Vec dv=end.state().linearWorld().minus(body.state().linearWorld());
            Vec dw=end.state().angularWorld().minus(body.state().angularWorld());
            // An already observed support plane cannot account for every change of momentum.
            // Scan moving peers too: the central body of a squeeze can have zero delta.
            boolean moving=!body.pose().equals(end.pose())||body.state().linearWorld().squareLength()>1e-12||body.state().angularWorld().squareLength()>1e-12;
            if(capped||moving||waitingOwners.contains(body.owner())||dv.squareLength()>1e-12||dw.squareLength()>1e-12){
                search.add(body.runtimeId());risks.putIfAbsent(body.runtimeId(),dv.squareLength()*body.state().mass()*body.state().mass());
            }
        }
        if(!search.isEmpty()||!callbacks.isEmpty()){
            long started=System.nanoTime();
            try{
            var recovery=MomentumContactRecovery.recover(server,pre,post,stable,callbacks,search,risks);
            if(com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=RECOVERY step={} candidates={} cells={} sat={} found={} exhausted={} ns={}",pre.step(),patches.size(),recovery.cells(),recovery.sat(),recovery.records().size(),recovery.exhausted(),System.nanoTime()-started);
            recovered+=recovery.records().size();if(recovery.exhausted()){recoveryExhausted++;complete=false;}
            for(Contact c:recovery.records()){
                Candidate candidate=locate(server,c,pre,post,stable,now);if(candidate==null){complete=false;continue;}
                String id=key(candidate).id();Patch patch=patches.computeIfAbsent(id,k->new Patch(candidate));patch.add(candidate);
                var face=recovery.faces().get(c);if(face!=null)patch.faces.add(face);
            }
            }catch(RuntimeException|LinkageError bad){complete=false;unavailable++;log.warn("[PDD] phase=RECOVERY step={} reason={}",pre.step(),bad.toString());}
        }
        patches=track(scene,patches);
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
                try {
                Map<String,ImpactMath.Body> inverseBodies=new TreeMap<>();

                List<MomentumImpactSolver.Motion> motions=new ArrayList<>();List<MomentumImpactSolver.Patch> columns=new ArrayList<>();
                for(String owner:bodyKeys){Body b=owners.get(owner);inverseBodies.put(owner,b.inverseBody());
                    var end=post.bodies().get(b.runtimeId()).state();
                    var motion=motion(b,interval);motions.add(motion);
                    Vec external=motion.excludedLinear();
                    if(interval.external().containsKey(b.uuid())&&com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=EXTERNAL step={} owner={} J={} K={}",pre.step(),owner,external,motion.excludedAngular());
                    if(com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=STEP step={} owner={} dt={} m={} pre={} post={} externalJ={} armSpan={} joint=UNVERIFIED",pre.step(),owner,pre.dt(),b.state().mass(),b.state().linearWorld(),end.linearWorld(),external,end.centerWorld().minus(b.state().centerWorld()));
                }
                var pieces=new TreeMap<String,List<Piece>>();
                for(String id:component){
                    Patch p=patches.get(id);pieces.put(id,p.pieces(id));
                    for(var piece:pieces.get(id))columns.add(new MomentumImpactSolver.Patch(piece.id(),p.a,p.b,piece.center(),p.unit(),piece.fraction()));
                }
                var free=new HashMap<String,Vec>();
                var spin=new HashMap<String,Vec>();
                for(var motion:motions){
                    free.put(motion.owner(),motion.excludedLinear().times(1/motion.pre().mass()));
                    spin.put(motion.owner(),inverseBodies.get(motion.owner()).inverseInertiaWorld().multiply(motion.excludedAngular()));
                }
                var support=SupportSolver.solve(inverseBodies,free,spin,columns,OPTIONS);
                // A repeated, already reflected PRE input can sustain an old wall contact.
                // Never subtract it from measured delta a second time, or charge it to a new face.
                var sustained=new ArrayList<MomentumImpactSolver.Patch>();
                for(String id:component)if(scene.previousPatches.contains(id)){
                    Patch p=patches.get(id);
                    for(var piece:pieces.get(id))sustained.add(new MomentumImpactSolver.Patch(piece.id(),p.a,p.b,piece.center(),p.unit(),piece.fraction()));
                }
                if(!sustained.isEmpty()&&!pre.prior().isEmpty()){
                    for(String owner:bodyKeys){
                        UUID uuid=owners.get(owner).uuid();
                        var fresh=pre.prior().get(uuid);var prior=scene.previousForces.get(uuid);
                        if(fresh==null||prior==null)continue;
                        free.merge(owner,common(prior.dv(),fresh.dv()),Vec::plus);
                        spin.merge(owner,common(prior.dw(),fresh.dw()),Vec::plus);
                    }
                    var held=SupportSolver.solve(inverseBodies,free,spin,sustained,OPTIONS);
                    for(var e:held.entrySet())support.merge(e.getKey(),e.getValue(),Math::max);
                }
                MomentumImpactSolver.Estimate estimate=MomentumImpactSolver.solve(motions,columns,OPTIONS);
                if(!estimate.fullColumnRank()||!estimate.matchesMotion())ambiguous++;
                // Project measured momentum onto the normal columns. Unexplained components remain residuals.
                if(!estimate.converged()){
                    ambiguous++;complete=false;continue;
                }
                var staged=new TreeMap<String,Double>();
                for(String id:component){Patch p=patches.get(id);Vec n=p.unit(),point=p.center();
                    double inverse=owners.get(p.a).inverseBody().inverseNormalMass(point,n)+(p.b==null?0:owners.get(p.b).inverseBody().inverseNormalMass(point,n));
                    double raw=0,base=0,otherTotal=0;
                    for(var piece:pieces.get(id)){
                        double j=estimate.normalImpulses().get(piece.id()),hold=support.get(piece.id());
                        raw+=j;base+=hold;
                        otherTotal+=estimate.alternative().getOrDefault(piece.id(),j);
                        for(var face:piece.faces()){
                            double weight=Math.max(0,j-hold)*face.area()/piece.area();
                            p.weights.merge(face.a(),weight,Double::sum);p.weights.merge(face.b(),weight,Double::sum);
                        }
                    }
                    if(Math.abs(raw-otherTotal)>OPTIONS.convergenceTolerance()*Math.max(1,Math.max(raw,otherTotal))){
                        ambiguous++;complete=false;
                        if(com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=SOLVER state=AMBIGUOUS patch={} J1={} J2={}",id,raw,otherTotal);
                        continue;
                    }
                    double impulse=Math.max(0,raw-base);
                    double f=MomentumContactMath.measuredForce(impulse,inverse,pre.dt(),MAX_GAME_F);
                    double speed=inverseBodies.get(p.a).contactVelocity(point).minus(p.b==null?ZERO:inverseBodies.get(p.b).contactVelocity(point)).dot(n);
                    if(com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=SUPPORT step={} patch={} rawJ={} support={} impact={} k={} speed={} dt={} F={} residual={} identifiable={}",pre.step(),id,raw,base,impulse,inverse,speed,pre.dt(),f,estimate.residualNorm(),estimate.fullColumnRank());
                    if(scene.pending.containsKey(id)||forceSettings.candidate(f)>=1&&scene.samples.size()<MAX_ACTIVE)
                        scene.samples.computeIfAbsent(id,k->new ImpactSample()).add(impulse,pre.dt());
                    if(impulse>OPTIONS.convergenceTolerance()&&forceSettings.candidate(f)<1){
                        if(com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=PEAK state=BELOW_PAYOUT patch={} J={} dt={}",id,impulse,pre.dt());
                        complete=false;continue;
                    }
                    staged.put(id,f);
                }
                for(var value:staged.entrySet()){
                    String id=value.getKey();double f=value.getValue();Patch p=patches.get(id);
                    if(f>0&&!scene.pending.containsKey(id)&&scene.pending.size()>=MAX_ACTIVE){unresolved++;complete=false;continue;}
                    measured.put(id,f);
                    if(f>0){
                        var cells=new HashSet<LocalCell>();
                        for(Contact c:p.records)cells.add(cell(p.pair,c));
                        scene.tracks.put(id,cells);
                    }
                    if(f>0){var old=scene.pending.get(id);if(old==null||f>old.force())scene.pending.put(id,new Pending(p.pair,p.records,history.stream().filter(h->h.dimension().equals(dim)&&h.serverTick()==pre.stamp().sourceGameTick()).toList(),f,pre.stamp().sourceGameTick(),now,List.of(),p.weights,pre.shapeRevision(),MaterialRegistry.generation()));}
                }
                }catch(RuntimeException|LinkageError problem){
                    complete=false;unavailable++;
                    log.warn("[PDD] phase=SOLVER step={} owners={} reason={}",pre.step(),bodyKeys,problem.toString());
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
                scene.pending.put(e.getKey(),new Pending(p.pair(),p.contacts(),p.history(),p.force(),p.nativeTick(),p.captureTick(),secondary,p.weights(),p.revision(),p.materialGeneration()));
        }
        // Unknown measurements retain the previous peak. Zero is explicit or verified separation.
        for(var old:scene.pending.entrySet()){
            if(measured.containsKey(old.getKey())||patches.containsKey(old.getKey()))continue;
            // Bilateral owner-local witnesses can demonstrate separation even in a capped scene.
            boolean separated=true;
            for(Contact c:old.getValue().contacts())try{
                if(c.idA()>=0&&(!stable.containsKey(c.idA())||!stable.get(c.idA()).uuid().equals(c.frameA().uuid()))||
                   c.idB()>=0&&(!stable.containsKey(c.idB())||!stable.get(c.idB()).uuid().equals(c.frameB().uuid()))){separated=false;break;}
                var w=witness(c,post);
                if(w.a().minus(w.b()).dot(w.inwardA())<=MomentumContactMath.WITNESS_TOLERANCE){separated=false;break;}
            }catch(RuntimeException bad){separated=false;break;}
            if(separated)measured.put(old.getKey(),0d);
            else if(!complete&&com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=PEAK state=UNKNOWN patch={} held={}",old.getKey(),old.getValue().force());
        }
        measured.entrySet().removeIf(e->e.getValue()==0&&!scene.pending.containsKey(e.getKey()));
        for(var peak:scene.peak.accept(++scene.step,measured,complete)){
            Pending pending=scene.pending.remove(peak.patch());
            var sample=scene.samples.remove(peak.patch());
            if(sample!=null&&com.physicaldestroydeform.diagnostics.DiagnosticMode.debug())log.info("[PDD] phase=PEAK patch={} start={} end={} peakF={} rawPeak={} totalJ={} max50msF={} gap={}",peak.patch(),peak.firstStep(),peak.lastMeasuredStep(),peak.force(),sample.peak(),sample.total(),sample.mean(),peak.hadMissingObservation());
            if(pending==null){unresolved++;continue;}
            try{dispatch(server,pending,peak.force(),now,log);}
            catch(RuntimeException|LinkageError bad){unresolved++;log.warn("[PDD] phase=PEAK patch={} F={} reason={}",peak.patch(),peak.force(),bad.toString());}
        }

        scene.previousPatches=Set.copyOf(patches.keySet());scene.previousForces=pre.prior();
        scene.tracks.keySet().retainAll(scene.pending.keySet());
        scene.samples.keySet().retainAll(scene.pending.keySet());
    }
    static Vec common(Vec prior,Vec current){
        double length=current.squareLength();
        return length==0?ZERO:current.times(Math.max(0,Math.min(1,prior.dot(current)/length)));
    }
    private static MomentumImpactSolver.Motion motion(Body body,Interval interval){
        var pre=interval.pre();var state=body.state();
        Vec external=pre.gravity().times(pre.dt()*state.mass()),angular=ZERO;
        var change=interval.external().get(body.uuid());
        if(change!=null){
            external=external.plus(change.dv().times(state.mass()));
            angular=state.inertiaWorld().multiply(change.dw());
        }
        return new MomentumImpactSolver.Motion(body.owner(),state,interval.post().bodies().get(body.runtimeId()).state(),external,angular);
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
            return new Candidate(pair,reverse?ob.stableKey():oa.stableKey(),(reverse?c.idA():c.idB())==-1?null:(reverse?oa.stableKey():ob.stableKey()),hit.point(),reverse?hit.normalBtoA().times(-1):hit.normalBtoA(),hit.fraction(),c);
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
        if(stress==null||worldCommit==null&&plotCommit==null){unresolved++;return;}
        double q=forceSettings.candidate(f);if(q<1)return;
        if(pending.materialGeneration()!=MaterialRegistry.generation()){unresolved++;return;}
        for(Contact c:pending.contacts())for(boolean side:new boolean[]{true,false}){
            var point=SableConsumerTargets.candidate(c,side);
            if(point==null){unresolved++;return;}
            var outward=side?new Vec(c.ax(),c.ay(),c.az()):new Vec(c.bx(),c.by(),c.bz());
            var cell=point.minus(outward.times(1e-6));
            if(ShapeRevision.changedSince(pair.dimension(),(int)Math.floor(cell.x()),(int)Math.floor(cell.y()),(int)Math.floor(cell.z()),pending.revision())){
                unresolved++;log.warn("[PDD] phase=PEAK reason=SHAPE_CHANGED pair={} F={}",pair,f);return;
            }
        }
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
        var regions=geometry.regions();
        if(!pending.weights().isEmpty()&&regions.stream().allMatch(r->
            (r.a()==null||pending.weights().containsKey(r.a()))&&(r.b()==null||pending.weights().containsKey(r.b())))){
            regions=regions.stream().map(r->new ContactCreditLedger.Region(r.a(),r.b(),r.opposingCandidates(),r.ownerLocalPatch(),
                    r.a()==null?1:pending.weights().get(r.a()),r.b()==null?1:pending.weights().get(r.b()))).toList();
        }
        var grant=ledger.issueContactSeeds(pair,budget,ContactCreditLedger.Source.MOMENTUM,regions,geometry.reservedA(),geometry.reservedB(),reader,
                t->OwnerResolver.matchesSnapshot(reader,t)?targets.material(t):null,forceSettings,damageSettings,normal.owners(),directions::trace,cross);
        if(!grant.credited()){unresolved++;log.info("[PDD-MOMENTUM] phase=LEDGER reason={} detail={}",grant.status(),ledger.lastPropagationFailure());return;}
        directions.bind(grant,forceSettings,targets::material);targets.setDirections(directions);issued++;
        log.info("[PDD-MOMENTUM] phase=CREDIT source=STEP_MOMENTUM_ESTIMATE credit={} F={} Q={} targetsA={} targetsB={} unusedQ={} unresolvedF={}",grant.id(),f,grant.issuedQ(),grant.a().size(),grant.b().size(),grant.unused(),grant.unresolvedF());
        var missing=new StressRuntime.Projection(null,StressRuntime.Admission.UNRESOLVED,0);
        var wp=worldCommit==null?missing:worldCommit.offer(grant,materials,targets);
        var pp=plotCommit==null?missing:plotCommit.offer(grant,materials,targets);
        double available=grant.issuedQ()-grant.unused();
        double remaining=available-wp.amount()-pp.amount();
        if(!Double.isFinite(remaining)||remaining< -Math.max(1e-7,available*1e-7)){
            unresolved++;log.error("[PDD] phase=COMMIT credit={} reason=EXCESS_PROJECTION Q={} world={} plot={}",grant.id(),available,wp.amount(),pp.amount());return;
        }
        stress.submitPair(grant.id().toString(),wp,pp,Math.max(0,remaining));
    }
}

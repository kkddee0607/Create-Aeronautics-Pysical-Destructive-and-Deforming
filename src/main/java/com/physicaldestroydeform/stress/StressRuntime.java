package com.physicaldestroydeform.stress;

import com.physicaldestroydeform.diagnostics.LogSelection;
import com.physicaldestroydeform.diagnostics.RogTrace;


import com.physicaldestroydeform.diagnostics.RogTrace.Stage;
import com.physicaldestroydeform.BlockDamageState;
import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.material.CopycatMaterial;
import com.physicaldestroydeform.material.MaterialRegistry;
import com.physicaldestroydeform.material.TargetMaterials;
import com.physicaldestroydeform.state.SparseStateKey;
import com.physicaldestroydeform.world.WorldCommitCore;
import com.physicaldestroydeform.world.WorldCommitService;
import com.physicaldestroydeform.plot.PlotCommitService;
import com.physicaldestroydeform.plot.PlotKeyCodec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import static com.physicaldestroydeform.stress.StressPropagation.*;
import static com.physicaldestroydeform.stress.StressReservationJournal.*;

/** One server-wide Q-stress executor. Runs only after native observation, before safe commit.
 * Source origins, disjoint partitions, frozen graph and published outputs survive restart.
 * Frozen graph replay recalculates only the same reserved Q; stable ApplyIds deduplicate outputs.
 */
public final class StressRuntime {
    private static final int MAX_WORK=512,QUANTUM=16,LARGE_QUANTUM=64,MAX_ORIGINS_PER_TICK=64,MAX_LOGS=Math.max(0,Math.min(128,
            Integer.getInteger("pdd.stress.trace.maxPerTick",8)));
    private static final int MAX_ARCHIVES_PER_TICK=4;
    private enum WorkPhase { PROBE, VALIDATE, SEAL, HANDOFF, ARCHIVE }
    private final long[] workCounts=new long[WorkPhase.values().length],workMax=new long[WorkPhase.values().length];
    private static long workNow(){return LogSelection.enabled(LogSelection.Channel.STRESS)?System.nanoTime():0;}
    private void workTime(WorkPhase phase,long started){
        if(started==0)return;
        int i=phase.ordinal();long elapsed=Math.max(0,System.nanoTime()-started);
        workCounts[i]++;workMax[i]=Math.max(workMax[i],elapsed);
    }
    private String workPerformance(){
        var result=new StringBuilder();
        for(var phase:WorkPhase.values()){
            int i=phase.ordinal();if(workCounts[i]==0)continue;
            result.append(' ').append(phase).append("={count:").append(workCounts[i])
                    .append(",maxNanos:").append(workMax[i]).append('}');
        }
        return result.toString();
    }
    private static final boolean TRACE=LogSelection.enabled(LogSelection.Channel.STRESS)&&Boolean.parseBoolean(System.getProperty("pdd.stress.trace","true"));
    private static final class BudgetEnd extends RuntimeException {
        @Override public synchronized Throwable fillInStackTrace(){return this;}
    }
    private static final BudgetEnd BUDGET_END=new BudgetEnd();
    /** Only immutable registry-backed materials may share work. Every loaded
     * cell still gets its own owner, state, protection and incarnation checks.
     * Copycats remain positional, even within this tick. */
    static final class StaticMaterialLookup {
        private MaterialRegistry.Snapshot snapshot;
        private final Map<String,Optional<CopycatMaterial.Resolved>> values=new HashMap<>();
        void beginTick(){snapshot=null;values.clear();}
        CopycatMaterial.Resolved resolve(MaterialRegistry.Snapshot current,String fingerprint,
                java.util.function.Supplier<CopycatMaterial.Resolved> read){
            if(CopycatMaterial.isCopycat(fingerprint))return read.get();
            if(snapshot!=current){values.clear();snapshot=current;}
            return values.computeIfAbsent(fingerprint,k->Optional.ofNullable(read.get())).orElse(null);
        }
    }
    /** Entries are immutable and replaced only after durable publication.
     * Index that exact entry, never the speculative graph or the live world. */
    static final class PublishedCells {
        private Entry indexed;
        private final Set<Cell> cells=new HashSet<>();
        void clear(){indexed=null;cells.clear();}
        boolean contains(Entry entry,Cell cell){
            if(indexed!=entry){
                if(indexed!=null&&indexed.reservation()==entry.reservation()
                        &&indexed.holdsOrigins()==entry.holdsOrigins()
                        &&indexed.phase()==entry.phase()&&indexed.plans().equals(entry.plans())){
                    indexed=entry;return cells.contains(cell);
                }
                cells.clear();
                if(entry.phase()!=Phase.RESERVED){
                    if(!entry.holdsOrigins())
                        for(var seed:entry.reservation().seeds())cells.add(seed.node().cell());
                    for(var plan:entry.plans())cells.add(plan.node().cell());
                }
                indexed=entry;
            }
            return cells.contains(cell);
        }
    }
    private static final class Job {
        final String id;
        final Reservation reservation;
        final List<WorldCommitCore.Intent> orderedOrigins;
        final boolean plotOrigins;
        final Map<Cell,WorldCommitCore.Intent> responseOrigins=new HashMap<>();
        final boolean clockRolledBack,restoredFromDisk;
        long observedTurns,budgetEnds,pressureDeferrals,sessionCapDeferrals,waitDeferrals,idleTurns;
        long parkedSince=-1,parkedTicks;
        String parkedReason="NONE";int retiredSnapshotCells;
        Cell invalidatedCell;
        final Set<Cell> invalidatedCells=new HashSet<>();
        boolean repairing;long repairs;
        long retryAt,lastProgressTick;
        int waitStreak;
        boolean waitedThisTurn;
        Cell lastWaitCell;
        Session session;
        final StressProbeCursor probes=new StressProbeCursor();
        final Map<Cell,Probe> snapshot=new TreeMap<>();
        final Set<Cell> watched=new HashSet<>();
        final Set<String> observedPlotOwners=new HashSet<>();
        final PublishedCells published=new PublishedCells();
        List<Map.Entry<Cell,Probe>> validation;
        int validationIndex,deliveryIndex,originIndex;
        boolean validationUnavailable,validationRetry;
        long pressureBytes=-1,pressureLogical=-1,pressureRetryAt;
        boolean invalidated,finished,originsRecovered;
        long lastQueuePressureLog=Long.MIN_VALUE;
        Job(Entry entry,boolean restoredFromDisk){
            this.restoredFromDisk=restoredFromDisk;
            id=entry.reservation().creditId();reservation=entry.reservation();lastProgressTick=reservation.createdGameTick();
            orderedOrigins=com.physicaldestroydeform.deform.MoveRuntime.reverseOrder(reservation.origins());
            if(reservation.policy().rootResponse())for(var origin:orderedOrigins)responseOrigins.put(StressCommitHandoff.cellFor(origin.key()),origin);
            plotOrigins=!orderedOrigins.isEmpty()&&PlotKeyCodec.isPlotStorage(orderedOrigins.getFirst().key());
            clockRolledBack=entry.clockRolledBack();
            if(entry.phase()!=Phase.CLOSED&&!clockRolledBack)snapshot.putAll(entry.snapshot());
            // A final capped plan only waits for residual expiry/handoff, never replans.
            finished=entry.phase()!=Phase.RESERVED&&entry.ledger().finished();
        }
    }
    private final MinecraftServer server;
    private final Logger log;
    private final StressReservationJournal journal;
    private final CommitOutbox outbox;
    private final WorldCommitService world;
    private final PlotCommitService plot;
    private final Policy policy;
    private final int workCap;
    private final Map<String,Job> jobs=new LinkedHashMap<>();
    private final Map<String,String> originJobs=new HashMap<>();
    private final Set<String> rollbackOutputs=new HashSet<>();
    private final Deque<String> order=new ArrayDeque<>();
    private final StressResidualWait wakeIndex=new StressResidualWait();
    private long wakeGeneration=Long.MIN_VALUE;
    private final Deque<String> worldOriginOrder=new ArrayDeque<>(),plotOriginOrder=new ArrayDeque<>();
    private final Map<Cell,Set<String>> watches=new HashMap<>();
    private final StaticMaterialLookup materialLookup=new StaticMaterialLookup();
    private boolean faulted,liveClockRollback;
    private long lastTick=-1;
    private int used,shown,activeSessions,originsThisTick;
    private int archivesThisTick,rollbackJobsRemaining;
    private long archiveStartedNanos;
    private long snapshotWritesAvoided,sealWritesAvoided,seals,handoffs,traceSuppressed,capacityRetries,archiveConflicts,rollbackJobsReconciled;

    public StressRuntime(MinecraftServer server,WorldCommitService world,PlotCommitService plot,Logger log)throws IOException {
        this.server=Objects.requireNonNull(server);this.world=world;this.plot=plot;this.log=Objects.requireNonNull(log);
        policy=configuredPolicy();workCap=policy.maxNodesPerTick();
        Path path=server.getWorldPath(LevelResource.ROOT).resolve("data/pdd-stress-0.6.0");
        outbox=new CommitOutbox(path.resolve("commit-outbox"));
        journal=new StressReservationJournal(path,LogSelection.enabled(LogSelection.Channel.STRESS));
        long startupGameTick=server.overworld().getGameTime();
        Set<String> activeOutputs=new HashSet<>();
        for(var entry:journal.entries().stream().sorted(Comparator.comparingLong(e->e.reservation().createdGameTick())).toList()){
            var id=entry.reservation().creditId();
            if(entry.reservation().createdGameTick()>startupGameTick&&!entry.clockRolledBack()){
                journal.closeForClockRollback(id);
                entry=journal.get(id);
            }
            if(entry.clockRolledBack())rollbackJobsRemaining++;
            for(var plan:entry.plans()){
                String apply=applyId(id,plan.node().cell());
                activeOutputs.add(apply);
                if(entry.clockRolledBack())rollbackOutputs.add(apply);
            }
            for(var origin:entry.reservation().origins()){
                String prior=originJobs.putIfAbsent(origin.applyId(),entry.reservation().creditId());
                if(prior!=null&&!prior.equals(entry.reservation().creditId()))throw new IOException("stress source origin reserved twice");
            }
            // CLOSED still has source origins. Repair a crash after reservation/handoff but before direct submit.
            add(entry,true);
        }
        // Old archives dropped creation time while retaining DEFERRED commit
        // ownership. The production TTL is constant and lets us recover it
        // from the original deadline for IDs with no full active record.
        java.util.function.Predicate<WorldCommitCore.Intent> archived=intent->journal.isArchivedHandoff(intent.applyId(),activeOutputs);
        long ttl=Policy.defaults().ttlTicks();
        int archivedPending;
        try{
            archivedPending=(world==null?0:world.cancelRecoveredArchivedStress(startupGameTick,ttl,archived))
                    +(plot==null?0:plot.cancelRecoveredArchivedStress(startupGameTick,ttl,archived));
        }catch(UncheckedIOException failure){throw failure.getCause();}
        if(world!=null)world.attachStress(this);
        if(plot!=null)plot.attachStress(this);
        if(rollbackJobsRemaining>0||archivedPending>0)
            log.warn("[PDD-STRESS-LEDGER] phase=ROLLBACK_RECOVERY startupGameTick={} markedReservations={} cancelledArchivedPending={} reason=STRESS_CLOCK_ROLLBACK_UNUSED QReissue=false",
                    startupGameTick,rollbackJobsRemaining,archivedPending);
        { if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) log.info("[PDD-STRESS-LEDGER] phase=START records={} depth={} nodes={} globalWork={} minQ={} ttl={} activeRecords={} archivedRecords={} activeBytes={} recovery=FROZEN_GRAPH_SAME_Q_STABLE_APPLY_ID",
                journal.size(),policy.maxDepth(),policy.maxNodes(),workCap,policy.minQ(),policy.ttlTicks(),journal.activeCount(),journal.archivedCount(),journal.activeBytes()); }
    }
    static Policy configuredPolicy(){
        Policy d=Policy.defaults().withRootResponse(true).withParcelMerge(true).withRootBoundary(true);
        try{return new Policy(Integer.getInteger("pdd.stressDepth",d.maxDepth()),
                Integer.getInteger("pdd.stressMaxNodes",d.maxNodes()),
                Math.min(MAX_WORK,Integer.getInteger("pdd.stressMaxNodesPerTick",d.maxNodesPerTick())),
                Double.parseDouble(System.getProperty("pdd.stressMinQ",Double.toString(d.minQ()))),d.ttlTicks(),d.rootResponse(),
                d.parcelMerge(),d.rootBoundary());}
        catch(RuntimeException invalid){return d;}
    }
    private void add(Entry entry,boolean restored){
        Job job=new Job(entry,restored);jobs.put(job.id,job);order.addLast(job.id);
        if(job.orderedOrigins.isEmpty())job.originsRecovered=true;
        else if(!job.clockRolledBack)originOrder(job).addLast(job.id);
        if(entry.phase()!=Phase.CLOSED&&!job.clockRolledBack){
            for(var cell:job.snapshot.keySet())watch(job,cell);
            if(!job.reservation.origins().isEmpty())
                for(var seed:job.reservation.seeds())watch(job,seed.node().cell());
        }
    }
    public enum Admission { ACCEPTED, DUPLICATE, DEFERRED, STALE_TARGET, IO_FAILURE, UNRESOLVED }
    public record Projection(Reservation reservation,Admission status,double unresolvedQ){
        public double amount(){return reservation==null?0:reservation.origins().stream().mapToDouble(WorldCommitCore.Intent::sealedQ).sum();}
    }
    public Projection prepare(List<WorldCommitCore.Intent> origins,MaterialRegistry.Snapshot materials,DamageModel.Settings settings,double missing) {
        requireThread();
        if(origins.isEmpty())return new Projection(null,missing>0?Admission.STALE_TARGET:Admission.ACCEPTED,missing);
        var ordered=new ArrayList<>(origins);ordered.sort(Comparator.comparing(WorldCommitCore.Intent::applyId));
        String id=originId(ordered);
        List<Seed> seeds=new ArrayList<>();
        for(var origin:ordered){
            var plan=DamageModel.plan(origin.sealedQ(),origin.material(),new BlockDamageState(),settings);
            var axes=origin.deformationEvidence()==null?null:origin.deformationEvidence().direction();
            seeds.add(new Seed(new Node(StressCommitHandoff.cellFor(origin.key()),origin.key().fingerprint(),
                    origin.expectedIncarnation(),origin.material(),origin.materialRevision()),plan.stressQ(),
                    axes==null?null:new Direction(axes.x(),axes.y(),axes.z())));
        }
        // Original full Q and its immutable settings persist beside stress; plastic stays separate.
        long gameTick=server.overworld().getGameTime();
        long age=Math.max(0,(long)server.getTickCount()-ordered.getFirst().eventTick());
        var reservation=new Reservation(id,materials.generation(),Math.max(0,gameTick-age),policy,settings,seeds,ordered);
        return new Projection(reservation,Admission.DEFERRED,missing);
    }
    public void submitPair(String credit,Projection worldPlan,Projection plotPlan,double unregisteredQ){
        requireThread();
        var sides=new ArrayList<Reservation>();
        for(var plan:List.of(worldPlan,plotPlan))if(plan.reservation()!=null)sides.add(plan.reservation());
        log.info("[PDD] phase=COMMIT_PROJECT credit={} world={} worldQ={} plot={} plotQ={} missingQ={} jobs={}",credit,worldPlan.status(),worldPlan.amount(),plotPlan.status(),plotPlan.amount(),unregisteredQ,sides.stream().map(Reservation::creditId).toList());
        if(sides.isEmpty())return;
        try{
            Path file=outbox.stage(sides);
            deliverPair(file,sides);
        }catch(IOException failure){log.error("[PDD] phase=COMMIT credit={} status=IO_FAILURE checkOutbox=true",credit,failure);}
    }
    private void deliverPair(Path file,List<Reservation> sides)throws IOException{
        boolean complete=true;
        for(var r:sides){
            Admission result;
            try{result=admit(r);}
            catch(CapacityException full){result=Admission.DEFERRED;}
            catch(IOException|RuntimeException failure){result=Admission.IO_FAILURE;log.error("[PDD] job={} admission failed",r.creditId(),failure);}
            if(result==Admission.DEFERRED||result==Admission.IO_FAILURE)complete=false;
            if(result!=Admission.DUPLICATE||lastTick%100==0)
                log.info("[PDD] phase=COMMIT job={} result={} sealedQ={} applied=UNKNOWN",r.creditId(),result,r.origins().stream().mapToDouble(WorldCommitCore.Intent::sealedQ).sum());
        }
        if(complete)outbox.finish(file);
    }
    private Admission admit(Reservation reservation)throws IOException{
        var ordered=reservation.origins();String id=reservation.creditId();
        if(!id.equals(originId(ordered)))throw new IOException("changed source identity");
        Entry prior=journal.get(id);
        if(prior!=null){
            if(!prior.reservation().equals(reservation))throw new IOException("changed source payload");
            return Admission.DUPLICATE;
        }
        if(journal.isArchived(id)){
            if(!journal.matchesArchivedRetry(reservation))throw new IOException("changed archived source");
            return Admission.DUPLICATE;
        }
        if(reservation.createdGameTick()>server.overworld().getGameTime())return Admission.STALE_TARGET;
        if(PlotKeyCodec.isPlotStorage(ordered.getFirst().key())?plot==null||plot.faulted():world==null||world.lineageFaulted())return Admission.DEFERRED;
        var seeds=reservation.seeds();
        if(!journal.reserve(reservation))return Admission.DUPLICATE;
        for(var origin:ordered)originJobs.put(origin.applyId(),id);
        add(journal.get(id),false);
        if(RogTrace.eventSlot(Stage.R11,"STRESS_ROOT_SUMMARY"))RogTrace.detail(Stage.R11,"STRESS_ROOT_SUMMARY","job={} roots={} reservedQ={} source=ORIGINAL_DAMAGE_PLANS seedProvenance=UNAVAILABLE",id,seeds.size(),reservation.reservedQ());
        if(RogTrace.stageEnabled(Stage.R11))for(int i=0;i<ordered.size();i++){
            if(!RogTrace.evidenceSlot(Stage.R11,"STRESS_SOURCE_LINK"))continue;
            var origin=ordered.get(i);RogTrace.detail(Stage.R11,"STRESS_SOURCE_LINK","job={} sourceApplyId={} cell={} materialRevision={} sealedQ={} reservedQ={} policy={}",id,origin.applyId(),origin.key(),origin.materialRevision(),origin.sealedQ(),seeds.get(i).q(),policy.label());
        }
        if(RogTrace.sample(Stage.R11,"RESERVED"))RogTrace.detail(Stage.R11,"RESERVED","job={} roots={} Q={} created={} deadline={} materialGeneration={}",id,ordered.size(),reservation.reservedQ(),reservation.createdGameTick(),deadline(reservation),reservation.materialGeneration());
        if(TRACE&&ordered.size()>8192){ if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) log.info("[PDD-STRESS-LEDGER] phase=LARGE_RESERVED id={} roots={} Q={} deadline={} activeBytes={} decodedBytes={} QReissue=false",
                id,ordered.size(),reservation.reservedQ(),deadline(reservation),journal.activeBytes(),journal.activeLogicalBytes()); }
        return Admission.ACCEPTED;
    }
    private static String originId(List<WorldCommitCore.Intent> ordered){
        try{
            var digest=MessageDigest.getInstance("SHA-256");
            for(var origin:ordered){digest.update(origin.applyId().getBytes(StandardCharsets.UTF_8));digest.update((byte)0);}
            return "SOURCE-STRESS:"+HexFormat.of().formatHex(digest.digest());
        }catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    /** Legacy 0.5 pending IDs have no source reservation and are never retroactively stressed. */
    public boolean holds(WorldCommitCore.Intent intent){
        String id=originJobs.get(intent.applyId());if(id==null)return false;
        Entry entry=journal.get(id);
        return entry!=null&&entry.phase()!=Phase.CLOSED&&(faulted||journal.faulted()||entry.holdsOrigins());
    }
    public boolean holdsForClockRollback(WorldCommitCore.Intent intent){
        if(rollbackJobsRemaining==0&&!liveClockRollback)return false;
        String id=intent.applyId();
        if(liveClockRollback){
            if(journal.faulted())return true;
            try{if(isDerivedApplyId(id)||journal.sourceOwner(id)!=null)return true;}
            catch(IOException failure){
                // An unavailable cold ownership record is never evidence that
                // the original intent was unrelated to rolled-back stress.
                faulted=true;log.error("[PDD-STRESS-LEDGER] phase=HALT reason=ARCHIVE_LOOKUP_FAILURE QReissue=false",failure);return true;
            }
        }
        if(rollbackOutputs.contains(id))return true;
        Job job=jobs.get(originJobs.get(id));
        return job!=null&&job.clockRolledBack;
    }
    public boolean faulted(){return faulted||journal.faulted();}
    public String ioPerformance(){return journal.ioPerformance()+workPerformance();}
    private void charge(){if(used>=workCap)throw BUDGET_END;used++;}
    private void requireThread(){if(!server.isSameThread())throw new IllegalStateException("stress requires server thread");}
    private void watch(Job job,Cell cell){
        if(!job.watched.add(cell))return;
        var owners=watches.computeIfAbsent(cell,k->new HashSet<>());
        boolean first=owners.isEmpty();owners.add(job.id);
        if(!first)return; // underlying adapters register a cell, not an individual job
        SparseStateKey key=StressCommitHandoff.keyFor(cell,"PDD:STRESS_WATCH");
        if(PlotKeyCodec.isPlotStorage(key)){if(plot!=null)plot.watchStress(key,true);}
        else if(world!=null)world.watchStress(key,true);
    }
    // Read only the as-yet unseen cell on the current frontier. The existing
    // replacement listener invalidates changed receivers for replay and CAS.
    private int cowReads;
    public boolean beforeBreak(SparseStateKey key){
        requireThread();
        Cell c=StressCommitHandoff.cellFor(key);
        Set<String> nearby=new HashSet<>(watches.getOrDefault(c,Set.of()));
        for(int sign:new int[]{-1,1}){
            nearby.addAll(watches.getOrDefault(c.offset(sign,0,0),Set.of()));
            nearby.addAll(watches.getOrDefault(c.offset(0,sign,0),Set.of()));
            nearby.addAll(watches.getOrDefault(c.offset(0,0,sign),Set.of()));
        }
        for(String id:nearby){
            Job job=jobs.get(id);
            if(job==null||job.finished||job.repairing||job.snapshot.containsKey(c))continue;
            if(cowReads>=QUANTUM)return false;
            cowReads++;
            try{
                Probe probe=readLive(job,c);
                if(probe.state()==State.UNAVAILABLE)continue;
                var snapshot=new TreeMap<>(job.snapshot);snapshot.put(c,probe);
                journal.snapshot(id,snapshot);
                job.snapshot.put(c,probe);
            }catch(CapacityException pressure){return false;}
            catch(IOException failed){faulted=true;log.error("[PDD] phase=COW job={} save failed",id,failed);return false;}
        }
        return true;
    }
    /** Called after actual replacement, including same BlockState reinstall. Own writes are still visible to other jobs. */
    public void replaced(SparseStateKey key){
        Cell cell=StressCommitHandoff.cellFor(key);
        for(String id:watches.getOrDefault(cell,Set.of())){
            Job job=jobs.get(id);if(job==null||job.finished||job.invalidatedCells.contains(cell))continue;
            Entry entry=journal.get(id);
            if(!job.published.contains(entry,cell)&&!StressSnapshotRepair.frozenSink(job.snapshot.get(cell))){
                invalidate(job,cell);
                // Mutation invalidation must wake a dependency retry immediately.
                // Finished residuals have no future graph work to invalidate.
                wakeIndex.wakeOne(id,order);
            }
        }
    }
    private static void invalidate(Job job,Cell cell){
        job.invalidated=true;job.invalidatedCell=cell;job.invalidatedCells.add(cell);
    }
    static State observationGate(WorldCommitCore.Observation observation,long ownerGeneration){
        if(observation==null||!observation.loaded())return State.UNAVAILABLE;
        if(observation.isAir())return State.EMPTY;
        if(observation.hasBlockEntity()||observation.unsafeMultiblock()||observation.unbreakable()
                ||observation.ownerGeneration()!=ownerGeneration)return State.DENIED;
        return observation.unsafePhysicsPhase()?State.UNAVAILABLE:State.SOLID;
    }
    private Probe live(Job job,Cell cell){
        charge();return readLive(job,cell);
    }
    private Probe readLive(Job job,Cell cell){
        watch(job,cell);
        var key=StressCommitHandoff.keyFor(cell,"PDD:STRESS_PROBE");
        WorldCommitCore.Observation observation;
        if(PlotKeyCodec.isPlotStorage(key)){
            observation=plot==null?null:plot.readStress(key);
            // A crash before the first direct receipt can leave no restored
            // Plot fence. Only a saved root's exact incarnation may bind it.
            if(observation==null&&plot!=null&&!job.observedPlotOwners.contains(cell.owner())){
                var roots=job.reservation.seeds();
                int lo=0,hi=roots.size()-1,ownerRoot=-1;
                while(lo<=hi){
                    int mid=(lo+hi)>>>1;var root=roots.get(mid).node();
                    int comparison=root.cell().compareTo(cell);
                    if(comparison==0){ownerRoot=mid;break;}
                    if(root.cell().owner().equals(cell.owner()))ownerRoot=mid;
                    if(comparison<0)lo=mid+1;else hi=mid-1;
                }
                if(ownerRoot>=0){
                    var root=roots.get(ownerRoot).node();
                    var rootKey=StressCommitHandoff.keyFor(root.cell(),"PDD:STRESS_PROBE");
                    var recovered=plot.readRecoveredStress(rootKey,root.incarnation());
                    if(recovered!=null){
                        job.observedPlotOwners.add(cell.owner());
                        if(root.cell().equals(cell))observation=recovered;
                        else observation=plot.readStress(key);
                    }
                }
            }
            if(observation!=null)job.observedPlotOwners.add(cell.owner());
        }
        else observation=world==null?null:world.readStress(key);
        if(observation==null&&PlotKeyCodec.isPlotStorage(key)&&plot!=null){
            String boundary=plot.stressBoundary(key);
            if(boundary!=null){
                if(RogTrace.sample(Stage.R11,"PROBE_GRAPH_BOUNDARY"))RogTrace.detail(Stage.R11,"PROBE_GRAPH_BOUNDARY","job={} cell={} reason={}",job.id,cell,boundary);
                return Probe.empty();
            }
        }
        var gate=observationGate(observation,key.ownerGeneration());
        if(gate==State.UNAVAILABLE&&(observation==null||!observation.loaded())){job.waitedThisTurn=true;job.lastWaitCell=cell;if(RogTrace.sample(Stage.R11,"PROBE_UNAVAILABLE"))RogTrace.detail(Stage.R11,"PROBE_UNAVAILABLE","job={} cell={} key={} observation={}",job.id,cell,key,observation);return Probe.unavailable();}
        if(gate==State.EMPTY){if(RogTrace.sample(Stage.R11,"PROBE_AIR"))RogTrace.detail(Stage.R11,"PROBE_AIR","job={} cell={} key={}",job.id,cell,key);return Probe.empty();}
        if(gate==State.DENIED){if(RogTrace.evidenceSlot(Stage.R11,"PROBE_SAFETY_DENIED"))RogTrace.detail(Stage.R11,"PROBE_SAFETY_DENIED","job={} cell={} key={} observation={}",job.id,cell,key,observation);return Probe.denied();}
        // Both live adapters already use null for temporary unavailability.
        // Keep a reported stepping fence retryable under the original deadline.
        if(gate==State.UNAVAILABLE){job.waitedThisTurn=true;job.lastWaitCell=cell;
            if(RogTrace.evidenceSlot(Stage.R11,"STRESS_TEMPORARY_UNAVAILABLE"))RogTrace.detail(Stage.R11,"STRESS_TEMPORARY_UNAVAILABLE","job={} cell={} reason=PHYSICS_STEPPING deadline={}",job.id,cell,deadline(job.reservation));return Probe.unavailable();}
        var materials=MaterialRegistry.snapshot();
        if(materials.generation()!=job.reservation.materialGeneration()){if(RogTrace.sample(Stage.R11,"PROBE_MATERIAL_GENERATION"))RogTrace.detail(Stage.R11,"PROBE_MATERIAL_GENERATION","job={} cell={} expected={} actual={}",job.id,cell,job.reservation.materialGeneration(),materials.generation());return Probe.denied();}
        // Owner/coordinates were already decoded and canonicalized above;
        // only the verified live fingerprint changes for material resolution.
        var materialKey=new SparseStateKey(key.dimension(),key.ownerSpace(),key.ownerId(),key.ownerGeneration(),
                key.x(),key.y(),key.z(),observation.fingerprint());
        var resolved=materialLookup.resolve(materials,observation.fingerprint(),
                ()->TargetMaterials.read(server,materialKey,materials));
        if(resolved==null||resolved.material().unbreakable()){if(RogTrace.sample(Stage.R11,"PROBE_MATERIAL_DENIED"))RogTrace.detail(Stage.R11,"PROBE_MATERIAL_DENIED","job={} cell={} key={} material={}",job.id,cell,materialKey,resolved);return Probe.denied();}
        if(RogTrace.sample(Stage.R11,"PROBE_SOLID"))RogTrace.detail(Stage.R11,"PROBE_SOLID","job={} cell={} key={} material={} incarnation={}",job.id,cell,materialKey,resolved,observation.incarnation());
        return Probe.solid(new Node(cell,observation.fingerprint(),observation.incarnation(),resolved.material(),resolved.revision()));
    }
    private Probe frozen(Job job,Cell cell){
        Probe old=job.snapshot.get(cell);
        if(old!=null&&old.state()!=State.UNAVAILABLE){charge();if(RogTrace.sample(Stage.R11,"FROZEN_PROBE_REUSED"))RogTrace.detail(Stage.R11,"FROZEN_PROBE_REUSED","job={} cell={} state={}",job.id,cell,old.state());return old;}
        Probe next=live(job,cell);job.snapshot.put(cell,next);return next;
    }
    public void tick(){
        requireThread();long tick=server.overworld().getGameTime();
        if(faulted||journal.faulted()||tick==lastTick)return;
        if(tick<lastTick){faulted=true;liveClockRollback=true;log.error("[PDD-STRESS-LEDGER] phase=HALT reason=GAME_CLOCK_ROLLBACK");return;}
        lastTick=tick;used=0;cowReads=0;shown=0;archivesThisTick=0;originsThisTick=0;materialLookup.beginTick();
        try{
            Path retry=outbox.next();
            if(retry!=null)try{deliverPair(retry,outbox.read(retry));}
            catch(IOException|RuntimeException invalid){log.error("[PDD] phase=COMMIT_RETRY file={} retained=true",retry,invalid);}
            long generation=MaterialRegistry.generation();
            wakeIndex.wake(tick,generation!=wakeGeneration,order);wakeGeneration=generation;
            int turns=order.size();
            while(turns-->0&&!order.isEmpty()&&used<workCap){
                String id=order.removeFirst();Job job=jobs.get(id);if(job==null)continue;
                if(job.parkedSince>=0){
                    job.parkedTicks+=Math.max(0,tick-job.parkedSince);
                    if(RogTrace.sample(Stage.R11,"STRESS_WAKE"))RogTrace.detail(Stage.R11,"STRESS_WAKE","job={} reason={} tick={} since={} invalidated={} generationChanged={}",job.id,job.parkedReason,tick,job.parkedSince,job.invalidated,generation!=job.reservation.materialGeneration());
                    job.parkedSince=-1;job.parkedReason="NONE";
                }
                if(job.pressureBytes==journal.activeBytes()&&job.pressureLogical==journal.activeLogicalBytes()&&tick<job.pressureRetryAt){job.pressureDeferrals++;order.addLast(id);continue;}
                job.pressureBytes=-1;
                if(tick<job.retryAt&&tick<deadline(job.reservation)&&!job.invalidated&&!job.finished
                        &&MaterialRegistry.generation()==job.reservation.materialGeneration()){
                    park(job,tick,job.retryAt,"DEPENDENCY");continue;
                }
                long before=progress(job);job.waitedThisTurn=false;job.validationRetry=false;
                job.observedTurns++;
                RogTrace.stressJob(job.id);
                try{step(job,tick);}catch(BudgetEnd exhausted){job.budgetEnds++;if(RogTrace.sample(Stage.R11,"WORK_BUDGET"))RogTrace.detail(Stage.R11,"WORK_BUDGET","job={} tick={} used={} cap={}",job.id,tick,used,workCap);/* exact shared allowance; preserve cursors */}
                catch(CapacityException pressure){
                    job.pressureDeferrals++;
                    // Quota pressure is not a corrupt save. Retry the exact job,
                    // keep its immutable prefix, and allow other jobs to drain.
                    long created=job.reservation.createdGameTick(),ttl=job.reservation.policy().ttlTicks();
                    long deadline=created>Long.MAX_VALUE-ttl?Long.MAX_VALUE:created+ttl;
                    job.pressureBytes=journal.activeBytes();job.pressureLogical=journal.activeLogicalBytes();job.pressureRetryAt=Math.min(deadline,tick>Long.MAX_VALUE-20?Long.MAX_VALUE:tick+20);
                    if(RogTrace.sample(Stage.R11,"CAPACITY_PRESSURE"))RogTrace.detail(Stage.R11,"CAPACITY_PRESSURE","job={} message={} activeBytes={} decodedBytes={} retryAt={}",job.id,pressure.getMessage(),job.pressureBytes,job.pressureLogical,job.pressureRetryAt);
                    if(++capacityRetries==1||capacityRetries%256==0)
                        log.warn("[PDD-STRESS-LEDGER] phase=PRESSURE id={} reason={} roots={} snapshot={} activeBytes={} decodedBytes={} activeRecords={} retries={} QReissue=false",
                                id,pressure.getMessage(),job.reservation.seeds().size(),job.snapshot.size(),journal.activeBytes(),journal.activeLogicalBytes(),journal.activeCount(),capacityRetries);
                }
                finally{RogTrace.stressJob(null);}
                if(jobs.containsKey(id)){
                    boolean progressed=progress(job)!=before&&!job.validationRetry;
                    if(progressed){job.lastProgressTick=tick;job.waitStreak=0;job.retryAt=0;}
                    else job.idleTurns++;
                    if(!progressed&&job.waitedThisTurn){
                        job.waitStreak=Math.min(5,job.waitStreak+1);
                        long delay=1L<<job.waitStreak;
                        job.retryAt=Math.min(deadline(job.reservation),tick>Long.MAX_VALUE-delay?Long.MAX_VALUE:tick+delay);
                    }
                    Entry current=journal.get(id);
                    if(job.finished&&tick<deadline(job.reservation)&&generation==job.reservation.materialGeneration()
                            &&StressResidualWait.readyForResidualWait(current,job.originsRecovered,job.deliveryIndex)){
                        // No planning or handoff remains; release only temporary
                        // graph state. Journal retains the immutable ledger and outputs.
                        releasePlanning(job);
                        park(job,tick,deadline(job.reservation),"RESIDUAL");
                    }else if(!job.finished&&!job.invalidated&&generation==job.reservation.materialGeneration()&&tick<job.retryAt){
                        park(job,tick,job.retryAt,"DEPENDENCY");
                    }else order.addLast(id);
                }
            }
            if(RogTrace.sample(Stage.R13,"STRESS_QUEUE"))RogTrace.detail(Stage.R13,"STRESS_QUEUE","gameTick={} jobs={} ready={} sleeping={} sessions={} work={} cap={} activeBytes={} decodedBytes={} worldOriginJobs={} plotOriginJobs={}",tick,jobs.size(),order.size(),wakeIndex.size(),activeSessions,used,workCap,journal.activeBytes(),journal.activeLogicalBytes(),worldOriginOrder.size(),plotOriginOrder.size());
            if(server.getTickCount()%100==0){ if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) log.info("[PDD-STRESS-LEDGER] phase=SUMMARY jobs={} work={} cap={} records={} fault=false seals={} handoffs={} unchangedSnapshotWritesAvoided={} unchangedSealWritesAvoided={} traceSuppressed={} activeRecords={} archivedRecords={} activeBytes={} decodedBytes={} worldOriginJobs={} plotOriginJobs={} pressureRetries={} archiveConflicts={} rollbackJobsReconciled={} {}",
                    jobs.size(),used,workCap,journal.size(),seals,handoffs,snapshotWritesAvoided,sealWritesAvoided,traceSuppressed,journal.activeCount(),journal.archivedCount(),journal.activeBytes(),journal.activeLogicalBytes(),worldOriginOrder.size(),plotOriginOrder.size(),capacityRetries,archiveConflicts,rollbackJobsReconciled,journal.cacheStatus()); }
        }catch(IOException|RuntimeException failure){
            faulted=true;log.error("[PDD-STRESS-LEDGER] phase=HALT reason=SAVE_OR_PLAN_FAILURE QReissue=false",failure);
        }
    }
    private void park(Job job,long tick,long wake,String reason){
        job.parkedSince=tick;job.parkedReason=reason;job.waitDeferrals++;
        wakeIndex.park(job.id,wake);
        if(RogTrace.sample(Stage.R11,"STRESS_WAIT_BEGIN"))RogTrace.detail(Stage.R11,"STRESS_WAIT_BEGIN","job={} reason={} tick={} wake={} originalDeadline={} lastWaitCell={} delivered={} idleTurns={}",job.id,reason,tick,wake,deadline(job.reservation),job.lastWaitCell,job.deliveryIndex,job.idleTurns);
    }
    private static long progress(Job job){
        // Monotone within an active phase (no equality dependency on graph iteration order).
        return (long)job.snapshot.size()+job.deliveryIndex+job.originIndex+job.validationIndex
                +(job.session==null?0:job.session.rootsResolved()+job.session.plannedNodes());
    }
    private boolean showTrace(){
        if(!TRACE||!log.isInfoEnabled()||shown>=MAX_LOGS){traceSuppressed++;return false;}
        shown++;return true;
    }
    private void step(Job job,long tick)throws IOException {
        Entry entry=journal.get(job.id);var r=job.reservation;
        if(job.clockRolledBack){cancelRolledBackJob(job,entry);return;}
        if(entry.phase()==Phase.CLOSED){
            if(!deliverOrigins(job))return;
            // A v4 CLOSED record claims handoff, not successful damage. Verify
            // every output without reissuing any missing receipt after a restore.
            while(job.deliveryIndex<entry.plans().size()){
                charge();var intent=derivedIntent(job,entry.plans().get(job.deliveryIndex));
                long ttl=r.policy().ttlTicks(),deadline=r.createdGameTick()>Long.MAX_VALUE-ttl?Long.MAX_VALUE:r.createdGameTick()+ttl;
                boolean durable=PlotKeyCodec.isPlotStorage(intent.key())?plot!=null&&plot.hasStressReceipt(intent,r.settings(),deadline)
                        :world!=null&&world.hasStressReceipt(intent,r.settings(),deadline);
                if(!durable){if(++archiveConflicts==1||archiveConflicts%256==0)
                    log.error("[PDD-STRESS-LEDGER] phase=ARCHIVE_WAIT id={} applyId={} reason=MISSING_OR_MISMATCHED_RECEIPT QReissue=false",job.id,intent.applyId());return;}
                job.deliveryIndex++;
            }
            archive(job);return;
        }
        boolean expired=tick<r.createdGameTick()||tick-r.createdGameTick()>=r.policy().ttlTicks();
        // Expiry is a durable transition, not a recurring per-tick charge. Repeating
        // it would consume a cap=1 allowance forever and starve delivery/acknowledgment.
        if(expired&&(entry.phase()==Phase.RESERVED||!entry.ledger().finished()||entry.ledger().pendingQ()!=0)){
            charge();journal.closeResidual(job.id,"ORIGINAL_TTL_UNUSED");job.finished=true;
            { if(RogTrace.eventSlot(Stage.R11,"TTL_EXPIRED"))RogTrace.detail(Stage.R11,"TTL_EXPIRED","job={} tick={} created={} deadline={} restored={} observedTurns={} budgetEnds={} pressureDeferrals={} snapshotCells={}",job.id,tick,r.createdGameTick(),deadline(r),job.restoredFromDisk,job.observedTurns,job.budgetEnds,job.pressureDeferrals,Math.max(job.retiredSnapshotCells,job.snapshot.size())); }
            entry=journal.get(job.id);
        }else if(MaterialRegistry.generation()!=r.materialGeneration()&&(!job.finished||entry.ledger()!=null&&entry.ledger().pendingQ()!=0)){
            charge();journal.closeResidual(job.id,"MATERIAL_GENERATION_CHANGED_UNUSED");job.finished=true;
            if(RogTrace.sample(Stage.R11,"MATERIAL_CHANGED_UNUSED"))RogTrace.detail(Stage.R11,"MATERIAL_CHANGED_UNUSED","job={} expected={} tick={}",job.id,r.materialGeneration(),tick);
            entry=journal.get(job.id);
        }else if(job.invalidated&&!job.finished&&job.validation==null&&job.session!=null){
            // Freeze planning while gathering all changed cells within the normal work budget.
            job.validation=new ArrayList<>(job.snapshot.entrySet());job.validationIndex=0;job.validationUnavailable=false;
        }else if(job.invalidated&&!job.finished&&(job.validation==null||job.validationIndex>=job.validation.size())){
            charge();
            if(RogTrace.eventSlot(Stage.R11,"STRESS_DIRTY_BATCH"))RogTrace.detail(Stage.R11,"STRESS_DIRTY_BATCH","job={} changedCells={} snapshotCells={} publishedPlans={} deadline={}",job.id,job.invalidatedCells.size(),job.snapshot.size(),entry.plans().size(),deadline(r));
            var repaired=StressSnapshotRepair.retire(entry,job.snapshot,job.invalidatedCells);
            if(repaired==null){
                journal.deferResidual(job.id,"SNAPSHOT_REPLACED_DEFERRED_BOUNDED");job.finished=true;job.repairing=false;
                { if(RogTrace.eventSlot(Stage.R11,"SNAPSHOT_INVALIDATED"))RogTrace.detail(Stage.R11,"SNAPSHOT_INVALIDATED","job={} tick={} changedCell={} changedCount={} publishedPlans={} result=UNPROVED_DEPENDENCY_DEFERRED originalDeadline={}",job.id,tick,job.invalidatedCell,job.invalidatedCells.size(),entry.plans().size(),deadline(r)); }
            }else{
                // RESERVED has no published prefix; persist retired graph cells now.
                // For SEALED, keep the prior graph durable until replay proves the
                // exact old prefix and partitions. A crash then revalidates the old graph.
                if(entry.phase()==Phase.RESERVED)journal.snapshot(job.id,repaired);
                if(job.session!=null){job.session=null;activeSessions--;}
                job.snapshot.clear();job.snapshot.putAll(repaired);job.probes.clear();
                job.validation=null;job.validationIndex=0;job.validationUnavailable=false;job.retryAt=0;job.waitStreak=0;
                job.invalidated=false;job.repairing=true;job.repairs++;
                { if(RogTrace.eventSlot(Stage.R11,"STRESS_PARTIAL_REPLAY"))RogTrace.detail(Stage.R11,"STRESS_PARTIAL_REPLAY","job={} tick={} changedCell={} changedCount={} frozenCells={} publishedPlans={} reservedQ={} originalDeadline={} QReissue=false",job.id,tick,job.invalidatedCell,job.invalidatedCells.size(),job.snapshot.size(),entry.plans().size(),r.reservedQ(),deadline(r)); }
            }
            job.invalidatedCells.clear();entry=journal.get(job.id);
        }
        boolean originsAttempted=!entry.holdsOrigins();
        if(originsAttempted)deliverOrigins(job);
        if(!job.finished){
            if(job.session==null){
                if(activeSessions>=StressScheduler.MAX_JOBS){job.sessionCapDeferrals++;return;}
                charge();job.session=new Session(r.seeds(),r.policy(),r.settings(),r.createdGameTick(),true);activeSessions++;
            }
            if(job.validation==null){
                int quantum=r.seeds().size()>256?LARGE_QUANTUM:QUANTUM;
                long probeStarted=workNow();
                try{
                    for(int i=0;i<quantum&&used<workCap;i++){
                        job.probes.advance(job.session,cell->frozen(job,cell),tick,this::charge);
                        if(job.session.finished()||job.session.waiting())break;
                    }
                }catch(BudgetEnd exhausted){job.budgetEnds++;/* persist the frozen partial operation too */}
                finally{workTime(WorkPhase.PROBE,probeStarted);}
                job.session.verify();
                // Before the last root, no derived plan can exist. Persist its
                // frozen observations, but do not repeatedly CAS the entire
                // growing graph. Validate once at the root publication barrier.
                if(!job.session.rootsExpanded()){
                    if(!job.repairing)journal.snapshot(job.id,job.snapshot);
                    return;
                }
                if(!entry.holdsOrigins()&&!job.session.finished()&&!job.session.waiting()&&r.seeds().size()>256){
                    // Let a large graph finish a bounded planning slice before
                    // revalidating its full prefix again. Direct roots already
                    // own their original durable partition.
                    if(!job.repairing)journal.snapshot(job.id,job.snapshot);
                    return;
                }
                // Persist observations before they may influence a later durable output.
                // Retain the validation cursor even when quota pressure prevents
                // this snapshot write. No output is published until sealProgress
                // durably writes the same frozen graph and exact plan together.
                // A published ordinary cell is already consumed; the mutation
                // watcher handles replacements and the commit has its own CAS.
                // Positional Copycat revisions still receive a live read.
                job.validation=new ArrayList<>();
                for(var probe:job.snapshot.entrySet()){
                    var saved=probe.getValue().node();
                    if(!job.published.contains(entry,probe.getKey())||saved!=null&&!saved.materialRevision().isEmpty())
                        job.validation.add(Map.entry(probe.getKey(),probe.getValue()));
                }
                job.validationIndex=0;job.validationUnavailable=false;
                if(entry.phase()==Phase.RESERVED&&!job.repairing){
                    journal.snapshot(job.id,job.snapshot);
                    if(journal.get(job.id)==entry)snapshotWritesAvoided++;
                }
            }
            long validateStarted=workNow();
            try{while(job.validationIndex<job.validation.size()&&used<workCap){
                var probe=job.validation.get(job.validationIndex);
                if(job.published.contains(entry,probe.getKey())){
                    // Already-paid nodes may have been removed by their own commit.
                    // For a surviving same-incarnation Copycat, however, a material edit
                    // must not drive additional propagation from the frozen graph.
                    var saved=probe.getValue().node();
                    if(saved!=null&&!saved.materialRevision().isEmpty()){
                        var now=live(job,probe.getKey());
                        if(now.state()==State.UNAVAILABLE){job.validationUnavailable=true;job.validationIndex++;continue;}
                        var current=now.node();
                        if(now.state()==State.DENIED||current!=null&&current.incarnation().equals(saved.incarnation())&&!current.materialRevision().equals(saved.materialRevision())){
                            invalidate(job,probe.getKey());
                        }
                    }else charge();
                    job.validationIndex++;continue;
                }
                // A frozen empty edge or denied sink can never grant new Q.
                // Replacing an old solid with DENIED must retain its old weight,
                // not re-read a replacement block or redistribute that branch.
                // Unloaded neighbors remain retries under the original deadline.
                if(probe.getValue().state()==State.UNAVAILABLE||StressSnapshotRepair.frozenSink(probe.getValue())){charge();job.validationIndex++;continue;}
                Probe actual=live(job,probe.getKey());
                if(actual.state()==State.UNAVAILABLE){job.validationUnavailable=true;job.validationIndex++;continue;}
                if(!actual.equals(probe.getValue())){
                    invalidate(job,probe.getKey());
                    if(RogTrace.evidenceSlot(Stage.R11,"STRESS_VALIDATION_SUMMARY")){
                        var saved=probe.getValue().node();var current=actual.node();
                        String reason=actual.state()==State.EMPTY?"TARGET_REMOVED":actual.state()==State.DENIED?"SAFETY_OR_OWNER_DENIED":saved!=null&&current!=null&&!saved.incarnation().equals(current.incarnation())?"TARGET_REPLACED":"FINGERPRINT_OR_MATERIAL_CHANGED";
                        RogTrace.detail(Stage.R11,"STRESS_VALIDATION_SUMMARY","job={} cell={} reason={} saved={} actual={} deadline={}",job.id,probe.getKey(),reason,probe.getValue(),actual,deadline(r));
                    }
                }
                job.validationIndex++;
            }}finally{workTime(WorkPhase.VALIDATE,validateStarted);}
            if(job.validationIndex<job.validation.size())return;
            if(job.invalidated)return;
            if(job.validationUnavailable){
                // An unavailable probe cannot authorize this plan. Retry the same
                // validation list, not the propagation session, after dependency backoff.
                job.validationIndex=0;job.validationUnavailable=false;job.validationRetry=true;job.waitedThisTurn=true;return;
            }
            // A replay has to retain every published node and settled partition.
            // Do not let a shortened/changed prefix throw a global journal fault.
            if(job.repairing){
                var verdict=StressSnapshotRepair.verifyPrefix(entry,job.session);
                if(verdict==StressSnapshotRepair.Verdict.INCOMPATIBLE){
                    charge();journal.deferResidual(job.id,"SNAPSHOT_REPLAY_PREFIX_OR_PARTITION_CHANGED");job.finished=true;job.repairing=false;
                    { if(RogTrace.eventSlot(Stage.R11,"STRESS_REPLAY_DEFERRED"))RogTrace.detail(Stage.R11,"STRESS_REPLAY_DEFERRED","job={} oldPlans={} replayPlans={} reason={} originalDeadline={}",job.id,entry.plans().size(),job.session.plannedNodes(),verdict,deadline(r)); }
                    job.validation=null;return;
                }
                if(verdict==StressSnapshotRepair.Verdict.WAIT){job.validation=null;return;}
            }
            // Recovery recomputes from saved graph; do not publish an incomplete old prefix.
            if(job.session.plannedNodes()>=entry.plans().size()){
                charge();var beforeSeal=journal.get(job.id);
                long sealStarted=workNow();
                try{journal.sealProgress(job.id,job.session,job.snapshot);}
                finally{workTime(WorkPhase.SEAL,sealStarted);}
                var sealed=journal.get(job.id);job.finished=job.session.finished();
                if(job.repairing){job.repairing=false;{ if(RogTrace.eventSlot(Stage.R11,"STRESS_REPLAY_SEALED"))RogTrace.detail(Stage.R11,"STRESS_REPLAY_SEALED","job={} publishedPrefix={} totalPlans={} pendingQ={} unusedQ={} originalDeadline={} QReissue=false",job.id,entry.plans().size(),sealed.plans().size(),sealed.ledger().pendingQ(),sealed.ledger().unusedQ(),deadline(r)); }}
                if(sealed!=beforeSeal&&RogTrace.eventSlot(Stage.R11,"RESPONSE_SUMMARY"))RogTrace.detail(Stage.R11,"RESPONSE_SUMMARY","job={} policy={} reservedQ={} directQ={} absorbedQ={} deformUnusedQ={} unusedQ={} pendingQ={} rootAndLoopBreakdown={} planCount={} actualCommit=NOT_IMPLIED",job.id,(r.policy().rootResponse()?"S1_ROOT_RESPONSE_ONCE":"S0_ROOT_NODE_ONCE")+(r.policy().parcelMerge()?"+S2_PARCEL":""),sealed.ledger().reservedQ(),sealed.ledger().directQ(),sealed.ledger().absorbedQ(),sealed.ledger().plasticUnusedQ(),sealed.ledger().unusedQ(),sealed.ledger().pendingQ(),job.session.unusedBreakdown(),sealed.plans().size());
                if(sealed!=beforeSeal&&RogTrace.eventSlot(Stage.R11,"STRESS_UNUSED_BREAKDOWN"))RogTrace.detail(Stage.R11,"STRESS_UNUSED_BREAKDOWN","job={} scope=SESSION_SEALED unusedQ={} breakdown={} pendingQ={} depthDeferred={} nodeDeferred={} directionalFallbacks={} nodes={} restored={} actualCommit=NOT_IMPLIED",job.id,sealed.ledger().unusedQ(),job.session.unusedBreakdown(),sealed.ledger().pendingQ(),job.session.depthDeferred(),job.session.nodeDeferred(),job.session.directionFallbacks(),job.session.plannedNodes(),job.restoredFromDisk);
                if(sealed==beforeSeal)sealWritesAvoided++;
                else{
                    seals++;
                    if(RogTrace.sample(Stage.R11,"SEALED"))RogTrace.detail(Stage.R11,"SEALED","job={} reservedQ={} absorbedQ={} directQ={} plasticUnusedQ={} unusedQ={} pendingQ={} nodes={} deadline={}",job.id,sealed.ledger().reservedQ(),sealed.ledger().absorbedQ(),sealed.ledger().directQ(),sealed.ledger().plasticUnusedQ(),sealed.ledger().unusedQ(),sealed.ledger().pendingQ(),sealed.plans().size(),deadline(r));
                    if(showTrace()){ if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) log.info("[PDD-STRESS-LEDGER] phase=SEALED id={} Q={} absorbed={} direct={} plasticReservedUnused={} unused={} deferred={} nodes={} deadline={}",
                            job.id,sealed.ledger().reservedQ(),sealed.ledger().absorbedQ(),sealed.ledger().directQ(),sealed.ledger().plasticUnusedQ(),sealed.ledger().unusedQ(),sealed.ledger().pendingQ(),sealed.plans().size(),deadline(r)); }
                }
                entry=sealed;
            }
            job.validation=null;
        }
        if(job.finished&&job.session!=null){job.session=null;activeSessions--;}
        entry=journal.get(job.id);
        if(entry.holdsOrigins()||(!originsAttempted&&!deliverOrigins(job))||!job.originsRecovered)return;
        int handoffs=0;
        while(job.deliveryIndex<entry.plans().size()&&handoffs++<QUANTUM&&used<workCap){
            charge();var plan=entry.plans().get(job.deliveryIndex);
            var directOrigin=job.responseOrigins.get(plan.node().cell());
            if(directOrigin!=null&&tick<=deadline(r)){
                boolean settled=PlotKeyCodec.isPlotStorage(directOrigin.key())
                        ?plot!=null&&plot.stressOriginSettled(directOrigin,r.settings(),deadline(r))
                        :world!=null&&world.stressOriginSettled(directOrigin,r.settings(),deadline(r));
                if(!settled)break; // do not overtake PREPARED or DEFERRED direct work
            }
            var intent=derivedIntent(job,plan);var key=intent.key();
            long handoffStarted=workNow();
            boolean accepted;
            try{accepted=PlotKeyCodec.isPlotStorage(key)?plot!=null&&plot.offerStress(entry,plan,intent,job.deliveryIndex)
                    :world!=null&&world.offerStress(entry,plan,intent,job.deliveryIndex);}
            finally{workTime(WorkPhase.HANDOFF,handoffStarted);}
            if(RogTrace.sample(Stage.R11,accepted?"HANDOFF_ACCEPTED":"HANDOFF_WAIT"))RogTrace.detail(Stage.R11,accepted?"HANDOFF_ACCEPTED":"HANDOFF_WAIT","job={} applyId={} key={} depth={} incomingQ={} fixedIncrement={} index={} total={} accepted={}",job.id,intent.applyId(),key,plan.depth(),plan.incomingQ(),plan.plan().fixedIncrement(),job.deliveryIndex,entry.plans().size(),accepted);
            if(!accepted)break;
            job.deliveryIndex++;this.handoffs++;
            if(showTrace()){ if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) log.info("[PDD-STRESS-APPLY] phase=DURABLE_HANDOFF id={} origin={} owner={} position={},{},{} depth={} incomingQ={} fixedDamage={} status=QUEUED_OR_TERMINAL_NOT_ASSUMED_APPLIED",
                    intent.applyId(),job.id,key.dimension(),key.x(),key.y(),key.z(),plan.depth(),plan.incomingQ(),plan.plan().fixedIncrement()); }
        }
        if(entry.phase()==Phase.SEALED&&entry.ledger().finished()&&entry.ledger().pendingQ()==0&&job.deliveryIndex>=entry.plans().size()){
            archive(job);
        }
    }
    private void cancelRolledBackJob(Job job,Entry entry)throws IOException {
        var r=job.reservation;
        int batch=0;
        while(job.originIndex<job.orderedOrigins.size()&&used<workCap
                &&originsThisTick<MAX_ORIGINS_PER_TICK&&batch++<MAX_ORIGINS_PER_TICK/2){
            charge();originsThisTick++;
            var origin=job.orderedOrigins.get(job.originIndex);
            boolean cancelled=PlotKeyCodec.isPlotStorage(origin.key())
                    ?plot!=null&&plot.cancelStressOriginOnRollback(origin,r.settings(),deadline(r))
                    :world!=null&&world.cancelStressOriginOnRollback(origin,r.settings(),deadline(r));
            if(!cancelled)return;
            job.originIndex++;
        }
        if(job.originIndex<job.orderedOrigins.size())return;
        job.originsRecovered=true;
        batch=0;
        while(job.deliveryIndex<entry.plans().size()&&used<workCap&&batch++<QUANTUM){
            charge();var plan=entry.plans().get(job.deliveryIndex);
            var intent=derivedIntent(job,plan);
            boolean cancelled=PlotKeyCodec.isPlotStorage(intent.key())
                    ?plot!=null&&plot.cancelStressOutputOnRollback(entry,plan,intent,job.deliveryIndex)
                    :world!=null&&world.cancelStressOutputOnRollback(entry,plan,intent,job.deliveryIndex);
            if(!cancelled)return;
            job.deliveryIndex++;
        }
        if(job.deliveryIndex>=entry.plans().size())archive(job);
    }
    private Deque<String> originOrder(Job job){return job.plotOrigins?plotOriginOrder:worldOriginOrder;}
    private static long deadline(Reservation r){
        return StressCommitHandoff.deadline(r.createdGameTick(),r.policy().ttlTicks());
    }
    /** The reservation is the durable input spool. No source is dropped merely
     * because the direct receipt queue is temporarily full. Preserve each
     * grant's reverse-layer order and do not overtake older same-domain jobs. */
    private boolean deliverOrigins(Job job)throws IOException{
        if(job.originsRecovered)return true;
        var pending=originOrder(job);
        if(!job.id.equals(pending.peekFirst()))return false;
        var r=job.reservation;
        int batch=0;
        while(job.originIndex<job.orderedOrigins.size()&&used<workCap
                &&originsThisTick<MAX_ORIGINS_PER_TICK&&batch++<MAX_ORIGINS_PER_TICK/2){
            charge();originsThisTick++;
            var origin=job.orderedOrigins.get(job.originIndex);
            boolean accepted=job.plotOrigins
                    ?plot!=null&&plot.recoverStressOrigin(origin,r.settings(),r.createdGameTick(),r.policy().ttlTicks())
                    :world!=null&&world.recoverStressOrigin(origin,r.settings(),r.createdGameTick(),r.policy().ttlTicks());
            if(!accepted){
                if(RogTrace.sample(Stage.R11,"ORIGIN_WAIT"))RogTrace.detail(Stage.R11,"ORIGIN_WAIT","job={} applyId={} plot={} delivered={} total={} deadline={} tick={}",job.id,origin.applyId(),job.plotOrigins,job.originIndex,job.orderedOrigins.size(),deadline(r),lastTick);
                if(job.lastQueuePressureLog==Long.MIN_VALUE||lastTick-job.lastQueuePressureLog>=100){
                    job.lastQueuePressureLog=lastTick;
                    if(showTrace()){ if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) log.info("[PDD-STRESS-LEDGER] phase=ORIGIN_WAIT id={} applyId={} owner={} delivered={} total={} deadline={} gameTick={} QReissue=false",
                            job.id,origin.applyId(),job.plotOrigins?"PLOT":"WORLD",job.originIndex,job.orderedOrigins.size(),deadline(r),lastTick); }
                }
                return false;
            }
            if(RogTrace.sample(Stage.R11,"ORIGIN_ACCEPTED"))RogTrace.detail(Stage.R11,"ORIGIN_ACCEPTED","job={} applyId={} plot={} index={} total={}",job.id,origin.applyId(),job.plotOrigins,job.originIndex,job.orderedOrigins.size());
            job.originIndex++;
        }
        if(job.originIndex<job.orderedOrigins.size())return false;
        job.originsRecovered=true;pending.removeFirst();return true;
    }
    private void archive(Job job)throws IOException {
        // Retirement is not a damage/mutation operation; delaying it does not
        // change any Q or original TTL. Bound migration fsync bursts per tick.
        if(archivesThisTick>=MAX_ARCHIVES_PER_TICK||archivesThisTick>0&&System.nanoTime()-archiveStartedNanos>=2_000_000L)return;
        charge();if(archivesThisTick++==0)archiveStartedNanos=System.nanoTime();
        Entry entry=journal.get(job.id);
        long archiveStarted=workNow();
        try{journal.compactHandoff(job.id);}
        finally{workTime(WorkPhase.ARCHIVE,archiveStarted);}
        if(job.clockRolledBack){
            for(var plan:entry.plans())rollbackOutputs.remove(applyId(job.id,plan.node().cell()));
            rollbackJobsRemaining--;
            rollbackJobsReconciled++;
        }
        { if(RogTrace.eventSlot(Stage.R11,"STRESS_JOB_SUMMARY"))RogTrace.detail(Stage.R11,"STRESS_JOB_SUMMARY","job={} restored={} phase={} reason={} created={} deadline={} turns={} idleTurns={} parkedTicks={} budgetEnds={} pressureDeferrals={} snapshotCells={} planCount={} delivered={} origins={} rollback={} sessionCapDeferrals={} waitDeferrals={} lastProgressTick={} lastWaitCell={} invalidatedCell={} partialRepairs={} ledger={}",job.id,job.restoredFromDisk,entry.phase(),entry.reason(),job.reservation.createdGameTick(),deadline(job.reservation),job.observedTurns,job.idleTurns,job.parkedTicks,job.budgetEnds,job.pressureDeferrals,Math.max(job.retiredSnapshotCells,job.snapshot.size()),entry.plans().size(),job.deliveryIndex,job.originIndex,job.clockRolledBack,job.sessionCapDeferrals,job.waitDeferrals,job.lastProgressTick,job.lastWaitCell,job.invalidatedCell,job.repairs,entry.ledger()); }
        remove(job);
    }
    private static WorldCommitCore.Intent derivedIntent(Job job,PlannedNode plan){
        var r=job.reservation;var key=StressCommitHandoff.keyFor(plan.node().cell(),plan.node().fingerprint());
        long event=r.origins().isEmpty()?r.createdGameTick():r.origins().getFirst().eventTick();
        return new WorldCommitCore.Intent(applyId(job.id,plan.node().cell()),key,plan.node().incarnation(),
                plan.incomingQ(),plan.node().material(),r.materialGeneration(),event,false,plan.node().materialRevision());
    }
    private void releasePlanning(Job job){
        if(job.session!=null){job.session=null;activeSessions--;}
        job.retiredSnapshotCells=Math.max(job.retiredSnapshotCells,job.snapshot.size());
        job.snapshot.clear();job.validation=null;job.probes.clear();job.invalidatedCells.clear();job.published.clear();job.observedPlotOwners.clear();
        for(var cell:job.watched){
            Set<String> owners=watches.get(cell);if(owners==null)continue;owners.remove(job.id);
            if(owners.isEmpty()){
                watches.remove(cell);var key=StressCommitHandoff.keyFor(cell,"PDD:STRESS_RELEASE");
                if(PlotKeyCodec.isPlotStorage(key)){if(plot!=null)plot.watchStress(key,false);}
                else if(world!=null)world.watchStress(key,false);
            }
        }
        job.watched.clear();
    }
    private void remove(Job job){
        jobs.remove(job.id);releasePlanning(job);
        if(!job.originsRecovered&&!job.clockRolledBack)originOrder(job).remove(job.id);
        for(var origin:job.reservation.origins())originJobs.remove(origin.applyId(),job.id);
    }
    public void stop(){
        for(var job:new ArrayList<>(jobs.values()))remove(job);
        wakeIndex.clear();order.clear();originJobs.clear();rollbackOutputs.clear();
    }
}

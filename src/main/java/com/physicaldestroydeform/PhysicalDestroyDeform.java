package com.physicaldestroydeform;

import com.physicaldestroydeform.diagnostics.LogSelection;
import com.physicaldestroydeform.diagnostics.RogTrace;
import com.physicaldestroydeform.diagnostics.RogTrace.Stage;
import com.physicaldestroydeform.stress.StressRuntime;
import com.physicaldestroydeform.diagnostics.RuntimeDiagnostics;
import com.physicaldestroydeform.diagnostics.RuntimeDiagnostics.Phase;
import com.physicaldestroydeform.diagnostics.PddDiagnostics;
import com.physicaldestroydeform.material.MaterialRegistry;
import com.physicaldestroydeform.material.TargetMaterials;
import com.physicaldestroydeform.world.WorldCommitService;
import com.physicaldestroydeform.world.WorldBlockMutationTracker;
import com.physicaldestroydeform.world.NativeLineageTransfer;
import com.physicaldestroydeform.world.LineageRecovery;
import com.physicaldestroydeform.plot.PlotCommitService;
import com.physicaldestroydeform.plot.PlotPhysicsProbe;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server lifecycle for materials, recovery and bounded commit services. */
@Mod(PhysicalDestroyDeform.MOD_ID)
public final class PhysicalDestroyDeform {
    public static final String MOD_ID = "physical_destroy_deform";
    public static final String BUILD_VERSION = "0.6.1-newFix";
    private static final Logger LOGGER = LoggerFactory.getLogger(PhysicalDestroyDeform.class);
    private final RuntimeDiagnostics runtimeDiagnostics=new RuntimeDiagnostics();
    private MinecraftServer activeServer;
    private boolean mutationHalted;
    private WorldCommitService worldCommit;
    private PlotCommitService plotCommit;
    private StressRuntime stress;

    public PhysicalDestroyDeform() {
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        LOGGER.info("[PDD] modId={} version={} design=IDS-1.0.19", MOD_ID, BUILD_VERSION);
        PddDiagnostics.runModelSelfTest(LOGGER);
    }

    private void onServerStarted(ServerStartedEvent event) {
        // A new integrated server may reuse the same JVM; discard prior session diagnostics.
        activeServer=event.getServer();
        mutationHalted=false;
        RogTrace.start();
        runtimeDiagnostics.reset(reportNow());
        TargetMaterials.clearSession();
        PlotPhysicsProbe.clear();
        LOGGER.info("[PDD-SESSION] phase=START serverIdentity={} mode={} logs={}",System.identityHashCode(activeServer),com.physicaldestroydeform.diagnostics.DiagnosticMode.current(),LogSelection.summary());
        MaterialRegistry.rebuild(event.getServer(), LOGGER);
        { if(RogTrace.legacySlot(LogSelection.Channel.COPYCAT)) LOGGER.info("[PDD-COPYCAT] phase=START compatibility={} policy={}",
                com.physicaldestroydeform.material.CopycatMaterial.compatibilityStatus(),com.physicaldestroydeform.material.CopycatMaterial.POLICY); }
        // Registry mismatch is external compatibility evidence, not a reason to remap blocks.
        var catwalk=net.minecraft.resources.ResourceLocation.tryParse("copycats:copycat_catwalk");
        if(catwalk!=null){ if(RogTrace.legacySlot(LogSelection.Channel.COPYCAT)) LOGGER.info("[PDD-COPYCAT] phase=REGISTRY id={} blockRegistered={} itemRegistered={} authority=NONE",
                catwalk,net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(catwalk),net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(catwalk)); }
        LOGGER.info("[PDD-LOGS] phase=START {}",LogSelection.startupReport());
        try {
            worldCommit=new WorldCommitService(event.getServer(),
                    com.physicaldestroydeform.DamageModel.Settings.fromSystemProperties(),LOGGER);
        }catch(java.io.IOException|RuntimeException unsafeJournal){
            // Never switch on World mutations without an initialized durable journal.
            worldCommit=null;
            LOGGER.error("[PDD-SAVE] phase=START status=DISABLED reason=JOURNAL_INIT_FAILED " +
                    "worldMutation=OFF",unsafeJournal);
        }
        try {
            plotCommit=new PlotCommitService(event.getServer(),
                    DamageModel.Settings.fromSystemProperties(),LOGGER);
            WorldBlockMutationTracker.attachPlot(plotCommit);
        }catch(java.io.IOException|RuntimeException unsafePlotJournal){
            plotCommit=null;
            WorldBlockMutationTracker.attachPlot(null);
            LOGGER.error("[PDD-PLOT] phase=START status=DISABLED reason=JOURNAL_INIT_FAILED " +
                    "plotMutation=OFF worldMutation=UNCHANGED",unsafePlotJournal);
        }
        LineageRecovery.start(worldCommit,plotCommit,event.getServer());
        try {
            stress=new StressRuntime(event.getServer(),worldCommit,plotCommit,LOGGER);
        }catch(java.io.IOException|RuntimeException unsafeStressJournal){
            // Do not execute pending origins without their reservation hold/recovery contract.
            LineageRecovery.clear();
            cleanup("world",()->{if(worldCommit!=null)try{worldCommit.stop();}finally{worldCommit=null;}});
            cleanup("plot",()->{if(plotCommit!=null)try{plotCommit.stop();}finally{plotCommit=null;}});
            WorldBlockMutationTracker.attach(null);
            WorldBlockMutationTracker.attachPlot(null);
            LOGGER.error("[PDD-STRESS-LEDGER] phase=START status=HALTED reason=JOURNAL_INIT_FAILED mutations=OFF",unsafeStressJournal);
        }
        LOGGER.warn("[PDD-NCB] status=SOURCE_UNAVAILABLE reason=NO_VERIFIED_NATIVE_CONTACT_ABI collisionDamage=OFF");
    }
    /** Mark an in-game test interval in the server log. */
    private void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("pdd")
                .requires(source->source.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("mark")
                        .then(net.minecraft.commands.Commands.argument("label",com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                .executes(context->{
                                    String label=com.mojang.brigadier.arguments.StringArgumentType.getString(context,"label");
                                    var server=context.getSource().getServer();
                                    long tick=server==null?-1:server.getTickCount();
                                    LOGGER.info("[PDD-MARK] label=\"{}\" serverTick={} by={}",label,tick,context.getSource().getTextName());
                                    context.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("[PDD] mark "+label+" @tick "+tick),true);
                                    return 1;
                                }))));
    }
    private void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer()==null) MaterialRegistry.rebuild(event.getPlayerList().getServer(), LOGGER);
    }
    private void onServerStopped(ServerStoppedEvent event) {
        if(activeServer!=null&&activeServer!=event.getServer())return;
        // ServerStopped preserves the existing checkpoint ordering and native callback contract.
        // Each cleanup owns its failures so a failed checkpoint cannot retain later session resources.
        boolean clean=cleanup("lineage-stack",NativeLineageTransfer::expire);
        clean&=cleanup("lineage-recovery",LineageRecovery::clear);
        clean&=cleanup("stress",()->{if(stress!=null)try{stress.stop();}finally{stress=null;}});
        clean&=cleanup("world",()->{if(worldCommit!=null)try{worldCommit.stop();}finally{worldCommit=null;}});
        WorldBlockMutationTracker.attach(null);WorldBlockMutationTracker.attachPlot(null);
        clean&=cleanup("plot",()->{if(plotCommit!=null)try{plotCommit.stop();}finally{plotCommit=null;}});
        clean&=cleanup("material-cache",TargetMaterials::clearSession);
        clean&=cleanup("material-registry",MaterialRegistry::clear);
        clean&=cleanup("plot-probe",PlotPhysicsProbe::clear);
        RogTrace.stop();
        activeServer=null;
        runtimeDiagnostics.reset(reportNow());
        LOGGER.info("[PDD-SESSION] phase=STOP cleanup={} worldMutation=STOPPED",clean?"CLOSED":"CLEANUP_FAILED");
        LOGGER.info("[PDD-0.6.0] phase=STOP state={} worldMutation=STOPPED",clean?"CLEARED":"CLEANUP_FAILED");
    }
    private static boolean cleanup(String component,Runnable action){
        try{action.run();return true;}
        catch(RuntimeException|LinkageError failed){LOGGER.error("[PDD-SESSION] cleanup={} status=FAILED",component,failed);return false;}
    }
    private void haltMutations(RuntimeException failure){
        if(mutationHalted)return;
        mutationHalted=true;
        // Keep the shared stress reservation holds alive until shutdown. Never
        // enqueue into a stopped service or release a pending origin on I/O failure.
        if(worldCommit!=null)worldCommit.lineageFault(failure);
        if(plotCommit!=null)plotCommit.lineageFault(failure);
        LineageRecovery.clear();
        WorldBlockMutationTracker.attach(null);WorldBlockMutationTracker.attachPlot(null);
        LOGGER.error("[PDD-SESSION] phase=HALT mutations=OFF reason=COMMIT_FAULT wal=RETAINED",failure);
    }
    private void checkReceiptHealth(){
        if(!mutationHalted&&((worldCommit!=null&&worldCommit.lineageJournal().receiptLookupFaulted())
                ||(plotCommit!=null&&plotCommit.lineageJournal().receiptLookupFaulted())))
            haltMutations(new IllegalStateException("RECEIPT_DISK_LOOKUP_FAILED"));
    }
    private static final boolean PERF_LOGS=LogSelection.enabled(LogSelection.Channel.PERF);
    private static final boolean TIMED_REPORTS=PERF_LOGS||LogSelection.enabled(LogSelection.Channel.STORAGE)||LogSelection.enabled(LogSelection.Channel.STRESS);
    private static long perfNow(){return PERF_LOGS?System.nanoTime():0;}
    private static long reportNow(){return TIMED_REPORTS?System.nanoTime():0;}
    private void recordPhase(Phase phase,long start){if(PERF_LOGS)runtimeDiagnostics.recordPhase(phase,perfNow()-start);}
    private void onServerTick(ServerTickEvent.Post event) {
        if(activeServer!=event.getServer())return;
        long started=perfNow();
        RogTrace.begin(event.getServer().getTickCount());
        try{processServerTick(event);}
        finally{
            long ended=reportNow();if(PERF_LOGS)runtimeDiagnostics.recordTick(ended-started);
            RogTrace.endTick();
            if(TIMED_REPORTS&&runtimeDiagnostics.reportDue(ended)){
                try{if(RogTrace.sample(Stage.R13,"REPORT"))RogTrace.detail(Stage.R13,"REPORT","serverTick={} mutationHalted={} worldAvailable={} plotAvailable={} stressAvailable={}",event.getServer().getTickCount(),mutationHalted,worldCommit!=null,plotCommit!=null,stress!=null);runtimeDiagnostics.log(LOGGER);TargetMaterials.logPerformance(LOGGER);
                    if(worldCommit!=null){{ if(RogTrace.legacySlot(LogSelection.Channel.STORAGE)) LOGGER.info("[PDD-STORAGE-PERF] owner=WORLD {}",worldCommit.storagePerformance()); }
                        { if(RogTrace.legacySlot(LogSelection.Channel.STORAGE)) LOGGER.info("[PDD-JOURNAL-IO] owner=WORLD {}",worldCommit.ioPerformance()); }}
                    if(plotCommit!=null){{ if(RogTrace.legacySlot(LogSelection.Channel.STORAGE)) LOGGER.info("[PDD-STORAGE-PERF] owner=PLOT {}",plotCommit.storagePerformance()); }
                        { if(RogTrace.legacySlot(LogSelection.Channel.STORAGE)) LOGGER.info("[PDD-JOURNAL-IO] owner=PLOT {}",plotCommit.ioPerformance()); }}
                    if(stress!=null){ if(RogTrace.legacySlot(LogSelection.Channel.STRESS)) LOGGER.info("[PDD-STRESS-IO] {}",stress.ioPerformance()); }}
                catch(RuntimeException|LinkageError unavailable){LOGGER.warn("[PDD-PERFORMANCE] status=DIAGNOSTICS_UNAVAILABLE",unavailable);}
            }
            recordPhase(Phase.DIAGNOSTICS,ended);
        }
    }
    private void processServerTick(ServerTickEvent.Post event) {
        long phaseStart=perfNow();
        checkReceiptHealth();
        NativeLineageTransfer.expire();
        LineageRecovery.tick(event.getServer());
        recordPhase(Phase.LINEAGE,phaseStart);
        checkReceiptHealth();
        phaseStart=perfNow();
        try{if(!mutationHalted&&stress!=null)stress.tick();}
        finally{recordPhase(Phase.STRESS,phaseStart);}
        checkReceiptHealth();
        phaseStart=perfNow();
        try{
        if(!mutationHalted&&worldCommit!=null) {
            try {worldCommit.tick(event.getServer().getTickCount());}
            catch(RuntimeException commitError) {
                LOGGER.error("[PDD-COMMIT] phase=TICK status=FAULT reason=UNEXPECTED_COMMIT_ERROR",commitError);
                haltMutations(commitError);
            }
        }
        }finally{recordPhase(Phase.WORLD_COMMIT,phaseStart);}
        checkReceiptHealth();
        phaseStart=perfNow();
        try{
        if(!mutationHalted&&plotCommit!=null){
            try {plotCommit.tick(event.getServer().getTickCount());}
            catch(RuntimeException commitError){
                LOGGER.error("[PDD-PLOT] phase=TICK status=FAULT reason=UNEXPECTED_COMMIT_ERROR",commitError);
                haltMutations(commitError);
            }
        }
        }finally{recordPhase(Phase.PLOT_COMMIT,phaseStart);}
        checkReceiptHealth();
    }
}

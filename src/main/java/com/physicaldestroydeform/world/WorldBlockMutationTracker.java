package com.physicaldestroydeform.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper.AssemblyTransform;

/** Only registered damaged / pending world positions are observed; never scans the world. */
public final class WorldBlockMutationTracker {
    private static volatile WorldCommitService service;
    private static volatile com.physicaldestroydeform.plot.PlotCommitService plotService;
    private WorldBlockMutationTracker() {}
    public static void attach(WorldCommitService next) { service=next; }
    public static void attachPlot(com.physicaldestroydeform.plot.PlotCommitService next) { plotService=next; }
    public static void beginNativeLineage(ServerLevel level,AssemblyTransform transform,Iterable<BlockPos> positions){
        NativeLineageTransfer.begin(service,plotService,level,transform,positions);
    }
    public static void onSetBlockState(Level level,BlockPos pos,BlockState previous,BlockState next) {
        // rootFix3-fix: stamp only this block's section (server side); evidence only, never throws.
        if(!level.isClientSide()){
            try{com.physicaldestroydeform.collision.RootFix3ShapeRevision.changed(level.dimension().location().toString(),pos.getX(),pos.getY(),pos.getZ());}
            catch(RuntimeException|LinkageError unavailable){com.physicaldestroydeform.collision.RootFix3ShapeRevision.changed();}
        }
        NativeLineageTransfer.observe(level,pos,previous,next);
        WorldCommitService active=service;
        if(active!=null&&!level.isClientSide() && previous!=null)
            active.beforeBlockReplacement(level,pos,previous,next);
        var plot=plotService;
        if(plot!=null && level instanceof net.minecraft.server.level.ServerLevel serverLevel)
            plot.onBlockReplacement(serverLevel,pos,previous,next);
    }
}

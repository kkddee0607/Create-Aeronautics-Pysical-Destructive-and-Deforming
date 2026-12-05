package com.physicaldestroydeform.mixin;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import net.minecraft.server.level.ServerLevel;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.physicaldestroydeform.plot.PlotPhysicsProbe;

/** Observe Plot mass lifecycle before the physics tick. */
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class PlotPhysicsProbeMixin {
    @Shadow @Final private ServerLevel level;
    // Actual Sable 2.0.6 Rapier JAR field: map from native runtime IDs to owners.
    @Shadow @Final private Int2ObjectMap<ServerSubLevel> activeSubLevels;

    @Inject(method="prePhysicsTicks()V",at=@At("HEAD"),remap=false,require=1)
    private void pdd$beforeNativePhysics(CallbackInfo ci) {
        try {PlotPhysicsProbe.beforeNativeTick(level,activeSubLevels);}
        catch(RuntimeException|LinkageError observerError) {NativeCollisionTelemetry.observerError();}
    }

}

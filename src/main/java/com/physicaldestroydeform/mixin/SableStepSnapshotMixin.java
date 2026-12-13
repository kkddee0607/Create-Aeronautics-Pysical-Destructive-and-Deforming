package com.physicaldestroydeform.mixin;

import com.physicaldestroydeform.collision.SableFrameCapture;
import com.physicaldestroydeform.collision.MomentumStepCapture;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sable 2.0.6 exact call sites, verified via javap. Both hooks require matching
 * bytecode; no dependence on the NeoForge-only event class in sable-common Maven.
 * Pre executes after Sable's own prePhysicsTick event, before applyQueuedForces and solver.
 * Post executes after Sable's own postPhysicsTick event, after its pose updates.
 */
@Mixin(value = SubLevelPhysicsSystem.class, remap = false)
public abstract class SableStepSnapshotMixin {
    @Inject(method = "tickPipelinePhysics(Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Ldev/ryanhcode/sable/platform/SableEventPublishPlatform;prePhysicsTick(Ldev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem;D)V"),
            require = 1, remap = false)
    private void pdd$beforeSolver(ServerSubLevelContainer container, CallbackInfo ci) {
        SableFrameCapture.onPre((SubLevelPhysicsSystem)(Object)this);
    }

    // Observe exactly the dt passed to the original solver, after applyQueuedForces.
    // The original invocation is outside the observer's exception handler and is called once.
    @WrapOperation(method = "tickPipelinePhysics(Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;)V",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/PhysicsPipeline;physicsTick(D)V"),
            require = 1, remap = false)
    private void pdd$measureNativeStep(PhysicsPipeline pipeline, double dt, Operation<Void> original) {
        var system=(SubLevelPhysicsSystem)(Object)this;
        MomentumStepCapture.Frame before=null;
        try {before=MomentumStepCapture.before(system,pipeline,dt);}
        catch(RuntimeException|LinkageError ignored) { /* read-only observer */ }
        try{original.call(pipeline,dt);}
        catch(RuntimeException|Error failure){
            com.physicaldestroydeform.collision.ImpulseObserver.end();
            throw failure;
        }
        try {MomentumStepCapture.after(system,pipeline,before);}
        catch(RuntimeException|LinkageError ignored) { /* preserve original return */ }
    }

    @Inject(method = "tickPipelinePhysics(Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Ldev/ryanhcode/sable/platform/SableEventPublishPlatform;postPhysicsTick(Ldev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem;D)V"),
            require = 1, remap = false)
    private void pdd$afterSolver(ServerSubLevelContainer container, CallbackInfo ci) {
        SableFrameCapture.onPost((SubLevelPhysicsSystem)(Object)this);
    }
}

package com.physicaldestroydeform.diagnostics;

import com.physicaldestroydeform.BlockDamageState;
import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.ImpactSample;
import com.physicaldestroydeform.collision.ImpactMath;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import com.physicaldestroydeform.MaterialProperties;
import com.physicaldestroydeform.material.HardnessScale;
import org.slf4j.Logger;

/** Synthetic model sanity checks. These are NOT evidence of live Sable integration. */
public final class PddDiagnostics {
    private PddDiagnostics() {}
    public static boolean runModelSelfTest(Logger logger) {
        int checks = 0;
        try {
            MaterialProperties material = new MaterialProperties(128, 25, 40);
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST material_properties status=PASS hardness={} ductilityPercent={} elasticityPercent={}",
                    material.hardness(), material.ductilityPercent(), material.elasticityPercent());
            checks++;
            double direct = DamageModel.effectiveLocalDamage(10, material);
            near(10.0 * DamageModel.hardnessFactor(material,DamageModel.Settings.defaults()), direct);
            near(direct, DamageModel.effectiveLocalDamage(10, new MaterialProperties(128, 100, 40)));
            near(10.0 * DamageModel.elasticityTransmission(material,DamageModel.Settings.defaults()),
                    DamageModel.neighborStress(10,material));
            var plan=DamageModel.plan(5.0,material,new BlockDamageState(),DamageModel.Settings.defaults());
            near(5.0,plan.accountedQ());
            if(plan.fixedIncrement()<=0 || plan.plannedRemainderU8()<0 || plan.plannedRemainderU8()>255)
                throw new IllegalStateException("fixed-point or Q accounting invalid");
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST damage_model status=PASS revision={} " +
                    "directDamage={} rawDamage={} fixedIncrement={} elasticityOnce=true plasticStressUnused=true",
                    DamageModel.ALGORITHM_REVISION,direct,plan.rawDamage(),plan.fixedIncrement());
            checks++;
            ImpactSample impact = new ImpactSample(20, 2, 5);
            near(2, DamageModel.baseDamageFromEnergy(impact, 10));
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST impact_sample status=PASS scope=SYNTHETIC_ONLY");
            checks++;
            BlockDamageState state = new BlockDamageState();
            state.addDamage(7); state.addDeformation(3); state.setCrackVisual(9);
            BlockDamageState roundtrip = BlockDamageState.unpack24(state.pack24());
            if (roundtrip.damage() != 7 || roundtrip.deformation() != 3 || roundtrip.crackVisual() != 9)
                throw new IllegalStateException("packed state mismatch");
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST block_damage_state status=PASS packed24={}", state.pack24());
            checks++;
            var hit = new CollisionObservation.BlockCoordinate(1, 64, 1);
            var record = new CollisionObservation(0, 0, "synthetic", "unknown", hit, null, 0, 0, 0, -1.25, false);
            ObservationBuffer buffer = new ObservationBuffer(1);
            if (!buffer.record(record) || buffer.record(record) || buffer.droppedCount() != 1)
                throw new IllegalStateException("bounded observation mismatch");
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST observation_buffer status=PASS capacity=1 dropped=1");
            checks++;
            if (HardnessScale.fromMinecraft(0, 0) != 0 || HardnessScale.fromMinecraft(-1, 0) != 255
                    || HardnessScale.fromMinecraft(55, 1200,1) != 255)
                throw new IllegalStateException("hardness conversion boundaries mismatch");
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST hardness_scale status=PASS empty=0 unbreakable=255 saturated=255");
            checks++;
            Vec zero=new Vec(0,0,0), normal=new Vec(1,0,0);
            var pre=new com.physicaldestroydeform.collision.MomentumImpactSolver.State(2,zero,new Vec(-4,0,0),zero,ImpactMath.Tensor.zero());
            var post=new com.physicaldestroydeform.collision.MomentumImpactSolver.State(2,zero,zero,zero,ImpactMath.Tensor.zero());
            var measured=com.physicaldestroydeform.collision.MomentumImpactSolver.solve(
                java.util.List.of(new com.physicaldestroydeform.collision.MomentumImpactSolver.Motion("body",pre,post,zero,zero)),
                java.util.List.of(new com.physicaldestroydeform.collision.MomentumImpactSolver.Patch("contact","body",null,zero,normal)),
                new com.physicaldestroydeform.collision.MomentumImpactSolver.Options(1,.05,1e-8,256,128));
            if(!measured.converged())throw new IllegalStateException("synthetic momentum solve failed");
            near(8,measured.normalImpulses().get("contact"));
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-MOMENTUM] SELFTEST status=PASS syntheticImpulse={} scope=SYNTHETIC_ONLY",measured.normalImpulses().get("contact"));
            checks++;
            if(LogSelection.enabled(LogSelection.Channel.PERF))logger.info("[PDD-DIAG] SELFTEST_SUMMARY status=PASS checks={} scope=API_INDEPENDENT_SYNTHETIC_ONLY liveCollisionObserved=false", checks);
            return true;
        } catch (RuntimeException exception) {
            logger.error("[PDD-DIAG] SELFTEST_SUMMARY status=FAIL completed={}", checks, exception);
            return false;
        }
    }
    private static void near(double expected, double actual) {
        if (!Double.isFinite(actual) || Math.abs(expected - actual) > 1e-9)
            throw new IllegalStateException("expected " + expected + ", actual " + actual);
    }
}

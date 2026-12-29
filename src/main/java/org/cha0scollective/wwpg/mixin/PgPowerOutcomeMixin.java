package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import np.PointScope;
import org.cha0scollective.wwpg.bridge.SubstepAcceptance;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.solver.IMNA;
import org.patryk3211.powergrid.electricity.sim.solver.JavaMNA;
import org.patryk3211.powergrid.electricity.sim.solver.NativeMNA;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Capture the actual numerical result before upper hooks can change the warm-up counter. */
@Mixin(value = ElectricalNetwork.class, remap = false)
abstract class PgPowerOutcomeMixin implements PointScope.PowerDecision {
    @Unique private boolean wwpg$rejectedPower;

    @Override public boolean wwpg$rejectedPower() {
        return wwpg$rejectedPower;
    }

    // An upper hook can invoke another substep or change the solver before wire callbacks.
    // Each call owns its own decision, including during unwinding after an exception.
    @WrapMethod(method = "singleTick")
    private void wwpg$powerFrame(Operation<Void> tick) {
        boolean parent = wwpg$rejectedPower;
        wwpg$rejectedPower = false;
        try {
            tick.call();
        } finally {
            wwpg$rejectedPower = parent;
        }
    }

    @WrapOperation(method = "singleTick", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/sim/solver/IMNA;singleTick()V"))
    private void wwpg$checkTrial(IMNA solver, Operation<Void> solve) {
        if (!PointScope.scheduled((ElectricalNetwork) (Object) this)
                || (solver.getClass() != JavaMNA.class && solver.getClass() != NativeMNA.class)) {
            solve.call(solver);
            return;
        }
        var state = (PgSolverStateAccessor) solver;
        int warmBefore = state.wwpg$warmUpTicks();
        solve.call(solver);
        wwpg$rejectedPower = !solver.isConverged()
                && !SubstepAcceptance.settling(warmBefore, state.wwpg$warmUpTicks(), false);
    }
}

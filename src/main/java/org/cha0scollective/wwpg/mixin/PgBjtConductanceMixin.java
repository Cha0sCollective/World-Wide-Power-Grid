package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import np.NominalBjt;
import np.PointScope;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** A difficult solve elsewhere on the rail must not add a 1 kΩ load to each transistor. */
@Mixin(value = BJTWire.class, remap = false)
public abstract class PgBjtConductanceMixin implements NominalBjt {
    @WrapMethod(method = "startIteration(I)V")
    private void wwpg$markTransistorStamps(int iteration, Operation<Void> original) {
        var bjt = (BJTWire) (Object) this;
        var scope = bjt.getClass() == BJTWire.class ? PointScope.scheduledOwner(bjt.getNetwork()) : null;
        if (scope == null) {
            original.call(iteration);
            return;
        }
        var previous = scope.swapTransistor(bjt);
        try {
            original.call(iteration);
        } finally {
            scope.swapTransistor(previous);
        }
    }

    @ModifyConstant(method = "startIteration(I)V", constant = @Constant(doubleValue = 1e-3),
            require = 1, allow = 1)
    private double wwpg$scheduledLeakage(double original) {
        var bjt = (BJTWire) (Object) this;
        return bjt.getClass() == BJTWire.class && PointScope.scheduled(bjt.getNetwork())
                ? LEAKAGE_SIEMENS : original;
    }
}

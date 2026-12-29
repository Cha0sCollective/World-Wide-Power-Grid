package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import np.PointScope;
import org.cha0scollective.wwpg.bridge.PropertyCurrentSourceWire;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** PG 0.6.2 drops deltas below G_MIN*0.1 while its wire still stores the new G.
 * Preserve CEE properties, switched grounds and scheduled PG transistor stamps. */
@Mixin(value = ElectricalNetwork.class, remap = false)
public abstract class PropertyConductanceMixin implements PointScope.PassiveStamps {
    // PG can intentionally skip a small passive change or accept a raw matrix
    // edit. A wire-based late proposal then lacks the actual stamped values.
    // Keep running the ordinary solver until PG reassembles this network.
    @Unique private boolean np$passiveStampsKnown;

    @Unique private boolean np$assembling;

    @Override public boolean np$canReassemble() {
        return !np$assembling && np$passiveStampsKnown;
    }

    // Never carry a previous build's trust into a partial or failed build.
    // A nested assembly or an external change during this build invalidates it.
    @WrapMethod(method = "populateConductanceMatrix")
    private void np$assemblingStamps(Operation<Void> original) {
        boolean nested = np$assembling;
        np$assembling = true;
        np$passiveStampsKnown = !nested;
        try {
            original.call();
        } catch (Throwable error) {
            np$passiveStampsKnown = false;
            throw error;
        } finally {
            np$assembling = nested;
        }
    }

    @Inject(method = "alterConductanceMatrix", at = @At("HEAD"))
    private void np$externalChange(int row, int column, double change, CallbackInfo ci) {
        if (change != 0) np$passiveStampsKnown = false;
    }

    @ModifyConstant(method = "updateConductance", constant = @Constant(doubleValue = 1e-9))
    private double wwpg$keepPropertyConductance(double threshold, AbstractElectricWire wire, double change) {
        if (np$assembling && change != 0) np$passiveStampsKnown = false;
        // Keep the native no-op path for exactly unchanged parameters.
        if (wire instanceof PropertyCurrentSourceWire) return Double.MIN_VALUE;
        if (change != 0 && Math.abs(change) < threshold) {
            if (PointScope.isTransistorStamp((ElectricalNetwork) (Object) this, wire)) return Double.MIN_VALUE;
            // Against another weak ground even a sub-nS change can move the
            // absolute rail voltage significantly. Use PG's existing stamp path.
            if (wire != null && wire.getClass() == SwitchedWire.class
                    && ((wire.getNode1() == null) != (wire.getNode2() == null))) return Double.MIN_VALUE;
            np$passiveStampsKnown = false;
        }
        return threshold;
    }
}

package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.contactor.ContactorBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ContactorBlockEntity.class, remap = false)
abstract class PgContactorRebuildMixin {
    @Unique private boolean wwpg$closing;

    // PG retires the open switches after 100 ticks. setState(true) reconstructs
    // them synchronously before it publishes state, plays audio and notifies links.
    @WrapOperation(method = "setState", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/base/ElectricBehaviour;rebuildCircuit(Z)V"))
    private void wwpg$rebuildClosingContacts(ElectricBehaviour circuit, boolean external,
                                             Operation<Void> original, boolean requested) {
        boolean prior = wwpg$closing;
        wwpg$closing = requested;
        try { original.call(circuit, external); }
        finally { wwpg$closing = prior; }
    }

    @ModifyExpressionValue(method = "buildCircuit", at = @At(value = "FIELD",
            target = "Lorg/patryk3211/powergrid/electricity/contactor/ContactorBlockEntity;state:Z"), require = 3)
    private boolean wwpg$buildRequestedPoles(boolean state) {
        return state || wwpg$closing;
    }
}

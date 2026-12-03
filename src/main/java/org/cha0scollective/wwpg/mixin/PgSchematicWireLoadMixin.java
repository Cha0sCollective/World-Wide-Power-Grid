package org.cha0scollective.wwpg.mixin;

import net.minecraft.nbt.CompoundTag;
import org.cha0scollective.wwpg.compat.schematic.PgSchematicWires;
import org.patryk3211.powergrid.electricity.wire.BaseWireEntity;
import org.patryk3211.powergrid.electricity.wire.IWireEndpoint;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A wire loaded by the schematic printer must not join the live circuit until it is ticking. */
@Mixin(value = BaseWireEntity.class, remap = false)
abstract class PgSchematicWireLoadMixin {
    @Shadow protected IWireEndpoint endpoint1;
    @Shadow protected IWireEndpoint endpoint2;
    @Shadow protected byte deferEndpointResolution;
    @Unique private boolean wwpg$pendingSchematicAttachment;

    @Inject(method = "readAdditionalSaveData", at = @At("HEAD"))
    private void wwpg$readSchematicAttachment(CompoundTag tag, CallbackInfo callback) {
        wwpg$pendingSchematicAttachment = tag.getBoolean(PgSchematicWires.DEFER_ATTACHMENT);
    }

    @Redirect(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/wire/BaseWireEntity;setEndpoint1(Lorg/patryk3211/powergrid/electricity/wire/IWireEndpoint;)V"))
    private void wwpg$loadFirstEndpoint(BaseWireEntity wire, IWireEndpoint endpoint) {
        if (wwpg$pendingSchematicAttachment && !wire.level().isClientSide) {
            endpoint1 = endpoint;
            wire.redeferEndpoints();
        } else {
            wire.setEndpoint1(endpoint);
        }
    }

    @Redirect(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/wire/BaseWireEntity;setEndpoint2(Lorg/patryk3211/powergrid/electricity/wire/IWireEndpoint;)V"))
    private void wwpg$loadSecondEndpoint(BaseWireEntity wire, IWireEndpoint endpoint) {
        if (wwpg$pendingSchematicAttachment && !wire.level().isClientSide) {
            endpoint2 = endpoint;
            wire.redeferEndpoints();
        } else {
            wire.setEndpoint2(endpoint);
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void wwpg$savePendingSchematicAttachment(CompoundTag tag, CallbackInfo callback) {
        // Create serializes in-flight cannon entities when the world is saved.
        if (wwpg$pendingSchematicAttachment) tag.putBoolean(PgSchematicWires.DEFER_ATTACHMENT, true);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void wwpg$finishSchematicAttachment(CallbackInfo callback) {
        if (wwpg$pendingSchematicAttachment && deferEndpointResolution == 0) wwpg$pendingSchematicAttachment = false;
    }
}

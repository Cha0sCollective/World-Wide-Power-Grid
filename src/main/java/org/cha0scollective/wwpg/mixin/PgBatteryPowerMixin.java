package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerLevel;
import org.cha0scollective.wwpg.experimental.PgTickPower.BatterySource;
import org.patryk3211.powergrid.electricity.battery.BatteryBlockEntity;
import org.patryk3211.powergrid.electricity.battery.MultiBlockBatteryEntity;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BatteryBlockEntity.class, remap = false)
abstract class PgBatteryPowerMixin {
    @Shadow protected VoltageSourceCoupling sourceCoupling;

    // Leave potato batteries and third-party charge rules alone.
    @ModifyArg(method = "buildCircuit", index = 0, at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/base/IElectricEntity$CircuitBuilder;addInternalNode(Ljava/lang/Class;[Ljava/lang/Object;)Lorg/patryk3211/powergrid/electricity/sim/node/INode;"))
    private Class<?> wwpg$measureBattery(Class<?> type) {
        return ((Object) this).getClass() == MultiBlockBatteryEntity.class && type == VoltageSourceCoupling.class
                ? BatterySource.class : type;
    }

    // Keep PG's one-step path, capacity limits, parameter update and notifications.
    @Inject(method = "electricalTick", at = @At("HEAD"), cancellable = true)
    private void wwpg$holdIncompletePower(CallbackInfo ci) {
        if (!(sourceCoupling instanceof BatterySource source)
                || !(((BatteryBlockEntity) (Object) this).getLevel() instanceof ServerLevel level)) return;
        var network = source.getNetwork();
        if (network == null || network.getMultiTick() > 1
                && (!source.power.take(level, network) || Math.abs(source.power.meanWatts()) > Float.MAX_VALUE)) {
            ci.cancel();
        }
    }

    @ModifyExpressionValue(method = "electricalTick", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/battery/BatteryBlockEntity;calculatePower()F"))
    private float wwpg$storedPower(float instantaneous) {
        return sourceCoupling instanceof BatterySource source && wwpg$averaging(source)
                ? (float) source.power.meanWatts() : instantaneous;
    }

    @ModifyArg(method = "electricalTick", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/base/ThermalBehaviour;applyTickPower(D)V"))
    private double wwpg$resistiveLoss(double instantaneous) {
        return sourceCoupling instanceof BatterySource source && wwpg$averaging(source)
                ? source.power.meanHeat() : instantaneous;
    }

    private boolean wwpg$averaging(BatterySource source) {
        return ((BatteryBlockEntity) (Object) this).getLevel() instanceof ServerLevel
                && source.getNetwork() != null && source.getNetwork().getMultiTick() > 1;
    }
}

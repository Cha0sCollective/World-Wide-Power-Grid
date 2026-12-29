package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import org.cha0scollective.wwpg.experimental.PgTickPower.MeterShunt;
import org.patryk3211.powergrid.electricity.base.IElectricEntity.CircuitBuilder;
import org.patryk3211.powergrid.electricity.gauge.EnergyMeterBlockEntity;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = EnergyMeterBlockEntity.class, remap = false)
abstract class PgEnergyMeterMixin {
    @Shadow private ElectricWire series;
    @Shadow private ElectricWire shunt;

    @WrapOperation(method = "buildCircuit", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lorg/patryk3211/powergrid/electricity/base/IElectricEntity$CircuitBuilder;connect(FLorg/patryk3211/powergrid/electricity/sim/node/IElectricNode;Lorg/patryk3211/powergrid/electricity/sim/node/IElectricNode;)Lorg/patryk3211/powergrid/electricity/sim/ElectricWire;"))
    private ElectricWire wwpg$measureShunt(CircuitBuilder builder, float resistance, IElectricNode a,
                                           IElectricNode b, Operation<ElectricWire> original) {
        if (((Object) this).getClass() != EnergyMeterBlockEntity.class) return original.call(builder, resistance, a, b);
        var wire = new MeterShunt(resistance, a, b, series);
        builder.add(wire);
        return wire;
    }

    // Replace only I * V. PG retains Wh/kWh conversion, rollover and comparator pulses.
    @Definition(id = "current", method = "Lorg/patryk3211/powergrid/electricity/sim/ElectricWire;current()D")
    @Definition(id = "voltage", method = "Lorg/patryk3211/powergrid/electricity/sim/ElectricWire;potentialDifference()D")
    @Expression("?.current() * ?.voltage()")
    @ModifyExpressionValue(method = "tick", at = @At("MIXINEXTRAS:EXPRESSION"))
    private double wwpg$meanPower(double instantaneous) {
        if (!(shunt instanceof MeterShunt meter)
                || !(((EnergyMeterBlockEntity) (Object) this).getLevel() instanceof ServerLevel level)) return instantaneous;
        var network = meter.getNetwork();
        if (network == null || series.getNetwork() != network || !meter.isConverged()) return 0;
        if (network.getMultiTick() <= 1) return instantaneous;
        return meter.reading.take(level, network) ? meter.reading.meanWatts() : 0;
    }
}

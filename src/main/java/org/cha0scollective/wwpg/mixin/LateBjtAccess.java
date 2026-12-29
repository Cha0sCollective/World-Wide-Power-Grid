package org.cha0scollective.wwpg.mixin;

import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.patryk3211.powergrid.electricity.sim.special.CompoundWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Seed the Newton limiter references only before a full PG validation callback. */
@Mixin(value = BJTWire.class, remap = false)
public interface LateBjtAccess {
    @Accessor("prevEmitter") void np$seedEmitter(double voltage);
    @Accessor("prevCollector") void np$seedCollector(double voltage);
    @Accessor("saturationCurrent") double np$saturation();
    @Accessor("emitterResistance") double np$emitterResistance();
    @Accessor("collectorResistance") double np$collectorResistance();
    @Accessor("forwardGain") double np$forwardGain();
    @Accessor("reverseGain") double np$reverseGain();
    @Accessor("pnp") int np$sign();
    @Accessor("OmegaLogE") double np$omegaE();
    @Accessor("OmegaLogC") double np$omegaC();
    @Accessor("Vcrit") double np$criticalVoltage();
    @Accessor("collectorBase") CompoundWire.ConductanceWire np$collectorBaseWire();
    @Accessor("collectorEmitterR") CompoundWire.ConductanceWire np$leakageWire();
}

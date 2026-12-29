package org.cha0scollective.wwpg.mixin;

import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BJTWire.class, remap = false)
public interface BjtWireAccessor {
    @Accessor("collector") IElectricNode wwpg$collector();
}

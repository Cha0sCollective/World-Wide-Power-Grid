package org.cha0scollective.wwpg.mixin;

import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "org.patryk3211.powergrid.electricity.sim.special.BJTWire$CrossWire", remap = false)
public interface BjtCrossWireAccessor {
    @Accessor("base") IElectricNode wwpg$base();
}

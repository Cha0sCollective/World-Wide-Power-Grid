package org.cha0scollective.wwpg.mixin;

import java.util.List;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.special.CompoundWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = CompoundWire.class, remap = false)
public interface PgCompoundWireAccessor {
    @Accessor("wires") List<AbstractElectricWire> wwpg$internalWires();
}

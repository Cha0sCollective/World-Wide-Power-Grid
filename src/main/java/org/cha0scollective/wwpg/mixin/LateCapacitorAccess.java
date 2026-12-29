package org.cha0scollective.wwpg.mixin;

import org.patryk3211.powergrid.electricity.sim.special.CapacitorWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The real static residual callback has already prepared Ieq for this substep. */
@Mixin(value = CapacitorWire.class, remap = false)
public interface LateCapacitorAccess {
    @Accessor("capacitance") double np$capacitance();
    @Accessor("V") double np$voltage();
    @Accessor("Iprev") double np$previousCurrent();
    @Accessor("Ieq") double np$equivalentCurrent();
}

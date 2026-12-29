package org.cha0scollective.wwpg.mixin;

import java.util.Map;
import java.util.Set;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read only during a scheduled solver callback. Never retain the returned PG collections. */
@Mixin(value = ElectricalNetwork.class, remap = false)
public interface LateNetworkAccess {
    @Accessor("addGMin") boolean np$automaticReference();
    @Accessor("leafNodes") Map<?, ?> np$leaves();
    @Accessor("leafInnerHooks") Set<?> np$leafHooks();
    @Accessor("outerHooks") Set<?> np$outerHooks();
    @Accessor("multiHooks") Set<?> np$multiHooks();
    @Accessor("couplings") Set<?> np$couplings();
    @Accessor("residuals") Set<?> np$residuals();
}

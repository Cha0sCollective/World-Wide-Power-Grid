package org.cha0scollective.wwpg.mixin;

import net.minecraft.world.level.Level;
import org.cha0scollective.wwpg.wiring.TerminalCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
abstract class LevelTerminalCacheMixin implements TerminalCache.Owner {
    @Unique private TerminalCache wwpg$terminalCache = new TerminalCache();

    @Override
    public TerminalCache wwpg$terminalCache() {
        return wwpg$terminalCache;
    }

    @Override
    public void wwpg$discardTerminalCache() {
        wwpg$terminalCache = null;
    }
}

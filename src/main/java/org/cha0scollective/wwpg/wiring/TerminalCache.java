package org.cha0scollective.wwpg.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.cha0scollective.wwpg.extension.ApiElectric;

import java.util.HashMap;
import java.util.Map;

/** Transient terminal adapters and diagnostics owned by one logical level. */
public final class TerminalCache {
    public interface Owner {
        TerminalCache wwpg$terminalCache();
        void wwpg$discardTerminalCache();
    }

    private final Map<BlockPos, CeeElectric> cee = new HashMap<>();
    private final Map<BlockPos, ApiElectric> api = new HashMap<>();
    private final Map<BlockPos, String> apiFailures = new HashMap<>();

    /** Null after this level has unloaded. Discovery must not recreate a discarded cache. */
    public static TerminalCache get(Level level) {
        return level == null ? null : ((Owner) level).wwpg$terminalCache();
    }

    public static void unload(Level level) {
        ((Owner) level).wwpg$discardTerminalCache();
    }

    public Map<BlockPos, CeeElectric> cee() { return cee; }
    public Map<BlockPos, ApiElectric> api() { return api; }
    public Map<BlockPos, String> apiFailures() { return apiFailures; }
}

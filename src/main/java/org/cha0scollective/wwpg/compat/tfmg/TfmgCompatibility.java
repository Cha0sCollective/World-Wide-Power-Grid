package org.cha0scollective.wwpg.compat.tfmg;

import java.nio.file.Files;
import net.neoforged.fml.loading.LoadingModList;

/** Inspect capabilities without loading either fork's optional electrical classes. */
public final class TfmgCompatibility {
    private TfmgCompatibility() {}
    public static boolean useLegacyBridge(boolean installed, boolean legacy, boolean cee) {
        return installed && (legacy || !cee);
    }
    public static boolean legacyBridge(boolean installed) {
        if (!installed) return false;
        var mods = LoadingModList.get();
        var file = mods == null ? null : mods.getModFileById("tfmg");
        if (file == null) return installed;
        boolean legacy = Files.isRegularFile(file.getFile().findResource(
                "com/drmangotea/tfmg/content/electricity/base/IElectric.class"));
        boolean cee = Files.isRegularFile(file.getFile().findResource(
                "com/drmangotea/tfmg/content/electricity/base/CEEElectricBlockEntity.class"));
        return useLegacyBridge(installed, legacy, cee);
    }
}

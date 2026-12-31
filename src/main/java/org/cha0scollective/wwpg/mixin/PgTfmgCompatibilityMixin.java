package org.cha0scollective.wwpg.mixin;

import dev.architectury.platform.Platform;
import org.cha0scollective.wwpg.compat.tfmg.TfmgCompatibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets="org.patryk3211.powergrid.forge.PowerGridImpl", remap=false)
public abstract class PgTfmgCompatibilityMixin {
    @Redirect(method="<init>", at=@At(value="INVOKE",
            target="Ldev/architectury/platform/Platform;isModLoaded(Ljava/lang/String;)Z"), require=1)
    private static boolean wwpg$electricalCapabilities(String mod) {
        boolean installed = Platform.isModLoaded(mod);
        return mod.equals("tfmg") ? TfmgCompatibility.legacyBridge(installed) : installed;
    }
}

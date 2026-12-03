package org.cha0scollective.wwpg.mixin;

import com.simibubi.create.content.schematics.SchematicItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.cha0scollective.wwpg.compat.schematic.PgSchematicWires;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SchematicItem.class, remap = false)
abstract class CreateSchematicSettingsMixin {
    @Inject(method = "getSettings(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructurePlaceSettings;",
            at = @At("RETURN"))
    private static void wwpg$transformPgWires(ItemStack stack, boolean processNbt,
            CallbackInfoReturnable<StructurePlaceSettings> callback) {
        callback.getReturnValue().addProcessor(PgSchematicWires.INSTANCE);
    }
}

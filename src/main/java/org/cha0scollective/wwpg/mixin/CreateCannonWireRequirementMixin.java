package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import java.util.List;
import net.minecraft.world.level.Level;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import org.patryk3211.powergrid.electricity.wire.WireEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SchematicannonBlockEntity.class, remap = false)
abstract class CreateCannonWireRequirementMixin {
    @Shadow public List<LaunchedItem> flyingBlocks;

    @WrapOperation(method = "tickPrinter", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;getCurrentRequirement()Lcom/simibubi/create/content/schematics/requirement/ItemRequirement;"))
    private ItemRequirement wwpg$skipExistingWire(SchematicPrinter printer, Operation<ItemRequirement> original) {
        var requirement = original.call(printer);
        if (requirement.isInvalid() || printer.getPrintStage() != SchematicPrinter.PrintStage.ENTITIES) return requirement;

        // Create can restart its print from the beginning after loading a save.
        // A connection that has already been paid for should not be launched again.
        boolean[] connected = {false};
        var cannon = (SchematicannonBlockEntity) (Object) this;
        printer.handleCurrentTarget((pos, state, block) -> {}, (pos, entity) -> {
            if (entity instanceof WireEntity wire
                    && wire.getEndpoint1() instanceof BlockWireEndpoint first
                    && wire.getEndpoint2() instanceof BlockWireEndpoint second) {
                connected[0] = wwpg$hasConnection(cannon.getLevel(), first, second);
            }
        });
        return connected[0] ? ItemRequirement.INVALID : requirement;
    }

    private boolean wwpg$hasConnection(Level level, BlockWireEndpoint first, BlockWireEndpoint second) {
        if (level.hasChunkAt(first.getPos()) && level.hasChunkAt(second.getPos())) {
            var from = first.getElectricBehaviour(level);
            var to = second.getElectricBehaviour(level);
            if ((from != null && from.hasConnection(first, second))
                    || (to != null && to.hasConnection(second, first))) return true;
        }
        for (var launched : flyingBlocks) {
            if (launched instanceof LaunchedItem.ForEntity inFlight && inFlight.entity instanceof WireEntity wire
                    && ((first.equals(wire.getEndpoint1()) && second.equals(wire.getEndpoint2()))
                    || (first.equals(wire.getEndpoint2()) && second.equals(wire.getEndpoint1())))) return true;
        }
        return false;
    }
}

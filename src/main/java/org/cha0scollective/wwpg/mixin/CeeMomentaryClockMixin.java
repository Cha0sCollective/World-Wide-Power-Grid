package org.cha0scollective.wwpg.mixin;

import com.george_vi.electroenergetics.content.cut_off_switch.MomentarySwitchDevice;
import com.george_vi.electroenergetics.content.cut_off_switch.SwitchingBehaviour;
import com.george_vi.electroenergetics.content.electrical_panel.attachments.MomentarySwitchPanelAttachment;
import com.george_vi.electroenergetics.foundation.nodes.Node;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** A momentary pulse uses gameplay ticks even when there is no accepted electrical sample. */
@Mixin(value = {MomentarySwitchDevice.class, MomentarySwitchPanelAttachment.class}, remap = false)
abstract class CeeMomentaryClockMixin {
    @Group(name = "momentaryVoltage", min = 1, max = 1)
    @WrapOperation(method = "postTick", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/george_vi/electroenergetics/simulation/SimulationResults;getVoltageAt(Lnet/minecraft/core/BlockPos;II)D"))
    private double wwpg$blockVoltage(SimulationResults results, BlockPos pos, int first, int second,
                                     Operation<Double> read) {
        return results == null ? Double.NaN : read.call(results, pos, first, second);
    }

    @Group(name = "momentaryVoltage", min = 1, max = 1)
    @WrapOperation(method = "postTick", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/george_vi/electroenergetics/simulation/SimulationResults;getVoltageAt(Lcom/george_vi/electroenergetics/foundation/nodes/Node;Lcom/george_vi/electroenergetics/foundation/nodes/Node;)D"))
    private double wwpg$panelVoltage(SimulationResults results, Node first, Node second, Operation<Double> read) {
        return results == null ? Double.NaN : read.call(results, first, second);
    }

    @WrapOperation(method = "postTick", at = @At(value = "INVOKE",
            target = "Lcom/george_vi/electroenergetics/content/cut_off_switch/SwitchingBehaviour;postTick(DLnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/Level;)V"))
    private void wwpg$updateContacts(SwitchingBehaviour contact, double volts, Vec3 position, Level level,
                                     Operation<Void> update) {
        if (Double.isFinite(volts)) {
            update.call(contact, volts, position, level);
        } else if (contact.isClosed) {
            contact.state = SwitchingBehaviour.SwitchState.CLOSED;
            contact.isArcing = false;
        } else if (contact.state == SwitchingBehaviour.SwitchState.CLOSED) {
            contact.state = SwitchingBehaviour.SwitchState.OPENING;
        }
    }
}
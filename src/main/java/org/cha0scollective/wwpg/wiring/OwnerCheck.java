package org.cha0scollective.wwpg.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.george_vi.electroenergetics.content.electrical_panel.ElectricalPanelBlock;
import com.george_vi.electroenergetics.content.electrical_panel.ElectricalPanelBlockEntity;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import org.cha0scollective.wwpg.experimental.CeeStateGeometry;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.creative.CreativeResistorBlock;
import org.patryk3211.powergrid.electricity.creative.CreativeResistorBlockEntity;
import org.patryk3211.powergrid.circuits.circuitboard.CircuitBoardBlock;
import org.patryk3211.powergrid.circuits.circuitboard.CircuitBoardBlockEntity;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

/** Guard only built-in lookups with understood, read-only terminal selection. */
final class OwnerCheck {
    static final boolean REVIEWED=reviewed();
    // Reviewed CEE panel ownership and terminal lookups only. Keep unknown versions on full walks.
    private static boolean reviewedCee(String version){
        return "1.21.1-1.1.4".equals(version) || "1.21.1-1.1.5".equals(version);
    }
    private static boolean reviewed(){
        var mods=net.neoforged.fml.ModList.get();
        if(mods==null || !mods.getModContainerById("electroenergetics")
                .filter(mod -> reviewedCee(mod.getModInfo().getVersion().toString())).isPresent()
                || !mods.getModContainerById("powergrid")
                .filter(mod -> "0.6.2".equals(mod.getModInfo().getVersion().toString())).isPresent())return false;
        try{
            return ElectricalPanelBlock.class.getMethod("isNodeAccessible",Level.class,BlockPos.class,BlockState.class,int.class)
                    .getDeclaringClass()==ElectricalDeviceBlock.class &&
                CircuitBoardBlockEntity.class.getMethod("getBehaviour",Level.class,BlockPos.class,BlockState.class)
                    .getDeclaringClass()==IElectric.class &&
                CreativeResistorBlock.class.getMethod("getBehaviour",Level.class,BlockPos.class,BlockState.class)
                    .getDeclaringClass()==IElectric.class;
        }catch(ReflectiveOperationException | SecurityException ex){return false;}
    }
    static int check(ServerLevel level, TerminalCache cache, BlockWireEndpoint ep, OwnedFloatingNode expected) {
        var at=ep.getPos();
        int pin=ep.getTerminal();
        if(pin<0||at.getClass()!=BlockPos.class)return 1;
        var chunk=level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        if(!Terminals.canReuseChunk(level,at,chunk) || chunk.getBlockEntityNbt(at)!=null)return 2;
        var state=chunk.getBlockState(at);
        var be=chunk.getBlockEntities().get(at);
        if(be==null||be.isRemoved()||be.getLevel()!=level||be.getBlockState()!=state||!at.equals(be.getBlockPos()))return 3;
        var block=state.getBlock();
        if(be instanceof IElectric || block instanceof IElectric){
            if(!((block.getClass()==CreativeResistorBlock.class && be.getClass()==CreativeResistorBlockEntity.class
                            && !(be instanceof IElectric)) ||
                     (block.getClass()==CircuitBoardBlock.class && be.getClass()==CircuitBoardBlockEntity.class)))return 4;
            // IElectric.getBehaviour calls this exact Create lookup on the current block entity.
            var behaviour=BlockEntityBehaviour.get(be,ElectricBehaviour.TYPE);
            if(behaviour==null || behaviour.getClass()!=ElectricBehaviour.class)return 5;
            if(behaviour.getTerminal(pin)!=expected)return 6;
            return 0;
        }
        var adapter=cache.cee().get(at);
        if(adapter==null || !adapter.sameAddress(level,at,block))return 7;
        if(block.getClass()==ElectricalPanelBlock.class){
            if(pin>=24 || be.getClass()!=ElectricalPanelBlockEntity.class)return 8;
            var attachments=((ElectricalPanelBlockEntity)be).getAttachments();
            if(attachments==null)return 9;
            boolean live=false;
            for(var part:attachments){
                if(part==null)continue;
                if(part.nodes==null)return 10;
                for(var node:part.nodes){
                    if(node==null||node.getClass()!=InWorldNode.class||node.id()<0||node.id()>=24)return 11;
                    if(node.id()==pin)live=true;
                }
            }
            return live?0:12;
        }
        if(!CeeStateGeometry.stateOnly(block.getClass()))return 13;
        var g=CeeStateGeometry.snapshot(adapter.block(),level,at,state);
        return g!=null && g.nativeIds().contains(pin) ? 0:14;
    }
}

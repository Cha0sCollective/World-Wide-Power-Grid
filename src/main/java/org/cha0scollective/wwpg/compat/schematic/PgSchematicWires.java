package org.cha0scollective.wwpg.compat.schematic;

import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.patryk3211.powergrid.collections.ModdedEntities;
import org.patryk3211.powergrid.electricity.wire.WireEndpointType;
import org.patryk3211.powergrid.electricity.wire.WireEntity;

public final class PgSchematicWires extends StructureProcessor {
    public static final PgSchematicWires INSTANCE = new PgSchematicWires();
    public static final String DEFER_ATTACHMENT = "wwpg:SchematicWire";
    private static final Vec3 ROUTED_WIRE_GRID_CENTER = new Vec3(1.0 / 32, 1.0 / 32, 1.0 / 32);

    private PgSchematicWires() {
    }

    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            register(ModdedEntities.HANGING_WIRE.get());
            register(ModdedEntities.BLOCK_WIRE.get());
        });
    }

    private static void register(EntityType<?> type) {
        var registry = SchematicRequirementRegistries.ENTITIES;
        if (registry.get(type) == null) registry.register(type, PgSchematicWires::requireWire);
    }

    private static ItemRequirement requireWire(Entity entity) {
        if (!(entity instanceof WireEntity wire) || wire.getWireCount() <= 0) {
            return ItemRequirement.INVALID;
        }
        return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME,
                new ItemStack(wire.getItem(), wire.getWireCount()));
    }

    @Override
    public StructureTemplate.StructureEntityInfo processEntity(LevelReader world, BlockPos anchor,
            StructureTemplate.StructureEntityInfo original, StructureTemplate.StructureEntityInfo placed,
            StructurePlaceSettings settings, StructureTemplate template) {
        String id = placed.nbt.getString("id");
        boolean routed = "powergrid:block_wire".equals(id);
        if (!routed && !"powergrid:hanging_wire".equals(id)) return placed;

        // PG's LastKnownPos is the original world-space anchor of the wire entity.
        // Its relative position in the template recovers the schematic's original origin.
        var last = NbtUtils.readBlockPos(placed.nbt, "LastKnownPos");
        if (last.isEmpty() || template == null) return null;
        BlockPos originalOrigin = last.get().subtract(BlockPos.containing(original.pos));
        CompoundTag wire = placed.nbt.copy();
        if (!transformEndpoint(wire.getCompound("Endpoint1"), originalOrigin, anchor, template, settings)
                || !transformEndpoint(wire.getCompound("Endpoint2"), originalOrigin, anchor, template, settings)) {
            return null;
        }
        if (routed && !transformSegments(wire, settings)) return null;

        // PG normally translates endpoints by the difference from LastKnownPos.
        // The transformed endpoints are already world coordinates for this placement.
        // PG stores routed geometry from the low corner of a 1/16-block cell.
        // Transform the center of that cell, then return to its new low corner.
        var position = routed ? StructureTemplate.transform(original.pos.add(ROUTED_WIRE_GRID_CENTER),
                settings.getMirror(), settings.getRotation(), settings.getRotationPivot())
                .add(Vec3.atLowerCornerOf(anchor)).subtract(ROUTED_WIRE_GRID_CENTER) : placed.pos;
        var blockPosition = BlockPos.containing(position);
        wire.put("LastKnownPos", NbtUtils.writeBlockPos(blockPosition));
        wire.putBoolean(DEFER_ATTACHMENT, true);
        return new StructureTemplate.StructureEntityInfo(position, routed ? blockPosition : placed.blockPos, wire);
    }

    private static boolean transformEndpoint(CompoundTag endpoint, BlockPos originalOrigin, BlockPos anchor,
            StructureTemplate template, StructurePlaceSettings settings) {
        if (!endpoint.contains("Type", Tag.TAG_ANY_NUMERIC)
                || endpoint.getInt("Type") != WireEndpointType.BLOCK.ordinal()
                || !endpoint.contains("Terminal", Tag.TAG_ANY_NUMERIC)
                || endpoint.getInt("Terminal") < 0) return false;
        int[] coordinates = endpoint.getIntArray("Pos");
        if (coordinates.length != 3) return false;
        var local = new BlockPos(coordinates[0], coordinates[1], coordinates[2]).subtract(originalOrigin);
        var size = template.getSize();
        if (local.getX() < 0 || local.getY() < 0 || local.getZ() < 0 || local.getX() >= size.getX()
                || local.getY() >= size.getY() || local.getZ() >= size.getZ()) return false;
        var pos = StructureTemplate.calculateRelativePosition(settings, local).offset(anchor);
        endpoint.putIntArray("Pos", new int[]{pos.getX(), pos.getY(), pos.getZ()});
        return true;
    }

    private static boolean transformSegments(CompoundTag wire, StructurePlaceSettings settings) {
        var segments = wire.getList("Segments", Tag.TAG_COMPOUND);
        if (segments.isEmpty()) return false;
        for (int i = 0; i < segments.size(); i++) {
            var segment = segments.getCompound(i);
            int index = segment.getInt("Direction");
            if (!segment.contains("Direction", Tag.TAG_ANY_NUMERIC) || index < 0 || index > 5
                    || segment.getInt("Length") <= 0) return false;
            var direction = Direction.from3DDataValue(index);
            var transformed = settings.getRotation().rotate(settings.getMirror().mirror(direction));
            segment.putInt("Direction", transformed.get3DDataValue());
        }
        return true;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        // This processor belongs to Create's in-memory placement settings.
        return StructureProcessorType.NOP;
    }
}

package org.cha0scollective.wwpg.compat.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PgSchematicWiresTest {
    private static final BlockPos ANCHOR = new BlockPos(-20, 70, 40);
    private static final StructureTemplate TEMPLATE = new StructureTemplate() {
        @Override
        public Vec3i getSize() {
            return new Vec3i(7, 2, 3);
        }
    };

    @Test
    void rotatesEndpointsAndSegmentsWithoutChangingTheTemplate() {
        var original = routedWire();
        var placed = transform(original, new StructurePlaceSettings().setRotation(Rotation.CLOCKWISE_90));

        assertEquals(new Vec3(-20.5625, 70.75, 41.375), placed.pos);
        assertArrayEquals(new int[]{-21, 70, 41}, placed.nbt.getCompound("Endpoint1").getIntArray("Pos"));
        assertArrayEquals(new int[]{-21, 70, 45}, placed.nbt.getCompound("Endpoint2").getIntArray("Pos"));
        assertEquals(1, placed.nbt.getCompound("Endpoint2").getInt("Terminal"));
        var segments = placed.nbt.getList("Segments", Tag.TAG_COMPOUND);
        assertEquals(Direction.WEST.get3DDataValue(), segments.getCompound(0).getInt("Direction"));
        assertEquals(Direction.SOUTH.get3DDataValue(), segments.getCompound(1).getInt("Direction"));
        assertEquals(64, segments.getCompound(1).getInt("Length"));
        assertEquals(BlockPos.containing(placed.pos), NbtUtils.readBlockPos(placed.nbt, "LastKnownPos").orElseThrow());
        assertTrue(placed.nbt.getBoolean(PgSchematicWires.DEFER_ATTACHMENT));
        assertArrayEquals(new int[]{105, 85, -199}, original.getCompound("Endpoint2").getIntArray("Pos"));
        assertEquals(Direction.EAST.get3DDataValue(),
                original.getList("Segments", Tag.TAG_COMPOUND).getCompound(1).getInt("Direction"));
    }

    @Test
    void mirrorsBeforeApplyingRotation() {
        var placed = transform(routedWire(), new StructurePlaceSettings().setMirror(Mirror.FRONT_BACK)
                .setRotation(Rotation.CLOCKWISE_90));
        assertEquals(new Vec3(-20.5625, 70.75, 39.5625), placed.pos);
        assertArrayEquals(new int[]{-21, 70, 39}, placed.nbt.getCompound("Endpoint1").getIntArray("Pos"));
        assertArrayEquals(new int[]{-21, 70, 35}, placed.nbt.getCompound("Endpoint2").getIntArray("Pos"));
        assertEquals(Direction.NORTH.get3DDataValue(),
                placed.nbt.getList("Segments", Tag.TAG_COMPOUND).getCompound(1).getInt("Direction"));
    }

    @Test
    void rejectsOutsideEndpointsAndMalformedRoutes() {
        var outside = routedWire();
        outside.getCompound("Endpoint2").putIntArray("Pos", new int[]{107, 85, -199});
        assertNull(transform(outside, new StructurePlaceSettings()));

        var malformed = routedWire();
        malformed.getList("Segments", Tag.TAG_COMPOUND).getCompound(0).putInt("Direction", 9);
        assertNull(transform(malformed, new StructurePlaceSettings()));
    }

    @Test
    void leavesOtherEntityDataAlone() {
        var stand = new CompoundTag();
        stand.putString("id", "minecraft:armor_stand");
        assertSame(stand, transform(stand, new StructurePlaceSettings()).nbt);
    }

    private static StructureTemplate.StructureEntityInfo transform(CompoundTag tag, StructurePlaceSettings settings) {
        var original = new StructureTemplate.StructureEntityInfo(new Vec3(1.375, 0.75, 1.5), new BlockPos(1, 0, 1), tag);
        var transformedPos = StructureTemplate.transform(original.pos, settings.getMirror(), settings.getRotation(),
                settings.getRotationPivot()).add(Vec3.atLowerCornerOf(ANCHOR));
        var transformed = new StructureTemplate.StructureEntityInfo(transformedPos, BlockPos.containing(transformedPos), tag);
        return PgSchematicWires.INSTANCE.processEntity(null, ANCHOR, original, transformed, settings, TEMPLATE);
    }

    private static CompoundTag routedWire() {
        var tag = new CompoundTag();
        tag.putString("id", "powergrid:block_wire");
        tag.put("LastKnownPos", NbtUtils.writeBlockPos(new BlockPos(101, 85, -199)));
        tag.put("Endpoint1", endpoint(101));
        tag.put("Endpoint2", endpoint(105));
        var segments = new ListTag();
        segments.add(segment(Direction.SOUTH, 8));
        segments.add(segment(Direction.EAST, 64));
        segments.add(segment(Direction.NORTH, 8));
        tag.put("Segments", segments);
        return tag;
    }

    private static CompoundTag endpoint(int x) {
        var endpoint = new CompoundTag();
        endpoint.putInt("Type", 0);
        endpoint.putInt("Terminal", 1);
        endpoint.putIntArray("Pos", new int[]{x, 85, -199});
        return endpoint;
    }

    private static CompoundTag segment(Direction direction, int length) {
        var segment = new CompoundTag();
        segment.putInt("Direction", direction.get3DDataValue());
        segment.putInt("Length", length);
        return segment;
    }
}

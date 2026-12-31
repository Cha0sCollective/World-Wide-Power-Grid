package org.cha0scollective.wwpg.compat.tfmg;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;

/** Field metadata and weakly keyed scalar contacts; no block entities/worlds are retained. */
public final class TfmgCeeOwners {
    private TfmgCeeOwners() {}
    private record Binding(Field owner, Field voltage, Field current, Field angle, Field closed, Field mainPart) {}
    private record Contact(BlockPos other, Direction facing, boolean closed, boolean paired) {}
    private static final Map<Object, Contact> CONTACTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ClassValue<Optional<Binding>> OWNERS = new ClassValue<>() {
        @Override protected Optional<Binding> computeValue(Class<?> type) {
            boolean supported = switch (type.getName()) {
                case "com.drmangotea.tfmg.content.electricity.utilities.polarizer.PolarizerDevice",
                     "com.drmangotea.tfmg.content.machinery.vat.electrode_holder.ElectrodeHolderDevice",
                     "com.drmangotea.tfmg.content.electricity.lights.LightBulbDevice",
                     "com.drmangotea.tfmg.content.electricity.utilities.traffic_light.TrafficLightDevice",
                     "com.drmangotea.tfmg.content.machinery.vat.freezer.FreezerDevice",
                     "com.drmangotea.tfmg.content.electricity.network.large_switch.LargeSwitchDevice" -> true;
                default -> false;
            };
            if (!supported) return Optional.empty();
            try {
                var field = type.getDeclaredField("be");
                if (!BlockEntity.class.isAssignableFrom(field.getType()))
                    throw new IllegalStateException("Unsupported TFMG-CEE owner contract: " + type.getName());
                if (!field.trySetAccessible())
                    throw new IllegalStateException("Inaccessible TFMG-CEE owner contract: " + type.getName());
                Field voltage = null, current = null, angle = null, closed = null, mainPart = null;
                // The kinetic switch has an owner but no electrical output fields.
                if (!type.getName().endsWith(".LargeSwitchDevice")) {
                    voltage = field.getType().getField("voltage");
                    current = field.getType().getField("amperage");
                    if (voltage.getType() != double.class || current.getType() != double.class)
                        throw new IllegalStateException("Unsupported TFMG-CEE output contract: " + type.getName());
                } else {
                    angle = field.getType().getField("angle");
                    closed = type.getDeclaredField("closed");
                    mainPart = field.getType().getDeclaredField("isMainPart");
                    if (angle.getType() != float.class || closed.getType() != boolean.class || !closed.trySetAccessible()
                            || mainPart.getType() != boolean.class || !mainPart.trySetAccessible())
                        throw new IllegalStateException("Unsupported TFMG-CEE switch contract: " + type.getName());
                }
                return Optional.of(new Binding(field, voltage, current, angle, closed, mainPart));
            } catch (NoSuchFieldException failure) {
                throw new IllegalStateException("Unsupported TFMG-CEE owner contract: " + type.getName(), failure);
            }
        }
    };
    public static boolean savedModel(Object device) { return OWNERS.get(device.getClass()).isPresent(); }
    /** One contact joins the visible post on each half, controlled by the main arm. */
    public static boolean collectContact(Level level, BlockPos pos, Object device, BridgeCollector collector) {
        var owner = OWNERS.get(device.getClass());
        if (owner.isEmpty() || owner.get().closed() == null) return false;
        var binding = owner.get();
        try {
            var contact = CONTACTS.get(device);
            if (level.isLoaded(pos)) {
                var current = (BlockEntity) binding.owner().get(device);
                if (current == null || current.isRemoved() || !binding.mainPart().getBoolean(current)) {
                    CONTACTS.remove(device);
                    binding.closed().setBoolean(device, false);
                    return true;
                }
                var facing = current.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
                var other = pos.relative(facing).immutable();
                boolean paired = level.isLoaded(other) ? companion(level, other, facing, binding)
                        : contact != null && contact.paired() && contact.other().equals(other) && contact.facing() == facing;
                boolean closed = binding.angle().getFloat(current) == 0;
                binding.closed().setBoolean(device, closed);
                if (contact == null || !contact.other().equals(other) || contact.facing() != facing
                        || contact.closed() != closed || contact.paired() != paired) {
                    contact = new Contact(other, facing, closed, paired);
                    CONTACTS.put(device, contact);
                }
            }
            // Secondary devices never stamp another contact. Keep only the last
            // verified scalar pair when its owning chunk unloads; never load it.
            if (contact != null && contact.closed() && contact.paired()
                    && (!level.isLoaded(contact.other()) || companion(level, contact.other(), contact.facing(), binding)))
                collector.builder(pos).resistor(new InWorldNode(0, pos), new InWorldNode(0, contact.other()), 1);
            return true;
        } catch (IllegalAccessException failure) { throw new IllegalStateException("Cannot prepare TFMG-CEE switch", failure); }
    }
    private static boolean companion(Level level, BlockPos pos, Direction facing, Binding binding) throws IllegalAccessException {
        var other = level.getBlockEntity(pos);
        return other != null && !other.isRemoved() && binding.owner().getType().isInstance(other)
                && !binding.mainPart().getBoolean(other)
                && other.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                && other.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING) == facing;
    }
    public static boolean prepare(Level level, BlockPos pos, Object device) {
        var owner = OWNERS.get(device.getClass());
        if (owner.isEmpty()) return true;
        var binding = owner.get();
        var field = binding.owner();
        boolean loaded = level.isLoaded(pos);
        var current = loaded ? level.getBlockEntity(pos) : null;
        if (current != null && (current.isRemoved() || !field.getType().isInstance(current))) current = null;
        try { field.set(device, current); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("Cannot bind TFMG-CEE owner", failure); }
        // Fixed/cached passive models keep conducting without retaining a chunk owner.
        return !loaded || current != null;
    }
    public static void unavailable(Level level, BlockPos pos, Object device) {
        var owner = OWNERS.get(device.getClass());
        if (owner.isEmpty() || owner.get().voltage() == null || !level.isLoaded(pos)) return;
        var binding = owner.get();
        var current = level.getBlockEntity(pos);
        if (current == null || current.isRemoved() || !binding.owner().getType().isInstance(current)) return;
        try {
            // CEE publishes the previous frame before preparing the next. Clear
            // only an unavailable publication, never a healthy frame's readings.
            binding.voltage().setDouble(current, 0);
            binding.current().setDouble(current, 0);
        } catch (IllegalAccessException failure) { throw new IllegalStateException("Cannot clear TFMG-CEE outputs", failure); }
    }
}

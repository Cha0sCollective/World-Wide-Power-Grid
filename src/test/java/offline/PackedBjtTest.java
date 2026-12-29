package offline;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.special.*;
import org.patryk3211.powergrid.electricity.sim.solver.ISolverHook;

import static offline.NativePointOwner.*;
import static org.junit.jupiter.api.Assertions.*;

/** Use PG objects and the packaged schema as the independent scalar oracle. */
class PackedBjtTest {
    private final BJTWire transistor;
    private final OwnedPointEngine.Point point;
    private final List<Transfer> fields = new ArrayList<>();
    private final List<ChildBinding> children = new ArrayList<>();

    PackedBjtTest() throws ReflectiveOperationException {
        transistor = new BJTWire(new FloatingNode(), new FloatingNode(), new FloatingNode(),
                1e-12, 100.0, 0.1, true);
        int[] rows = {0, 1, 2};
        var seed = new OwnedPointEngine.WireSeed(new int[]{0}, new int[]{0}, new boolean[]{false}, 0, 0, 0.0);
        point = new OwnedPointEngine.Point(true, new double[24], rows, new int[]{16, 17, 18},
                new int[]{19, 20, 21, 22, 23}, rows, new int[]{13, 12, 14}, -1, -1,
                Collections.nCopies(5, seed), 3);
        var spec = SPECS.get(BJTWire.class.getName());
        var outputs = new HashSet<String>();
        for (String list : List.of("pre", "post"))
            spec.getAsJsonArray(list).forEach(n -> outputs.add(n.getAsString()));
        for (var item : spec.getAsJsonArray("fields")) {
            var desc = item.getAsJsonObject();
            String name = desc.get("name").getAsString();
            var source = field(BJTWire.class, name);
            var slot = new OwnedPointEngine.Scalar(point.packet, desc.get("index").getAsInt(),
                    desc.get("desc").getAsString().equals("I"));
            fields.add(new Transfer(transistor, source, slot, outputs.contains(name)));
        }
        fields.add(new Transfer(transistor, field(CompoundWire.class, "conductance"),
                point.wires[0].conductance, true));
        for (var name : List.of("collectorBase", "collectorEmitter", "emitterCollector", "collectorEmitterR")) {
            var member = field(BJTWire.class, name);
            Object part = member.get(transistor);
            children.add(new ChildBinding(transistor, member, part));
            fields.add(new Transfer(part, field(CompoundWire.ConductanceWire.class, "conductance"),
                    point.wires[children.size()].conductance, true));
        }
    }

    private PackedBjt bind() {
        var result = PackedBjt.bind(new ISolverHook[]{transistor},
                new OwnedPointEngine.Point[]{point}, fields, children);
        return result == null ? null : result[0];
    }

    private static long[] words(double[] p) {
        return Arrays.stream(p).mapToLong(Double::doubleToRawLongBits).toArray();
    }

    private long[] liveFields() throws IllegalAccessException {
        long[] bits = new long[fields.size()];
        for (int i = 0; i < bits.length; ++i) {
            var t = fields.get(i);
            bits[i] = t.field().getType() == int.class ? t.field().getInt(t.original())
                    : Double.doubleToRawLongBits(t.field().getDouble(t.original()));
        }
        return bits;
    }

    @Test void aWrongSecondOwnerOrPacketDeclinesBothBeforeAnyWrites() throws ReflectiveOperationException {
        var b = new PackedBjtTest();
        var hooks = new ISolverHook[]{transistor, b.transistor};
        var points = new OwnedPointEngine.Point[]{point, b.point};
        var both = new ArrayList<>(fields);
        both.addAll(b.fields);
        var links = new ArrayList<>(children);
        links.addAll(b.children);
        Arrays.fill(point.packet, -17.0);
        Arrays.fill(b.point.packet, 42.0);
        var first = liveFields();
        var second = b.liveFields();
        assertEquals(2, PackedBjt.bind(hooks, points, both, links).length);
        var other = b.fields.getFirst();
        both.set(fields.size(), new Transfer(transistor, other.field(), other.numerical(), true));
        assertNull(PackedBjt.bind(hooks, points, both, links));
        both.set(fields.size(), new Transfer(b.transistor, other.field(), fields.getFirst().numerical(), true));
        assertNull(PackedBjt.bind(hooks, points, both, links));
        assertArrayEquals(first, liveFields());
        assertArrayEquals(second, b.liveFields());
        for (double v : point.packet) assertEquals(-17.0, v);
        for (double v : b.point.packet) assertEquals(42.0, v);
    }

    @Test void readsAndPublishesEveryOriginalFieldInPlace() throws ReflectiveOperationException {
        var fast = bind();
        assertNotNull(fast);
        assertTrue(fast.childrenMatch());
        var random = new Random(45);
        for (int round = 0; round < 80; ++round) {
            for (int k = 0; k < 24; k++) point.packet[k] = Double.longBitsToDouble(random.nextLong());
            point.packet[4] = round == 0 ? Integer.MIN_VALUE : random.nextInt();
            point.packet[round % 2] = round % 3 == 0 ? -0.0 : Double.longBitsToDouble(0x7ff8000000000123L);
            var before = liveFields();
            if (round % 2 == 0) fast.push();
            else for (var transfer : fields) transfer.push();
            var after = liveFields();
            int held = 0;
            for (int i = 0; i < fields.size(); ++i) {
                var t = fields.get(i);
                if (!t.publish()) ++held;
                assertEquals(t.publish() ? t.numerical().bits() : before[i], after[i], t.field().getName());
            }
            assertEquals(9, held);
            Arrays.fill(point.packet, 19.5);
            for (var transfer : fields) transfer.pull();
            var expected = words(point.packet);
            Arrays.fill(point.packet, 19.5);
            fast.pull();
            assertArrayEquals(expected, words(point.packet));
            assertEquals(-1.0, point.packet[2]);
        }
    }

    @Test void mismatchedSlotRoleOrOrderFallsBack() {
        assertNotNull(bind());
        var f = fields.get(0);
        fields.set(0, new Transfer(f.original(), f.field(), f.numerical(), false));
        assertNull(bind());
        fields.set(0, new Transfer(f.original(), f.field(), new OwnedPointEngine.Scalar(point.packet, 1, false), true));
        assertNull(bind());
        fields.set(0, f);
        Collections.swap(fields, 17, 18);
        assertNull(bind());
        Collections.swap(fields, 17, 18);
        Collections.swap(children, 0, 2);
        assertNull(bind());
    }

    @Test void nominalLeakageIsStampedOnceAcrossTheLateIterationBoundary() throws Exception {
        var fast = bind();
        assertNotNull(fast);
        var writes = java.nio.ByteBuffer.allocate(128).order(java.nio.ByteOrder.nativeOrder());
        try (var engine = new OwnedPointEngine(3, List.of(point))) {
            for (double sign : new double[]{1, -1}) {
                fast.pull();
                point.packet[2] = sign;
                double[] voltage = {12 * sign, .5 * sign, 0};
                for (double old : new double[]{0, 1e-3, 1e-6}) {
                    point.packet[23] = old;
                    // Establish fixed junction values, then hand over a previous
                    // shunt from a cold, assisted or ordinary PG callback.
                    engine.iterate(0, voltage, writes.clear());
                    point.packet[23] = old;
                    for (int it : new int[]{100, 101, 101, 155, 0}) {
                        var expected = point.packet.clone();
                        double previous = expected[23];
                        PurePoints.bjt(expected, it);
                        assertEquals(it > 100 ? 1e-3 : 1e-6, expected[23]);
                        expected[23] = 1e-6;
                        var direct = point.packet.clone();
                        OwnedPointEngine.cutCurrent(direct, it);
                        engine.iterate(it, voltage, writes.clear());
                        assertArrayEquals(words(expected), words(point.packet));
                        assertArrayEquals(words(expected), words(direct));
                        // Each seed has one synthetic coordinate. No other
                        // conductance changes at these fixed junction voltages.
                        assertEquals(previous == 1e-6 ? 0 : 16, writes.position());
                        if (writes.position() > 0) assertEquals(1e-6 - previous, writes.getDouble(8));
                    }
                }
            }
        }
    }

    @Test void smallBjtChangesSurviveBothWritersAndExactRepeatsDoNothing() throws Exception {
        bind().pull();
        int[] pins = {0, 1, 2};
        var seed = new OwnedPointEngine.WireSeed(new int[]{0,1,0,1}, new int[]{0,1,1,0},
                new boolean[]{false,false,true,true}, 0, 0, 0);
        var p = new OwnedPointEngine.Point(true, point.packet, pins, new int[]{16,17,18},
                new int[]{19,20,21,22,23}, pins, new int[]{13,12,14}, -1, -1,
                Collections.nCopies(5, seed), 32);
        var commands = java.nio.ByteBuffer.allocate(320).order(java.nio.ByteOrder.nativeOrder());
        try (var engine = new OwnedPointEngine(32, List.of(p))) {
            assertEquals(OrderedStamps.ENABLED, engine.stamps != null);
            for (double sign : new double[]{1, -1}) {
                p.packet[2] = sign;
                double[] voltage = new double[32];
                // This fixture uses Is=1 pA. Start above the 10 nS junction floor.
                voltage[1] = sign * .144;
                engine.iterate(0, voltage, commands.clear());
                for (int step = 1; step <= 24; step++) {
                    voltage[1] = sign * (.144 + step * .0005);
                    var before = p.packet.clone();
                    engine.conductanceDelta = 0;
                    engine.iterate(0, voltage, commands.clear());
                    var expected = p.packet.clone();
                    double delta = engine.conductanceDelta;
                    assertEquals(4 * 4 * 16, commands.position());
                    for (int k = 0; k < 4; k++) {
                        double diff = expected[19+k] - before[19+k];
                        assertTrue(0 < Math.abs(diff) && Math.abs(diff) < 1e-9);
                        assertEquals(diff, commands.getDouble(k*64 + 8));
                        assertEquals(-diff, commands.getDouble(k*64 + 40));
                    }
                    engine.iterate(0, voltage, commands.clear());
                    assertEquals(0, commands.position());
                    if (engine.stamps == null) continue;
                    var values = (double[]) field(OrderedStamps.class, "values").get(engine.stamps);
                    System.arraycopy(before, 0, p.packet, 0, before.length);
                    engine.conductanceDelta = 0;
                    engine.batch = true;
                    engine.stamps.cursor = 0;
                    p.iterate(0, voltage, commands.clear(), engine);
                    engine.batch = false;
                    assertEquals(5, engine.stamps.cursor);
                    assertEquals(delta, engine.conductanceDelta);
                    assertEquals(0, commands.position());
                    for (int k = 0; k < 5; k++) assertEquals(expected[19+k]-before[19+k], values[k]);
                    assertArrayEquals(words(expected), words(p.packet));
                    engine.iterate(0, voltage, commands.clear());
                    assertEquals(0, commands.position());
                }
            }
        }
    }

    @Test void bindingKeepsCheckingLiveChildIdentity() throws IllegalAccessException {
        var fast = bind();
        var entry = children.get(0);
        assertTrue(fast.childrenMatch());
        var stale = new PackedBjt(transistor, children.get(1).child(), fast.ce(), fast.ec(), fast.shunt(), point.packet);
        assertFalse(stale.childrenMatch());
        assertSame(entry.child(), entry.field().get(transistor));
        children.remove(3);
        assertNull(bind());
    }
}

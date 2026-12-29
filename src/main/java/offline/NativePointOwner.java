package offline;

import com.google.gson.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.*;
import java.util.*;
import org.cha0scollective.wwpg.bridge.RestorationCoordinator;
import org.cha0scollective.wwpg.mixin.BjtWireAccessor;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.cha0scollective.wwpg.mixin.PgCompoundWireAccessor;
import np.mixin.PointNetworkAccess;
import org.patryk3211.powergrid.electricity.sim.*;
import org.patryk3211.powergrid.electricity.sim.node.*;
import org.patryk3211.powergrid.electricity.sim.solver.*;
import org.patryk3211.powergrid.electricity.sim.special.*;

/** Local synchronous prototype. One native solver owns one numerical binding. */
public final class NativePointOwner implements AutoCloseable {
    static final class Unsupported extends RuntimeException {
        Unsupported(String message){super(message);}
    }
    record Transfer(Object original,Field field,OwnedPointEngine.Scalar numerical,boolean publish) {
        void pull()throws IllegalAccessException {
            if(field.getType()==int.class)numerical.value(field.getInt(original));
            else numerical.value(field.getDouble(original));
        }
        void push()throws IllegalAccessException {
            if(!publish)return;
            if(field.getType()==int.class)field.setInt(original,(int)numerical.get());
            else field.setDouble(original,numerical.get());
        }
    }
    record WireBinding(AbstractElectricWire wire,IElectricNode[] terminals,int[] rows){}
    record ChildBinding(Object root,Field field,Object child){}
    static final Map<String,JsonObject> SPECS=specs();
    final ElectricalNetwork network;
    final IMNA solver;
    final OwnedPointEngine engine;
    final ISolverHook[] hooks;
    final List<Transfer> transfers;
    final List<WireBinding> wires;
    final List<ChildBinding> children;
    // Specialize only the complete, verified PG packet. The original list is still
    // authoritative for layout checks, fallback, and the independent field oracle.
    private final PackedBjt[] packed;

    record PackedBjt(Object root, Object cb, Object ce, Object ec, Object shunt, double[] p) {
        private static Field lookup(Class<?> type, String name) {
            try { return NativePointOwner.field(type, name); }
            catch (NoSuchFieldException | InaccessibleObjectException | SecurityException unavailable) { return null; }
        }

        // Each hot access uses a constant Field. Only bind() iterates lookup tables.
        private static final Field PREV_EMITTER = lookup(BJTWire.class, "prevEmitter");
        private static final Field PREV_COLLECTOR = lookup(BJTWire.class, "prevCollector");
        private static final Field PNP = lookup(BJTWire.class, "pnp");
        private static final Field VCRIT = lookup(BJTWire.class, "Vcrit");
        private static final Field LAST_ITER = lookup(BJTWire.class, "lastIter");
        private static final Field OMEGA_LOG_E = lookup(BJTWire.class, "OmegaLogE");
        private static final Field SATURATION = lookup(BJTWire.class, "saturationCurrent");
        private static final Field R_EMITTER = lookup(BJTWire.class, "emitterResistance");
        private static final Field OMEGA_LOG_C = lookup(BJTWire.class, "OmegaLogC");
        private static final Field R_COLLECTOR = lookup(BJTWire.class, "collectorResistance");
        private static final Field REVERSE_GAIN = lookup(BJTWire.class, "reverseGain");
        private static final Field FORWARD_GAIN = lookup(BJTWire.class, "forwardGain");
        private static final Field IB = lookup(BJTWire.class, "Ib");
        private static final Field IC = lookup(BJTWire.class, "Ic");
        private static final Field IE = lookup(BJTWire.class, "Ie");
        private static final Field POWER = lookup(BJTWire.class, "power");
        private static final Field ROOT_G = lookup(CompoundWire.class, "conductance");
        private static final Field CHILD_G = lookup(CompoundWire.ConductanceWire.class, "conductance");
        private static final Field COLLECTOR_BASE = lookup(BJTWire.class, "collectorBase");
        private static final Field COLLECTOR_EMITTER = lookup(BJTWire.class, "collectorEmitter");
        private static final Field EMITTER_COLLECTOR = lookup(BJTWire.class, "emitterCollector");
        private static final Field SHUNT = lookup(BJTWire.class, "collectorEmitterR");
        private static final Field[] CHILDREN = {COLLECTOR_BASE,COLLECTOR_EMITTER,EMITTER_COLLECTOR,SHUNT};
        private static final Field[] FIELDS = {PREV_EMITTER,PREV_COLLECTOR,PNP,VCRIT,LAST_ITER,
                OMEGA_LOG_E,SATURATION,R_EMITTER,OMEGA_LOG_C,R_COLLECTOR,
                REVERSE_GAIN,FORWARD_GAIN,IB,IC,IE,POWER,
                ROOT_G,CHILD_G,CHILD_G,CHILD_G,CHILD_G};

        // No per-step schema dispatch. Reject the entire specialization before
        // use if even one field, slot, owner, child or publication rule differs.
        static PackedBjt[] bind(ISolverHook[] hooks, OwnedPointEngine.Point[] points,
                                List<Transfer> transfers, List<ChildBinding> children) {
            int n = hooks.length;
            if (points.length != n || transfers.size() != (long) FIELDS.length * n
                    || children.size() != (long) CHILDREN.length * n) return null;
            var result = new PackedBjt[n];
            for (int i = 0; i < n; i++) {
                var root = hooks[i];
                var point = points[i];
                if (root.getClass() != BJTWire.class || !point.packed) return null;
                Object[] objects = {root,null,null,null,null};
                for (int j = 0; j < CHILDREN.length; j++) {
                    var c = children.get(CHILDREN.length * i + j);
                    if (c.root() != root || !c.field().equals(CHILDREN[j])) return null;
                    objects[j+1] = c.child();
                }
                for (int j = 0; j < FIELDS.length; j++) {
                    var t = transfers.get(FIELDS.length * i + j);
                    var s = t.numerical();
                    boolean integer = j == 2 || j == 4;
                    boolean publish = j < 2 || j == 4 || j >= 12;
                    // First 16 entries are model fields. Five live conductances
                    // follow, after the three input voltage positions in the packet.
                    int target = j < 16 ? 0 : j - 16;
                    if (t.original() != objects[target] || !t.field().equals(FIELDS[j])
                            || t.field().getType() != (integer ? int.class : double.class)
                            || t.publish() != publish || s.values() != point.packet || s.integer() != integer
                            || s.index() != (j < 16 ? j : j+3)) return null;
                }
                result[i] = new PackedBjt(root, objects[1], objects[2], objects[3], objects[4], point.packet);
            }
            return result;
        }

        boolean childrenMatch() throws IllegalAccessException {
            return COLLECTOR_BASE.get(root) == cb && COLLECTOR_EMITTER.get(root) == ce
                    && EMITTER_COLLECTOR.get(root) == ec && SHUNT.get(root) == shunt;
        }

        void pull() throws IllegalAccessException {
            p[0] = PREV_EMITTER.getDouble(root);
            p[1] = PREV_COLLECTOR.getDouble(root);
            p[2] = PNP.getInt(root);
            p[3] = VCRIT.getDouble(root);
            p[4] = LAST_ITER.getInt(root);
            p[5] = OMEGA_LOG_E.getDouble(root);
            p[6] = SATURATION.getDouble(root);
            p[7] = R_EMITTER.getDouble(root);
            p[8] = OMEGA_LOG_C.getDouble(root);
            p[9] = R_COLLECTOR.getDouble(root);
            p[10] = REVERSE_GAIN.getDouble(root);
            p[11] = FORWARD_GAIN.getDouble(root);
            p[12] = IB.getDouble(root);
            p[13] = IC.getDouble(root);
            p[14] = IE.getDouble(root);
            p[15] = POWER.getDouble(root);
            p[19] = ROOT_G.getDouble(root);
            p[20] = CHILD_G.getDouble(cb);
            p[21] = CHILD_G.getDouble(ce);
            p[22] = CHILD_G.getDouble(ec);
            p[23] = CHILD_G.getDouble(shunt);
        }

        void push() throws IllegalAccessException {
            PREV_EMITTER.setDouble(root, p[0]);
            PREV_COLLECTOR.setDouble(root, p[1]);
            LAST_ITER.setInt(root, (int) p[4]);
            IB.setDouble(root, p[12]);
            IC.setDouble(root, p[13]);
            IE.setDouble(root, p[14]);
            POWER.setDouble(root, p[15]);
            ROOT_G.setDouble(root, p[19]);
            CHILD_G.setDouble(cb, p[20]);
            CHILD_G.setDouble(ce, p[21]);
            CHILD_G.setDouble(ec, p[22]);
            CHILD_G.setDouble(shunt, p[23]);
        }
    }

    final ByteBuffer commands;
    long stamp,pauseEpoch;
    boolean active,closed;
    public long substeps,iterations,residuals,publications,aborts;

    static Map<String,JsonObject> specs() {
        try(var in=NativePointOwner.class.getResourceAsStream("/nonlinear-points-schema.json")) {
            if(in==null)throw new IllegalStateException("Missing experimental point schema");
            var result=new HashMap<String,JsonObject>();
            for(var item:JsonParser.parseReader(new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("models")) {
                var spec=item.getAsJsonObject();result.put(spec.get("class").getAsString(),spec);
            }
            return Map.copyOf(result);
        }catch(IOException error){throw new ExceptionInInitializerError(error);}
    }
    static Field field(Class<?> type,String name)throws NoSuchFieldException {
        for(Class<?> current=type;current!=null;current=current.getSuperclass()) {
            try{var field=current.getDeclaredField(name);field.setAccessible(true);return field;}
            catch(NoSuchFieldException absent){}
        }
        throw new NoSuchFieldException(type.getName()+"/"+name);
    }
    static void supported(boolean value,String reason){if(!value)throw new Unsupported(reason);}
    static boolean ordinaryNode(ElectricalNetwork network,IElectricNode node,int rows) {
        return node!=null&&(node.getClass()==FloatingNode.class||node.getClass()==OwnedFloatingNode.class)
            &&node.getNetwork()==network&&node.getIndex()>=0&&node.getIndex()<rows
            &&network.getNodes().get(node.getIndex())==node&&!network.isLeaf(node);
    }
    static int index(ElectricalNetwork network,IElectricNode node,int rows) {
        supported(ordinaryNode(network,node,rows),"Unsupported terminal ownership or read semantics");return node.getIndex();
    }
    static boolean ordinaryStamp(AbstractElectricWire wire) {
        var type=wire.getClass();return type==BJTWire.class||type==PNJunctionWire.class
            ||type==CompoundWire.ConductanceWire.class||type.getName().equals(BJTWire.class.getName()+"$CrossWire");
    }
    private NativePointOwner(ElectricalNetwork network,IMNA solver,int rows)throws ReflectiveOperationException {
        this.network=network;this.solver=solver;
        supported(rows>0&&rows==network.size()&&!network.innerHooks.isEmpty(),"Empty or changed native layout");
        hooks=network.innerHooks.toArray(ISolverHook[]::new);
        var points=new ArrayList<OwnedPointEngine.Point>();
        var bindings=new ArrayList<Transfer>();var wireBindings=new ArrayList<WireBinding>();var childBindings=new ArrayList<ChildBinding>();
        var seen=Collections.newSetFromMap(new IdentityHashMap<AbstractElectricWire,Boolean>());
        for(var hook:hooks) {
            supported(hook.getClass()==BJTWire.class||hook.getClass()==PNJunctionWire.class,"Unknown nonlinear callback");
            var root=(AbstractElectricWire)hook;var spec=SPECS.get(root.getClass().getName());
            supported(spec!=null,"Unknown numerical schema");boolean bjt=root.getClass()==BJTWire.class;
            double[] packet=new double[spec.get("size").getAsInt()];var slots=new HashMap<String,Integer>();
            Set<String> publish=new HashSet<>();for(String name:List.of("pre","post"))for(var value:spec.getAsJsonArray(name))publish.add(value.getAsString());
            for(var value:spec.getAsJsonArray("fields")) {
                var descriptor=value.getAsJsonObject();String name=descriptor.get("name").getAsString();int at=descriptor.get("index").getAsInt();
                var original=field(root.getClass(),name);boolean integer=descriptor.get("desc").getAsString().equals("I");
                supported(original.getType()==(integer?int.class:double.class),"Changed model field type");
                packet[at]=integer?original.getInt(root):original.getDouble(root);slots.put(name,at);
                // The Point constructor owns its packet; bindings are attached below.
            }
            var inputRows=new ArrayList<Integer>();var inputSlots=new ArrayList<Integer>();
            for(var entry:spec.getAsJsonObject("voltages").entrySet()) {
                IElectricNode node=switch(entry.getKey()) {case "collector"->(IElectricNode)field(root.getClass(),"collector").get(root);case "node1"->root.getNode1();case "node2"->root.getNode2();default->throw new IllegalStateException("Unknown input binding");};
                inputRows.add(index(network,node,rows));inputSlots.add(entry.getValue().getAsInt());
                if(spec.getAsJsonObject("presence").has(entry.getKey()))packet[spec.getAsJsonObject("presence").get(entry.getKey()).getAsInt()]=1;
            }
            var parts=new ArrayList<AbstractElectricWire>();parts.add(root);
            if(bjt)for(String name:List.of("collectorBase","collectorEmitter","emitterCollector","collectorEmitterR")) {
                var original=field(root.getClass(),name);var child=(AbstractElectricWire)original.get(root);parts.add(child);childBindings.add(new ChildBinding(root,original,child));
            }
            var seeds=new ArrayList<OwnedPointEngine.WireSeed>();
            for(var wire:parts) {
                supported(wire!=null&&ordinaryStamp(wire)&&wire.getNetwork()==network&&seen.add(wire),"Unsupported, shared or replaced child stamp");
                var terminals=wire.coupledNodes().toArray(IElectricNode[]::new);
                for(var node:terminals)index(network,node,rows);
                wireBindings.add(new WireBinding(wire,terminals,Arrays.stream(terminals).mapToInt(IElectricNode::getIndex).toArray()));
                var r=new ArrayList<Integer>();var c=new ArrayList<Integer>();var signs=new ArrayList<Boolean>();
                wire.stamp((row,column,value)->{supported(row>=0&&row<rows&&column>=0&&column<rows&&(value==1||value==-1),"Unsupported stamp");r.add(row);c.add(column);signs.add(value==-1);},1);
                boolean[] negative=new boolean[signs.size()];for(int i=0;i<negative.length;i++)negative[i]=signs.get(i);
                seeds.add(new OwnedPointEngine.WireSeed(r.stream().mapToInt(v->v).toArray(),c.stream().mapToInt(v->v).toArray(),negative,0,0,wire.conductance()));
            }
            int[] residualRows=bjt?new int[]{index(network,(IElectricNode)field(root.getClass(),"collector").get(root),rows),index(network,root.getNode1(),rows),index(network,root.getNode2(),rows)}:new int[]{index(network,root.getNode1(),rows),index(network,root.getNode2(),rows)};
            int[] residualSlots=bjt?new int[]{slots.get("Ic"),slots.get("Ib"),slots.get("Ie")}:new int[]{slots.get("Ieq"),slots.get("Ieq")};
            int[] outputG=new int[spec.getAsJsonArray("conductances").size()];for(int i=0;i<outputG.length;i++)outputG[i]=spec.getAsJsonArray("conductances").get(i).getAsInt();
            var point=new OwnedPointEngine.Point(bjt,packet,inputRows.stream().mapToInt(v->v).toArray(),inputSlots.stream().mapToInt(v->v).toArray(),outputG,residualRows,residualSlots,bjt?-1:slots.get("G"),bjt?-1:slots.get("iterationLimit"),seeds,rows);points.add(point);
            for(var value:spec.getAsJsonArray("fields")) {
                var descriptor=value.getAsJsonObject();String name=descriptor.get("name").getAsString();
                bindings.add(new Transfer(root,field(root.getClass(),name),new OwnedPointEngine.Scalar(point.packet,descriptor.get("index").getAsInt(),descriptor.get("desc").getAsString().equals("I")),publish.contains(name)));
            }
            if(bjt)for(int i=0;i<parts.size();i++)bindings.add(new Transfer(parts.get(i),field(i==0?CompoundWire.class:CompoundWire.ConductanceWire.class,"conductance"),point.wires[i].conductance,true));
        }
        transfers=List.copyOf(bindings);wires=List.copyOf(wireBindings);children=List.copyOf(childBindings);
        engine=new OwnedPointEngine(rows,points);commands=ByteBuffer.allocate(engine.maxCommandBytes).order(ByteOrder.nativeOrder());
        packed = engine.points[0].packed ? PackedBjt.bind(hooks, engine.points, transfers, children) : null;
    }
    public static NativePointOwner compile(ElectricalNetwork network,IMNA solver,int rows) {
        if((network.getClass()!=ElectricalNetwork.class&&network.getClass()!=GraphedElectricalNetwork.class)
            ||network.isDirty()||RestorationCoordinator.paused(network)||network.innerHooks.isEmpty())return null;
        // Normal linear/custom circuits never pay for an exception or a binding.
        for(var hook:network.innerHooks)if(hook.getClass()!=BJTWire.class&&hook.getClass()!=PNJunctionWire.class)return null;
        try{return new NativePointOwner(network,solver,rows);}
        catch(Unsupported unsupported){return null;}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Frozen PG model layout changed",error);}
    }
    public boolean matches() {
        if(closed||engine.failed||engine.closed||network.size()!=engine.rows||network.isDirty()||RestorationCoordinator.paused(network)
            ||((ElectricalNetworkAccessor)network).wwpg$solver()!=solver||network.innerHooks.size()!=hooks.length)return false;
        int at=0;for(var hook:network.innerHooks)if(hook!=hooks[at++])return false;
        try {
            if (packed != null) {
                for (var bjt : packed) if (!bjt.childrenMatch()) return false;
            } else {
                for (var child : children) if (child.field().get(child.root()) != child.child()) return false;
            }
            for(var binding:wires) {
                if(binding.wire().getNetwork()!=network)return false;
                var current=binding.wire().coupledNodes();if(current.size()!=binding.terminals().length)return false;
                int i=0;for(var node:current){if(node!=binding.terminals()[i]||node.getIndex()!=binding.rows()[i]||!ordinaryNode(network,node,engine.rows))return false;i++;}
            }
        }catch(IllegalAccessException error){throw new IllegalStateException(error);}
        return true;
    }
    private void requireIdle() {
        engine.ready();
        if (active) throw new IllegalStateException("Reentrant numerical solve");
    }
    /** Strict entry for direct callers, including on a closed or failed owner. */
    public boolean begin() {
        requireIdle();
        if (!matches()) return false;
        activate();
        return true;
    }
    /** A discarded binding is an ordinary miss when selecting a cached owner. */
    public boolean beginIfReusable() {
        if (Thread.currentThread().threadId() != engine.owner)
            throw new IllegalStateException("Wrong numerical owner");
        if (!matches()) return false;
        requireIdle();
        activate();
        return true;
    }
    private void activate() {
        try {
            if (packed != null) for (var bjt : packed) bjt.pull();
            else for (var transfer : transfers) transfer.pull();
        }
        catch(IllegalAccessException error){throw new IllegalStateException(error);}
        stamp=network.getStamp();pauseEpoch=((RestorationCoordinator.PauseMarker)network).wwpg$pauseEpoch();active=true;substeps++;
    }
    public boolean current() {
        return active&&!network.isDirty()&&!RestorationCoordinator.paused(network)&&network.getStamp()==stamp
            &&((RestorationCoordinator.PauseMarker)network).wwpg$pauseEpoch()==pauseEpoch
            &&((ElectricalNetworkAccessor)network).wwpg$solver()==solver;
    }
    /**
     * Only the current, already screened, immutable LateInputs list is a valid argument.
     * PackedBjt.bind proved slots 0/1 and their publication owner at construction.
     * The same packet is authoritative with the scalar and batched stamp writers.
     */
    public boolean canSeed(List<BJTWire> devices) {
        if (Thread.currentThread().threadId() != engine.owner || closed || engine.closed || engine.failed
                || engine.batch || packed == null || devices == null || devices.size() != hooks.length
                || hooks.length > 64 || engine.rows > 128 || solver.getClass() != NativeMNA.class
                || np.PointScope.ORACLE || !np.PointScope.contains(network) || !current()
                || network.size() != engine.rows || network.innerHooks.size() != hooks.length) return false;
        for (int i = 0; i < hooks.length; i++) {
            var binding = packed[i];
            var point = engine.points[i];
            if (devices.get(i) != hooks[i] || binding.root() != hooks[i] || binding.p() != point.packet
                    || !network.innerHooks.contains(hooks[i])) return false;

            // A node may move even at the same solver size. Use the retained root
            // terminal array rather than asking PG to allocate a coupledNodes list.
            var q = (BJTWire) hooks[i];
            var root = wires.get(5 * i);
            var pins = root.terminals();
            if (root.wire() != q || q.getNetwork() != network || pins.length != 3
                    || ((BjtWireAccessor) q).wwpg$collector() != pins[0]
                    || q.getNode1() != pins[1] || q.getNode2() != pins[2]
                    || pins[0].getIndex() != point.collector || pins[1].getIndex() != point.base
                    || pins[2].getIndex() != point.emitter) return false;
            for (var pin : pins) if (!ordinaryNode(network, pin, engine.rows)) return false;
            var internal = ((PgCompoundWireAccessor) q).wwpg$internalWires();
            if (internal.size() != 4 || internal.get(0) != binding.cb() || internal.get(1) != binding.ce()
                    || internal.get(2) != binding.ec() || internal.get(3) != binding.shunt()) return false;
        }
        return true;
    }

    /** Seed before the normal iteration. PG applies the PNP sign inside its limiter. */
    public void seed(List<BJTWire> devices, double[] x) {
        if (!canSeed(devices)) throw new IllegalStateException("Unsupported or stale BJT handoff");
        if (x == null || x.length != engine.rows) throw new IllegalArgumentException("Wrong proposal size");
        for (double value : x)
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite proposal");
        for (var point : engine.points) {
            if (x == point.packet || !Double.isFinite(x[point.base] - x[point.emitter])
                    || !Double.isFinite(x[point.base] - x[point.collector]))
                throw new IllegalArgumentException("Invalid junction seed");
        }
        // No callbacks or further validation after the first write.
        for (var point : engine.points) {
            point.packet[0] = x[point.base] - x[point.emitter];
            point.packet[1] = x[point.base] - x[point.collector];
        }
    }
    public ByteBuffer iterate(int iteration,ByteBuffer input) {
        engine.ready();if(!current())throw new IllegalStateException("Stale numerical solve");
        DoubleBuffer voltages = engine.nativeVoltages(input);
        commands.clear();var metric=(PointNetworkAccess)network;engine.conductanceDelta=metric.np$conductanceDelta();
        try{engine.iterateNative(iteration,voltages,commands);}
        finally{metric.np$conductanceDelta(engine.conductanceDelta);}
        commands.flip();iterations++;return commands;
    }
    public void residual(ByteBuffer buffer) {
        engine.ready();if(!current())throw new IllegalStateException("Stale numerical residual");
        engine.residualNative(buffer);
        residuals++;
    }
    public void finish() {
        if(!active)return;
        // Native rejection restores its vectors, but PG retains last trial model
        // fields. Publish those fields before ordinary warning/rollback handlers.
        try {
            if (packed != null) for (var bjt : packed) bjt.push();
            else for (var transfer : transfers) transfer.push();
            publications++;
        }
        catch(IllegalAccessException error){throw new IllegalStateException(error);}
        finally{active=false;}
    }
    public void abort(){if(active){finish();aborts++;}}
    public Map<String,Object> report(){return Map.of("substeps",substeps,"iterations",iterations,"residuals",residuals,"publications",publications,"aborts",aborts,"models",hooks.length);}
    public void checkOriginalFields() {
        try {
            for(var transfer:transfers) {
                long expected=transfer.field().getType()==int.class?transfer.field().getInt(transfer.original()):Double.doubleToRawLongBits(transfer.field().getDouble(transfer.original()));
                long actual=transfer.numerical().bits();
                if(expected!=actual)throw new IllegalStateException("Point oracle field "+transfer.field()+": original="+Long.toUnsignedString(expected,16)+", numerical="+Long.toUnsignedString(actual,16));
            }
        }catch(IllegalAccessException error){throw new IllegalStateException(error);}
    }
    public void close(){if(!closed){finish();engine.close();closed=true;}}
}

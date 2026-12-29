package np;

import java.io.IOException;
import java.nio.file.Files;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.neoforged.fml.ModList;
import net.minecraft.server.level.ServerLevel;
import org.cha0scollective.wwpg.bridge.NativeBootstrap;
import org.cha0scollective.wwpg.mixin.PgCompoundWireAccessor;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;

/** Explicit server-schedule boundary. Ponder/direct PG execution stays original. */
public final class PointScope implements AutoCloseable {
    public static final boolean ENABLED=NativeBootstrap.isSupportedPlatform() && Boolean.parseBoolean(System.getProperty("np.runtimePoints", "true"));
    public static final boolean ORACLE=Boolean.getBoolean("np.runtimePointOracle");
    private static final ThreadLocal<PointScope> CURRENT=new ThreadLocal<>();
    private final PointScope parent;private final ElectricalNetwork network;
    private boolean closed;
    private BJTWire updating;
    private int lateStamp;
    private int lateSpent;
    private boolean lateOffered;

    void recordLate(int spent, boolean offered) {
        lateStamp = network.getStamp();
        lateSpent = spent;
        lateOffered = offered;
    }

    public int lateSpent() { return lateStamp == network.getStamp() ? lateSpent : 0; }
    public boolean lateOffered() { return lateStamp == network.getStamp() && lateOffered; }
    public static long compiled,unsupported,substeps,iterations,residuals,publications,aborts,oracleIterations,oracleResiduals;
    private PointScope(ElectricalNetwork network){this.network=network;parent=CURRENT.get();CURRENT.set(this);}
    public static PointScope open(ServerLevel level,ElectricalNetwork network) {
        if(!level.getServer().isSameThread())throw new IllegalStateException("Numerical scope outside the server owner");
        return new PointScope(network);
    }
    public static boolean contains(ElectricalNetwork network) {
        return ENABLED && scheduled(network);
    }

    /** Also covers Java and the ordinary callback when acceleration declines a network. */
    public static boolean scheduled(ElectricalNetwork network) {
        return scheduledOwner(network) != null;
    }

    /** Bind only the duration of one ordinary PG transistor callback. */
    public static PointScope scheduledOwner(ElectricalNetwork network) {
        var scope = CURRENT.get();
        return scope != null && scope.network == network && SupportedModels.installed ? scope : null;
    }

    /** Whether a new proposal can reconstruct the current passive terms from PG's components. */
    public interface PassiveStamps {
        boolean np$canReassemble();
    }

    /** Implemented only on pinned PG networks. Both scalar and batched writes share it. */
    public interface PowerDecision {
        boolean wwpg$rejectedPower();
    }

    public static boolean discardPower(ElectricalNetwork network) {
        return network instanceof PowerDecision decision && decision.wwpg$rejectedPower();
    }

    public BJTWire swapTransistor(BJTWire transistor) {
        var previous = updating;
        updating = transistor;
        return previous;
    }

    public static boolean isTransistorStamp(ElectricalNetwork network, AbstractElectricWire wire) {
        var scope = CURRENT.get();
        if (scope == null || scope.network != network || scope.updating == null) return false;
        if (wire == scope.updating) return true;
        var children = ((PgCompoundWireAccessor) scope.updating).wwpg$internalWires();
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i) == wire) return true;
        }
        return false;
    }

    // The primitive equations are extracted from one exact PG jar. Other PG builds
    // keep their own callbacks even when they have the same version or field layout.
    private static final class SupportedModels {
        static final boolean installed = matchesPowerGrid();

        private static boolean matchesPowerGrid() {
            // Never select a different physical model on a fast-path hit.
            if (!NominalBjt.class.isAssignableFrom(BJTWire.class)
                    || !PgCompoundWireAccessor.class.isAssignableFrom(BJTWire.class)) return false;
            var pg = ModList.get().getModContainerById("powergrid");
            if (pg.isEmpty()) return false;
            var file = pg.get().getModInfo().getOwningFile().getFile().getFilePath();
            if (!Files.isRegularFile(file)) return false;
            try (var stream = Files.newInputStream(file)) {
                var digest = MessageDigest.getInstance("SHA-256");
                stream.transferTo(new DigestOutputStream(java.io.OutputStream.nullOutputStream(), digest));
                return HexFormat.of().formatHex(digest.digest()).equals(
                        "e40d67a874431925d502af88e85064883c67936cfd689033d7df560cffcf19e7");
            } catch (IOException error) {
                return false;
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }
    }
    public void close(){if(closed)throw new IllegalStateException("Numerical scope closed twice");if(CURRENT.get()!=this)throw new IllegalStateException("Numerical scope close order");closed=true;if(parent==null)CURRENT.remove();else CURRENT.set(parent);}
}

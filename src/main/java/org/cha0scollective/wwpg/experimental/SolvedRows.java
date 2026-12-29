package org.cha0scollective.wwpg.experimental;

import java.util.List;
import org.cha0scollective.wwpg.bridge.RestorationCoordinator;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.GraphedElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.INode;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.sim.solver.IMatrixAccess;
import org.patryk3211.powergrid.electricity.sim.solver.IMNA;
import org.patryk3211.powergrid.electricity.sim.solver.JavaMNA;
import org.patryk3211.powergrid.electricity.sim.solver.NativeMNA;

/**
 * A view for one uninterrupted pass over PG's own assigned nodes. Discard before
 * the first callback or scalar fallback. No sample, factor or view is cached.
 */
public final class SolvedRows {
    private final ElectricalNetwork owner;
    private final List<INode> assigned;
    private final IMatrixAccess state;

    SolvedRows(ElectricalNetwork owner, List<INode> assigned, IMatrixAccess state) {
        this.owner = owner;
        this.assigned = assigned;
        this.state = state;
    }

    public static SolvedRows open(ElectricalNetwork owner) {
        if (owner.getClass() != ElectricalNetwork.class && owner.getClass() != GraphedElectricalNetwork.class) return null;
        return open(owner, ((ElectricalNetworkAccessor) owner).wwpg$solver());
    }

    static SolvedRows open(ElectricalNetwork owner, IMNA solver) {
        if (solver == null || solver.getClass() != JavaMNA.class && solver.getClass() != NativeMNA.class) return null;
        // isConverged calls into the backend. Inspect its class first.
        if (RestorationCoordinator.paused(owner) || owner.isDirty() || !owner.isConverged()) return null;
        return new SolvedRows(owner, owner.getNodes(), solver.stateVector());
    }

    /** NaN requests the original path. An assigned nonfinite row still reads as
     * zero, exactly as in PgRestorationValueMixin.getValue. */
    public double read(OwnedFloatingNode node) {
        if (node.getClass() != OwnedFloatingNode.class || node.getNetwork() != owner) return Double.NaN;
        int row = node.getIndex();
        if (row < 0 || row >= assigned.size() || assigned.get(row) != node) return Double.NaN;
        double value = state.safe_get(row, 0);
        return Double.isFinite(value) ? value : 0;
    }
}

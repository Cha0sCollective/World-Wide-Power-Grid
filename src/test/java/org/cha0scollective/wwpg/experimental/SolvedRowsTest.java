package org.cha0scollective.wwpg.experimental;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.patryk3211.powergrid.electricity.sim.node.INode;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.sim.solver.IMatrixAccess;
import org.patryk3211.powergrid.electricity.sim.solver.IMNA;

import static org.junit.jupiter.api.Assertions.*;

class SolvedRowsTest {
    private static final class Vector implements IMatrixAccess {
        double value;
        int reads;
        public int numRows() { return 1; }
        public int numCols() { return 1; }
        public double get(int row, int col) { reads++; return value; }
        public void set(int row, int col, double v) { value = v; }
    }

    @Test void anUnknownBackendIsUntouchedEvenByTheConvergenceCheck() {
        var custom = (IMNA) java.lang.reflect.Proxy.newProxyInstance(IMNA.class.getClassLoader(),
                new Class<?>[]{IMNA.class}, (proxy, method, args) -> {
                    throw new AssertionError("custom backend method " + method.getName());
                });
        // A missing owner also makes consulting the network before this guard fail.
        assertNull(SolvedRows.open(null, custom));
        assertNull(SolvedRows.open(null, null));
    }

    @Test void readsCurrentValueEachTimeAndPreservesPgsFiniteRule() {
        var node = new OwnedFloatingNode(null);
        node.assignIndex(0);
        var values = new Vector();
        var rows = new SolvedRows(null, List.of(node), values);
        for (double trial : new double[]{-0.0, 0.0, 3.25, Double.NaN, Double.NEGATIVE_INFINITY, 17.0}) {
            values.value = trial;
            assertEquals(Double.isFinite(trial) ? trial : 0, rows.read(node));
        }
        assertEquals(6, values.reads);
    }

    @Test void staleRowsNeverUseTheAssignmentOfAReplacement() {
        var first = new OwnedFloatingNode(null);
        var next = new OwnedFloatingNode(null);
        var assigned = new ArrayList<INode>(List.of(first));
        var vector = new Vector();
        var rows = new SolvedRows(null, assigned, vector);
        for (int index : new int[]{-1, 1, Integer.MAX_VALUE}) {
            first.assignIndex(index);
            assertTrue(Double.isNaN(rows.read(first)));
        }
        first.assignIndex(0);
        next.assignIndex(0);
        assigned.set(0, next);
        assertTrue(Double.isNaN(rows.read(first)));
        assertEquals(0, vector.reads);
        assertEquals(0, rows.read(next));
        assertEquals(1, vector.reads);
    }

    @Test void doesNotInvokeCustomCodeBeforeScalarFallback() {
        var custom = new OwnedFloatingNode(null) {
            @Override public int getIndex() { throw new AssertionError("custom row getter"); }
        };
        var vector = new Vector();
        assertTrue(Double.isNaN(new SolvedRows(null, List.of(custom), vector).read(custom)));
        assertEquals(0, vector.reads);
    }
}

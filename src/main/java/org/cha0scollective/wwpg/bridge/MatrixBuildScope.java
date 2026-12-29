package org.cha0scollective.wwpg.bridge;

import org.cha0scollective.wwpg.mixin.PgMatrixAccessor;
import org.ejml.data.DMatrixSparseCSC;
import org.patryk3211.powergrid.electricity.sim.solver.DynamicallyTypedMatrix;
import org.patryk3211.powergrid.electricity.sim.solver.IMNA;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Arrays;
import org.patryk3211.powergrid.electricity.sim.solver.NativeMNA;
import org.patryk3211.powergrid.electricity.sim.node.TransformerCoupling;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;

/** Server-thread-local full assembly only; incremental/nonlinear writes remain native. */
public final class MatrixBuildScope implements AutoCloseable {
    /** Optional per-solver hint; the thread-local scope remains authoritative. */
    public interface Owner {
        MatrixBuildScope wwpg$matrixBuild();
        void wwpg$matrixBuild(MatrixBuildScope scope);
    }
    private static final ThreadLocal<MatrixBuildScope> ACTIVE = new ThreadLocal<>();
    private final IMNA owner;
    private final MatrixBuildScope parent;
    private final IdentityHashMap<DynamicallyTypedMatrix, SparseAssembly> javaMatrices = new IdentityHashMap<>();
    // Preserve the original contributions at each coordinate until the
    // native accumulator can see them, including structural cancellations.
    private final Long2ObjectOpenHashMap<DoubleArrayList> nativeTerms;
    private final SparseAssembly nativeMatrix = new SparseAssembly();
    private boolean nativeUsed;
    // Check the ordinary left-to-right PG sum before opening the native path.
    // A loss larger than one final-place unit per addition is evidence of
    // cancellation. Keep PG assembly for that entire matrix, including zeros.
    private static boolean resolved(DoubleArrayList terms) {
        double sum = 0, low = 0;
        for (int i=0; i<terms.size(); ++i) {
            double x=terms.getDouble(i), next=sum+x, v=next-sum;
            low += (sum-(next-v)) + (x-v);
            sum=next;
        }
        return Double.isFinite(sum) && Double.isFinite(low) &&
               (sum == 0 ? low == 0 : Math.abs(low) <= terms.size()*Math.ulp(sum));
    }
    private static native boolean enableWindingPrecision(NativeMNA solver);
    private static boolean hasWinding(IMNA solver) {
        if (solver.getClass() != NativeMNA.class || !NativeBootstrap.isSupportedPlatform()) return false;
        var network=((NativeMNA) solver).network;
        if(network==null)return false;
        for (var node : network.getNodes()) {
            if (node instanceof TransformerCoupling tc && tc.coupledNodes().size()==4 &&
                node.getClass().getName().equals(TransformerCoupling.class.getName()+"$Tr2P2S")) return true;
        }
        return false;
    }
    private MatrixBuildScope(IMNA owner, MatrixBuildScope parent) {
        this.owner = Objects.requireNonNull(owner, "solver"); this.parent = parent;
        nativeTerms = hasWinding(owner) ? new Long2ObjectOpenHashMap<>() : null;
    }
    public static MatrixBuildScope begin(IMNA owner) {
        for (var active = ACTIVE.get(); active != null; active = active.parent)
            if (active.owner == owner) throw new IllegalStateException("Recursive matrix assembly for the same solver");
        var scope = new MatrixBuildScope(owner, ACTIVE.get());
        if (owner instanceof Owner access) access.wwpg$matrixBuild(scope);
        ACTIVE.set(scope); return scope;
    }
    @Override public void close() {
        clearOwner();
        if (parent == null) ACTIVE.remove(); else ACTIVE.set(parent);
    }
    private void clearOwner() {
        if (owner instanceof Owner access && access.wwpg$matrixBuild() == this)
            access.wwpg$matrixBuild(null);
    }
    private static boolean outsideBuild(IMNA owner) {
        return owner instanceof Owner access && access.wwpg$matrixBuild() == null;
    }
    public static boolean add(IMNA owner, DynamicallyTypedMatrix target, int row, int column, double value) {
        if (outsideBuild(owner)) return false;
        var scope = ACTIVE.get(); if (scope == null || scope.owner != owner) return false;
        var storage = ((PgMatrixAccessor) (Object) target).wwpg$matrix();
        if (!(storage instanceof DMatrixSparseCSC matrix)) return false;
        if (row < 0 || column < 0 || row >= matrix.numRows || column >= matrix.numCols)
            throw new IllegalArgumentException("Matrix coordinate outside dimensions");
        scope.javaMatrices.computeIfAbsent(target, ignored -> {
            var assembly = new SparseAssembly(); assembly.seed(matrix); return assembly;
        }).add(row, column, value);
        return true;
    }
    public static boolean nativeAdd(IMNA owner, int row, int column, double value) {
        if (outsideBuild(owner)) return false;
        var scope = ACTIVE.get(); if (scope == null || scope.owner != owner) return false;
        if (scope.nativeTerms == null) {
            if (value != 0) { scope.nativeUsed = true; scope.nativeMatrix.add(row, column, value); }
            return true;
        }
        if (value == 0) return true;
        if (row < 0 || column < 0) throw new IllegalArgumentException("Negative matrix coordinate");
        long key = ((long) column << 32) | row;
        var terms = scope.nativeTerms.get(key);
        if (terms == null) {
            terms = new DoubleArrayList(1);
            scope.nativeTerms.put(key, terms);
        }
        terms.add(value);
        return true;
    }
    public static void flush(IMNA solver) {
        var scope = ACTIVE.get(); if (scope == null || scope.owner != solver) return;
        // Flush through the ordinary write path. A nested build restores its
        // parent only when its enclosing try-with-resources exits.
        scope.clearOwner();
        ACTIVE.remove();
        scope.javaMatrices.forEach((target, assembly) -> {
            var access = (PgMatrixAccessor) (Object) target;
            var previous = access.wwpg$matrix();
            access.wwpg$matrix(assembly.matrix(previous.getNumRows(), previous.getNumCols()));
            access.wwpg$resultMatrix(null); access.wwpg$solver(null); access.wwpg$refactorize(true);
        });
        if (scope.nativeTerms == null) {
            if (scope.nativeUsed) scope.nativeMatrix.ordered((row, column, value, first) -> {
                // Preserve a structural zero created by cancelling nonzero contributions.
                if (value == 0) { solver.jacobianAdd(row, column, first); solver.jacobianAdd(row, column, -first); }
                else solver.jacobianAdd(row, column, value);
            });
            return;
        }
        if (scope.nativeTerms.isEmpty()) return;
        boolean resolved = true;
        for (var terms : scope.nativeTerms.values()) {
            if (!resolved(terms)) { resolved = false; break; }
        }
        boolean enrolled = resolved && enableWindingPrecision((NativeMNA) solver);
        long[] keys = scope.nativeTerms.keySet().toLongArray();
        Arrays.sort(keys);
        for (long key : keys) {
            var terms = scope.nativeTerms.get(key);
            if (!enrolled) {
                double sum=0;
                for(int i=0; i<terms.size(); ++i)sum+=terms.getDouble(i);
                if(sum==0){
                    solver.jacobianAdd((int) key, (int) (key >>> 32),terms.getDouble(0));
                    solver.jacobianAdd((int) key, (int) (key >>> 32),-terms.getDouble(0));
                } else solver.jacobianAdd((int) key, (int) (key >>> 32),sum);
                continue;
            }
            for (int i = 0; i < terms.size(); ++i)
                solver.jacobianAdd((int) key, (int) (key >>> 32), terms.getDouble(i));
        }
    }
}

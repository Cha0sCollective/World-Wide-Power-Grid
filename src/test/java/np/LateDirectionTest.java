package np;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LateDirectionTest {
    private static final double IS = 5.47e-12;

    private static LateDirection.Device device(int sign) {
        return new LateDirection.Device(0, 1, 2, IS, .1, 20. / 21, 2. / 3, sign);
    }

    // Three ideal voltage sources. Rows 3..5 recover the three terminal currents.
    private static double[][] clamp() {
        double[][] a = new double[6][6];
        for (int i = 0; i < 3; i++) a[i][i+3] = a[i+3][i] = 1;
        return a;
    }

    @Test void currentsExcludeSearchPenaltyAndKeepNominalLeakage() {
        for (int sign : new int[]{1, -1}) {
            double[][] a = clamp();
            double[] rhs = {0, 0, 0, 2 * sign, .45 * sign, 0};
            double[] start = new double[6];
            var parts = List.of(device(sign));
            var result = LateDirection.solve(a, rhs, start, parts, 67);
            assertNotNull(result.point());
            assertNotSame(start, result.point());
            assertTrue(result.spent() > 0 && result.spent() < 67);
            assertTrue(result.norm() < 5e-9);
            // Both junctions are below the first WrightOmega breakpoint.
            // In this region PG's approximation reduces to the exponential.
            double be = sign * IS * Math.expm1((.45 + IS * .1) / .025);
            double bc = sign * IS * Math.expm1((-1.55 + IS * .1) / .025);
            double ic = be * (20. / 21) - bc, ie = bc * (2. / 3) - be;
            double leak = sign * 2e-6;
            assertArrayEquals(new double[]{2 * sign, .45 * sign, 0, -ic - leak, ic + ie, -ie + leak},
                    result.point(), 1e-12);
            assertArrayEquals(new double[6], start);
            assertArrayEquals(new double[]{0, 0, 0, 2 * sign, .45 * sign, 0}, rhs);
            double[][] unchanged = clamp();
            for (int i = 0; i < a.length; i++) assertArrayEquals(unchanged[i], a[i]);

            var warm = LateDirection.solve(a, rhs, result.point(), parts, 1);
            assertEquals(0, warm.spent());
            assertArrayEquals(result.point(), warm.point());
        }
    }

    @Test void evaluatesTheLastPaidDirectionWithoutOneExtraFactor() {
        for (int sign : new int[]{1, -1}) {
            double[][] a = clamp();
            double[] rhs = {0, 0, 0, 2 * sign, .45 * sign, 0};
            var parts = List.of(device(sign));
            var reference = LateDirection.solve(a, rhs, new double[6], parts, 67);
            assertNotNull(reference.point());
            int cap = reference.spent();
            assertTrue(cap > 1);
            var shortByOne = LateDirection.solve(a, rhs, new double[6], parts, cap - 1);
            assertNull(shortByOne.point());
            assertEquals(cap - 1, shortByOne.spent());
            var exact = LateDirection.solve(a, rhs, new double[6], parts, cap);
            assertEquals(cap, exact.spent());
            assertArrayEquals(reference.point(), exact.point());
            assertEquals(reference.norm(), exact.norm());
        }
    }

    @Test void countsRepeatedDirectionsAndSingularFactorizations() {
        // Both initial directions exceed the junction limit and are discarded.
        var limited = LateDirection.solve(clamp(), new double[]{0, 0, 0, 2, .9, 0},
                new double[6], List.of(device(1)), 2);
        assertNull(limited.point());
        assertEquals(2, limited.spent());
        assertEquals(2., limited.norm());

        var singular = LateDirection.solve(new double[4][4], new double[]{0, 0, 0, 1},
                new double[4], List.of(device(1)), 67);
        assertNull(singular.point());
        assertEquals(1, singular.spent());
    }

    @Test void invalidOrUnsupportedInputsDeclineBeforeFactoring() {
        var parts = List.of(device(1));
        double[] x = new double[6];
        var bad = clamp();
        bad[0][0] = Double.NaN;
        for (var result : List.of(
                LateDirection.solve(clamp(), x, x, parts, 0),
                LateDirection.solve(bad, x, x, parts, 67),
                LateDirection.solve(clamp(), x, x, List.of(device(0)), 67),
                LateDirection.solve(clamp(), x, x, Collections.nCopies(65, device(1)), 67),
                LateDirection.solve(new double[129][129], new double[129], new double[129], parts, 67))) {
            assertNull(result.point());
            assertEquals(0, result.spent());
        }
    }
}

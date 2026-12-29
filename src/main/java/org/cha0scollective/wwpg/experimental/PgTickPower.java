package org.cha0scollective.wwpg.experimental;

import net.minecraft.server.level.ServerLevel;
import org.cha0scollective.wwpg.bridge.RestorationCoordinator;
import org.cha0scollective.wwpg.extension.NativeApiReadings;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.solver.IMultiHooks;

/**
 * PG owns hook membership, including network splits, rebuilds and removal.
 * Accumulate only after each solve. Gameplay still commits once, on the server.
 */
public final class PgTickPower {
    private int start, expected, samples;
    private double watts, heat;
    private boolean provisionalFirst;

    private void begin(ElectricalNetwork network, int steps) {
        start = network.getStamp();
        expected = steps;
        samples = 0;
        provisionalFirst = false;
        watts = heat = 0;
    }

    private void add(ElectricalNetwork network, double power, double losses, boolean battery) {
        if (network == null || samples >= expected || network.getStamp() != start + samples + 1
                || !Double.isFinite(power) || !Double.isFinite(losses)) {
            invalidate();
            return;
        }
        if (!network.isConverged()) {
            // PG masks even a numerically solved warm-up. Keep its actual battery
            // sample provisional until the scheduler confirms the full frame.
            if (!battery || samples != 0) {
                invalidate();
                return;
            }
            provisionalFirst = true;
        }
        samples++;
        watts += power;
        heat += losses;
    }

    private void invalidate() { expected = 0; }

    /** An incomplete or previously consumed frame can never become a fresh reading. */
    public boolean take(ServerLevel level, ElectricalNetwork network) {
        boolean complete = network != null && samples == expected && expected > 1
                && network.getStamp() == start + expected && network.getMultiTick() == expected
                && Double.isFinite(watts) && Double.isFinite(heat) && network.isConverged()
                && !RestorationCoordinator.paused(network)
                && (provisionalFirst ? NativeApiReadings.confirmedBatteryWarmup(level, network, expected)
                                     : NativeApiReadings.acceptedTick(level, network));
        invalidate();
        return complete;
    }

    public double meanWatts() { return watts / samples; }
    public double meanHeat() { return heat / samples; }

    public static final class BatterySource extends VoltageSourceCoupling implements IMultiHooks {
        public final PgTickPower power = new PgTickPower();

        // PG's circuit builder discovers this public Number constructor by reflection.
        public BatterySource(IElectricNode positive, IElectricNode negative, Number resistance) {
            super(positive, negative, resistance);
        }

        @Override public void setNetwork(ElectricalNetwork network) {
            if (network != getNetwork()) power.invalidate();
            super.setNetwork(network);
        }

        @Override public void prepare(int steps) { power.begin(getNetwork(), steps); }

        @Override public void postMicroTick() {
            double current = getCurrent();
            power.add(getNetwork(), -current * getVoltage(), current * current * getResistance(), true);
        }
    }

    public static final class MeterShunt extends ElectricWire {
        private final ElectricWire series;
        public final PgTickPower reading = new PgTickPower();

        public MeterShunt(float resistance, IElectricNode first, IElectricNode second, ElectricWire series) {
            super(resistance, first, second);
            this.series = series;
        }

        @Override public void setNetwork(ElectricalNetwork network) {
            if (network != getNetwork()) reading.invalidate();
            super.setNetwork(network);
        }

        @Override public void prepare(int steps) {
            super.prepare(steps);
            reading.begin(getNetwork(), steps);
        }

        @Override public void postMicroTick() {
            super.postMicroTick(); // Keep the shunt's own PG thermal power.
            if (series.getNetwork() != getNetwork()) {
                reading.invalidate();
                return;
            }
            reading.add(getNetwork(), series.current() * potentialDifference(), 0, false);
        }
    }
}

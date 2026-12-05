package com.physicaldestroydeform.collision;

import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/**
 * IDS 1.0.19 §6.3–4. Pure calculation for one complete, already attributed cause.
 * The source must delimit the cause, verify collider generations and attribute its
 * normal impulse upstream. This calculation neither certifies a source nor issues credit.
 */
public record NativeImpactBudget(double eventForce, double groupQ) {
    public record Point(long step, int substep, long constraint, int point,
                        double dtSeconds, double normalImpulse, double impactImpulse) {
        public Point {
            if (step < 0 || substep < 0 || constraint < 0 || point < 0 ||
                    !Double.isFinite(dtSeconds) || dtSeconds <= 0 ||
                    !Double.isFinite(normalImpulse) || !Double.isFinite(impactImpulse) ||
                    impactImpulse < 0 || impactImpulse > normalImpulse)
                throw new IllegalArgumentException("invalid attributed native contact");
        }
    }

    private static final Comparator<Point> ID = Comparator.comparingLong(Point::step)
            .thenComparingInt(Point::substep).thenComparingLong(Point::constraint)
            .thenComparingInt(Point::point);

    public static NativeImpactBudget forSealedCause(List<Point> samples, double maxGroupQ) {
        if (!Double.isFinite(maxGroupQ) || maxGroupQ < 0)
            throw new IllegalArgumentException("invalid group cap");
        var unique = new TreeMap<Point, Point>(ID);
        for (Point sample : samples) {
            Point previous = unique.putIfAbsent(sample, sample);
            if (previous != null && !previous.equals(sample))
                throw new IllegalArgumentException("conflicting native sample");
        }
        double peak = 0;
        double intervalForce = 0;
        Point previous = null;
        for (Point sample : unique.values()) {
            if (previous == null || previous.step != sample.step || previous.substep != sample.substep) {
                intervalForce = 0;
            } else if (previous.dtSeconds != sample.dtSeconds) {
                throw new IllegalArgumentException("different durations for one solver interval");
            }
            intervalForce = Math.min(GameImpactCredit.MAX_GAME_F,
                    intervalForce + sample.impactImpulse / sample.dtSeconds);
            peak = Math.max(peak, intervalForce);
            previous = sample;
        }
        double cap = Math.min(maxGroupQ, GameImpactCredit.Settings.provisional().candidate(peak));
        return new NativeImpactBudget(peak, cap >= 1 ? cap : 0);
    }

    public double sideForce() { return eventForce * 0.5; }
    public double sideQ() { return groupQ * 0.5; }
}

package dev.ascii.engine;

final class FrameClock {
    static double delta(long nanos) {
        return Math.min(0.1, Math.max(0L, nanos)*1e-9);
    }
    static boolean ready(double accumulated, double step) {
        // Allow sub-nanosecond rounding of timestamps.
        return accumulated + 5e-10 >= step;
    }
}

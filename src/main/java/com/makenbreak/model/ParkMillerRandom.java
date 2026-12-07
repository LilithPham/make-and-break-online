package com.makenbreak.model;

import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * Park–Miller "minimal standard" random numbers. The browser uses exactly the same
 * generator, so the 80 cards are identical on the server and on every device.
 */
public final class ParkMillerRandom implements DoubleSupplier {

    private static final long MODULUS = 2147483647L;
    private long state;

    public ParkMillerRandom(long seed) {
        this.state = (Math.abs(seed) % (MODULUS - 1)) + 1;
    }

    /** Next number in [0, 1). */
    @Override
    public double getAsDouble() {
        state = (state * 16807L) % MODULUS;
        return (double) state / (double) MODULUS;
    }

    /** Fisher–Yates shuffle in place, driven by any random source. */
    public static <T> List<T> shuffle(List<T> list, DoubleSupplier rand) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = (int) Math.floor(rand.getAsDouble() * (i + 1));
            T tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
        return list;
    }
}

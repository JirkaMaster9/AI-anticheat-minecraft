package io.github.jirkamaster9.anticheat.core;

/** Plain double arithmetic, used on the live server. */
public final class DoubleArith implements Arith<Double> {
    public static final DoubleArith INSTANCE = new DoubleArith();

    private DoubleArith() {
    }

    @Override
    public Double of(double value) {
        return value;
    }

    @Override
    public Double add(Double a, Double b) {
        return a + b;
    }

    @Override
    public Double sub(Double a, Double b) {
        return a - b;
    }

    @Override
    public Double mul(Double a, Double b) {
        return a * b;
    }

    @Override
    public Double max(Double a, Double b) {
        return Math.max(a, b);
    }

    @Override
    public Double min(Double a, Double b) {
        return Math.min(a, b);
    }
}

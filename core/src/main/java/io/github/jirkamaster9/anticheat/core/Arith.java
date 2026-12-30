package io.github.jirkamaster9.anticheat.core;

/**
 * The arithmetic a rule is allowed to use.
 *
 * <p>Every rule is written once against this interface. The server runs it with {@link DoubleArith}. The proof
 * suite runs the very same method with symbolic numbers and asks the Z3 solver about all inputs at once. A rule
 * and its proof therefore cannot drift apart.
 */
public interface Arith<T> {
    T of(double value);

    T add(T a, T b);

    T sub(T a, T b);

    T mul(T a, T b);

    T max(T a, T b);

    T min(T a, T b);
}

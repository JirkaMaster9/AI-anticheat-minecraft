package io.github.jirkamaster9.anticheat.proofs;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.BoolExpr;
import com.microsoft.z3.Context;
import com.microsoft.z3.RealExpr;
import com.microsoft.z3.RealSort;
import com.microsoft.z3.Solver;
import com.microsoft.z3.Status;
import io.github.jirkamaster9.anticheat.core.Arith;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A small proof helper on top of Z3.
 *
 * <p>{@link #prove} asks Z3 for real numbers that satisfy every assumption and break the claim. "Unsatisfiable" means
 * there are none, so the claim holds for all inputs. It also checks that the assumptions can be met at all, because
 * a claim about an impossible situation would be worthless. An "unknown" answer fails the test.
 */
final class Prover implements Arith<ArithExpr<RealSort>>, AutoCloseable {
    final Context z3 = new Context(Map.of("timeout", "120000"));
    private final List<BoolExpr> assumptions = new ArrayList<>();
    private int fresh;

    RealExpr real(String name) {
        return this.z3.mkRealConst(name + "_" + this.fresh++);
    }

    RealExpr real(String name, double low, double high) {
        RealExpr value = this.real(name);
        this.assume(this.le(this.of(low), value));
        this.assume(this.le(value, this.of(high)));
        return value;
    }

    void assume(BoolExpr fact) {
        this.assumptions.add(fact);
    }

    BoolExpr le(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return this.z3.mkLe(a, b);
    }

    BoolExpr lt(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return this.z3.mkLt(a, b);
    }

    BoolExpr eq(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return this.z3.mkEq(a, b);
    }

    BoolExpr or(BoolExpr... options) {
        return this.z3.mkOr(options);
    }

    BoolExpr and(BoolExpr... facts) {
        return this.z3.mkAnd(facts);
    }

    void prove(BoolExpr claim) {
        Status possible = this.check(null);
        if (possible != Status.SATISFIABLE) {
            throw new AssertionError("The assumptions were not shown to be possible: " + possible);
        }
        Status counterexample = this.check(this.z3.mkNot(claim));
        if (counterexample != Status.UNSATISFIABLE) {
            throw new AssertionError("Not proved: " + counterexample + "\n" + this.lastModel);
        }
    }

    /** Checks that a claim is false for some input. Used to show that a rule is no looser than stated. */
    void refute(BoolExpr claim) {
        Status counterexample = this.check(this.z3.mkNot(claim));
        if (counterexample != Status.SATISFIABLE) {
            throw new AssertionError("Expected a counterexample but got " + counterexample);
        }
    }

    private String lastModel = "";

    private Status check(BoolExpr extra) {
        Solver solver = this.z3.mkSolver();
        this.assumptions.forEach(solver::add);
        if (extra != null) {
            solver.add(extra);
        }
        Status status = solver.check();
        this.lastModel = status == Status.SATISFIABLE ? solver.getModel().toString() : "";
        return status;
    }

    /** The exact value of the double, not its rounded decimal form. */
    @Override
    public ArithExpr<RealSort> of(double value) {
        BigDecimal exact = new BigDecimal(value);
        return this.z3.mkReal(exact.toPlainString());
    }

    @Override
    public ArithExpr<RealSort> add(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return this.z3.mkAdd(a, b);
    }

    @Override
    public ArithExpr<RealSort> sub(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return this.z3.mkSub(a, b);
    }

    @Override
    public ArithExpr<RealSort> mul(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return this.z3.mkMul(a, b);
    }

    @Override
    @SuppressWarnings("unchecked")
    public ArithExpr<RealSort> max(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return (ArithExpr<RealSort>) this.z3.mkITE(this.z3.mkGe(a, b), a, b);
    }

    @Override
    @SuppressWarnings("unchecked")
    public ArithExpr<RealSort> min(ArithExpr<RealSort> a, ArithExpr<RealSort> b) {
        return (ArithExpr<RealSort>) this.z3.mkITE(this.z3.mkLe(a, b), a, b);
    }

    @Override
    public void close() {
        this.z3.close();
    }
}

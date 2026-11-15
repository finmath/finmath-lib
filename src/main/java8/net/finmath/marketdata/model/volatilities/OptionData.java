package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

import java.time.LocalDate;

import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;

/**
 * An Equity option quote is a function of strike and maturity. The quote can be represented in terms of prices or volatilities.
 * A strike may be a selected deterministic RV input. Its primitive snapshot key
 * is only for lookup/reporting; economic quote conversions use the retained RV.
 *
 * @author Alessandro Gnoatto
 */
public class OptionData {

	private final String underlying;
	private final LocalDate referenceDate;
	private final RandomVariable strike;
	private final double strikeKey;
	private final double maturity;
	private final RandomVariable value;
	private final QuotingConvention convention;

	public OptionData(final String underlying, final LocalDate referenceDate, final double strike, final double maturity, final RandomVariable value, final QuotingConvention convention) {
		this(underlying, referenceDate, new Scalar(strike), maturity, value, convention);
	}

	/**
	 * Store a selected deterministic strike without losing its graph identity.
	 * The numerical strike at construction is the immutable map key. Scenario-valued
	 * moving grids have no single key and are explicitly unsupported by this container.
	 * @param underlying Underlying identity.
	 * @param referenceDate Time origin.
	 * @param strike Deterministic passive or selected active strike.
	 * @param maturity Passive expiry.
	 * @param value Selected quote value.
	 * @param convention Quote units.
	 */
	public OptionData(final String underlying, final LocalDate referenceDate, final RandomVariable strike, final double maturity, final RandomVariable value, final QuotingConvention convention) {
		super();
		if(strike == null || !strike.isDeterministic() || !Double.isFinite(strike.doubleValue())) {
			throw new IllegalArgumentException("Stored option strike requires a finite deterministic snapshot key; scenario-valued node geometry is unsupported.");
		}
		this.underlying = underlying;
		this.referenceDate = referenceDate;
		this.strike = strike;
		this.strikeKey = strike.doubleValue();
		this.maturity = maturity;
		this.value = value;
		this.convention = convention;
	}

	public String getUnderlying() {
		return underlying;
	}

	public LocalDate getReferenceDate() {
		return referenceDate;
	}

	/** @return Passive snapshot lookup/reporting key; use the RV getter in economic calculations. */
	public double getStrike() { return strikeKey; }

	/** @return The original selected strike, preserving input identity and dependencies. */
	public RandomVariable getStrikeAsRandomVariable() { return strike; }

	public double getMaturity() {
		return maturity;
	}

	public RandomVariable getValueAsRandomVariable() {
		return value;
	}

	public QuotingConvention getConvention() {
		return convention;
	}

	@Override
	public String toString() {
		return "EquityOptionQuote [underlying=" + underlying + ", referenceDate=" + referenceDate + ", strike="
				+ strike + ", maturity=" + maturity + ", value=" + value + ", convention=" + convention + "]";
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public OptionData(final String underlying, final LocalDate referenceDate, final double strike, final double maturity, final double value, final QuotingConvention convention) {
		this(underlying, referenceDate, strike, maturity, ScalarAdapter.toRandomVariable(value), convention);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue() {
		return ScalarAdapter.toDouble(getValueAsRandomVariable());
	}
}

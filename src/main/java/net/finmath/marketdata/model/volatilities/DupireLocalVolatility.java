package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

import java.util.Objects;

import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;

/**
 * Local volatility provider based on an interpolated option surface.
 *
 * <p>
 * The class supports two formulas:
 * </p>
 * <ul>
 *     <li>Dupire's formula from option prices,</li>
 * <li>Gatheral's formula from Black-Scholes implied lognormal
 * volatilities.</li>
 * </ul>
 *
 * <p>
 * The class is a concrete implementation of {@link LocalVolatility}. It is
 * intended to be framework-neutral and may be used by finite-difference models
 * and Monte Carlo models alike.
 * </p>
 *
 * <p>
 * The supplied {@link OptionSurfaceDataInterpolated} remains responsible only
 * for interpolation and quoting-convention conversion. This class is
 * responsible
 * only for computing the local volatility from that surface.
 * </p>
 *
 * <p>
 * If the formula is set to {@link LocalVolatilityFormula#AUTOMATIC}, then:
 * </p>
 * <ul>
 *     <li>{@link QuotingConvention#PRICE} uses Dupire's price formula,</li>
 * <li>{@link QuotingConvention#VOLATILITYLOGNORMAL} uses Gatheral's
 * formula.</li>
 * </ul>
 *
 * <p>
 * If a formula is selected explicitly, the constructor creates the appropriate
 * converted surface at the original nodes by using
 * {@link OptionSurfaceDataInterpolated#getCloneForQuotingConvention(QuotingConvention)}.
 * </p>
 *
 * @author Alessandro Gnoatto
 *
 * <p>Economic quote, forward, discount and selected asset inputs retain RV/AAD
 * dependencies through the declared finite-difference stencil, including its
 * spot-dependent strike step. Numerical comparison masks hold the selected
 * branch fixed. At zero/floored local volatility the chosen local derivative is
 * zero; at a positive variance-floor equality the unfloored branch is selected.
 * These are derivatives of this discretized Dupire/Gatheral procedure, not an
 * assertion that its finite-difference stencil is an exact continuum derivative.
 * No input graph is detached except passive branch decisions and validation.</p>
 */
public class DupireLocalVolatility implements LocalVolatility {

	/**
	 * Formula used to compute the local volatility.
	 *
	 * @author Alessandro Gnoatto
	 */
	public enum LocalVolatilityFormula {

		/**
		 * Infer the formula from the surface quoting convention.
		 */
		AUTOMATIC,

		/**
		 * Use Dupire's formula from option prices.
		 */
		DUPIRE_FROM_PRICES,

		/**
		 * Use Gatheral's formula from Black-Scholes implied lognormal
		 * volatilities.
		 */
		GATHERAL_FROM_IMPLIED_VOLATILITIES
	}

	/**
	 * Policy for negative or numerically unstable local variances.
	 *
	 * @author Alessandro Gnoatto
	 */
	public enum NegativeLocalVarianceHandling {

		/**
		 * Replace negative values by a variance floor.
		 */
		FLOOR_AT_ZERO,

		/**
		 * Take the absolute value. This reproduces the behavior of the original
		 * prototype but may hide arbitrage or interpolation issues.
		 */
		ABSOLUTE_VALUE,

		/**
		 * Throw an exception if the local variance is below the floor.
		 */
		THROW_EXCEPTION
	}

	/**
	 * The default time epsilon.
	 */
	private static final double DEFAULT_TIME_EPSILON = 1E-5;
	/**
	 * The default strike epsilon factor.
	 */
	private static final double DEFAULT_STRIKE_EPSILON_FACTOR = 1E-5;
	/**
	 * The default variance floor.
	 */
	private static final double DEFAULT_VARIANCE_FLOOR = 0.0;

	/**
	 * The quote surface.
	 */
	private final OptionSurfaceDataInterpolated quoteSurface;
	/**
	 * The formula surface.
	 */
	private final OptionSurfaceDataInterpolated formulaSurface;

	/**
	 * The requested formula.
	 */
	private final LocalVolatilityFormula requestedFormula;
	/**
	 * The effective formula.
	 */
	private final LocalVolatilityFormula effectiveFormula;

	/**
	 * The time epsilon.
	 */
	private final double timeEpsilon;
	/**
	 * The strike epsilon factor.
	 */
	private final double strikeEpsilonFactor;
	/**
	 * The variance floor.
	 */
	private final double varianceFloor;

	/**
	 * The negative local variance handling.
	 */
	private final NegativeLocalVarianceHandling negativeLocalVarianceHandling;

	/**
	 * Creates a Dupire local volatility provider using automatic formula
	 * selection.
	 *
	 * @param quoteSurface The interpolated option surface.
	 */
	public DupireLocalVolatility(final OptionSurfaceDataInterpolated quoteSurface) {
		this(
				quoteSurface,
				LocalVolatilityFormula.AUTOMATIC,
				DEFAULT_TIME_EPSILON,
				DEFAULT_STRIKE_EPSILON_FACTOR,
				DEFAULT_VARIANCE_FLOOR,
				NegativeLocalVarianceHandling.FLOOR_AT_ZERO
				);
	}

	/**
	 * Creates a Dupire local volatility provider using the selected formula.
	 *
	 * @param quoteSurface The interpolated option surface.
	 * @param formula The formula to be used.
	 */
	public DupireLocalVolatility(
			final OptionSurfaceDataInterpolated quoteSurface,
			final LocalVolatilityFormula formula) {

		this(
				quoteSurface,
				formula,
				DEFAULT_TIME_EPSILON,
				DEFAULT_STRIKE_EPSILON_FACTOR,
				DEFAULT_VARIANCE_FLOOR,
				NegativeLocalVarianceHandling.FLOOR_AT_ZERO
				);
	}

	/**
	 * Creates a Dupire local volatility provider.
	 *
	 * @param quoteSurface The interpolated option surface.
	 * @param formula The formula to be used.
	 * @param timeEpsilon The finite-difference bump in time.
	 * @param strikeEpsilonFactor The relative finite-difference bump in strike.
	 * @param varianceFloor The local variance floor.
	 * @param negativeLocalVarianceHandling The policy for negative local
	 *     variances.
	 */
	public DupireLocalVolatility(
			final OptionSurfaceDataInterpolated quoteSurface,
			final LocalVolatilityFormula formula,
			final double timeEpsilon,
			final double strikeEpsilonFactor,
			final double varianceFloor,
			final NegativeLocalVarianceHandling negativeLocalVarianceHandling) {

		this.quoteSurface = Objects.requireNonNull(quoteSurface, "quoteSurface");
		this.requestedFormula = Objects.requireNonNull(formula, "formula");
		this.effectiveFormula = resolveFormula(quoteSurface, formula);
		this.formulaSurface = createFormulaSurface(quoteSurface, effectiveFormula);

		if (timeEpsilon <= 0.0 || Double.isNaN(timeEpsilon) || Double.isInfinite(timeEpsilon)) {
			throw new IllegalArgumentException("timeEpsilon must be positive and finite.");
		}

		if (strikeEpsilonFactor <= 0.0
				|| Double.isNaN(strikeEpsilonFactor)
				|| Double.isInfinite(strikeEpsilonFactor)) {
			throw new IllegalArgumentException("strikeEpsilonFactor must be positive and finite.");
		}

		if (varianceFloor < 0.0 || Double.isNaN(varianceFloor) || Double.isInfinite(varianceFloor)) {
			throw new IllegalArgumentException("varianceFloor must be non-negative and finite.");
		}

		this.timeEpsilon = timeEpsilon;
		this.strikeEpsilonFactor = strikeEpsilonFactor;
		this.varianceFloor = varianceFloor;
		this.negativeLocalVarianceHandling =
				Objects.requireNonNull(negativeLocalVarianceHandling, "negativeLocalVarianceHandling");
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double time, final double assetValue) {
		return getValueAsRandomVariable(time, constant(assetValue));
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double time, final RandomVariable assetValue) {
		final RandomVariable activePaths = positiveMask(assetValue);
		if(assetValue.getMax() <= 0) { return assetValue.mult(0); }
		final RandomVariable variance = effectiveFormula == LocalVolatilityFormula.DUPIRE_FROM_PRICES
				? getLocalVarianceFromOptionPricesAsRandomVariable(time, assetValue, activePaths) : getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(time, assetValue, activePaths);
		return positiveMask(assetValue).mult(safeSqrt(handleLocalVariance(variance, time, assetValue)));
	}

	/** @param time Maturity. @param strike Strike. @return Dupire local variance retaining quote and curve risk. */
	public RandomVariable getLocalVarianceFromOptionPricesAsRandomVariable(final double time, final double strike) {
		return getLocalVarianceFromOptionPricesAsRandomVariable(time, constant(strike));
	}

	/** @param time Maturity. @param strike Selected strike. @return Dupire local variance. */
	public RandomVariable getLocalVarianceFromOptionPricesAsRandomVariable(final double time, final RandomVariable strike) {
		return getLocalVarianceFromOptionPricesAsRandomVariable(time, strike, constant(1));
	}

	private RandomVariable getLocalVarianceFromOptionPricesAsRandomVariable(final double time, final RandomVariable strike, final RandomVariable activePaths) {
		final double t = makeTimeSafe(time);
		final RandomVariable k = makeStrikeSafe(strike);
		final RandomVariable price = formulaSurface.getValueAsRandomVariable(null, t, k, QuotingConvention.PRICE);
		final RandomVariable r = getRiskFreeRate(t), q = getDividendYieldRate(t);
		final RandomVariable dT = getFirstTimeDerivative(t, k, QuotingConvention.PRICE, price);
		final RandomVariable dK = getFirstStrikeDerivative(t, k, QuotingConvention.PRICE, price);
		final RandomVariable dKK = getSecondStrikeDerivative(t, k, QuotingConvention.PRICE, price);
		final RandomVariable numerator = dT.add(q.mult(price)).add(r.sub(q).mult(k).mult(dK)).mult(2);
		final RandomVariable denominator = k.squared().mult(dKK).mult(activePaths).add(activePaths.mult(-1).add(1));
		checkDenominator(denominator, "Dupire", t);
		return numerator.div(denominator).mult(activePaths);
	}

	/** @param time Maturity. @param strike Strike. @return Local volatility from option prices. */
	public RandomVariable getLocalVolatilityFromOptionPricesAsRandomVariable(final double time, final double strike) {
		return safeSqrt(handleLocalVariance(getLocalVarianceFromOptionPricesAsRandomVariable(time, strike), time, constant(strike)));
	}

	/** @param time Maturity. @param strike Strike. @return Gatheral local variance. */
	public RandomVariable getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(final double time, final double strike) {
		return getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(time, constant(strike));
	}

	/** @param time Maturity. @param strike Selected strike. @return Gatheral local variance retaining strike/quote/curve dependencies. */
	public RandomVariable getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(final double time, final RandomVariable strike) {
		return getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(time, strike, constant(1));
	}

	private RandomVariable getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(final double time, final RandomVariable strike, final RandomVariable activePaths) {
		final double t = makeTimeSafe(time);
		final RandomVariable k = makeStrikeSafe(strike);
		final RandomVariable volatility = formulaSurface.getValueAsRandomVariable(null, t, k, QuotingConvention.VOLATILITYLOGNORMAL);
		final RandomVariable mask = positiveMask(volatility).mult(activePaths);
		final RandomVariable safeVolatility = volatility.mult(mask).add(mask.mult(-1).add(1));
		final RandomVariable drift = getForwardAsRandomVariable(t).div(getSpot()).log().div(t);
		final RandomVariable dT = getFirstTimeDerivative(t, k, QuotingConvention.VOLATILITYLOGNORMAL, volatility);
		final RandomVariable dK = getFirstStrikeDerivative(t, k, QuotingConvention.VOLATILITYLOGNORMAL, volatility);
		final RandomVariable dKK = getSecondStrikeDerivative(t, k, QuotingConvention.VOLATILITYLOGNORMAL, volatility);
		final RandomVariable h1 = getSpot().div(k).log().add(drift.add(safeVolatility.squared().mult(0.5)).mult(t)).div(safeVolatility);
		final RandomVariable h2 = h1.sub(safeVolatility.mult(t));
		final RandomVariable numerator = volatility.squared().add(volatility.mult(2*t).mult(dT.add(drift.mult(k).mult(dK))));
		final RandomVariable denominator = h1.mult(k).mult(dK).mult(2).add(1)
				.add(k.squared().mult(h1.mult(h2).mult(dK.squared()).add(volatility.mult(t).mult(dKK))));
		final RandomVariable safeDenominator = denominator.mult(mask).add(mask.mult(-1).add(1));
		checkDenominator(safeDenominator, "Gatheral", t);
		return numerator.div(safeDenominator).mult(mask);
	}

	/** @param time Maturity. @param strike Strike. @return Local volatility from implied volatilities. */
	public RandomVariable getLocalVolatilityFromImpliedVolatilitiesAsRandomVariable(final double time, final double strike) {
		return safeSqrt(handleLocalVariance(getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(time, strike), time, constant(strike)));
	}

	/**
	 * Returns the input quote surface.
	 *
	 * @return The input quote surface.
	 */
	public OptionSurfaceDataInterpolated getQuoteSurface() {
		return quoteSurface;
	}

	/**
	 * Returns the surface actually used by the formula.
	 * <p>
	 * For Dupire from prices, this is a price surface. For Gatheral, this is a
	 * lognormal implied-volatility surface.
	 * </p>
	 *
	 * @return The formula surface.
	 */
	public OptionSurfaceDataInterpolated getFormulaSurface() {
		return formulaSurface;
	}

	/**
	 * Returns the requested formula.
	 *
	 * @return The requested formula.
	 */
	public LocalVolatilityFormula getRequestedFormula() {
		return requestedFormula;
	}

	/**
	 * Returns the effective formula.
	 *
	 * @return The effective formula.
	 */
	public LocalVolatilityFormula getEffectiveFormula() {
		return effectiveFormula;
	}

	/**
	 * Returns the finite-difference bump in time.
	 *
	 * @return The time bump.
	 */
	public double getTimeEpsilon() {
		return timeEpsilon;
	}

	/**
	 * Returns the relative finite-difference bump in strike.
	 *
	 * @return The strike bump factor.
	 */
	public double getStrikeEpsilonFactor() {
		return strikeEpsilonFactor;
	}

	/**
	 * Returns the local variance floor.
	 *
	 * @return The variance floor.
	 */
	public double getVarianceFloor() {
		return varianceFloor;
	}

	/**
	 * Returns the negative local variance handling policy.
	 *
	 * @return The policy.
	 */
	public NegativeLocalVarianceHandling getNegativeLocalVarianceHandling() {
		return negativeLocalVarianceHandling;
	}

	private static LocalVolatilityFormula resolveFormula(
			final OptionSurfaceDataInterpolated surface,
			final LocalVolatilityFormula formula) {

		if (formula != LocalVolatilityFormula.AUTOMATIC) {
			return formula;
		}

		if (surface.getQuotingConvention() == QuotingConvention.PRICE) {
			return LocalVolatilityFormula.DUPIRE_FROM_PRICES;
		}

		if (surface.getQuotingConvention() == QuotingConvention.VOLATILITYLOGNORMAL) {
			return LocalVolatilityFormula.GATHERAL_FROM_IMPLIED_VOLATILITIES;
		}

		throw new IllegalArgumentException(
				"Automatic local volatility formula selection supports only PRICE "
						+ "and VOLATILITYLOGNORMAL surfaces."
				);
	}

	private static OptionSurfaceDataInterpolated createFormulaSurface(
			final OptionSurfaceDataInterpolated surface,
			final LocalVolatilityFormula formula) {

		if (formula == LocalVolatilityFormula.DUPIRE_FROM_PRICES) {
			return surface.getQuotingConvention() == QuotingConvention.PRICE
					? surface
							: surface.getCloneForQuotingConvention(QuotingConvention.PRICE);
		}

		if (formula == LocalVolatilityFormula.GATHERAL_FROM_IMPLIED_VOLATILITIES) {
			return surface.getQuotingConvention() == QuotingConvention.VOLATILITYLOGNORMAL
					? surface
							: surface.getCloneForQuotingConvention(QuotingConvention.VOLATILITYLOGNORMAL);
		}

		throw new IllegalArgumentException("Unsupported formula: " + formula);
	}

	private RandomVariable getFirstTimeDerivative(final double time, final RandomVariable strike,
			final QuotingConvention convention, final RandomVariable mid) {
		final RandomVariable up = formulaSurface.getValueAsRandomVariable(null, time + timeEpsilon, strike, convention);
		return time <= timeEpsilon ? up.sub(mid).div(timeEpsilon)
				: up.sub(formulaSurface.getValueAsRandomVariable(null, time - timeEpsilon, strike, convention)).div(2*timeEpsilon);
	}

	private RandomVariable getFirstStrikeDerivative(final double time, final RandomVariable strike,
			final QuotingConvention convention, final RandomVariable mid) {
		final RandomVariable eps = getStrikeEpsilon();
		final RandomVariable up = formulaSurface.getValueAsRandomVariable(null, time, strike.add(eps), convention);
		final RandomVariable forward = up.sub(mid).div(eps);
		final RandomVariable central = up.sub(formulaSurface.getValueAsRandomVariable(null, time, strike.sub(eps), convention)).div(eps.mult(2));
		return choose(eps.sub(strike), forward, central);
	}

	private RandomVariable getSecondStrikeDerivative(final double time, final RandomVariable strike,
			final QuotingConvention convention, final RandomVariable mid) {
		final RandomVariable eps = getStrikeEpsilon();
		final RandomVariable centerStrike = choose(eps.sub(strike), eps, strike);
		final RandomVariable center = formulaSurface.getValueAsRandomVariable(null, time, centerStrike, convention);
		final RandomVariable up = formulaSurface.getValueAsRandomVariable(null, time, centerStrike.add(eps), convention);
		final RandomVariable down = formulaSurface.getValueAsRandomVariable(null, time, centerStrike.sub(eps), convention);
		return up.add(down).sub(center.mult(2)).div(eps.squared());
	}

	private RandomVariable handleLocalVariance(final RandomVariable variance, final double time, final RandomVariable strike) {
		for(int path=0; path<variance.size(); path++) {
			final double value = variance.get(path);
			if(!Double.isFinite(value)) { throw new ArithmeticException("Nonfinite local variance at time " + time + ", path " + path); }
			if(value < varianceFloor && negativeLocalVarianceHandling == NegativeLocalVarianceHandling.THROW_EXCEPTION) {
				throw new ArithmeticException("Local variance below floor at time " + time + ", path " + path);
			}
		}
		if(negativeLocalVarianceHandling == NegativeLocalVarianceHandling.THROW_EXCEPTION) { return variance; }
		final RandomVariable floor = constant(varianceFloor);
		final RandomVariable lower = negativeLocalVarianceHandling == NegativeLocalVarianceHandling.ABSOLUTE_VALUE
				? choose(variance.abs().sub(varianceFloor), variance.abs(), floor) : floor;
		return choose(variance.sub(varianceFloor), variance, lower);
	}

	private double makeTimeSafe(final double time) {
		if(!Double.isFinite(time)) { throw new IllegalArgumentException("Time must be finite."); }
		return Math.max(time, timeEpsilon);
	}

	private RandomVariable makeStrikeSafe(final RandomVariable strike) {
		for(int path=0; path<strike.size(); path++) {
			if(!Double.isFinite(strike.get(path))) { throw new IllegalArgumentException("Strike must be finite."); }
		}
		final RandomVariable eps = getStrikeEpsilon();
		return choose(strike.sub(eps), strike, eps);
	}

	private RandomVariable getStrikeEpsilon() {
		final RandomVariable scaled = getSpot().abs().mult(strikeEpsilonFactor);
		return choose(scaled.sub(strikeEpsilonFactor), scaled, constant(strikeEpsilonFactor));
	}
	private RandomVariable getSpot() { return formulaSurface.getEquityForwardCurve().getValueAsRandomVariable(0); }
	private RandomVariable getForwardAsRandomVariable(final double time) { return formulaSurface.getEquityForwardCurve().getValueAsRandomVariable(time); }
	private RandomVariable getDiscountFactorAsRandomVariable(final double time) { return formulaSurface.getDiscountCurve().getDiscountFactorAsRandomVariable(time); }
	private RandomVariable getRiskFreeRate(final double time) { return getDiscountFactorAsRandomVariable(time).log().div(-time); }
	private RandomVariable getDividendYieldRate(final double time) { return getRiskFreeRate(time).sub(getForwardAsRandomVariable(time).div(getSpot()).log().div(time)); }

	private static RandomVariable constant(final double value) { return new Scalar(value); }
	private static RandomVariable choose(final RandomVariable trigger, final RandomVariable nonnegative, final RandomVariable negative) {
		// Local fixed-regime derivative: criterion is passive, branch expressions are active.
		final RandomVariable mask = trigger.getValues().choose(constant(1), constant(0));
		return nonnegative.mult(mask).add(negative.mult(mask.mult(-1).add(1)));
	}
	private static RandomVariable positiveMask(final RandomVariable value) { return value.getValues().mult(-1).choose(constant(0), constant(1)); }
	private static RandomVariable safeSqrt(final RandomVariable value) {
		final RandomVariable mask = positiveMask(value);
		return value.mult(mask).add(mask.mult(-1).add(1)).sqrt().mult(mask);
	}
	private static void checkDenominator(final RandomVariable denominator, final String formula, final double time) {
		for(int path=0; path<denominator.size(); path++) {
			if(!Double.isFinite(denominator.get(path)) || Math.abs(denominator.get(path)) < 1E-16) {
				throw new ArithmeticException(formula + " denominator is nonfinite or numerically zero at time " + time + ", path " + path);
			}
		}
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double time, final double assetValue) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(time, assetValue));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getLocalVarianceFromOptionPrices(final double time, final double strike) {
		return ScalarAdapter.toDouble(getLocalVarianceFromOptionPricesAsRandomVariable(time, strike));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getLocalVolatilityFromOptionPrices(final double time, final double strike) {
		return ScalarAdapter.toDouble(getLocalVolatilityFromOptionPricesAsRandomVariable(time, strike));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getLocalVarianceFromImpliedVolatilities(final double time, final double strike) {
		return ScalarAdapter.toDouble(getLocalVarianceFromImpliedVolatilitiesAsRandomVariable(time, strike));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getLocalVolatilityFromImpliedVolatilities(final double time, final double strike) {
		return ScalarAdapter.toDouble(getLocalVolatilityFromImpliedVolatilitiesAsRandomVariable(time, strike));
	}
}

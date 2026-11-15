package net.finmath.marketdata.products;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.util.ArrayList;
import java.util.List;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.OptionQuoteConversion;
import net.finmath.marketdata.model.volatilities.VolatilitySurface;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Schedule;

/**
 * Cap valued as a sum of discounted caplets. Market curves, volatility quotes and
 * selected strikes retain first-order dependencies. A moneyness strike includes
 * the cap's RV ATM forward. No market-specific AAD graph is cached on the product.
 * Flat implied cap volatility solves the price equation per scenario and attaches
 * its implicit derivative using total cap vega; optimizer iterations are passive.
 * Fixings in arrears require a convexity adjustment not provided by this product.
 */
public class Cap extends AbstractAnalyticProduct {
	private final Schedule schedule;
	private final String forwardCurveName;
	private final RandomVariable strike;
	private final boolean isStrikeMoneyness;
	private final String discountCurveName;
	private final String volatilitySurfaceName;
	private final QuotingConvention quotingConvention;

	/**
	 * Construct a cap with selected RV strike or moneyness.
	 * @param schedule Caplet schedule.
	 * @param forwardCurveName Projection curve, or discount curve used for projection.
	 * @param strike Strike or moneyness input.
	 * @param isStrikeMoneyness Add the cap's ATM forward to strike.
	 * @param discountCurveName Discount curve.
	 * @param volatilitySurfaceName Caplet quote surface.
	 * @param quotingConvention Price or flat implied volatility convention.
	 */
	public Cap(final Schedule schedule, final String forwardCurveName, final RandomVariable strike, final boolean isStrikeMoneyness,
			final String discountCurveName, final String volatilitySurfaceName, final QuotingConvention quotingConvention) {
		this.schedule = schedule;
		this.forwardCurveName = forwardCurveName;
		this.strike = strike;
		this.isStrikeMoneyness = isStrikeMoneyness;
		this.discountCurveName = discountCurveName;
		this.volatilitySurfaceName = volatilitySurfaceName;
		this.quotingConvention = quotingConvention;
	}

	/**
	 * Construct a cap with fixed contractual strike or moneyness.
	 * @param schedule Caplet schedule.
	 * @param forwardCurveName Projection curve.
	 * @param strike Passive strike or moneyness.
	 * @param isStrikeMoneyness Add the cap's ATM forward.
	 * @param discountCurveName Discount curve.
	 * @param volatilitySurfaceName Caplet quote surface.
	 * @param quotingConvention Requested output convention.
	 */
	public Cap(final Schedule schedule, final String forwardCurveName, final double strike, final boolean isStrikeMoneyness,
			final String discountCurveName, final String volatilitySurfaceName, final QuotingConvention quotingConvention) {
		this(schedule, forwardCurveName, new Scalar(strike), isStrikeMoneyness, discountCurveName, volatilitySurfaceName, quotingConvention);
	}

	/**
	 * Construct a cap returning a price with fixed contractual strike.
	 * @param schedule Caplet schedule.
	 * @param forwardCurveName Projection curve.
	 * @param strike Passive strike or moneyness.
	 * @param isStrikeMoneyness Add the cap's ATM forward.
	 * @param discountCurveName Discount curve.
	 * @param volatilitySurfaceName Caplet quote surface.
	 */
	public Cap(final Schedule schedule, final String forwardCurveName, final double strike, final boolean isStrikeMoneyness,
			final String discountCurveName, final String volatilitySurfaceName) {
		this(schedule, forwardCurveName, strike, isStrikeMoneyness, discountCurveName, volatilitySurfaceName, QuotingConvention.PRICE);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		return quotingConvention == QuotingConvention.PRICE ? getValueAsPriceAsRandomVariable(evaluationTime, model) : getImpliedVolatilityAsRandomVariable(evaluationTime, model, quotingConvention);
	}

	/**
	 * Price the cap, omitting payments on or before evaluation time.
	 * @param evaluationTime Evaluation time.
	 * @param model Model context.
	 * @return Discount-normalized price.
	 */
	public RandomVariable getValueAsPriceAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		final VolatilitySurface surface = model.getVolatilitySurface(volatilitySurfaceName);
		if(surface == null) { throw new IllegalArgumentException("Missing volatility surface " + volatilitySurfaceName); }
		final boolean lognormal = surface.getQuotingConvention() == QuotingConvention.VOLATILITYLOGNORMAL;
		final QuotingConvention convention = lognormal ? QuotingConvention.VOLATILITYLOGNORMAL : QuotingConvention.VOLATILITYNORMAL;
		final RandomVariable effectiveStrike = effectiveStrike(model);
		RandomVariable value = model.getRandomVariableForConstant(0);
		for(final Observation observation : observations(evaluationTime, model)) {
			final RandomVariable volatility = surface.getValueAsRandomVariable(model, observation.maturity, effectiveStrike, convention);
			value = value.add(OptionQuoteConversion.price(observation.forward, volatility, observation.maturity, effectiveStrike, observation.payoffUnit, lognormal));
		}
		return value.div(discount(model).getDiscountFactorAsRandomVariable(model, evaluationTime));
	}

	/**
	 * Return the discounted floating-coupon weighted ATM forward.
	 * @param model Model context.
	 * @param isFirstPeriodIncluded Include first period; a single-period cap always includes it.
	 * @return ATM rate retaining curve dependencies.
	 */
	public RandomVariable getATMForwardAsRandomVariable(final AnalyticModel model, final boolean isFirstPeriodIncluded) {
		RandomVariable numerator = model.getRandomVariableForConstant(0);
		RandomVariable annuity = model.getRandomVariableForConstant(0);
		final int start = !isFirstPeriodIncluded && schedule.getNumberOfPeriods() > 1 ? 1 : 0;
		for(int period = start; period < schedule.getNumberOfPeriods(); period++) {
			if(schedule.getPayment(period) <= 0 || schedule.getPeriodLength(period) == 0) { continue; }
			final RandomVariable unit = discount(model).getDiscountFactorAsRandomVariable(model, schedule.getPayment(period)).mult(schedule.getPeriodLength(period));
			numerator = numerator.add(forward(model, period).mult(unit));
			annuity = annuity.add(unit);
		}
		if(annuity.getMin() <= 0) { throw new IllegalArgumentException("Cap has no positive ATM annuity."); }
		return numerator.div(annuity);
	}

	/**
	 * Invert the sum of flat-volatility caplet prices. This is a first-order
	 * primitive solver boundary: dSigma=(dTarget-dFlatPriceHoldingSigma)/capVega.
	 * At intrinsic price with active inputs, zero remaining vega, or invalid domains,
	 * fail explicitly. An exactly intrinsic passive price reports zero as the smallest
	 * compatible volatility; this reporting convention supplies no inverse derivative.
	 * An expired cap has no volatility observation and is rejected.
	 * Scenario inputs are solved independently, without averaging.
	 * @param evaluationTime Evaluation time.
	 * @param model Model context.
	 * @param convention Normal or lognormal implied volatility.
	 * @return Implied cap volatility with connected first-order dependencies.
	 */
	public RandomVariable getImpliedVolatilityAsRandomVariable(final double evaluationTime, final AnalyticModel model, final QuotingConvention convention) {
		if(convention == QuotingConvention.PRICE) { throw new IllegalArgumentException("Implied volatility requires a volatility convention."); }
		final boolean lognormal = convention == QuotingConvention.VOLATILITYLOGNORMAL;
		final RandomVariable target = getValueAsPriceAsRandomVariable(evaluationTime, model);
		final RandomVariable effectiveStrike = effectiveStrike(model);
		final RandomVariable normalization = discount(model).getDiscountFactorAsRandomVariable(model, evaluationTime);
		final List<Observation> observations = observations(evaluationTime, model);
		if(observations.isEmpty()) { throw new IllegalArgumentException("An expired cap has no implied volatility."); }
		boolean active = target instanceof RandomVariableDifferentiable;
		int paths = target.size();
		boolean deterministic = target.isDeterministic();
		for(final RandomVariable input : new RandomVariable[] {effectiveStrike, normalization}) {
			active |= input instanceof RandomVariableDifferentiable;
			if(!input.isDeterministic()) { paths = dimensions(paths, deterministic, input); deterministic = false; }
		}
		for(final Observation observation : observations) {
			for(final RandomVariable input : new RandomVariable[] {observation.forward, observation.payoffUnit}) {
				active |= input instanceof RandomVariableDifferentiable;
				if(!input.isDeterministic()) { paths = dimensions(paths, deterministic, input); deterministic = false; }
			}
		}
		final double[] implied = new double[paths], vegas = new double[paths];
		for(int path = 0; path < paths; path++) {
			final double targetValue = target.get(path);
			final double intrinsic = flatPrice(observations, effectiveStrike.get(path), normalization.get(path), 0, path, lognormal, false);
			if(!active && Double.isFinite(targetValue) && targetValue == intrinsic && (!lognormal || effectiveStrike.get(path) > 0)) {
				implied[path] = 0;
				// All attachment numerators are passive zeros on this reporting-only path.
				vegas[path] = 1;
				continue;
			}
			if(!Double.isFinite(targetValue) || targetValue <= intrinsic + 1E-14) {
				throw new IllegalArgumentException("Cap price has no strictly positive well-conditioned implied volatility on path " + path);
			}
			double lower = 0, upper = lognormal ? 0.5 : 0.02;
			int expansions = 0;
			while(flatPrice(observations, effectiveStrike.get(path), normalization.get(path), upper, path, lognormal, false) < targetValue && expansions++ < 64) { upper *= 2; }
			if(expansions >= 64) { throw new IllegalArgumentException("Unable to bracket implied cap volatility."); }
			for(int iteration = 0; iteration < 120; iteration++) {
				final double mid = (lower + upper) * 0.5;
				if(flatPrice(observations, effectiveStrike.get(path), normalization.get(path), mid, path, lognormal, false) < targetValue) { lower = mid; } else { upper = mid; }
			}
			implied[path] = (lower + upper) * 0.5;
			vegas[path] = flatPrice(observations, effectiveStrike.get(path), normalization.get(path), implied[path], path, lognormal, true);
			final double repriced = flatPrice(observations, effectiveStrike.get(path), normalization.get(path), implied[path], path, lognormal, false);
			if(!Double.isFinite(vegas[path]) || vegas[path] <= 1E-14 || Math.abs(repriced - targetValue) > 1E-11 * Math.max(1, Math.abs(targetValue))) {
				throw new IllegalArgumentException("Ill-conditioned or unconverged implied cap volatility on path " + path);
			}
		}
		final RandomVariable sigma = variable(implied, deterministic);
		RandomVariable flat = model.getRandomVariableForConstant(0);
		for(final Observation observation : observations) {
			flat = flat.add(OptionQuoteConversion.price(observation.forward, sigma, observation.maturity, effectiveStrike, observation.payoffUnit, lognormal));
		}
		flat = flat.div(normalization);
		// Zero-valued expressions retain exact first-order dependencies at the converged root.
		return target.sub(target.getValues()).sub(flat.sub(flat.getValues())).div(variable(vegas, deterministic)).add(sigma);
	}

	/** @return Projection curve name. */
	public String getForwardCurveName() { return forwardCurveName; }
	/** @return Strike input with its dependency identity. */
	public RandomVariable getStrikeAsRandomVariable() { return strike; }
	/** @return Discount curve name. */
	public String getDiscountCurveName() { return discountCurveName; }

	private RandomVariable effectiveStrike(final AnalyticModel model) {
		return isStrikeMoneyness ? strike.add(getATMForwardAsRandomVariable(model, true)) : strike;
	}

	private DiscountCurve discount(final AnalyticModel model) {
		final DiscountCurve curve = model.getDiscountCurve(discountCurveName);
		if(curve == null) { throw new IllegalArgumentException("Missing discount curve " + discountCurveName); }
		return curve;
	}

	private RandomVariable forward(final AnalyticModel model, final int period) {
		final double fixing = schedule.getFixing(period), payment = schedule.getPayment(period);
		final ForwardCurve projection = model.getForwardCurve(forwardCurveName);
		if(projection != null) { return projection.getForwardAsRandomVariable(model, fixing, payment - fixing); }
		final DiscountCurve projectionDiscount = model.getDiscountCurve(forwardCurveName);
		if(projectionDiscount != null && fixing != payment) {
			return projectionDiscount.getDiscountFactorAsRandomVariable(model, fixing).div(projectionDiscount.getDiscountFactorAsRandomVariable(model, payment)).sub(1).div(payment - fixing);
		}
		if(forwardCurveName != null && !forwardCurveName.isEmpty()) { throw new IllegalArgumentException("Missing projection curve " + forwardCurveName); }
		return model.getRandomVariableForConstant(0);
	}

	private List<Observation> observations(final double evaluationTime, final AnalyticModel model) {
		final List<Observation> observations = new ArrayList<>();
		for(int period = 0; period < schedule.getNumberOfPeriods(); period++) {
			if(schedule.getPeriodLength(period) == 0 || schedule.getPayment(period) <= evaluationTime) { continue; }
			observations.add(new Observation(forward(model, period), discount(model).getDiscountFactorAsRandomVariable(model, schedule.getPayment(period)).mult(schedule.getPeriodLength(period)), Math.max(0, schedule.getFixing(period))));
		}
		return observations;
	}

	private static int dimensions(final int paths, final boolean deterministic, final RandomVariable input) {
		if(!deterministic && paths != input.size()) { throw new IllegalArgumentException("Inconsistent scenario dimensions."); }
		return input.size();
	}

	private static RandomVariable variable(final double[] values, final boolean deterministic) {
		return deterministic ? new RandomVariableFromDoubleArray(values[0]) : new RandomVariableFromDoubleArray(0, values);
	}

	private static double flatPrice(final List<Observation> observations, final double strike, final double normalization,
			final double sigma, final int path, final boolean lognormal, final boolean vega) {
		double sum = 0;
		for(final Observation observation : observations) {
			final double forward = observation.forward.get(path), unit = observation.payoffUnit.get(path), maturity = observation.maturity;
			if(lognormal && forward <= 0) { throw new IllegalArgumentException("Lognormal cap requires positive forwards."); }
			if(vega) {
				if(maturity == 0 || (lognormal && strike <= 0)) { continue; }
				final double deviation = sigma * Math.sqrt(maturity);
				final double d = lognormal ? Math.log(forward / strike) / deviation + deviation / 2 : (forward - strike) / deviation;
				sum += unit * Math.sqrt(maturity) * Math.exp(-d * d / 2) / Math.sqrt(2 * Math.PI) * (lognormal ? forward : 1);
			} else {
				sum += lognormal ? AnalyticFormulas.blackScholesGeneralizedOptionValue(forward, sigma, maturity, strike, unit)
						: AnalyticFormulas.bachelierOptionValue(forward, sigma, maturity, strike, unit);
			}
		}
		return sum / normalization;
	}

	private static final class Observation {
		private final RandomVariable forward, payoffUnit;
		private final double maturity;
		private Observation(final RandomVariable forward, final RandomVariable payoffUnit, final double maturity) {
			this.forward = forward; this.payoffUnit = payoffUnit; this.maturity = maturity;
		}
	}
	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final double evaluationTime, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueAsRandomVariable(evaluationTime, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValueAsPrice(final double evaluationTime, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueAsPriceAsRandomVariable(evaluationTime, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getATMForward(final AnalyticModel model, final boolean isFirstPeriodIncluded) { return ScalarAdapter.toDouble(getATMForwardAsRandomVariable(model, isFirstPeriodIncluded)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getImpliedVolatility(final double evaluationTime, final AnalyticModel model, final VolatilitySurface.QuotingConvention quotingConvention) { return ScalarAdapter.toDouble(getImpliedVolatilityAsRandomVariable(evaluationTime, model, quotingConvention)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getStrike() { return ScalarAdapter.toDouble(getStrikeAsRandomVariable()); }


	@Override
	public String toString() {
		return "Cap [schedule=" + schedule + ", forwardCurveName="
				+ forwardCurveName + ", strike=" + strike
				+ ", discountCurveName=" + discountCurveName
				+ ", volatilitySurfaceName=" + volatilitySurfaceName + "]";
	}

}

package net.finmath.marketdata.model.volatility.caplet;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.OptionQuoteConversion;
import net.finmath.marketdata.model.volatilities.VolatilitySurface;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.products.Cap;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Schedule;

/**
 * Cap quoted using a common shift of forward and strike. Shift and strike may be
 * active RVs. As in the primitive cap-market-data convention, the initial fixed
 * period is excluded when fixing is less than half its fixing-to-payment interval.
 * Zero volatility retains intrinsic value instead of silently dropping the caplet.
 * Flat shifted-volatility inversion is an explicit per-path implicit boundary.
 */
public class CapShiftedVol extends Cap {
	private final Schedule schedule;
	private final RandomVariable shift;
	private final boolean moneyness;
	private final String surfaceName;

	/** Creates a shifted cap retaining active strike and shift dependencies. */
	public CapShiftedVol(final Schedule schedule, final String forwardCurveName, final RandomVariable strike, final boolean isStrikeMoneyness,
			final String discountCurveName, final String volatilitySurfaceName, final RandomVariable shift) {
		super(schedule, forwardCurveName, strike, isStrikeMoneyness, discountCurveName, volatilitySurfaceName, QuotingConvention.PRICE);
		this.schedule = schedule; this.shift = shift; moneyness = isStrikeMoneyness; surfaceName = volatilitySurfaceName;
	}
	/** Creates a shifted cap with passive strike and shift. */
	public CapShiftedVol(final Schedule schedule, final String forwardCurveName, final double strike, final boolean isStrikeMoneyness,
			final String discountCurveName, final String volatilitySurfaceName, final double shift) {
		this(schedule, forwardCurveName, new Scalar(strike), isStrikeMoneyness, discountCurveName, volatilitySurfaceName, new Scalar(shift));
	}
	/** Creates a shifted cap with passive strike and selected shift. */
	public CapShiftedVol(final Schedule schedule, final String forwardCurveName, final double strike, final boolean isStrikeMoneyness,
			final String discountCurveName, final String volatilitySurfaceName, final RandomVariable shift) {
		this(schedule, forwardCurveName, new Scalar(strike), isStrikeMoneyness, discountCurveName, volatilitySurfaceName, shift);
	}
	@Override
	public RandomVariable getValueAsPriceAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		final VolatilitySurface surface = model.getVolatilitySurface(surfaceName);
		if(surface == null) { throw new IllegalArgumentException("Missing caplet surface " + surfaceName); }
		final boolean black = surface.getQuotingConvention() == QuotingConvention.VOLATILITYLOGNORMAL;
		final QuotingConvention convention = black ? QuotingConvention.VOLATILITYLOGNORMAL : QuotingConvention.VOLATILITYNORMAL;
		final RandomVariable strike = effectiveStrike(model);
		RandomVariable value = new Scalar(0);
		for(final Observation observation : observations(evaluationTime, model)) {
			final RandomVariable volatility = surface.getValueAsRandomVariable(model, observation.maturity, strike, convention);
			value = value.add(OptionQuoteConversion.price(observation.forward.add(shift), volatility, observation.maturity, strike.add(shift), observation.unit, black));
		}
		return value;
	}
	@Override
	public RandomVariable getImpliedVolatilityAsRandomVariable(final double evaluationTime, final AnalyticModel model, final QuotingConvention convention) {
		if(convention == QuotingConvention.PRICE) { throw new IllegalArgumentException("Volatility convention required."); }
		final boolean black = convention == QuotingConvention.VOLATILITYLOGNORMAL;
		final RandomVariable strike = effectiveStrike(model).add(shift);
		final List<CapletCalibrationKernel.Coupon> coupons = new ArrayList<>();
		for(final Observation observation : observations(evaluationTime, model)) {
			coupons.add(new CapletCalibrationKernel.Coupon(observation.forward.add(shift), strike, observation.unit, observation.maturity, new Scalar(0), new RandomVariable[] { new Scalar(1) }, black));
		}
		return CapletCalibrationKernel.solve(Collections.singletonList(coupons), new RandomVariable[] { getValueAsPriceAsRandomVariable(evaluationTime, model) }, new RandomVariable[] { new Scalar(black ? 0.2 : 0.01) })[0];
	}
	/** @return Selected shift input. */
	public RandomVariable getShiftAsRandomVariable() { return shift; }
	RandomVariable effectiveStrike(final AnalyticModel model) { return moneyness ? getStrikeAsRandomVariable().add(getATMForwardAsRandomVariable(model, true)) : getStrikeAsRandomVariable(); }
	List<Observation> observations(final double evaluationTime, final AnalyticModel model) {
		final DiscountCurve discount = model.getDiscountCurve(getDiscountCurveName());
		if(discount == null) { throw new IllegalArgumentException("Missing discount curve " + getDiscountCurveName()); }
		final ForwardCurve forward = model.getForwardCurve(getForwardCurveName());
		final DiscountCurve projectionDiscount = forward == null ? model.getDiscountCurve(getForwardCurveName()) : null;
		if(forward == null && projectionDiscount == null) { throw new IllegalArgumentException("Missing projection curve " + getForwardCurveName()); }
		final RandomVariable normalization = discount.getDiscountFactorAsRandomVariable(model, evaluationTime);
		final List<Observation> result = new ArrayList<>();
		for(int i=0; i<schedule.getNumberOfPeriods(); i++) {
			final double fixing = schedule.getFixing(i), payment = schedule.getPayment(i), accrual = schedule.getPeriodLength(i);
			if(accrual == 0 || payment <= evaluationTime || fixing < 0.5*(payment-fixing)) { continue; }
			final RandomVariable rate = forward != null ? forward.getForwardAsRandomVariable(model, fixing, payment-fixing) : projectionDiscount.getDiscountFactorAsRandomVariable(model, fixing).div(projectionDiscount.getDiscountFactorAsRandomVariable(model, payment)).sub(1).div(payment-fixing);
			result.add(new Observation(rate, discount.getDiscountFactorAsRandomVariable(model, payment).mult(accrual).div(normalization), fixing));
		}
		return result;
	}
	static final class Observation {
		private final RandomVariable forward, unit;
		private final double maturity;
		Observation(final RandomVariable forward, final RandomVariable unit, final double maturity) { this.forward = forward; this.unit = unit; this.maturity = maturity; }
		RandomVariable getForwardAsRandomVariable() { return forward; }
		RandomVariable getUnit() { return unit; }
		double getMaturity() { return maturity; }
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValueAsPrice(final double evaluationTime, final AnalyticModel model) {
		return ScalarAdapter.toDouble(getValueAsPriceAsRandomVariable(evaluationTime, model));
	}
}

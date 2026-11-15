package net.finmath.marketdata.calibration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Independent sparse analytic comparator for the benchmark's three vanilla swaps.
 * This deliberately specialized engine supports only the fixture's unit-notional,
 * evaluation-time-zero, in-grid log-linear discount factors and linear direct
 * forward observations. It is not a general product or calibrated-risk engine.
 *
 * <p>Passive schedule geometry and interpolation support are prepared once. Each
 * call takes the fitted forty parameters, ordered as twenty discount factors
 * followed by twenty decimal forward rates. Discount factor zero is fixed at one.
 * No RV arithmetic, curve objects, market maps, or AAD graph is constructed.</p>
 */
public final class OIS3MSwapAnalyticRisk {
	private static final int DISCOUNT_COUNT = OIS3MCurveAADExampleTest.CURVE_SIZE;
	private static final int PARAMETER_COUNT = OIS3MCurveAADExampleTest.SIZE;
	private static final Coupon[] COUPONS = coupons();

	private OIS3MSwapAnalyticRisk() { }

	/**
	 * @param parameters Fitted positive discount factors and finite decimal forwards.
	 * @return Weighted book value at time zero, at unit trade notionals.
	 */
	public static double value(final double[] parameters) {
		final double[] logDiscounts = logDiscounts(parameters);
		double value = 0;
		for(final Coupon coupon : COUPONS) { value += coupon.amount*coupon.rate(parameters)*coupon.discount(logDiscounts); }
		return value;
	}

	/**
	 * @param parameters Fitted positive discount factors and finite decimal forwards.
	 * @return Forty book partial derivatives, per discount-factor or decimal-rate unit.
	 */
	public static double[] parameterGradient(final double[] parameters) {
		final double[] logDiscounts = logDiscounts(parameters);
		final double[] gradient = new double[PARAMETER_COUNT];
		for(final Coupon coupon : COUPONS) {
			final double discountedAmount = coupon.amount*coupon.discount(logDiscounts);
			final double discountedCashflow = discountedAmount*coupon.rate(parameters);
			if(coupon.discount.left >= 0) {
				gradient[coupon.discount.left] += discountedCashflow*coupon.discount.leftWeight/parameters[coupon.discount.left];
			}
			if(coupon.discount.right >= 0) {
				gradient[coupon.discount.right] += discountedCashflow*coupon.discount.rightWeight/parameters[coupon.discount.right];
			}
			if(coupon.forward != null) {
				gradient[coupon.forward.left] += discountedAmount*coupon.forward.leftWeight;
				gradient[coupon.forward.right] += discountedAmount*coupon.forward.rightWeight;
			}
		}
		return gradient;
	}

	private static double[] logDiscounts(final double[] parameters) {
		if(parameters == null || parameters.length != PARAMETER_COUNT) {
			throw new IllegalArgumentException("Analytic benchmark requires twenty discount factors followed by twenty forwards.");
		}
		final double[] logs = new double[DISCOUNT_COUNT];
		for(int i=0; i<PARAMETER_COUNT; i++) {
			if(!Double.isFinite(parameters[i]) || i<DISCOUNT_COUNT && !(parameters[i]>0)) {
				throw new IllegalArgumentException("Analytic benchmark parameters must be finite; discount factors must be positive.");
			}
			if(i<DISCOUNT_COUNT) { logs[i] = Math.log(parameters[i]); }
		}
		return logs;
	}

	private static Coupon[] coupons() {
		final List<Coupon> result = new ArrayList<>();
		for(int trade=0; trade<OIS3MCurveAADExampleTest.TRADE_YEARS.length; trade++) {
			final double years = OIS3MCurveAADExampleTest.TRADE_YEARS[trade];
			final double weight = OIS3MCurveAADExampleTest.WEIGHTS[trade];
			final double start = OIS3MCurveAADExampleTest.START;
			final double tenor = OIS3MCurveAADExampleTest.TENOR;
			final int floatingPeriods = (int)Math.ceil(years/tenor);
			for(int period=0; period<floatingPeriods; period++) {
				final double elapsed = period*tenor, accrual = Math.min(tenor,years-elapsed);
				final double fixing = start+elapsed, payment = fixing+accrual;
				result.add(new Coupon(weight*accrual,0,
						support(OIS3MCurveAADExampleTest.DISCOUNT_TIMES,payment,-1),
						support(OIS3MCurveAADExampleTest.FORWARD_TIMES,fixing,DISCOUNT_COUNT)));
			}
			final int fixedPeriods = (int)Math.ceil(years);
			for(int period=0; period<fixedPeriods; period++) {
				final double accrual = Math.min(1,years-period), payment = start+period+accrual;
				result.add(new Coupon(weight*accrual,-OIS3MCurveAADExampleTest.COUPONS[trade],
						support(OIS3MCurveAADExampleTest.DISCOUNT_TIMES,payment,-1),null));
			}
		}
		return result.toArray(new Coupon[0]);
	}

	private static Support support(final double[] times, final double time, final int parameterOffset) {
		if(!Double.isFinite(time) || time<times[0] || time>times[times.length-1]) {
			throw new IllegalArgumentException("Specialized analytic benchmark supports only observations inside its node grids.");
		}
		final int found = Arrays.binarySearch(times,time);
		if(found>=0) { return new Support(found+parameterOffset,found+parameterOffset,1,0); }
		final int right = -found-1, left = right-1;
		final double rightWeight = (time-times[left])/(times[right]-times[left]);
		return new Support(left+parameterOffset,right+parameterOffset,1-rightWeight,rightWeight);
	}

	private static final class Support {
		private final int left;
		private final int right;
		private final double leftWeight;
		private final double rightWeight;
		private Support(final int left, final int right, final double leftWeight, final double rightWeight) {
			this.left = left; this.right = right; this.leftWeight = leftWeight; this.rightWeight = rightWeight;
		}
		private double linear(final double[] values) {
			return (left<0 ? 0 : leftWeight*values[left]) + (right<0 ? 0 : rightWeight*values[right]);
		}
	}

	private static final class Coupon {
		private final double amount;
		private final double fixedRate;
		private final Support discount;
		private final Support forward;
		private Coupon(final double amount, final double fixedRate, final Support discount, final Support forward) {
			this.amount = amount; this.fixedRate = fixedRate; this.discount = discount; this.forward = forward;
		}
		private double rate(final double[] parameters) { return forward == null ? fixedRate : forward.linear(parameters); }
		private double discount(final double[] logDiscounts) { return Math.exp(discount.linear(logDiscounts)); }
	}
}

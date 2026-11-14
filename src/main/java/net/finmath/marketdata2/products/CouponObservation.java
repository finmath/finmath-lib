package net.finmath.marketdata2.products;

import java.time.LocalDate;

import net.finmath.stochastic.RandomVariable;

/**
 * A coupon and partial derivatives in the representation V = N alpha R D / D0.
 * R is the all-in rate (forward plus spread or fixed coupon); N includes any
 * notional reset. Partial derivatives hold the other three observations fixed.
 * The input RVs retain their parameter dependencies, so summing each partial
 * times its input gradient maps coupon risk back to parameters without treating
 * linked forward, discount and reset observations as independent market factors.
 * Derivatives are per decimal rate, discount-factor unit and notional unit.
 *
 * This object retains a calculation graph. Extract numerical reports and release
 * it with the calculation. It is not a persistent market snapshot or node-ID key.
 */
public final class CouponObservation {
	private final String forwardCurveName;
	private final String discountCurveName;
	private final LocalDate referenceDate;
	private final int periodIndex;
	private final double fixing;
	private final double start;
	private final double end;
	private final double payment;
	private final double accrual;
	private final String accrualConvention;
	private final RandomVariable rate;
	private final RandomVariable discount;
	private final RandomVariable notional;
	private final RandomVariable evaluationDiscount;

	CouponObservation(final String forwardCurveName, final String discountCurveName, final LocalDate referenceDate,
			final int periodIndex, final double fixing, final double start, final double end, final double payment,
			final double accrual, final String accrualConvention, final RandomVariable rate, final RandomVariable discount,
			final RandomVariable notional, final RandomVariable evaluationDiscount) {
		this.forwardCurveName = forwardCurveName;
		this.discountCurveName = discountCurveName;
		this.referenceDate = referenceDate;
		this.periodIndex = periodIndex;
		this.fixing = fixing;
		this.start = start;
		this.end = end;
		this.payment = payment;
		this.accrual = accrual;
		this.accrualConvention = accrualConvention;
		this.rate = rate;
		this.discount = discount;
		this.notional = notional;
		this.evaluationDiscount = evaluationDiscount;
	}

	/** @return Stable economic coordinates within a declared reference-date convention. */
	public String getIdentifier() {
		return "coupon|projection=" + forwardCurveName + "|discount=" + discountCurveName + "|reference=" + referenceDate
				+ "|fixing=" + Double.toHexString(fixing) + "|start=" + Double.toHexString(start) + "|end=" + Double.toHexString(end)
				+ "|payment=" + Double.toHexString(payment) + "|accrual=" + Double.toHexString(accrual) + "|convention=" + accrualConvention;
	}
	public String getForwardCurveName() { return forwardCurveName; }
	public String getDiscountCurveName() { return discountCurveName; }
	public LocalDate getReferenceDate() { return referenceDate; }
	public int getPeriodIndex() { return periodIndex; }
	public double getFixingTime() { return fixing; }
	public double getPeriodStart() { return start; }
	public double getPeriodEnd() { return end; }
	public double getPaymentTime() { return payment; }
	public double getAccrualFraction() { return accrual; }
	public String getAccrualConvention() { return accrualConvention; }
	public RandomVariable getAllInRate() { return rate; }
	public RandomVariable getPaymentDiscountFactor() { return discount; }
	public RandomVariable getEffectiveNotional() { return notional; }
	public RandomVariable getEvaluationDiscountFactor() { return evaluationDiscount; }
	public RandomVariable getValue() { return notional.mult(accrual).mult(rate).mult(discount).div(evaluationDiscount); }
	/** @return Partial derivative per decimal all-in rate; also the forward partial for floating coupons. */
	public RandomVariable getRateSensitivity() { return notional.mult(accrual).mult(discount).div(evaluationDiscount); }
	/** @return Partial derivative per payment-discount-factor unit. */
	public RandomVariable getPaymentDiscountSensitivity() { return notional.mult(accrual).mult(rate).div(evaluationDiscount); }
	/** @return Partial derivative per effective-notional unit. */
	public RandomVariable getNotionalSensitivity() { return rate.mult(accrual).mult(discount).div(evaluationDiscount); }
	/** @return Partial derivative per evaluation-discount-factor unit. */
	public RandomVariable getEvaluationDiscountSensitivity() { return getValue().div(evaluationDiscount).mult(-1.0); }
}

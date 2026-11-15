/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 */
package net.finmath.marketdata.products;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.modelling.DescribedProduct;
import net.finmath.modelling.descriptor.InterestRateSwapLegProductDescriptor;
import net.finmath.modelling.descriptor.ScheduleDescriptor;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.Schedule;

/**
 * Curve-based swap leg with separate projection, discount and notional-reset curves.
 * Period notionals and spreads may be active random variables. Primitive constructor
 * arguments are passive contractual data. A quoted calibration coupon should use an
 * RV constructor to retain its quote dependency. Historical fixings are supplied by
 * the forward curve, normally as passive observations.
 *
 * Cashflows at or before the effective time are excluded; the local derivative of
 * this date selection is zero. Dates and schedule conventions are passive. The
 * resulting value is normalized by the discount factor at evaluation time.
 *
 * @author Christian Fries
 */
public class SwapLeg extends AbstractAnalyticProduct implements AnalyticProduct, DescribedProduct<InterestRateSwapLegProductDescriptor>, Serializable {

	private static final long serialVersionUID = 8311623431369392396L;
	private final LocalDateTime cashFlowEffectiveDate;
	private final Schedule legSchedule;
	private final String forwardCurveName;
	private final String discountCurveName;
	private final String discountCurveForNotionalResetName;
	private final boolean isNotionalExchanged;
	private final RandomVariable[] notionals;
	private final RandomVariable[] spreads;

	/**
	 * Creates a leg retaining the supplied numerical dependencies.
	 *
	 * @param cashFlowEffectiveDate Include payments strictly after this date, or after evaluation time if null.
	 * @param legSchedule Schedule defining fixing, accrual and payment dates.
	 * @param forwardCurveName Projection curve name, null or empty for a fixed leg.
	 * @param notionals Period notionals, or null for unit notionals.
	 * @param spreads Period spreads or fixed coupons, in decimal rate units.
	 * @param discountCurveName Discount curve name.
	 * @param discountCurveForNotionalResetName Reset curve name, null or empty for no reset.
	 * @param isNotionalExchanged Whether to pay the notional at period start and receive it at period end.
	 */
	public SwapLeg(final LocalDateTime cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName,
			final RandomVariable[] notionals, final RandomVariable[] spreads, final String discountCurveName,
			final String discountCurveForNotionalResetName, final boolean isNotionalExchanged) {
		this.cashFlowEffectiveDate = cashFlowEffectiveDate;
		this.legSchedule = Objects.requireNonNull(legSchedule, "legSchedule");
		this.forwardCurveName = forwardCurveName;
		this.discountCurveName = discountCurveName;
		this.discountCurveForNotionalResetName = discountCurveForNotionalResetName == null || discountCurveForNotionalResetName.isEmpty() ? discountCurveName : discountCurveForNotionalResetName;
		this.isNotionalExchanged = isNotionalExchanged;
		this.notionals = notionals == null ? repeated(legSchedule.getNumberOfPeriods(), new Scalar(1.0)) : notionals.clone();
		this.spreads = Objects.requireNonNull(spreads, "spreads").clone();
		if(this.notionals.length != legSchedule.getNumberOfPeriods() || this.spreads.length != legSchedule.getNumberOfPeriods()) {
			throw new IllegalArgumentException("Notionals and spreads must have one entry per schedule period.");
		}
		for(int i=0; i<this.spreads.length; i++) {
			Objects.requireNonNull(this.notionals[i], "notional");
			Objects.requireNonNull(this.spreads[i], "spread");
		}
	}

	/**
	 * Creates a leg with RV period amounts and no notional reset.
	 * @param cashFlowEffectiveDate Effective date, or null for evaluation time.
	 * @param legSchedule Leg schedule.
	 * @param forwardCurveName Projection curve, or null for fixed coupons.
	 * @param notionals Period notionals, or null for unit notionals.
	 * @param spreads Period spreads in decimal rates.
	 * @param discountCurveName Discount curve.
	 * @param isNotionalExchanged Whether notionals are exchanged.
	 */
	public SwapLeg(final LocalDateTime cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName, final RandomVariable[] notionals, final RandomVariable[] spreads, final String discountCurveName, final boolean isNotionalExchanged) {
		this(cashFlowEffectiveDate, legSchedule, forwardCurveName, notionals, spreads, discountCurveName, discountCurveName, isNotionalExchanged);
	}

	/**
	 * Creates a leg with RV period amounts effective after evaluation time.
	 * @param legSchedule Leg schedule.
	 * @param forwardCurveName Projection curve, or null for fixed coupons.
	 * @param notionals Period notionals, or null for unit notionals.
	 * @param spreads Period spreads in decimal rates.
	 * @param discountCurveName Discount curve.
	 * @param isNotionalExchanged Whether notionals are exchanged.
	 */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final RandomVariable[] notionals, final RandomVariable[] spreads, final String discountCurveName, final boolean isNotionalExchanged) {
		this((LocalDateTime)null, legSchedule, forwardCurveName, notionals, spreads, discountCurveName, isNotionalExchanged);
	}

	/** Creates a leg with passive period amounts. See the RV overload for parameter conventions. */
	public SwapLeg(final LocalDateTime cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName, final double[] notionals, final double[] spreads, final String discountCurveName, final boolean isNotionalExchanged) {
		this(cashFlowEffectiveDate, legSchedule, forwardCurveName, passive(notionals), passive(spreads), discountCurveName, isNotionalExchanged);
	}

	/** Creates a leg with passive period amounts effective after evaluation time. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final double[] notionals, final double[] spreads, final String discountCurveName, final boolean isNotionalExchanged) {
		this((LocalDateTime)null, legSchedule, forwardCurveName, notionals, spreads, discountCurveName, isNotionalExchanged);
	}

	/**
	 * Creates a leg with passive period amounts.
	 * @deprecated Use the overload taking a nullable LocalDateTime.
	 */
	@Deprecated
	public SwapLeg(final Optional<LocalDateTime> cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName, final double[] notionals, final double[] spreads, final String discountCurveName, final boolean isNotionalExchanged) {
		this(cashFlowEffectiveDate.orElse(null), legSchedule, forwardCurveName, notionals, spreads, discountCurveName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg with a single, possibly active, coupon or spread. */
	public SwapLeg(final Optional<LocalDateTime> cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName, final RandomVariable spread, final String discountCurveName, final String discountCurveForNotionalResetName, final boolean isNotionalExchanged) {
		this(cashFlowEffectiveDate.orElse(null), legSchedule, forwardCurveName, null, repeated(legSchedule.getNumberOfPeriods(), spread), discountCurveName, discountCurveForNotionalResetName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg with a passive contractual coupon or spread. */
	public SwapLeg(final Optional<LocalDateTime> cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName, final double spread, final String discountCurveName, final String discountCurveForNotionalResetName, final boolean isNotionalExchanged) {
		this(cashFlowEffectiveDate, legSchedule, forwardCurveName, new Scalar(spread), discountCurveName, discountCurveForNotionalResetName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg with a possibly active coupon or spread and notional reset. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final RandomVariable spread, final String discountCurveName, final String discountCurveForNotionalResetName, final boolean isNotionalExchanged) {
		this(Optional.empty(), legSchedule, forwardCurveName, spread, discountCurveName, discountCurveForNotionalResetName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg with a passive contractual coupon or spread and notional reset. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final double spread, final String discountCurveName, final String discountCurveForNotionalResetName, final boolean isNotionalExchanged) {
		this(legSchedule, forwardCurveName, new Scalar(spread), discountCurveName, discountCurveForNotionalResetName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg without notional reset. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final RandomVariable spread, final String discountCurveName, final boolean isNotionalExchanged) {
		this(legSchedule, forwardCurveName, spread, discountCurveName, discountCurveName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg with a passive spread, without notional reset. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final double spread, final String discountCurveName, final boolean isNotionalExchanged) {
		this(legSchedule, forwardCurveName, new Scalar(spread), discountCurveName, isNotionalExchanged);
	}

	/** Creates a unit-notional leg without notional exchange or reset. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final RandomVariable spread, final String discountCurveName) {
		this(legSchedule, forwardCurveName, spread, discountCurveName, false);
	}

	/** Creates a unit-notional leg with a passive spread, without notional exchange or reset. */
	public SwapLeg(final Schedule legSchedule, final String forwardCurveName, final double spread, final String discountCurveName) {
		this(legSchedule, forwardCurveName, new Scalar(spread), discountCurveName);
	}

	/** Creates a leg with a specified cashflow effective date, without notional exchange or reset. */
	public SwapLeg(final Optional<LocalDateTime> cashFlowEffectiveDate, final Schedule legSchedule, final String forwardCurveName, final double spread, final String discountCurveName) {
		this(cashFlowEffectiveDate, legSchedule, forwardCurveName, spread, discountCurveName, discountCurveName, false);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		return valueAndObservations(evaluationTime, model, null);
	}

	/**
	 * Observes coupon inputs and their partial derivatives in schedule order.
	 * This is a separate observation pass through the same valuation loop. The
	 * observation representation is all-in rate, payment discount factor, effective
	 * notional and evaluation discount factor. These may share dependencies and
	 * must be mapped through their input graphs before being combined as market risk.
	 * Notional-exchange payments are excluded from this coupon-only representation;
	 * use the valuation gradient for the complete leg including those payments.
	 *
	 * @param evaluationTime Valuation time in model coordinates.
	 * @param model Market snapshot.
	 * @return Coupon observations retaining input graphs, released with the calculation.
	 */
	public List<CouponObservation> getCouponObservations(final double evaluationTime, final AnalyticModel model) {
		final List<CouponObservation> observations = new ArrayList<>();
		valueAndObservations(evaluationTime, model, observations);
		return Collections.unmodifiableList(observations);
	}

	private RandomVariable valueAndObservations(final double evaluationTime, final AnalyticModel model, final List<CouponObservation> observations) {
		Objects.requireNonNull(model, "model");
		final DiscountCurve discountCurve = model.getDiscountCurve(discountCurveName);
		if(discountCurve == null) {
			throw new IllegalArgumentException("No discount curve with name '" + discountCurveName + "'.");
		}
		final DiscountCurve resetCurve = model.getDiscountCurve(discountCurveForNotionalResetName);
		if(resetCurve == null) {
			throw new IllegalArgumentException("No notional-reset curve with name '" + discountCurveForNotionalResetName + "'.");
		}
		final ForwardCurve forwardCurve = model.getForwardCurve(forwardCurveName);
		if(forwardCurve == null && forwardCurveName != null && !forwardCurveName.isEmpty()) {
			throw new IllegalArgumentException("No forward curve with name '" + forwardCurveName + "'.");
		}
		final LocalDate modelReferenceDate = discountCurve.getReferenceDate();
		final LocalDate productReferenceDate = legSchedule.getReferenceDate();
		final double timeOffset = modelReferenceDate != null && productReferenceDate != null ? FloatingpointDate.getFloatingPointDateFromDate(modelReferenceDate, productReferenceDate) : 0.0;
		if(cashFlowEffectiveDate != null && modelReferenceDate == null) {
			throw new IllegalArgumentException("A cashflow effective date requires a discount-curve reference date.");
		}
		final double effectiveTime = cashFlowEffectiveDate == null ? evaluationTime : FloatingpointDate.getFloatingPointDateFromDate(LocalDateTime.of(modelReferenceDate, LocalTime.MIDNIGHT), cashFlowEffectiveDate);
		final RandomVariable evaluationDiscountFactor = discountCurve.getDiscountFactorAsRandomVariable(model, evaluationTime);
		RandomVariable value = new Scalar(0.0);
		for(int i=0; i<legSchedule.getNumberOfPeriods(); i++) {
			final double fixing = timeOffset + legSchedule.getFixing(i);
			final double start = timeOffset + legSchedule.getPeriodStart(i);
			final double end = timeOffset + legSchedule.getPeriodEnd(i);
			final double payment = timeOffset + legSchedule.getPayment(i);
			if(payment <= effectiveTime && (!isNotionalExchanged || end <= effectiveTime && start <= effectiveTime)) {
				continue;
			}
			RandomVariable notional = notionals[i];
			if(resetCurve != discountCurve) {
				notional = notional.mult(resetCurve.getDiscountFactorAsRandomVariable(model, start)).div(discountCurve.getDiscountFactorAsRandomVariable(model, start));
			}
			if(payment > effectiveTime) {
				RandomVariable rate = spreads[i];
				if(forwardCurve != null) {
					rate = rate.add(forwardCurve.getForwardAsRandomVariable(model, fixing, payment-fixing));
				}
				final RandomVariable paymentDiscountFactor = discountCurve.getDiscountFactorAsRandomVariable(model, payment);
				final double accrual = legSchedule.getPeriodLength(i);
				value = value.addProduct(notional.mult(rate).mult(accrual),paymentDiscountFactor);
				if(observations != null) {
					observations.add(new CouponObservation(forwardCurveName, discountCurveName, modelReferenceDate, i,
							fixing, start, end, payment, accrual, legSchedule.getDaycountconvention() == null ? "schedule-supplied" : legSchedule.getDaycountconvention().getClass().getName(),
							rate, paymentDiscountFactor, notional, evaluationDiscountFactor));
				}
			}
			if(isNotionalExchanged) {
				if(end > effectiveTime) {
					value = value.addProduct(notional,discountCurve.getDiscountFactorAsRandomVariable(model, end));
				}
				if(start > effectiveTime) {
					value = value.sub(notional.mult(discountCurve.getDiscountFactorAsRandomVariable(model, start)));
				}
			}
		}
		return value.div(evaluationDiscountFactor);
	}

	public Schedule getSchedule() { return legSchedule; }
	public String getForwardCurveName() { return forwardCurveName; }
	public String getDiscountCurveName() { return discountCurveName; }
	public boolean isNotionalExchanged() { return isNotionalExchanged; }
	public RandomVariable[] getSpreadsAsRandomVariable() { return spreads.clone(); }
	public RandomVariable[] getNotionalsAsRandomVariable() { return notionals.clone(); }

	/**
	 * Gets a single spread preserving its dependency identity. Independent equal-valued
	 * entries do not define a single spread; use getSpreadsAsRandomVariable() in that case.
	 * @return The common spread object.
	 */
	public RandomVariable getSpreadAsRandomVariable() {
		if(spreads.length == 0) {
			throw new UnsupportedOperationException("An empty leg has no common spread.");
		}
		for(final RandomVariable spread : spreads) {
			if(spread != spreads[0]) {
				throw new UnsupportedOperationException("Use getSpreadsAsRandomVariable() for distinct period spread inputs.");
			}
		}
		return spreads[0];
	}

	/** @return Dependency-preserving descriptor, scoped to the current calculation graph. */
	public SwapLegDescriptor getDescriptorAsRandomVariable() {
		return new SwapLegDescriptor(cashFlowEffectiveDate, legSchedule, forwardCurveName, notionals, spreads, discountCurveName, discountCurveForNotionalResetName, isNotionalExchanged);
	}

	@Override
	public String toString() {
		return "SwapLeg [forwardCurve=" + forwardCurveName + ", discountCurve=" + discountCurveName + ", notionals=" + Arrays.toString(notionals) + ", spreads=" + Arrays.toString(spreads) + "]";
	}

	private static RandomVariable[] repeated(final int count, final RandomVariable value) {
		final RandomVariable[] values = new RandomVariable[count];
		Arrays.fill(values, value);
		return values;
	}

	private static RandomVariable[] passive(final double[] values) {
		if(values == null) {
			return null;
		}
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) {
			result[i] = new Scalar(values[i]);
		}
		return result;
	}
	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final double evaluationTime, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueAsRandomVariable(evaluationTime, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getSpreads() { return ScalarAdapter.toDoubleArray(getSpreadsAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getSpread() {
		if(spreads.length == 0) { throw new UnsupportedOperationException("An empty leg has no common spread."); }
		final double spread = ScalarAdapter.toDouble(spreads[0]);
		for(final RandomVariable amount : spreads) {
			if(ScalarAdapter.toDouble(amount) != spread) { throw new UnsupportedOperationException("Use getSpreads for varying period spreads."); }
		}
		return spread;
	}

	@Override
	public InterestRateSwapLegProductDescriptor getDescriptor() {
		return new InterestRateSwapLegProductDescriptor(forwardCurveName, discountCurveName, new ScheduleDescriptor(legSchedule),
				ScalarAdapter.toDoubleArray(notionals), ScalarAdapter.toDoubleArray(spreads), isNotionalExchanged);
	}

}

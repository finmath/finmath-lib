/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 26.11.2012
 */
package net.finmath.marketdata.products;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.io.Serializable;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurveFromForwardCurve;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.modelling.DescribedProduct;
import net.finmath.modelling.ProductDescriptor;
import net.finmath.modelling.InterestRateProductDescriptor;
import net.finmath.modelling.descriptor.InterestRateSwapProductDescriptor;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretization;

/**
 * Implements the valuation of a swap using curves (discount curve, forward curve).
 * The swap valuation supports distinct discounting and forward curve.
 * Support for day counting is limited to the capabilities of
 * <code>TimeDiscretization</code>.
 *
 * The swap is just the composition of two <code>SwapLeg</code>s, namely the
 * receiver leg and the payer leg. The value of the swap is the value of the receiver leg minus the value of the payer leg.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class Swap extends AbstractAnalyticProduct implements AnalyticProduct, DescribedProduct<InterestRateSwapProductDescriptor>, Serializable {

	private static final long serialVersionUID = 6546984174616265190L;

	private final AnalyticProduct legReceiver;
	private final AnalyticProduct legPayer;

	/**
	 * Create a swap which values as <code>legReceiver - legPayer</code>.
	 *
	 * @param legReceiver The receiver leg.
	 * @param legPayer The payler leg.
	 */
	public Swap(final AnalyticProduct legReceiver, final AnalyticProduct legPayer) {
		super();
		this.legReceiver = legReceiver;
		this.legPayer = legPayer;
	}

	/**
	 * Create a swap with selected RV coupons and unit notionals.
	 * @param receiveSchedule Receiver schedule.
	 * @param receiveForward Receiver projection curve, or null for fixed.
	 * @param receiveSpread Receiver coupon or spread.
	 * @param receiveDiscount Receiver discount curve.
	 * @param paySchedule Payer schedule.
	 * @param payForward Payer projection curve, or null for fixed.
	 * @param paySpread Payer coupon or spread.
	 * @param payDiscount Payer discount curve.
	 * @param notionalExchange Whether to exchange notionals.
	 */
	public Swap(final Schedule receiveSchedule, final String receiveForward, final RandomVariable receiveSpread,
			final String receiveDiscount, final Schedule paySchedule, final String payForward, final RandomVariable paySpread,
			final String payDiscount, final boolean notionalExchange) {
		this(new SwapLeg(receiveSchedule,receiveForward,receiveSpread,receiveDiscount,notionalExchange),
				new SwapLeg(paySchedule,payForward,paySpread,payDiscount,notionalExchange));
	}

	/**
	 * Create a fixed-receiver swap with unit notional and notional exchange.
	 * @param receiveSchedule Fixed schedule.
	 * @param receiveCoupon Fixed coupon.
	 * @param receiveDiscount Receiver discount curve.
	 * @param paySchedule Floating schedule.
	 * @param payForward Payer projection curve.
	 * @param payDiscount Payer discount curve.
	 */
	public Swap(final Schedule receiveSchedule, final double receiveCoupon, final String receiveDiscount,
			final Schedule paySchedule, final String payForward, final String payDiscount) {
		this(receiveSchedule,null,receiveCoupon,receiveDiscount,paySchedule,payForward,0.0,payDiscount,true);
	}

	/**
	 * Creates a swap with notional exchange. The swap has a unit notional of 1.
	 *
	 * @param scheduleReceiveLeg ScheduleFromPeriods of the receiver leg.
	 * @param forwardCurveReceiveName Name of the forward curve, leave empty if this is a fix leg.
	 * @param spreadReceive Fixed spread on the forward or fix rate.
	 * @param discountCurveReceiveName Name of the discount curve for the receiver leg.
	 * @param schedulePayLeg ScheduleFromPeriods of the payer leg.
	 * @param forwardCurvePayName Name of the forward curve, leave empty if this is a fix leg.
	 * @param spreadPay Fixed spread on the forward or fix rate.
	 * @param discountCurvePayName Name of the discount curve for the payer leg.
	 * @param isNotionalExchanged If true, both leg will pay notional at the beginning of each swap period and receive notional at the end of the swap period. Note that the cash flow date for the notional is periodStart and periodEnd (not fixingDate and paymentDate).
	 */
	public Swap(final Schedule scheduleReceiveLeg,
			final String forwardCurveReceiveName, final double spreadReceive,
			final String discountCurveReceiveName,
			final Schedule schedulePayLeg,
			final String forwardCurvePayName, final double spreadPay,
			final String discountCurvePayName,
			final boolean isNotionalExchanged
			) {
		super();
		legReceiver		= new SwapLeg(scheduleReceiveLeg, forwardCurveReceiveName, spreadReceive, discountCurveReceiveName, isNotionalExchanged /* Notional Exchange */);
		legPayer		= new SwapLeg(schedulePayLeg, forwardCurvePayName, spreadPay, discountCurvePayName, isNotionalExchanged /* Notional Exchange */);
	}

	/**
	 * Creates a swap with notional exchange. The swap has a unit notional of 1.
	 *
	 * @param scheduleReceiveLeg ScheduleFromPeriods of the receiver leg.
	 * @param forwardCurveReceiveName Name of the forward curve, leave empty if this is a fix leg.
	 * @param spreadReceive Fixed spread on the forward or fix rate.
	 * @param discountCurveReceiveName Name of the discount curve for the receiver leg.
	 * @param schedulePayLeg ScheduleFromPeriods of the payer leg.
	 * @param forwardCurvePayName Name of the forward curve, leave empty if this is a fix leg.
	 * @param spreadPay Fixed spread on the forward or fix rate.
	 * @param discountCurvePayName Name of the discount curve for the payer leg.
	 */
	public Swap(final Schedule scheduleReceiveLeg,
			final String forwardCurveReceiveName, final double spreadReceive,
			final String discountCurveReceiveName,
			final Schedule schedulePayLeg,
			final String forwardCurvePayName, final double spreadPay,
			final String discountCurvePayName
			) {
		this(scheduleReceiveLeg, forwardCurveReceiveName, spreadReceive, discountCurveReceiveName, schedulePayLeg, forwardCurvePayName, spreadPay, discountCurvePayName, true);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {

		final RandomVariable valueReceiverLeg	= legReceiver.getValueAsRandomVariable(evaluationTime, model);
		final RandomVariable valuePayerLeg	= legPayer.getValueAsRandomVariable(evaluationTime, model);

		return valueReceiverLeg.sub(valuePayerLeg);
	}

	public static RandomVariable getForwardSwapRateAsRandomVariable(final TimeDiscretization fixTenor, final TimeDiscretization floatTenor, final ForwardCurve forwardCurve) {
		return getForwardSwapRateAsRandomVariable(new RegularSchedule(fixTenor), new RegularSchedule(floatTenor), forwardCurve);
	}

	public static RandomVariable getForwardSwapRateAsRandomVariable(final TimeDiscretization fixTenor, final TimeDiscretization floatTenor, final ForwardCurve forwardCurve, final DiscountCurve discountCurve) {
		AnalyticModelFromCurvesAndVols model = null;
		if(discountCurve != null) {
			model			= new AnalyticModelFromCurvesAndVols(new Curve[] { forwardCurve, discountCurve });
		}
		return getForwardSwapRateAsRandomVariable(new RegularSchedule(fixTenor), new RegularSchedule(floatTenor), forwardCurve, model);
	}

	public static RandomVariable getForwardSwapRateAsRandomVariable(final Schedule fixSchedule, final Schedule floatSchedule, final ForwardCurve forwardCurve) {
		return getForwardSwapRateAsRandomVariable(fixSchedule, floatSchedule, forwardCurve, null);
	}

	public static RandomVariable getForwardSwapRateAsRandomVariable(final Schedule fixSchedule, final Schedule floatSchedule, final ForwardCurve forwardCurve, AnalyticModel model) {
		DiscountCurve discountCurve = model == null ? null : model.getDiscountCurve(forwardCurve.getDiscountCurveName());
		if(discountCurve == null) {
			discountCurve	= new DiscountCurveFromForwardCurve(forwardCurve.getName());
			model			= new AnalyticModelFromCurvesAndVols(new Curve[] { forwardCurve, discountCurve });
		}

		final double evaluationTime = fixSchedule.getFixing(0);	// Consider all values
		final RandomVariable swapAnnuity	= SwapAnnuity.getSwapAnnuityAsRandomVariable(evaluationTime, fixSchedule, discountCurve, model);

		// Create floating leg
		double fixing			= floatSchedule.getFixing(0);
		double payment			= floatSchedule.getPayment(0);
		double periodLength		= floatSchedule.getPeriodLength(0);

		RandomVariable forward			= forwardCurve.getForwardAsRandomVariable(model, fixing, payment-fixing);
		RandomVariable discountFactor	= discountCurve.getDiscountFactorAsRandomVariable(model, payment);

		RandomVariable floatLeg = forward.mult(discountFactor).mult(periodLength);

		for(int periodIndex=1; periodIndex<floatSchedule.getNumberOfPeriods(); periodIndex++) {
			fixing			= floatSchedule.getFixing(periodIndex);
			payment			= floatSchedule.getPayment(periodIndex);
			periodLength		= floatSchedule.getPeriodLength(periodIndex);

			forward			= forwardCurve.getForwardAsRandomVariable(model, fixing, payment-fixing);
			discountFactor	= discountCurve.getDiscountFactorAsRandomVariable(model, payment);

			floatLeg = floatLeg.add(forward.mult(discountFactor).mult(periodLength));
		}

		final RandomVariable valueFloatLeg = floatLeg.div(discountCurve.getDiscountFactorAsRandomVariable(model, evaluationTime));

		return valueFloatLeg.div(swapAnnuity);
	}

	/**
	 * Return the receiver leg of the swap, i.e. the leg who's value is added to the swap value.
	 *
	 * @return The receiver leg of the swap.
	 */
	public AnalyticProduct getLegReceiver() {
		return legReceiver;
	}

	/**
	 * Return the payer leg of the swap, i.e. the leg who's value is subtracted from the swap value.
	 *
	 * @return The payer leg of the swap.
	 */
	public AnalyticProduct getLegPayer() {
		return legPayer;
	}

	/** @return Dependency-preserving leg descriptors; no economic RV is converted to a double. */
	public SwapDescriptor getDescriptorAsRandomVariable() {
		if(!(legReceiver instanceof DescribedProduct<?>) || !(legPayer instanceof DescribedProduct<?>)) {
			throw new IllegalStateException("Both swap legs must support a product descriptor.");
		}
		return new SwapDescriptor(rvDescriptor(legReceiver), rvDescriptor(legPayer));
	}

	@Override
	public String toString() {
		return "Swap [legReceiver=" + legReceiver + ", legPayer=" + legPayer
				+ "]";
	}
	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final double evaluationTime, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueAsRandomVariable(evaluationTime, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public static double getForwardSwapRate(final TimeDiscretization fixTenor, final TimeDiscretization floatTenor, final ForwardCurve forwardCurve) { return ScalarAdapter.toDouble(getForwardSwapRateAsRandomVariable(fixTenor, floatTenor, forwardCurve)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public static double getForwardSwapRate(final TimeDiscretization fixTenor, final TimeDiscretization floatTenor, final ForwardCurve forwardCurve, final DiscountCurve discountCurve) { return ScalarAdapter.toDouble(getForwardSwapRateAsRandomVariable(fixTenor, floatTenor, forwardCurve, discountCurve)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public static double getForwardSwapRate(final Schedule fixSchedule, final Schedule floatSchedule, final ForwardCurve forwardCurve) { return ScalarAdapter.toDouble(getForwardSwapRateAsRandomVariable(fixSchedule, floatSchedule, forwardCurve)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public static double getForwardSwapRate(final Schedule fixSchedule, final Schedule floatSchedule, final ForwardCurve forwardCurve, AnalyticModel model) { return ScalarAdapter.toDouble(getForwardSwapRateAsRandomVariable(fixSchedule, floatSchedule, forwardCurve, model)); }

	private static ProductDescriptor rvDescriptor(final AnalyticProduct product) {
		if(product instanceof SwapLeg) { return ((SwapLeg)product).getDescriptorAsRandomVariable(); }
		if(product instanceof Swap) { return ((Swap)product).getDescriptorAsRandomVariable(); }
		return ((DescribedProduct<?>)product).getDescriptor();
	}
	@Override
	public InterestRateSwapProductDescriptor getDescriptor() {
		if(!(legReceiver instanceof DescribedProduct<?>) || !(legPayer instanceof DescribedProduct<?>)) {
			throw new IllegalStateException("Both swap legs must support a product descriptor.");
		}
		return new InterestRateSwapProductDescriptor((InterestRateProductDescriptor)((DescribedProduct<?>)legReceiver).getDescriptor(),
				(InterestRateProductDescriptor)((DescribedProduct<?>)legPayer).getDescriptor());
	}

}

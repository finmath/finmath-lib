/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 20.05.2005
 */
package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.time.TimeDiscretization;
import net.finmath.time.TimeDiscretizationFromArray;

/**
 * Simple swaption market data class.
 *
 * The class does currently not provide a surface interpolation
 * like SABR.
 *
 * Quote matrices are defensively copied while retaining selected RV identities.
 * Price evaluation uses Black with the stored lognormal quote and explicit
 * forward/annuity dependencies; off-grid volatility interpolation is not implied.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class SwaptionATMMarketDataFromArray implements SwaptionMarketData {

	// Curves are used for the Black price conversion; matrix lookup itself is exact.
	private final ForwardCurve				forwardCurve;
	private final DiscountCurve			discountCurve;

	private final TimeDiscretization		optionMaturities;
	private final TimeDiscretization		tenor;

	private final double							swapPeriodLength;
	private final RandomVariable[][]						impliedVolatilities;


	public SwaptionATMMarketDataFromArray(final double[] optionMaturities, final double[] tenor, final double swapPeriodLength, final RandomVariable[][] impliedVolatilities) {
		super();
		forwardCurve = null;		// Implied vol only.
		discountCurve = null;		// Implied vol only.
		this.optionMaturities = new TimeDiscretizationFromArray(optionMaturities);
		this.tenor = new TimeDiscretizationFromArray(tenor);
		this.swapPeriodLength = swapPeriodLength;
		this.impliedVolatilities = java.util.Arrays.stream(impliedVolatilities).map(RandomVariable[]::clone).toArray(RandomVariable[][]::new);
	}

	public SwaptionATMMarketDataFromArray(final ForwardCurve forwardCurve, final DiscountCurve discountCurve, final double[] optionMaturities, final double[] tenor, final double swapPeriodLength, final RandomVariable[][] impliedVolatilities) {
		super();
		this.forwardCurve = forwardCurve;
		this.discountCurve = discountCurve;
		this.optionMaturities = new TimeDiscretizationFromArray(optionMaturities);
		this.tenor = new TimeDiscretizationFromArray(tenor);
		this.swapPeriodLength = swapPeriodLength;
		this.impliedVolatilities = java.util.Arrays.stream(impliedVolatilities).map(RandomVariable[]::clone).toArray(RandomVariable[][]::new);
	}

	public SwaptionATMMarketDataFromArray(final ForwardCurve forwardCurve, final DiscountCurve discountCurve, final TimeDiscretization optionMatruities, final TimeDiscretization tenor, final double swapPeriodLength, final RandomVariable[][] impliedVolatilities) {
		super();
		this.forwardCurve = forwardCurve;
		this.discountCurve = discountCurve;
		optionMaturities = optionMatruities;
		this.tenor = tenor;
		this.swapPeriodLength = swapPeriodLength;
		this.impliedVolatilities = java.util.Arrays.stream(impliedVolatilities).map(RandomVariable[]::clone).toArray(RandomVariable[][]::new);
	}

	@Override
	public TimeDiscretization getOptionMaturities() {
		return optionMaturities;
	}

	@Override
	public TimeDiscretization getTenor() {
		return tenor;
	}

	@Override
	public double getSwapPeriodLength() {
		return swapPeriodLength;
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double optionMatruity, final double tenorLength, final double periodLength, final double strike) {
		if(forwardCurve == null || discountCurve == null) { throw new IllegalArgumentException("Pricing requires forward and discount curves."); }
		final int periods = (int)Math.round(tenorLength / periodLength);
		if(periodLength <= 0 || periods < 1 || Math.abs(periods * periodLength - tenorLength) > 1E-10) { throw new IllegalArgumentException("Tenor must contain an integer number of periods."); }
		final TimeDiscretization schedule = new TimeDiscretizationFromArray(optionMatruity, periods, periodLength);
		final RandomVariable forward = net.finmath.marketdata.products.Swap.getForwardSwapRateAsRandomVariable(schedule, schedule, forwardCurve, discountCurve);
		final RandomVariable annuity = net.finmath.marketdata.products.SwapAnnuity.getSwapAnnuityAsRandomVariable(schedule, discountCurve);
		return OptionQuoteConversion.price(forward, getVolatilityAsRandomVariable(optionMatruity, tenorLength), optionMatruity, new Scalar(strike), annuity, true);
	}

	public RandomVariable getVolatilityAsRandomVariable(final double optionMatruity, final double tenorLength) {
		final int indexOptionMaturity = optionMaturities.getTimeIndex(optionMatruity);
		final int indexTenorIndex = tenor.getTimeIndex(tenorLength);
		if(indexOptionMaturity < 0) {
			throw new IllegalArgumentException("Option maturity not part of data.");
		}
		if(indexTenorIndex < 0) {
			throw new IllegalArgumentException("TenorFromArray maturity not part of data.");
		}

		return impliedVolatilities[indexOptionMaturity][indexTenorIndex];
	}

	/* (non-Javadoc)
	 * @see net.finmath.marketdata.AbstractSwaptionMarketData#getVolatilityAsRandomVariable(double, double, double, double)
	 */
	@Override
	public RandomVariable getVolatilityAsRandomVariable(final double optionMatruity, final double tenorLength, final double periodLength, final double strike) {
		final int indexOptionMaturity = optionMaturities.getTimeIndex(optionMatruity);
		final int indexTenorIndex = tenor.getTimeIndex(tenorLength);
		if(indexOptionMaturity < 0) {
			throw new IllegalArgumentException("Option maturity not part of data.");
		}
		if(indexTenorIndex < 0) {
			throw new IllegalArgumentException("TenorFromArray maturity not part of data.");
		}

		return impliedVolatilities[indexOptionMaturity][indexTenorIndex];
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public SwaptionATMMarketDataFromArray(final double[] optionMaturities, final double[] tenor, final double swapPeriodLength, final double[][] impliedVolatilities) {
		this(optionMaturities, tenor, swapPeriodLength, ScalarAdapter.toRandomVariableArray(impliedVolatilities));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public SwaptionATMMarketDataFromArray(final ForwardCurve forwardCurve, final DiscountCurve discountCurve, final double[] optionMaturities, final double[] tenor, final double swapPeriodLength, final double[][] impliedVolatilities) {
		this(forwardCurve, discountCurve, optionMaturities, tenor, swapPeriodLength, ScalarAdapter.toRandomVariableArray(impliedVolatilities));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public SwaptionATMMarketDataFromArray(final ForwardCurve forwardCurve, final DiscountCurve discountCurve, final TimeDiscretization optionMatruities, final TimeDiscretization tenor, final double swapPeriodLength, final double[][] impliedVolatilities) {
		this(forwardCurve, discountCurve, optionMatruities, tenor, swapPeriodLength, ScalarAdapter.toRandomVariableArray(impliedVolatilities));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double optionMatruity, final double tenorLength, final double periodLength, final double strike) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(optionMatruity, tenorLength, periodLength, strike));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getVolatility(final double optionMatruity, final double tenorLength) {
		return ScalarAdapter.toDouble(getVolatilityAsRandomVariable(optionMatruity, tenorLength));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getVolatility(final double optionMatruity, final double tenorLength, final double periodLength, final double strike) {
		return ScalarAdapter.toDouble(getVolatilityAsRandomVariable(optionMatruity, tenorLength, periodLength, strike));
	}
}

/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 20.05.2005
 */
package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

import net.finmath.time.TimeDiscretization;

/**
 * Basic interface to be implemented by classes
 * providing swaption market data.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface SwaptionMarketData {

	TimeDiscretization	getOptionMaturities();
	TimeDiscretization	getTenor();
	RandomVariable getSwapPeriodLength();

	/**
	 * Returns the option price of a swaption for a given option maturity and tenor length.
	 * @param optionMaturity The option maturity.
	 * @param tenorLength The tenor length.
	 * @param periodLength The period length of the floating rate period.
	 * @param strike The strike (swap) rate.
	 * @return The option price.
	 */
	RandomVariable getValue(double optionMaturity, double tenorLength, double periodLength, double strike);

	/**
	 * Returns the option implied volatility of a swaption for a given option maturity and tenor length.
	 *
	 * @param optionMaturity The option maturity.
	 * @param tenorLength The tenor length.
	 * @param periodLength The period length of the floating rate period.
	 * @param strike The strike (swap) rate.
	 * @return The implied volatility.
	 */
	RandomVariable getVolatility(double optionMaturity, double tenorLength, double periodLength, double strike);

	/** Convenience method for passive deterministic values. */
	default double getSwapPeriodLengthAsDouble() {
		return ScalarAdapter.toDouble(getSwapPeriodLength());
	}

	/** Convenience method for passive deterministic values. */
	default double getValueAsDouble(double optionMaturity, double tenorLength, double periodLength, double strike) {
		return ScalarAdapter.toDouble(getValue(optionMaturity, tenorLength, periodLength, strike));
	}

	/** Convenience method for passive deterministic values. */
	default double getVolatilityAsDouble(double optionMaturity, double tenorLength, double periodLength, double strike) {
		return ScalarAdapter.toDouble(getVolatility(optionMaturity, tenorLength, periodLength, strike));
	}
}

/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 22.06.2014
 */

package net.finmath.marketdata2.model.volatilities;

import java.time.LocalDate;

import net.finmath.stochastic.RandomVariable;

import net.finmath.marketdata2.model.AnalyticModel;

/**
 * Interface for classes representing a volatility surface,
 * i.e. European option prices.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface VolatilitySurface {

	/**
	 * Quoting conventions.
	 * It may be that the implementing class does not support all quoting conventions.
	 *
	 * @author Christian Fries
	 */
	enum QuotingConvention {
		VOLATILITYLOGNORMAL,
		VOLATILITYNORMAL,
		PRICE
	}

	/**
	 * Returns the name of the volatility surface.
	 *
	 * @return The name of the volatility surface.
	 */
	String getName();

	/**
	 * Return the reference date of this surface, i.e. the date
	 * associated with t=0.
	 *
	 * @return The date identified as t=0.
	 */
	LocalDate getReferenceDate();

	/**
	 * Returns the price or implied volatility for the corresponding maturity and strike.
	 *
	 * @param maturity The option maturity for which the price or implied volatility is requested.
	 * @param strike The option strike for which the price or implied volatility is requested.
	 * @param quotingConvention The quoting convention to be used for the return value.
	 * @return The price or implied volatility depending on the quoting convention.
	 */
	RandomVariable getValue(double maturity, double strike, QuotingConvention quotingConvention);

	/**
	 * Returns the price or implied volatility for the corresponding maturity and strike.
	 *
	 * @param model An analytic model providing a context. Some curves do not need this (may be null).
	 * @param maturity The option maturity for which the price or implied volatility is requested.
	 * @param strike The option strike for which the price or implied volatility is requested.
	 * @param quotingConvention The quoting convention to be used for the return value.
	 * @return The price or implied volatility depending on the quoting convention.
	 */
	RandomVariable getValue(AnalyticModel model, double maturity, double strike, QuotingConvention quotingConvention);

	/**
	 * Evaluate with a selected strike input. Implementations supporting active or
	 * scenario-valued strikes override this method. The compatibility default only
	 * extracts a passive deterministic strike and explicitly rejects unsupported
	 * dependencies instead of silently dropping them.
	 * @param model Model context.
	 * @param maturity Passive maturity.
	 * @param strike Strike input.
	 * @param quotingConvention Output convention.
	 * @return Surface observation with supported strike dependencies.
	 */
	default RandomVariable getValue(final AnalyticModel model, final double maturity, final RandomVariable strike, final QuotingConvention quotingConvention) {
		if(strike instanceof net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable || !strike.isDeterministic()) {
			throw new UnsupportedOperationException("This surface does not implement active/scenario strike evaluation.");
		}
		return getValue(model, maturity, strike.doubleValue(), quotingConvention);
	}

	/**
	 * Return the default quoting convention of this surface.
	 *
	 * @return the quotingConvention
	 */
	QuotingConvention getQuotingConvention();
}

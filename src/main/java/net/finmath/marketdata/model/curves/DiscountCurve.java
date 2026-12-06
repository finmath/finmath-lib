/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 30.11.2012
 */
package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

import net.finmath.marketdata.model.AnalyticModel;

/**
 * The interface which is implemented by discount curves. A discount curve is a mapping of T to df(T) where df(T)
 * represents the present value of a cash flow or 1 in time T, with respect to a specific currency unit and collateralization.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface DiscountCurve extends Curve {

	/**
	 * Returns the discount factor for the corresponding maturity. This getter is not optimized for performance.
	 *
	 * @param maturity The maturity for which the discount factor is requested.
	 * @return The discount factor (i.e., price of the zero coupon bond with given maturity and notional 1.
	 */
	default RandomVariable getDiscountFactor(double maturity) {
		return getDiscountFactor(null, maturity);
	}

	/**
	 * Returns the discount factor for the corresponding maturity. This getter is not optimized for performance.
	 *
	 * @param model An analytic model providing a context. Some curves do not need this (can be null).
	 * @param maturity The maturity for which the discount factor is requested.
	 *
	 * @return The discount factor (i.e., price of the zero coupon bond with given maturity and notional 1.
	 */
	RandomVariable getDiscountFactor(AnalyticModel model, double maturity);

	/** Convenience method for passive deterministic values. */
	default double getDiscountFactorAsDouble(double maturity) {
		return ScalarAdapter.toDouble(getDiscountFactor(maturity));
	}

	/** Convenience method for passive deterministic values. */
	default double getDiscountFactorAsDouble(AnalyticModel model, double maturity) {
		return ScalarAdapter.toDouble(getDiscountFactor(model, maturity));
	}
}

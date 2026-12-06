/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 12.10.2013
 */

package net.finmath.marketdata.products;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;

/**
 * @author Christian Fries
 * @version 1.0
 */
public abstract class AbstractAnalyticProduct implements AnalyticProduct {

	public double getValueAsDouble(final AnalyticModel model) {
		return getValueAsDouble(0.0, model);
	}

	/** @param model Analytic model. @return Time-zero value retaining RV dependencies. */
	public RandomVariable getValue(final AnalyticModel model) {
		return getValue(0.0, model);
	}

}

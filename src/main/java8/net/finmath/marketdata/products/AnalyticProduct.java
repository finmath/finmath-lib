/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 26.11.2012
 */
package net.finmath.marketdata.products;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.modelling.Model;
import net.finmath.modelling.Product;
import net.finmath.stochastic.RandomVariable;

/**
 * A product valued against an {@link AnalyticModel}. Implement the random-variable
 * valuation to support both scalar callers and callers requesting sensitivities.
 *
 * @author Christian Fries
 * @version 1.0
 */
@FunctionalInterface
public interface AnalyticProduct extends Product {

	/**
	 * Return the product value, retaining selected input dependencies and scenarios.
	 *
	 * @param evaluationTime The evaluation time as double. Cash flows prior and including this time are not considered.
	 * @param model The model under which the product is valued.
	 * @return The value of the product using the given model.
	 */
	RandomVariable getValue(double evaluationTime, AnalyticModel model);

	/**
	 * Returns the passive deterministic product value.
	 * @param evaluationTime The evaluation time.
	 * @param model The analytic model.
	 * @return The value as a double.
	 * @throws IllegalArgumentException If the value has AAD dependencies or scenarios.
	 */
	default double getValueAsDouble(double evaluationTime, AnalyticModel model) {
		return ScalarAdapter.toDouble(getValue(evaluationTime, model));
	}

	/** Evaluate this product through the common modelling interface. */
	@Override
	default RandomVariable getValue(final double evaluationTime, final Model model) {
		if(!(model instanceof AnalyticModel)) {
			throw new IllegalArgumentException("An analytic product requires an AnalyticModel.");
		}
		return getValue(evaluationTime, (AnalyticModel)model);
	}
}

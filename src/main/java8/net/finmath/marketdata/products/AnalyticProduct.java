/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 26.11.2012
 */
package net.finmath.marketdata.products;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.modelling.Product;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * The interface which has to be implemented by a product which may
 * be evaluated using an <code>AnalyticModelFromCurvesAndVols</code>.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface AnalyticProduct extends Product {

	/**
	 * Return the valuation of the product using the given model.
	 * The model has to implement the modes of <code>AnalyticModel</code>.
	 *
	 * @param evaluationTime The evaluation time as double. Cash flows prior and including this time are not considered.
	 * @param model The model under which the product is valued.
	 * @return The value of the product using the given model.
	 */
	double getValue(double evaluationTime, AnalyticModel model);

	/**
	 * RV valuation. Built-in products implement this as their economic valuation.
	 * The default is an explicit compatibility boundary for external double-only
	 * implementations and refuses declared active/scenario market inputs.
	 * @param evaluationTime Evaluation time.
	 * @param model Analytic market model.
	 * @return Value retaining selected dependencies for RV-capable products.
	 */
	default RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		if(model == null) { throw new IllegalArgumentException("model==null"); }
		model.requireScalarInputs();
		return new Scalar(getValue(evaluationTime, model));
	}

}

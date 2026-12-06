package net.finmath.singleswaprate.products;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.singleswaprate.model.VolatilityCubeModel;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Abstract layer between interface and implementation, which ensures compatibility of model and product.
 *
 * @author Christian Fries
 * @author Roland Bachl
 *
 */
public abstract class AbstractAnalyticVolatilityCubeProduct implements AnalyticVolatilityCubeProduct {

	/** The scalar cube valuation requires passive model inputs. */
	@Override
	public RandomVariable getValue(final double evaluationTime, final AnalyticModel model) {
		if(!(model instanceof VolatilityCubeModel)) {
			throw new IllegalArgumentException("This product requires a VolatilityCubeModel.");
		}
		model.requireScalarInputs();
		return new Scalar(getValue(evaluationTime, (VolatilityCubeModel)model));
	}

	/**
	 * Return the valuation of the product at time 0 using the given model.
	 * The model has to implement the modes of {@link VolatilityCubeModel}.
	 *
	 * @param model The model under which the product is valued.
	 * @return The value of the product using the given model.
	 */
	public double getValue(final VolatilityCubeModel model) {
		return getValue(0.0, model);
	}

}

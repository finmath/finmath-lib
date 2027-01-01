/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 29.02.2008
 */
package net.finmath.montecarlo.process;

import net.finmath.exception.CalculationException;
import net.finmath.montecarlo.model.ProcessModel;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.TimeDiscretization;

/**
 * The interface for a (time-discrete) stochastic process <i>X</i>.
 *
 * Provides a family of random vectors (vectors of {@link RandomVariable} (via {@link #getProcessValue(int)}
 * and an associated time discretization.
 *
 * May be associated with a {@link ProcessModel}.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface Process {

	/**
	 * Returns the model that is used to generate this process, null if no model was used.
	 *
	 * @return The model that is used to generate this process, null if no model was used.
	 */
	default ProcessModel getModel() { return null; }

	/**
	 * This method returns the realization of the process for a given time index.
	 *
	 * @param timeIndex Time index at which the process should be observed
	 * @return The process realizations (given as array of <code>RandomVariable</code>)
	 * @throws net.finmath.exception.CalculationException Thrown if the valuation fails, specific cause may be available via the <code>cause()</code> method.
	 */
	default	RandomVariable[] getProcessValue(int timeIndex) throws CalculationException {
		final RandomVariable[] processValue = new RandomVariable[getNumberOfComponents()];
		for(int componentIndex=0; componentIndex<getNumberOfComponents(); componentIndex++) {
			processValue[componentIndex] = getProcessValue(timeIndex, componentIndex);
		}
		return processValue;
	}

	/**
	 * This method returns the realization of a component of the process for a given time index.
	 *
	 * @param timeIndex Time index at which the process should be observed.
	 * @param componentIndex Component index of the process.
	 * @return The process component realizations (given as <code>RandomVariableFromDoubleArray</code>)
	 * @throws net.finmath.exception.CalculationException Thrown if the valuation fails, specific cause may be available via the <code>cause()</code> method.
	 */
	RandomVariable getProcessValue(int timeIndex, int componentIndex) throws CalculationException;

	/**
	 * Returns the Monte Carlo path weights at the given time index.
	 * See {@link net.finmath.montecarlo.MonteCarloSimulationModel#getMonteCarloWeights(double)}
	 * for the probability mass convention and the conversion to mean-one weights.
	 *
	 * @param timeIndex Time index at which the process should be observed
	 * @return The positive path weights.
	 * @throws net.finmath.exception.CalculationException Thrown if the valuation fails, specific cause may be available via the <code>cause()</code> method.
	 */
	RandomVariable getMonteCarloWeights(int timeIndex) throws CalculationException;

	/**
	 * @return Returns the numberOfComponents.
	 */
	int getNumberOfComponents();

	/**
	 * @return Returns the timeDiscretizationFromArray.
	 */
	TimeDiscretization getTimeDiscretization();

	/**
	 * @param timeIndex Time index.
	 * @return Returns the time for a given time index.
	 */
	double getTime(int timeIndex);

	/**
	 * Returns the time index for a given simulation time.
	 * @param time The given simulation time.
	 * @return Returns the time index for a given time
	 */
	int getTimeIndex(double time);

	/**
	 * Create and return a clone of this process. The clone is not tied to any model, but has the same
	 * process specification, that is, if the model is the same, it would generate the same paths.
	 *
	 * @return Clone of the process
	 */
	Process clone();
}

/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 26.11.2012
 */
package net.finmath.marketdata.calibration;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Vector;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.optimizer.SolverException;
import net.finmath.optimizer.OptimizerFactory;
import net.finmath.marketdata.internal.ScalarOptimizerAdapter;
import net.finmath.optimizer.StochasticOptimizer;
import net.finmath.optimizer.StochasticOptimizerFactory;
import net.finmath.optimizer.StochasticPathwiseOptimizerFactoryLevenbergMarquardt;
import net.finmath.stochastic.RandomVariable;

/**
 * Generates a calibrated model for a given set
 * of <code>calibrationProducts</code> with respect to given <code>CurveFromInterpolationPoints</code>s.
 *
 * The model and the curve are assumed to be immutable, i.e., the solver
 * will return a calibrate clone, containing clones for every curve
 * which is part of the set of curves to be calibrated.
 *
 * The default optimizer fits parameters independently on each random-variable path.
 * It does not minimize an expectation-based objective. The reported accuracy is
 * the root mean square residual over instruments and paths. The default optimizer's
 * calibrationAccuracy controls the improvement in each path's RMS residual; it
 * does not certify an absolute residual bound. Inspect getAccuracy() after fitting.
 * Parameter transformations are the supported constraint mechanism. The default
 * path is unconstrained in solver coordinates and supplies no active-set or KKT solver.
 *
 * This solver returns calibrated parameter values with optimizer-tape derivatives
 * detached, after applying any transformation back to model coordinates. Scenario
 * values and the underlying numeric backend are retained. Initial guesses do not
 * become economic risk inputs. Seed fresh selected parameter leaves at the result
 * and use CalibrationSensitivity on the converged equations or optimality conditions
 * for quote risk. getGradient() on a returned model alone does not give calibrated
 * quote sensitivities.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class Solver {

	private final AnalyticModel			model;
	private final List<AnalyticProduct>	calibrationProducts;
	private final List<Double>						calibrationTargetValues;
	private final double							calibrationAccuracy;
	private final ParameterTransformation			parameterTransformation;

	private StochasticOptimizerFactory		optimizerFactory;

	private	final	double	evaluationTime;
	private final	int		maxIterations	= 1000;

	private 		int		iterations		= 0;
	private 		double	accuracy		= Double.POSITIVE_INFINITY;

	/**
	 * Retains the legacy optimizer-factory API. Its numerical optimization is
	 * deterministic; RV valuation remains the sole residual implementation.
	 * Scenario-valued objectives require a stochastic optimizer factory.
	 * @param model Initial model.
	 * @param calibrationProducts Calibration products.
	 * @param calibrationTargetValues Target values, or null for zero.
	 * @param parameterTransformation Parameter transformation, or null.
	 * @param evaluationTime Evaluation time.
	 * @param optimizerFactory Legacy deterministic optimizer factory.
	 */
	public Solver(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts,
			final List<Double> calibrationTargetValues, final ParameterTransformation parameterTransformation,
			final double evaluationTime, final OptimizerFactory optimizerFactory) {
		this(model, calibrationProducts, calibrationTargetValues, parameterTransformation, evaluationTime,
				optimizerFactory == null ? null : ScalarOptimizerAdapter.of(optimizerFactory));
	}

	/**
	 * Generate a solver for the given parameter objects (independents) and
	 * objective functions (dependents).
	 *
	 * @param model The model from which a calibrated clone should be created.
	 * @param calibrationProducts The objective functions.
	 * @param calibrationTargetValues Array of target values for the objective functions.
	 * @param parameterTransformation A parameter transformation, if any, otherwise null.
	 * @param evaluationTime Evaluation time applied to the calibration products.
	 * @param optimizerFactory A factory providing the optimizer (for the given objective function)
	 */
	public static Solver withStochasticOptimizer(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts, final List<Double> calibrationTargetValues, final ParameterTransformation parameterTransformation, final double evaluationTime, final StochasticOptimizerFactory optimizerFactory) {
		return new Solver(model, calibrationProducts, calibrationTargetValues, parameterTransformation, evaluationTime, optimizerFactory);
	}

	private Solver(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts, final List<Double> calibrationTargetValues, final ParameterTransformation parameterTransformation, final double evaluationTime, final StochasticOptimizerFactory optimizerFactory) {
		super();
		this.model = model;
		this.calibrationProducts = calibrationProducts;
		if(calibrationTargetValues != null && calibrationTargetValues.size() != calibrationProducts.size()) {
			throw new IllegalArgumentException("The number of target values must match the number of calibration products.");
		}
		this.calibrationTargetValues = calibrationTargetValues;
		this.parameterTransformation = parameterTransformation;
		this.evaluationTime = evaluationTime;
		this.optimizerFactory = optimizerFactory;
		calibrationAccuracy = 0.0;
	}

	/**
	 * Generate a solver for the given parameter objects (independents) and
	 * objective functions (dependents).
	 *
	 * @param model The model from which a calibrated clone should be created.
	 * @param calibrationProducts The objective functions.
	 * @param calibrationTargetValues Array of target values for the objective functions.
	 * @param parameterTransformation A parameter transformation, if any, otherwise null.
	 * @param evaluationTime Evaluation time applied to the calibration products.
	 * @param calibrationAccuracy The error tolerance of the solver.
	 */
	public Solver(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts, final List<Double> calibrationTargetValues, final ParameterTransformation parameterTransformation, final double evaluationTime, final double calibrationAccuracy) {
		super();
		this.model = model;
		this.calibrationProducts = calibrationProducts;
		if(calibrationTargetValues != null && calibrationTargetValues.size() != calibrationProducts.size()) {
			throw new IllegalArgumentException("The number of target values must match the number of calibration products.");
		}
		this.calibrationTargetValues = calibrationTargetValues;
		this.parameterTransformation = parameterTransformation;
		this.evaluationTime = evaluationTime;
		this.calibrationAccuracy = calibrationAccuracy;
		optimizerFactory = null;
	}

	/**
	 * Generate a solver for the given parameter objects (independents) and
	 * objective functions (dependents).
	 *
	 * @param model The model from which a calibrated clone should be created.
	 * @param calibrationProducts The objective functions.
	 * @param calibrationTargetValues Array of target values for the objective functions.
	 * @param evaluationTime Evaluation time applied to the calibration products.
	 * @param calibrationAccuracy The error tolerance of the solver.
	 */
	public Solver(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts, final List<Double> calibrationTargetValues, final double evaluationTime, final double calibrationAccuracy) {
		this(model, calibrationProducts, calibrationTargetValues, null, evaluationTime, calibrationAccuracy);
	}

	/**
	 * Generate a solver for the given parameter objects (independents) and
	 * objective functions (dependents).
	 *
	 * @param model The model from which a calibrated clone should be created.
	 * @param calibrationProducts The objective functions.
	 * @param evaluationTime Evaluation time applied to the calibration products.
	 * @param calibrationAccuracy The error tolerance of the solver.
	 */
	public Solver(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts, final double evaluationTime, final double calibrationAccuracy) {
		this(model, calibrationProducts, null, null, evaluationTime, calibrationAccuracy);
	}

	/**
	 * Generate a solver for the given parameter objects (independents) and
	 * objective functions (dependents).
	 *
	 * @param model The model from which a calibrated clone should be created.
	 * @param calibrationProducts The objective functions.
	 */
	public Solver(final AnalyticModel model, final Vector<AnalyticProduct> calibrationProducts) {
		this(model, calibrationProducts, 0.0, 0.0);
	}

	/**
	 * Find the model such that the equation
	 * <code>
	 * objectiveFunctions.getValue(model) = 0
	 * </code>
	 * holds.
	 *
	 * @param objectsToCalibrate The set of parameterized objects to calibrate.
	 * @return A reference to a calibrated clone of the given model.
	 * @throws IllegalArgumentException If no calibration products or no model/solver parameters are supplied.
	 * @throws net.finmath.optimizer.SolverException Thrown if the underlying optimizer does not find a solution.
	 */
	public AnalyticModel getCalibratedModel(final Set<ParameterObject> objectsToCalibrate) throws SolverException {
		if(calibrationProducts.isEmpty()) {
			throw new IllegalArgumentException("Calibration requires at least one product.");
		}
		final ParameterAggregation<ParameterObject> parameterAggregate = new ParameterAggregation<>(objectsToCalibrate);
		final RandomVariable[] initialModelParameters = parameterAggregate.getParameterAsRandomVariable();
		if(initialModelParameters == null || initialModelParameters.length == 0) {
			throw new IllegalArgumentException("Calibration requires at least one fitted model parameter.");
		}
		// Starting guesses select a numerical solution, not economic risk inputs.
		// Detach before a legacy scalar transformation; retain all scenario paths.
		for(int i=0; i<initialModelParameters.length; i++) {
			initialModelParameters[i] = initialModelParameters[i].getValues();
		}

		// Set solver parameters
		final RandomVariable[] initialParameters;

		// Apply parameter transformation to solver parameter space
		if(parameterTransformation != null) {
			initialParameters = parameterTransformation.getSolverParameter(initialModelParameters);
		} else {
			initialParameters = initialModelParameters;
		}
		if(initialParameters == null || initialParameters.length == 0) {
			throw new IllegalArgumentException("Calibration transformation must supply at least one solver parameter.");
		}

		final RandomVariable[] zeros				= new RandomVariable[calibrationProducts.size()];
		final RandomVariable[] ones				= new RandomVariable[calibrationProducts.size()];
		final RandomVariable[] lowerBound			= new RandomVariable[initialParameters.length];
		final RandomVariable[] upperBound			= new RandomVariable[initialParameters.length];
		java.util.Arrays.fill(zeros, new RandomVariableFromDoubleArray(0.0));
		java.util.Arrays.fill(ones, new RandomVariableFromDoubleArray(1.0));
		java.util.Arrays.fill(lowerBound, new RandomVariableFromDoubleArray(Double.NEGATIVE_INFINITY));
		java.util.Arrays.fill(upperBound, new RandomVariableFromDoubleArray(Double.POSITIVE_INFINITY));

		final StochasticOptimizer.ObjectiveFunction objectiveFunction = new StochasticOptimizer.ObjectiveFunction() {
			@Override
			public void setValues(final RandomVariable[] parameters, final RandomVariable[] values) throws SolverException {
				RandomVariable[] modelParameters = parameters;
				try {
					if(parameterTransformation != null) {
						modelParameters = parameterTransformation.getParameter(parameters);
						// Copy back the parameter constrain to inform the optimizer
						System.arraycopy(parameterTransformation.getSolverParameter(modelParameters), 0, parameters, 0, parameters.length);
					}

					final Map<ParameterObject, RandomVariable[]> curvesParameterPairs = parameterAggregate.getObjectsToModifyForParameter(modelParameters);
					final AnalyticModel modelClone = model.getCloneForParameterAsRandomVariable(curvesParameterPairs);
					for(int i=0; i<calibrationProducts.size(); i++) {
						values[i] = calibrationProducts.get(i).getValueAsRandomVariable(evaluationTime, modelClone);
					}
					if(calibrationTargetValues != null) {
						for(int i=0; i<calibrationTargetValues.size(); i++) {
							values[i] = values[i].sub(calibrationTargetValues.get(i));
						}
					}
				} catch (final CloneNotSupportedException e) {
					throw new SolverException(e);
				}
			}
		};

		if(optimizerFactory == null) {
			final int maxThreads		= Math.min(2 * Math.max(Runtime.getRuntime().availableProcessors(), 1), initialParameters.length);
			optimizerFactory = new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(maxIterations, calibrationAccuracy, maxThreads);
		}

		final StochasticOptimizer optimizer = optimizerFactory.getOptimizer(objectiveFunction, initialParameters, lowerBound, upperBound, zeros);
		optimizer.run();

		iterations = optimizer.getIterations();

		RandomVariable[] bestParameters = optimizer.getBestFitParameters().clone();
		if(parameterTransformation != null) {
			bestParameters = parameterTransformation.getParameter(bestParameters);
		}
		// Explicit calibration boundary: optimizer iteration/initial-guess graphs are
		// not derivatives of the converged calibration problem. Preserve each path.
		for(int i=0; i<bestParameters.length; i++) {
			bestParameters[i] = bestParameters[i].getValues();
		}

		AnalyticModel calibratedModel = null;
		try {

			final Map<ParameterObject, RandomVariable[]> curvesParameterPairs = parameterAggregate.getObjectsToModifyForParameter(bestParameters);
			calibratedModel = model.getCloneForParameterAsRandomVariable(curvesParameterPairs);
		} catch (final CloneNotSupportedException e) {
			throw new SolverException(e);
		}

		accuracy = 0.0;
		for(int i=0; i<calibrationProducts.size(); i++) {
			RandomVariable residual = calibrationProducts.get(i).getValueAsRandomVariable(evaluationTime, calibratedModel);
			if(calibrationTargetValues != null) {
				residual = residual.sub(calibrationTargetValues.get(i));
			}
			// Reporting boundary only: fitting remains pathwise in the optimizer.
			accuracy += residual.squared().getAverage();
		}
		accuracy = Math.sqrt(accuracy/calibrationProducts.size());

		return calibratedModel;
	}

	/**
	 * Returns the number of iterations required in the last solver step.
	 *
	 * @return The number of iterations required.
	 */
	public int getIterations() {
		return iterations;
	}

	/**
	 * Returns the root mean square residual achieved in the last solver run.
	 * The square is averaged over instruments and paths before taking the square
	 * root. Targets are subtracted before squaring, in each product's value units.
	 * This is a residual-size diagnostic, not a convergence or derivative-validity
	 * certificate. Mixing product units requires an explicitly scaled product set.
	 *
	 * @return The accuracy achieved in the last solver run.
	 */
	public double getAccuracy() {
		return accuracy;
	}
}

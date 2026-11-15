package net.finmath.marketdata.model.volatility.caplet;

import java.util.Arrays;
import java.util.List;

import org.apache.commons.math3.linear.Array2DRowRealMatrix;
import org.apache.commons.math3.linear.ArrayRealVector;
import org.apache.commons.math3.linear.DecompositionSolver;
import org.apache.commons.math3.linear.LUDecomposition;
import org.apache.commons.math3.linear.RealMatrix;
import org.apache.commons.math3.linear.SingularValueDecomposition;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.marketdata.model.volatilities.OptionQuoteConversion;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.optimizer.LevenbergMarquardt;
import net.finmath.optimizer.SolverException;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/** Package-local exact-equation caplet calibration boundary, independent per scenario. */
final class CapletCalibrationKernel {
	private CapletCalibrationKernel() { }

	static final class Coupon {
		private final RandomVariable forward, strike, unit, knownVolatility;
		private final RandomVariable[] weights;
		private final double maturity;
		private final boolean black;
		Coupon(final RandomVariable forward, final RandomVariable strike, final RandomVariable unit, final double maturity,
				final RandomVariable knownVolatility, final RandomVariable[] weights, final boolean black) {
			this.forward = forward; this.strike = strike; this.unit = unit; this.maturity = maturity;
			this.knownVolatility = knownVolatility; this.weights = weights.clone(); this.black = black;
		}
		RandomVariable price(final RandomVariable[] parameters) {
			RandomVariable sigma = knownVolatility;
			for(int i=0; i<parameters.length; i++) { sigma = sigma.add(weights[i].mult(parameters[i])); }
			return OptionQuoteConversion.price(forward, sigma, maturity, strike, unit, black);
		}
		double price(final double[] logParameters, final int path, final double[] gradient) {
			double sigma = knownVolatility.get(path);
			for(int i=0; i<logParameters.length; i++) { sigma += weights[i].get(path)*Math.exp(logParameters[i]); }
			final double f = forward.get(path), k = strike.get(path), u = unit.get(path);
			if(!Double.isFinite(sigma) || sigma < 0 || (black && (f <= 0 || k <= 0))) { throw new IllegalArgumentException("Caplet calibration left the invertible option domain."); }
			final double result = black ? AnalyticFormulas.blackScholesGeneralizedOptionValue(f, sigma, maturity, k, u) : AnalyticFormulas.bachelierOptionValue(f, sigma, maturity, k, u);
			if(gradient != null) {
				final double deviation = sigma*Math.sqrt(maturity);
				final double d = black ? Math.log(f/k)/deviation+deviation/2 : (f-k)/deviation;
				final double vega = u*Math.sqrt(maturity)*Math.exp(-d*d/2)/Math.sqrt(2*Math.PI)*(black ? f : 1);
				for(int i=0; i<gradient.length; i++) { gradient[i] += vega*weights[i].get(path)*Math.exp(logParameters[i]); }
			}
			return result;
		}
	}

	static RandomVariable[] solve(final List<List<Coupon>> equations, final RandomVariable[] targets, final RandomVariable[] initial) {
		return solveWithDiagnostics(equations, targets, initial).volatilities;
	}

	static final class Result {
		private final RandomVariable[] volatilities;
		private final double[] residualNorms, conditionNumbers;
		Result(final RandomVariable[] volatilities, final double[] residualNorms, final double[] conditionNumbers) {
			this.volatilities = volatilities; this.residualNorms = residualNorms; this.conditionNumbers = conditionNumbers;
		}
		RandomVariable[] getVolatilitiesAsRandomVariable() { return volatilities.clone(); }
		double[] getResidualNorms() { return residualNorms.clone(); }
		double[] getConditionNumbers() { return conditionNumbers.clone(); }
	}

	static Result solveWithDiagnostics(final List<List<Coupon>> equations, final RandomVariable[] targets, final RandomVariable[] initial) {
		final int dimension = targets.length;
		if(dimension == 0 || equations.size() != dimension || initial.length != dimension) { throw new IllegalArgumentException("Invalid caplet calibration dimension."); }
		int paths = 1;
		boolean deterministic = true;
		final java.util.ArrayList<RandomVariable> inputs = new java.util.ArrayList<>();
		inputs.addAll(Arrays.asList(targets)); inputs.addAll(Arrays.asList(initial));
		for(final List<Coupon> equation : equations) {
			if(equation.isEmpty()) { throw new IllegalArgumentException("Cap has no stochastic caplets to calibrate."); }
			for(final Coupon coupon : equation) {
				inputs.addAll(Arrays.asList(coupon.forward, coupon.strike, coupon.unit, coupon.knownVolatility));
				inputs.addAll(Arrays.asList(coupon.weights));
			}
		}
		for(final RandomVariable input : inputs) {
			if(!input.isDeterministic()) {
				if(!deterministic && paths != input.size()) { throw new IllegalArgumentException("Inconsistent caplet calibration scenario dimensions."); }
				paths = input.size(); deterministic = false;
			}
		}
		final double[] residualNorms = new double[paths], conditionNumbers = new double[paths];
		final double[][] roots = new double[dimension][paths];
		final double[][][] adjoints = new double[dimension][dimension][paths];
		for(int scenario=0; scenario<paths; scenario++) {
			final int path = scenario;
			final double[] start = new double[dimension], target = new double[dimension];
			for(int i=0; i<dimension; i++) {
				final double seed = initial[i].get(path);
				if(!Double.isFinite(seed) || seed <= 0 || !Double.isFinite(targets[i].get(path))) { throw new IllegalArgumentException("Caplet calibration requires positive finite volatility seeds and finite prices."); }
				start[i] = Math.log(seed); target[i] = targets[i].get(path);
			}
			final LevenbergMarquardt optimizer = new LevenbergMarquardt(start, target, 300, 1) {
				private static final long serialVersionUID = 1L;
				@Override
				public void setValues(final double[] parameters, final double[] values) {
					for(int equation=0; equation<dimension; equation++) {
						values[equation] = 0;
						for(final Coupon coupon : equations.get(equation)) { values[equation] += coupon.price(parameters, path, null); }
					}
				}
				@Override
				public void setDerivatives(final double[] parameters, final double[][] derivatives) {
					for(int equation=0; equation<dimension; equation++) {
						final double[] gradient = new double[dimension];
						for(final Coupon coupon : equations.get(equation)) { coupon.price(parameters, path, gradient); }
						for(int parameter=0; parameter<dimension; parameter++) { derivatives[parameter][equation] = gradient[parameter]; }
					}
				}
			};
			optimizer.setErrorTolerance(1E-13);
			try { optimizer.run(); } catch(final SolverException exception) { throw new IllegalArgumentException("Caplet calibration failed on path " + path, exception); }
			final double[] root = optimizer.getBestFitParameters();
			final double[][] jacobian = new double[dimension][dimension];
			for(int equation=0; equation<dimension; equation++) {
				double price = 0;
				for(final Coupon coupon : equations.get(equation)) { price += coupon.price(root, path, jacobian[equation]); }
				residualNorms[path] = Math.hypot(residualNorms[path], price-target[equation]);
				for(final double derivative : jacobian[equation]) {
					if(!Double.isFinite(derivative)) { throw new IllegalArgumentException("Nonfinite caplet calibration Jacobian on path " + path); }
				}
				if(!Double.isFinite(price) || Math.abs(price-target[equation]) > 1E-11*Math.max(1, Math.abs(target[equation]))) { throw new IllegalArgumentException("Caplet calibration did not converge on path " + path + ", equation " + equation); }
			}
			final RealMatrix matrix = new Array2DRowRealMatrix(jacobian, true);
			final double condition = new SingularValueDecomposition(matrix).getConditionNumber();
			conditionNumbers[path] = condition;
			if(!Double.isFinite(condition) || condition > 1E10 || matrix.getNorm() < 1E-14) { throw new IllegalArgumentException("Singular or ill-conditioned caplet calibration on path " + path + ": " + condition); }
			final DecompositionSolver transpose = new LUDecomposition(matrix.transpose(), Math.max(Double.MIN_VALUE, Math.ulp(matrix.getNorm()))).getSolver();
			if(!transpose.isNonSingular()) { throw new IllegalArgumentException("Singular caplet calibration Jacobian."); }
			for(int output=0; output<dimension; output++) {
				roots[output][path] = root[output];
				final double[] basis = new double[dimension]; basis[output] = 1;
				final double[] lambda = transpose.solve(new ArrayRealVector(basis)).toArray();
				for(int equation=0; equation<dimension; equation++) { adjoints[output][equation][path] = -lambda[equation]; }
			}
		}
		final RandomVariable[] rootVolatilities = new RandomVariable[dimension], residuals = new RandomVariable[dimension];
		final RandomVariable passivePrototype = targets[0].getValues().mult(0);
		for(int i=0; i<dimension; i++) { rootVolatilities[i] = passivePrototype.add(variable(roots[i], deterministic)).exp(); }
		for(int equation=0; equation<dimension; equation++) {
			RandomVariable price = new Scalar(0);
			for(final Coupon coupon : equations.get(equation)) { price = price.add(coupon.price(rootVolatilities)); }
			residuals[equation] = price.sub(targets[equation]);
		}
		final RandomVariable[] result = new RandomVariable[dimension];
		for(int output=0; output<dimension; output++) {
			RandomVariable logVolatility = passivePrototype.add(variable(roots[output], deterministic));
			for(int equation=0; equation<dimension; equation++) {
				// Exact first-order implicit rule in the log coordinates actually solved.
				logVolatility = logVolatility.add(residuals[equation].sub(residuals[equation].getValues()).mult(variable(adjoints[output][equation], deterministic)));
			}
			result[output] = logVolatility.exp();
		}
		return new Result(result, residualNorms, conditionNumbers);
	}
	private static RandomVariable variable(final double[] values, final boolean deterministic) {
		return deterministic ? new Scalar(values[0]) : new RandomVariableFromDoubleArray(0, values);
	}
}

package net.finmath.marketdata2.calibration;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.apache.commons.math3.analysis.differentiation.DerivativeStructure;
import org.apache.commons.math3.linear.Array2DRowRealMatrix;
import org.apache.commons.math3.linear.ArrayRealVector;
import org.apache.commons.math3.linear.DecompositionSolver;
import org.apache.commons.math3.linear.LUDecomposition;
import org.apache.commons.math3.linear.RealMatrix;
import org.apache.commons.math3.linear.SingularValueDecomposition;

import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.stochastic.RandomVariable;

/**
 * Immutable, deterministic implicit sensitivity operator at a converged calibration.
 * For equations G(u,q)=0, maps quote directions to solver-coordinate directions by
 * G_u du = -G_q dq. The adjoint solves G_u^T lambda = a and returns -G_q^T lambda.
 * No optimizer iterations or initial guesses are differentiated. The retained state
 * consists only of numerical matrices and factorizations, never an AAD graph.
 *
 * <p>For least squares, supply the Jacobians of the actual stationarity equations,
 * including residual curvature, weights and regularization. A Gauss-Newton matrix
 * must be labelled APPROXIMATE. For p=T(u), both equations and downstream adjoints
 * must be differentiated in u. A stable constrained problem may supply the complete
 * KKT system, including multiplier coordinates; active-set selection is the caller's
 * responsibility. This operator does not establish active-set stability.</p>
 *
 * <p>Coordinate labels must contain economic identity and units, e.g.
 * EUR/OIS/5Y/decimal-rate. Derivatives are per labelled unit; conversion to bp
 * requires multiplying a decimal-rate derivative by 1E-4. Lists preserve ordering.
 * Singular, ill-conditioned and unconverged systems fail explicitly; no pseudoinverse
 * or implicit regularization is used. Dense factorizations are prepared once and
 * reusable concurrently for multiple right hand sides.</p>
 */
public final class CalibrationSensitivity {

	/** Provenance of the supplied system derivatives. */
	public enum DerivativeMethod {
		/** First derivatives of exact calibration equations computed with AAD. */
		AAD,
		/** Complete analytic derivatives of equations or stationarity conditions. */
		ANALYTIC,
		/** Full Hessian and mixed derivatives computed by second-order forward AD. */
		SECOND_ORDER_AD,
		/** Explicitly approximate derivatives, including Gauss-Newton or numerical ones. */
		APPROXIMATE
	}

	private final List<String> parameterCoordinates;
	private final List<String> quoteCoordinates;
	private final RealMatrix quoteJacobian;
	private final DecompositionSolver forwardSolver;
	private final DecompositionSolver adjointSolver;
	private final double conditionNumber;
	private final double residualNorm;
	private final DerivativeMethod derivativeMethod;

	/** A complete objective, including weights, targets, transformations and penalties. */
	@FunctionalInterface
	public interface ObjectiveFunction {
		/**
		 * Evaluate the same objective used to define the converged calibration.
		 * @param parameters Solver coordinates, followed through transformations in this function.
		 * @param quotes Quote coordinates including any quote-dependent priors or weights.
		 * @return Complete scalar objective; all economic arithmetic must use the supplied AD values.
		 */
		DerivativeStructure value(DerivativeStructure[] parameters, DerivativeStructure[] quotes);
	}

	/**
	 * Build exact stationarity Jacobians using a second-order AD objective provider.
	 * Unlike Gauss-Newton, this includes residual curvature and derivatives of weights
	 * and regularization. The objective callback is part of the calibration definition;
	 * it must describe the objective actually minimized. This method does not calibrate
	 * or infer an objective from optimizer iteration history. It checks stationarity,
	 * but does not certify a minimum or a stable constrained active set.
	 * @param parameterCoordinates Ordered solver-coordinate labels and units.
	 * @param quoteCoordinates Ordered quote labels and units.
	 * @param parameters Converged solver-coordinate values.
	 * @param quotes Current quote values.
	 * @param objective Complete differentiable objective provider.
	 * @param stationarityTolerance Euclidean stationarity norm threshold.
	 * @param maximumConditionNumber Maximum Hessian condition number.
	 * @return Snapshot operator with SECOND_ORDER_AD provenance and no retained objective graph.
	 */
	public static CalibrationSensitivity fromObjective(final List<String> parameterCoordinates, final List<String> quoteCoordinates,
			final double[] parameters, final double[] quotes, final ObjectiveFunction objective,
			final double stationarityTolerance, final double maximumConditionNumber) {
		validateVector(parameters,parameterCoordinates.size());
		validateVector(quotes,quoteCoordinates.size());
		final int n=parameters.length, m=quotes.length, dimension=n+m;
		final DerivativeStructure[] p=new DerivativeStructure[n], q=new DerivativeStructure[m];
		for(int i=0;i<n;i++) { p[i]=new DerivativeStructure(dimension,2,i,parameters[i]); }
		for(int j=0;j<m;j++) { q[j]=new DerivativeStructure(dimension,2,n+j,quotes[j]); }
		final DerivativeStructure phi=objective.value(p,q);
		if(phi.getFreeParameters()!=dimension || phi.getOrder()!=2 || !Double.isFinite(phi.getValue())) {
			throw new IllegalArgumentException("Objective must preserve the supplied second-order AD coordinates.");
		}
		final double[][] a=new double[n][n], b=new double[n][m];
		final double[] stationarity=new double[n];
		for(int i=0;i<n;i++) {
			final int[] order=new int[dimension]; order[i]=1;
			stationarity[i]=phi.getPartialDerivative(order);
			for(int j=0;j<dimension;j++) {
				order[j]++;
				final double partial=phi.getPartialDerivative(order);
				order[j]--;
				if(j<n) { a[i][j]=partial; } else { b[i][j-n]=partial; }
			}
		}
		return new CalibrationSensitivity(parameterCoordinates,quoteCoordinates,a,b,stationarity,
				stationarityTolerance,maximumConditionNumber,DerivativeMethod.SECOND_ORDER_AD);
	}

	/**
	 * Prepare an implicit operator from explicitly supplied system derivatives.
	 * @param parameterCoordinates Ordered solver-coordinate identities and units.
	 * @param quoteCoordinates Ordered quote identities and units.
	 * @param parameterJacobian Square Jacobian of equations with respect to solver coordinates.
	 * @param quoteJacobian Jacobian of the same equations with respect to quotes.
	 * @param residual Equations evaluated at the proposed converged solution.
	 * @param residualTolerance Maximum allowed Euclidean equation norm in declared equation units.
	 * @param maximumConditionNumber Maximum allowed spectral condition number.
	 * @param derivativeMethod Derivative provenance, explicitly supplied by the provider.
	 */
	public CalibrationSensitivity(final List<String> parameterCoordinates, final List<String> quoteCoordinates,
			final double[][] parameterJacobian, final double[][] quoteJacobian, final double[] residual,
			final double residualTolerance, final double maximumConditionNumber, final DerivativeMethod derivativeMethod) {
		this.parameterCoordinates = coordinates(parameterCoordinates);
		this.quoteCoordinates = coordinates(quoteCoordinates);
		if(derivativeMethod == null || !Double.isFinite(residualTolerance) || residualTolerance < 0
				|| !Double.isFinite(maximumConditionNumber) || maximumConditionNumber < 1) {
			throw new IllegalArgumentException("Invalid derivative method or diagnostic thresholds.");
		}
		this.derivativeMethod = derivativeMethod;
		final int dimension = parameterCoordinates.size();
		validateMatrix(parameterJacobian, dimension, dimension);
		validateMatrix(quoteJacobian, dimension, quoteCoordinates.size());
		validateVector(residual, dimension);
		double norm = 0;
		for(final double value : residual) {
			norm = Math.hypot(norm, value);
		}
		residualNorm = norm;
		if(residualNorm > residualTolerance) {
			throw new IllegalArgumentException("Calibration has not converged: equation norm " + residualNorm + " exceeds " + residualTolerance);
		}
		final RealMatrix system = new Array2DRowRealMatrix(parameterJacobian, true);
		conditionNumber = new SingularValueDecomposition(system).getConditionNumber();
		if(!Double.isFinite(conditionNumber) || conditionNumber > maximumConditionNumber) {
			throw new IllegalArgumentException("Singular or ill-conditioned calibration system: condition number " + conditionNumber);
		}
		// Scale the LU pivot threshold to the system; SVD above supplies the relative rank policy.
		final double pivotThreshold = Math.max(Double.MIN_VALUE, Math.ulp(system.getNorm()));
		forwardSolver = new LUDecomposition(system, pivotThreshold).getSolver();
		adjointSolver = new LUDecomposition(system.transpose(), pivotThreshold).getSolver();
		if(!forwardSolver.isNonSingular() || !adjointSolver.isNonSingular()) {
			throw new IllegalArgumentException("Numerically singular calibration system.");
		}
		this.quoteJacobian = new Array2DRowRealMatrix(quoteJacobian, true);
	}

	/**
	 * Extract exact-equation Jacobians from a fresh AAD evaluation at the solution.
	 * The boolean dependency mask has one row per equation and columns consisting of
	 * parameters followed by quotes. A true entry requires a graph derivative to be
	 * present (even if numerically zero). A false entry declares a structural zero;
	 * a nonzero derivative there is rejected. Missing required gradients never become zero.
	 * Deterministic extraction here is an explicit calibration boundary, not a valuation.
	 * @param parameterCoordinates Solver coordinate identities and units.
	 * @param quoteCoordinates Quote identities and units.
	 * @param parameters Independent solver-coordinate leaves, not transformed parameters.
	 * @param quotes Independent quote leaves.
	 * @param equations Actual equations including targets and quoted contractual inputs.
	 * @param dependencies Declared structural dependency mask.
	 * @param residualTolerance Maximum equation norm.
	 * @param maximumConditionNumber Maximum spectral condition number.
	 * @return Operator retaining no references to the input graph.
	 */
	public static CalibrationSensitivity fromAAD(final List<String> parameterCoordinates, final List<String> quoteCoordinates,
			final RandomVariableDifferentiable[] parameters, final RandomVariableDifferentiable[] quotes,
			final RandomVariable[] equations, final boolean[][] dependencies,
			final double residualTolerance, final double maximumConditionNumber) {
		final int n = parameters.length;
		final int m = quotes.length;
		if(equations.length != n || parameterCoordinates.size() != n || quoteCoordinates.size() != m || dependencies.length != n) {
			throw new IllegalArgumentException("Inconsistent calibration dimensions.");
		}
		final RandomVariableDifferentiable[] inputs = new RandomVariableDifferentiable[n+m];
		System.arraycopy(parameters, 0, inputs, 0, n);
		System.arraycopy(quotes, 0, inputs, n, m);
		final HashSet<Long> inputIDs = new HashSet<>();
		for(final RandomVariableDifferentiable input : inputs) {
			scalar(input);
			if(!inputIDs.add(input.getID())) {
				throw new IllegalArgumentException("Calibration coordinates must have distinct input identities.");
			}
		}
		final double[][] a = new double[n][n];
		final double[][] b = new double[n][m];
		final double[] residual = new double[n];
		for(int i=0; i<n; i++) {
			if(dependencies[i].length != n+m) {
				throw new IllegalArgumentException("Invalid dependency mask dimensions.");
			}
			residual[i] = scalar(equations[i]);
			final Map<Long, RandomVariable> gradient = equations[i] instanceof RandomVariableDifferentiable
					? ((RandomVariableDifferentiable)equations[i]).getGradient() : Collections.emptyMap();
			for(int j=0; j<n+m; j++) {
				final RandomVariable derivative = gradient.get(inputs[j].getID());
				if(derivative == null && dependencies[i][j]) {
					throw new IllegalArgumentException("Missing required AAD derivative: equation " + i + ", coordinate " + j);
				}
				final double value = derivative == null ? 0 : scalar(derivative);
				if(!dependencies[i][j] && value != 0) {
					throw new IllegalArgumentException("Nonzero derivative at a declared structural zero.");
				}
				if(j<n) { a[i][j] = value; } else { b[i][j-n] = value; }
			}
		}
		return new CalibrationSensitivity(parameterCoordinates, quoteCoordinates, a, b, residual,
				residualTolerance, maximumConditionNumber, DerivativeMethod.AAD);
	}

	/** @param quoteDirection Quote direction in labelled units. @return Solver-coordinate direction. */
	public double[] apply(final double[] quoteDirection) {
		validateVector(quoteDirection, quoteCoordinates.size());
		return finiteResult(forwardSolver.solve(quoteJacobian.operate(new ArrayRealVector(quoteDirection)).mapMultiply(-1)).toArray());
	}

	/** @param parameterAdjoint Downstream adjoint in solver coordinates. @return Indirect quote adjoint. */
	public double[] applyAdjoint(final double[] parameterAdjoint) {
		validateVector(parameterAdjoint, parameterCoordinates.size());
		return finiteResult(quoteJacobian.preMultiply(adjointSolver.solve(new ArrayRealVector(parameterAdjoint))).mapMultiply(-1).toArray());
	}

	/**
	 * Add the direct quote dependence of a downstream value to the implicit part.
	 * @param parameterAdjoint Partial derivative in solver coordinates, holding quotes fixed.
	 * @param directQuoteAdjoint Partial derivative in quote coordinates, holding solver coordinates fixed.
	 * @return Total market quote sensitivity.
	 */
	public double[] totalQuoteSensitivity(final double[] parameterAdjoint, final double[] directQuoteAdjoint) {
		validateVector(directQuoteAdjoint, quoteCoordinates.size());
		final double[] result = applyAdjoint(parameterAdjoint);
		for(int i=0; i<result.length; i++) { result[i] += directQuoteAdjoint[i]; }
		return finiteResult(result);
	}

	/** @param quoteDirections Columns are quote directions. @return Columns of solver-coordinate directions. */
	public double[][] applyBatch(final double[][] quoteDirections) {
		if(quoteDirections.length == 0 || quoteDirections[0].length == 0) {
			throw new IllegalArgumentException("Empty batch.");
		}
		validateMatrix(quoteDirections, quoteCoordinates.size(), quoteDirections[0].length);
		return finiteResult(forwardSolver.solve(quoteJacobian.multiply(new Array2DRowRealMatrix(quoteDirections, true)).scalarMultiply(-1)).getData());
	}

	/** @return Dense du/dq in solver coordinates for diagnostics and small problems, materialized on demand. */
	public double[][] getJacobian() { return finiteResult(forwardSolver.solve(quoteJacobian.scalarMultiply(-1)).getData()); }
	/** @return Ordered parameter labels. */
	public List<String> getParameterCoordinates() { return parameterCoordinates; }
	/** @return Ordered quote labels. */
	public List<String> getQuoteCoordinates() { return quoteCoordinates; }
	/** @return Spectral condition number of the supplied system Jacobian. */
	public double getConditionNumber() { return conditionNumber; }
	/** @return Euclidean norm of the equations at preparation. */
	public double getResidualNorm() { return residualNorm; }
	/** @return Exact or approximate derivative provenance. */
	public DerivativeMethod getDerivativeMethod() { return derivativeMethod; }

	private static double[] finiteResult(final double[] result) {
		for(final double value : result) { if(!Double.isFinite(value)) { throw new ArithmeticException("Nonfinite implicit sensitivity; rescale the calibration coordinates."); } }
		return result;
	}
	private static double[][] finiteResult(final double[][] result) {
		for(final double[] row : result) { finiteResult(row); }
		return result;
	}

	private static List<String> coordinates(final List<String> coordinates) {
		if(coordinates == null || coordinates.isEmpty() || new HashSet<>(coordinates).size() != coordinates.size()) {
			throw new IllegalArgumentException("Coordinates must be nonempty and unique.");
		}
		for(final String coordinate : coordinates) {
			if(coordinate == null || coordinate.trim().isEmpty()) { throw new IllegalArgumentException("Empty coordinate label."); }
		}
		return Collections.unmodifiableList(Arrays.asList(coordinates.toArray(new String[0])));
	}

	private static double scalar(final RandomVariable value) {
		if(value == null || !value.isDeterministic()) {
			throw new IllegalArgumentException("Implicit quote sensitivity requires deterministic inputs and equations.");
		}
		final double result = value.doubleValue();
		if(!Double.isFinite(result)) { throw new IllegalArgumentException("Nonfinite calibration value or derivative."); }
		return result;
	}

	private static void validateMatrix(final double[][] matrix, final int rows, final int columns) {
		if(matrix == null || matrix.length != rows) { throw new IllegalArgumentException("Invalid matrix dimension."); }
		for(final double[] row : matrix) { validateVector(row, columns); }
	}

	private static void validateVector(final double[] vector, final int length) {
		if(vector == null || vector.length != length) { throw new IllegalArgumentException("Invalid vector dimension."); }
		for(final double value : vector) {
			if(!Double.isFinite(value)) { throw new IllegalArgumentException("Nonfinite vector entry."); }
		}
	}
}

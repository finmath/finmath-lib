package net.finmath.marketdata.model.curves.locallinearregression;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;
import java.util.Arrays;

import org.apache.commons.math3.distribution.AbstractRealDistribution;
import org.apache.commons.math3.distribution.CauchyDistribution;
import org.apache.commons.math3.distribution.LaplaceDistribution;
import org.apache.commons.math3.distribution.NormalDistribution;
import org.apache.commons.math3.linear.Array2DRowRealMatrix;
import org.apache.commons.math3.linear.LUDecomposition;

import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Local linear regression with the discrete normal, Laplace or Cauchy kernel.
 * The dependent observations are RVs and retain selected first-order and pathwise
 * dependencies. Independent abscissae, partition geometry, kernel and bandwidth
 * are passive specifications. Fits are independent per path, never averages.
 *
 * <p>The normal matrix depends only on passive specifications. A pivoted LU
 * factorization is applied by triangular RV solves to the active right-hand
 * side, giving the exact derivative of this linear estimator. Singular systems
 * fail explicitly without a pseudoinverse or implicit regularization. The
 * cached curve and its graph belong only to this estimator instance.
 */
public class CurveEstimation {
	/** Available passive kernel shapes. */
	public enum Distribution { NORMAL, LAPLACE, CAUCHY }

	private final LocalDate referenceDate;
	private final double bandwidth;
	private final double[] independentValues;
	private final RandomVariable[] dependentValues;
	private final Partition partition;
	private final AbstractRealDistribution kernel;
	private Curve regressionCurve;

	/**
	 * Creates a local linear estimator with the specified kernel.
	 * @param referenceDate Reference date of the resulting curve.
	 * @param bandwidth Strictly positive passive bandwidth.
	 * @param independentValues Passive observation abscissae.
	 * @param dependentValues Active or passive dependent observations.
	 * @param partitionValues Passive partition points.
	 * @param weight Relative interval reference-point location.
	 * @param distribution Kernel shape.
	 */
	public CurveEstimation(final LocalDate referenceDate, final double bandwidth, final double[] independentValues,
			final RandomVariable[] dependentValues, final double[] partitionValues, final double weight, final Distribution distribution) {
		if(!(bandwidth>0) || !Double.isFinite(bandwidth) || independentValues.length == 0 || independentValues.length != dependentValues.length) {
			throw new IllegalArgumentException("Regression requires a positive finite bandwidth and equally sized nonempty observation arrays.");
		}
		this.referenceDate = referenceDate;
		this.bandwidth = bandwidth;
		this.independentValues = independentValues.clone();
		this.dependentValues = dependentValues.clone();
		partition = new Partition(partitionValues, weight);
		switch(distribution) {
		case NORMAL:
			kernel = new NormalDistribution();
			break;
		case LAPLACE:
			kernel = new LaplaceDistribution(0, 1);
			break;
		case CAUCHY:
			kernel = new CauchyDistribution();
			break;
		default:
			throw new IllegalArgumentException("Unsupported kernel " + distribution);
		}
	}

	/**
	 * Creates an estimator with a normal kernel.
	 * @param referenceDate Reference date of the resulting curve.
	 * @param bandwidth Strictly positive passive bandwidth.
	 * @param independentValues Passive observation abscissae.
	 * @param dependentValues Active or passive dependent observations.
	 * @param partitionValues Passive partition points.
	 * @param weight Relative interval reference-point location.
	 */
	public CurveEstimation(final LocalDate referenceDate, final double bandwidth, final double[] independentValues,
			final RandomVariable[] dependentValues, final double[] partitionValues, final double weight) {
		this(referenceDate, bandwidth, independentValues, dependentValues, partitionValues, weight, Distribution.NORMAL);
	}

	/**
	 * Returns the fitted piecewise linear curve, retaining observation dependencies.
	 * @return The instance-local fitted curve.
	 * @throws IllegalArgumentException If the unregularized normal system is singular.
	 */
	public synchronized Curve getRegressionCurve() {
		if(regressionCurve != null) {
			return regressionCurve;
		}
		final int n = partition.getLength();
		final double[][] matrix = new double[n][n];
		final RandomVariable[] rhs = new RandomVariable[n];
		Arrays.fill(rhs, new Scalar(0.0));
		// Each interval supplies a local affine predictor, expressed in cumulative slopes.
		for(int observation=0; observation<independentValues.length; observation++) {
			final double x = independentValues[observation];
			if(!Double.isFinite(x)) {
				throw new IllegalArgumentException("Observation abscissae must be finite.");
			}
			for(int interval=0; interval<n-1; interval++) {
				final double kernelWeight = kernel.density((partition.getIntervalReferencePoint(interval)-x)/bandwidth);
				final double[] basis = new double[n];
				basis[0] = 1;
				for(int j=1; j<=interval; j++) {
					basis[j] = partition.getIntervalLength(j-1);
				}
				basis[interval+1] = x-partition.getPoint(interval);
				for(int row=0; row<n; row++) {
					rhs[row] = rhs[row].add(dependentValues[observation].mult(kernelWeight*basis[row]));
					for(int column=0; column<n; column++) {
						matrix[row][column] += kernelWeight*basis[row]*basis[column];
					}
				}
			}
		}
		final LUDecomposition decomposition = new LUDecomposition(new Array2DRowRealMatrix(matrix, false));
		if(!decomposition.getSolver().isNonSingular()) {
			throw new IllegalArgumentException("Local regression normal matrix is singular; specify a determined partition and observations.");
		}
		final int[] permutation = decomposition.getPivot();
		final double[][] lower = decomposition.getL().getData();
		final double[][] upper = decomposition.getU().getData();
		final RandomVariable[] coefficients = new RandomVariable[n];
		for(int i=0; i<n; i++) {
			coefficients[i] = rhs[permutation[i]];
			for(int j=0; j<i; j++) {
				coefficients[i] = coefficients[i].sub(coefficients[j].mult(lower[i][j]));
			}
		}
		for(int i=n-1; i>=0; i--) {
			for(int j=i+1; j<n; j++) {
				coefficients[i] = coefficients[i].sub(coefficients[j].mult(upper[i][j]));
			}
			coefficients[i] = coefficients[i].div(upper[i][i]);
		}
		final RandomVariable[] curvePoints = new RandomVariable[n];
		curvePoints[0] = coefficients[0];
		for(int i=1; i<n; i++) {
			curvePoints[i] = curvePoints[i-1].add(coefficients[i].mult(partition.getIntervalLength(i-1)));
		}
		regressionCurve = new CurveInterpolation("RegressionCurve", referenceDate, CurveInterpolation.InterpolationMethod.LINEAR,
				CurveInterpolation.ExtrapolationMethod.CONSTANT, CurveInterpolation.InterpolationEntity.VALUE, partition.getPoints(), curvePoints);
		return regressionCurve;
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public CurveEstimation(final LocalDate referenceDate, final double bandwidth, final double[] independentValues, final double[] dependentValues, final double[] partitionValues, final double weight, final Distribution distribution) { this(referenceDate, bandwidth, independentValues, ScalarAdapter.toRandomVariableArray(dependentValues), partitionValues, weight, distribution); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public CurveEstimation(final LocalDate referenceDate, final double bandwidth, final double[] independentValues, final double[] dependentValues, final double[] partitionValues, final double weight) { this(referenceDate, bandwidth, independentValues, ScalarAdapter.toRandomVariableArray(dependentValues), partitionValues, weight); }
}

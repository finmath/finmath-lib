package net.finmath.marketdata.calibration;

import static org.junit.Assert.*;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity.DerivativeMethod;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

public class CalibrationSensitivityTest {

	private static final java.util.List<String> P = Collections.singletonList("curve/1Y/discount-factor");
	private static final java.util.List<String> Q = Collections.singletonList("deposit/1Y/decimal-rate");

	@Test
	public void zeroPvCouponAndDirectQuoteDependence() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final double quote = 0.04;
		final double discount = 1/(1+quote);
		final RandomVariableDifferentiable p = factory.createRandomVariable(discount);
		final RandomVariableDifferentiable q = factory.createRandomVariable(quote);
		// Zero-PV deposit: G_q is p, not -1.
		final CalibrationSensitivity sensitivity = CalibrationSensitivity.fromAAD(P, Q,
				new RandomVariableDifferentiable[] { p }, new RandomVariableDifferentiable[] { q },
				new RandomVariable[] { p.mult(q.add(1)).sub(1) }, new boolean[][] {{true, true}}, 1E-14, 1E8);
		assertEquals(DerivativeMethod.AAD, sensitivity.getDerivativeMethod());
		assertEquals(-discount*discount, sensitivity.apply(new double[] {1})[0], 1E-14);
		// V = p^2 + 3q; the second term is direct quote dependence.
		final double derivative = sensitivity.totalQuoteSensitivity(new double[] {2*discount}, new double[] {3})[0];
		for(final double h : new double[] {1E-3, 1E-4, 1E-5}) {
			final double up = 1/(1+quote+h), down = 1/(1+quote-h);
			final double bumpRecalibrate = (up*up + 3*(quote+h) - down*down - 3*(quote-h))/(2*h);
			assertEquals(bumpRecalibrate, derivative, 4*h*h + 1E-10);
		}
	}

	@Test
	public void transformedCoordinatesAndNonzeroTarget() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable u = factory.createRandomVariable(Math.log(0.8));
		final RandomVariableDifferentiable q = factory.createRandomVariable(0.3);
		final CalibrationSensitivity sensitivity = CalibrationSensitivity.fromAAD(
				Collections.singletonList("curve/log-discount-factor"), Q,
				new RandomVariableDifferentiable[] {u}, new RandomVariableDifferentiable[] {q},
				new RandomVariable[] {u.exp().sub(q).sub(0.5)}, new boolean[][] {{true,true}}, 1E-14, 1E8);
		assertEquals(1/0.8, sensitivity.apply(new double[] {1})[0], 1E-14);
		// Downstream V=exp(u), hence V_u=exp(u), not 1.
		assertEquals(1, sensitivity.applyAdjoint(new double[] {0.8})[0], 1E-14);
	}

	@Test
	public void forwardAdjointBatchAndRandomDirection() {
		final CalibrationSensitivity sensitivity = new CalibrationSensitivity(Arrays.asList("a/unit", "b/unit"),
				Arrays.asList("q1/unit", "q2/unit", "q3/unit"), new double[][] {{2,1},{-1,3}},
				new double[][] {{-1,2,0},{3,0,-2}}, new double[] {0,0}, 1E-14, 1E8, DerivativeMethod.ANALYTIC);
		final double[] direction = {0.3,-0.2,0.7};
		final double[] adjoint = {1.2,-0.8};
		assertEquals(dot(adjoint, sensitivity.apply(direction)), dot(sensitivity.applyAdjoint(adjoint), direction), 1E-14);
		final double[][] batch = sensitivity.applyBatch(new double[][] {{0.3,1},{-0.2,0},{0.7,0}});
		assertEquals(sensitivity.apply(direction)[0], batch[0][0], 1E-14);
		assertEquals(sensitivity.getJacobian()[1][0], batch[1][1], 1E-14);
		final double[] base = {0.02,0.03,0.04};
		final double[] parameter = solveLinear(base);
		final double[] valueParameterAdjoint = {2*parameter[0], 3};
		for(final double h : new double[] {1E-3,1E-4,1E-5}) {
			final double[] up = base.clone(), down = base.clone();
			for(int i=0; i<3; i++) { up[i] += h*direction[i]; down[i] -= h*direction[i]; }
			assertEquals((linearValue(up)-linearValue(down))/(2*h), dot(sensitivity.applyAdjoint(valueParameterAdjoint), direction), 1E-10);
		}
	}

	@Test
	public void nonlinearWeightedRegularizedOptimalityWithQuoteDependentWeightAndPrior() {
		// Phi=.5*(p^2-q)^2 + .5*w(q)*(p-2)^2 + .5*rho*(p-q)^2.
		// Deliberately nonzero residuals; complete analytic stationarity derivatives.
		final double q = 0.7;
		final double p = fitWeighted(q);
		final double rho = 0.3, w = 1+q*q;
		final double f = 2*p*(p*p-q)+w*(p-2)+rho*(p-q);
		final double fp = 6*p*p-2*q+w+rho;
		final double fq = -2*p+2*q*(p-2)-rho;
		final CalibrationSensitivity sensitivity = new CalibrationSensitivity(P, Q,
				new double[][] {{fp}}, new double[][] {{fq}}, new double[] {f}, 1E-12, 1E8, DerivativeMethod.ANALYTIC);
		assertTrue(Math.abs(p*p-q) > 0.1);
		final double exact = sensitivity.applyAdjoint(new double[] {2*p})[0];
		final CalibrationSensitivity ad = CalibrationSensitivity.fromObjective(P,Q,new double[] {p},new double[] {q},
				(u,z) -> u[0].pow(2).subtract(z[0]).pow(2).multiply(0.5)
				.add(z[0].pow(2).add(1).multiply(u[0].subtract(2).pow(2)).multiply(0.5))
				.add(u[0].subtract(z[0]).pow(2).multiply(0.15)),1E-12,1E8);
		assertEquals(DerivativeMethod.SECOND_ORDER_AD,ad.getDerivativeMethod());
		assertEquals(exact,ad.applyAdjoint(new double[] {2*p})[0],1E-14);

		for(final double h : new double[] {1E-3,1E-4,1E-5}) {
			final double up = fitWeighted(q+h), down = fitWeighted(q-h);
			assertEquals((up*up-down*down)/(2*h), exact, 2*h*h+1E-9);
		}
		final double gaussNewton = -2*p*fq/(4*p*p+w+rho);
		assertTrue(Math.abs(exact-gaussNewton) > 0.01);
	}

	@Test
	public void weightedObjectiveInTransformedCoordinatesAndConcurrentMappings() {
		final double q=.7,p=fitWeighted(q);
		final CalibrationSensitivity operator=CalibrationSensitivity.fromObjective(Collections.singletonList("log-parameter/unit"),Q,
				new double[] {Math.log(p)},new double[] {q},(u,z)-> {
					final org.apache.commons.math3.analysis.differentiation.DerivativeStructure x=u[0].exp();
					return x.pow(2).subtract(z[0]).pow(2).multiply(.5)
							.add(z[0].pow(2).add(1).multiply(x.subtract(2).pow(2)).multiply(.5))
							.add(x.subtract(z[0]).pow(2).multiply(.15));
				},1E-12,1E8);
		// V=p^2, with V_u=2*p^2 under p=exp(u).
		final double derivative=operator.applyAdjoint(new double[] {2*p*p})[0];
		for(final double step:new double[] {1E-3,1E-4,1E-5}) {
			final double up=fitWeighted(q+step),down=fitWeighted(q-step);
			assertEquals((up*up-down*down)/(2*step),derivative,2*step*step+1E-9);
		}
		java.util.stream.IntStream.range(0,100).parallel().forEach(i->{
			assertEquals(derivative,operator.applyAdjoint(new double[] {2*p*p})[0],0);
			assertEquals(derivative,2*p*p*operator.apply(new double[] {1})[0],1E-14);
		});
	}
	@Test
	public void rejectsMissingGradientsAndStochasticExtraction() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable p = factory.createRandomVariable(0.7), q = factory.createRandomVariable(0.7);
		assertThrows(IllegalArgumentException.class, () -> CalibrationSensitivity.fromAAD(P,Q,
				new RandomVariableDifferentiable[] {p}, new RandomVariableDifferentiable[] {q},
				new RandomVariable[] {p.sub(q.doubleValue())}, new boolean[][] {{true,true}}, 1E-14, 1E8));
		assertThrows(IllegalArgumentException.class, () -> CalibrationSensitivity.fromAAD(P,Q,
				new RandomVariableDifferentiable[] {p}, new RandomVariableDifferentiable[] {q},
				new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {0,0})}, new boolean[][] {{true,true}}, 1E-14, 1E8));
	}

	@Test
	public void diagnosticsAndDefensiveOwnership() {
		final double[][] a = {{2}}, b = {{-1}};
		final CalibrationSensitivity sensitivity = new CalibrationSensitivity(P,Q,a,b,new double[] {0},1E-12,1E8,DerivativeMethod.ANALYTIC);
		a[0][0] = 100; b[0][0] = 100;
		assertEquals(0.5,sensitivity.apply(new double[] {1})[0],0);
		assertEquals(0.00005,sensitivity.apply(new double[] {1E-4})[0],0);
		assertThrows(IllegalArgumentException.class, () -> new CalibrationSensitivity(P,Q,new double[][] {{1}},new double[][] {{1}},new double[] {.01},1E-6,1E8,DerivativeMethod.AAD));
		assertThrows(IllegalArgumentException.class, () -> new CalibrationSensitivity(P,Q,new double[][] {{0}},new double[][] {{1}},new double[] {0},1E-6,1E8,DerivativeMethod.AAD));
		assertThrows(IllegalArgumentException.class, () -> new CalibrationSensitivity(Arrays.asList("a","b"),Q,new double[][] {{1,0},{0,1E-12}},new double[][] {{1},{1}},new double[] {0,0},1E-6,1E8,DerivativeMethod.ANALYTIC));
		assertThrows(UnsupportedOperationException.class, () -> sensitivity.getQuoteCoordinates().set(0,"changed"));
	}

	private static double fitWeighted(final double quote) {
		double p = 1.2;
		for(int iteration=0; iteration<30; iteration++) {
			final double w = 1+quote*quote;
			final double f = 2*p*(p*p-quote)+w*(p-2)+0.3*(p-quote);
			p -= f/(6*p*p-2*quote+w+0.3);
		}
		return p;
	}

	private static double[] solveLinear(final double[] q) {
		// Exact independent elimination of 2p0+p1=q0-2q1; -p0+3p1=-3q0+2q2.
		return new double[] {(6*q[0]-6*q[1]-2*q[2])/7, (-5*q[0]-2*q[1]+4*q[2])/7};
	}
	private static double linearValue(final double[] q) { final double[] p=solveLinear(q); return p[0]*p[0]+3*p[1]; }
	private static double dot(final double[] a, final double[] b) { double sum=0; for(int i=0;i<a.length;i++) { sum+=a[i]*b[i]; } return sum; }
}

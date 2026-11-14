package net.finmath.marketdata2.interpolation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata2.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.marketdata2.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.RandomVariableFromFloatArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Coordinates are economic inputs for volatility smiles, unlike passive dates. */
public class RandomVariableGridInterpolationAADTest {
	private static final double[] X = {0, .6, 1.7, 2.4, 3.6, 5};
	private static final double[] Y = {1, 1.4, 2.5, 3.4, 5.2, 6.6};

	@Test
	public void everyModeAndExtrapolationRetainsMovingKnotDerivatives() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final RandomVariable[] knots = active(factory,X), ordinates = active(factory,Y);
				final RationalFunctionInterpolation interpolation = new RationalFunctionInterpolation(knots,ordinates,method,extrapolation);
				for(final double x : new double[] {-.2,.2,1.2,2.1,4.1,5.3}) {
					final RandomVariableDifferentiable value = (RandomVariableDifferentiable)interpolation.getValue(x);
					assertEquals(reference(X,Y,method,extrapolation,x),value.doubleValue(),2E-12,method+" "+extrapolation);
					final Map<Long,RandomVariable> gradient = value.getGradient();
					for(int i=0; i<X.length; i++) {
						for(final double h : new double[] {1E-4,1E-5,1E-6}) {
							final double[] up = X.clone(), down = X.clone();
							up[i] += h;
							down[i] -= h;
							final double finiteDifference = (reference(up,Y,method,extrapolation,x)-reference(down,Y,method,extrapolation,x))/(2*h);
							final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)knots[i]).getID());
							if(Math.abs(finiteDifference)>1E-10) { assertNotNull(derivative,"Required knot derivative absent: "+method+" "+extrapolation+" node "+i); }
							if(derivative != null) { assertEquals(finiteDifference,derivative.doubleValue(),3E-6,method+" "+extrapolation+" node "+i+" at "+x); }
						}
					}
				}
			}
		}
	}

	@Test
	public void linearGeometryHasIndependentPartialsAndTranslationSymmetry() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable[] knots = active(factory,new double[] {.01,.03}), ordinates = active(factory,new double[] {.3,.2});
		final RandomVariableDifferentiable query = (RandomVariableDifferentiable)factory.createRandomVariable(.02);
		final Map<Long,RandomVariable> gradient = ((RandomVariableDifferentiable)new RationalFunctionInterpolation(knots,ordinates).getValue(query)).getGradient();
		assertDerivative(gradient,knots[0],2.5,1E-13);
		assertDerivative(gradient,knots[1],2.5,1E-13);
		assertDerivative(gradient,ordinates[0],.5,1E-13);
		assertDerivative(gradient,ordinates[1],.5,1E-13);
		assertDerivative(gradient,query,-5,1E-13);
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			if(method.name().startsWith("PIECEWISE")) { continue; }
			final RandomVariable[] moving = active(factory,X);
			final RandomVariableDifferentiable x = (RandomVariableDifferentiable)factory.createRandomVariable(2.1);
			final Map<Long,RandomVariable> partials = ((RandomVariableDifferentiable)new RationalFunctionInterpolation(moving,passive(Y),method,ExtrapolationMethod.DEFAULT).getValue(x)).getGradient();
			double translation = required(partials,x).doubleValue();
			for(final RandomVariable knot : moving) { translation += required(partials,knot).doubleValue(); }
			assertEquals(0,translation,3E-13,"A common translation must leave "+method+" unchanged.");
		}
	}

	@Test
	public void pathwiseKnotGeometryAndDegenerateLimiterBranches() {
		final double[][] knotsByPath = {X, {-.1,.5,1.9,2.7,3.7,5.5}, {.1,.7,1.8,2.6,3.8,5.2}};
		final double[][] valuesByPath = {Y, {1,1.7,1.3,2,2,1.5}, {2,2,2,2,2,2}};
		final double[] queries = {2.1,4.1,-.2};
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final RandomVariable[] knots = new RandomVariable[X.length], ordinates = new RandomVariable[X.length];
				for(int i=0; i<X.length; i++) {
					knots[i] = factory.createRandomVariable(0,new double[] {knotsByPath[0][i],knotsByPath[1][i],knotsByPath[2][i]});
					ordinates[i] = factory.createRandomVariable(0,new double[] {valuesByPath[0][i],valuesByPath[1][i],valuesByPath[2][i]});
				}
				final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new RationalFunctionInterpolation(knots,ordinates,method,extrapolation).getValue(new RandomVariableFromDoubleArray(0,queries));
				final Map<Long,RandomVariable> gradient = value.getGradient();
				for(int path=0; path<queries.length; path++) {
					assertEquals(reference(knotsByPath[path],valuesByPath[path],method,extrapolation,queries[path]),value.get(path),3E-12);
					for(int i=0; i<X.length; i++) {
						final double[] up = knotsByPath[path].clone(), down = knotsByPath[path].clone();
						up[i] += 1E-6;
						down[i] -= 1E-6;
						final double finiteDifference = (reference(up,valuesByPath[path],method,extrapolation,queries[path])-reference(down,valuesByPath[path],method,extrapolation,queries[path]))/2E-6;
						final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)knots[i]).getID());
						if(Math.abs(finiteDifference)>1E-10) { assertNotNull(derivative,"Required pathwise knot derivative absent."); }
						if(derivative != null) { assertEquals(finiteDifference,derivative.get(path),2E-7,method+" "+extrapolation+" path "+path+" knot "+i); }
					}
				}
				for(final RandomVariable derivative : gradient.values()) { assertTrue(Double.isFinite(derivative.getMin()) && Double.isFinite(derivative.getMax()),"Limiter branch adjoints must be finite."); }
			}
		}
	}

	@Test
	public void knotConventionsAndSmallGrids() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable[] knots = active(factory,new double[] {0,1,2}), ordinates = active(factory,new double[] {0,1,3});
		final RandomVariableDifferentiable independentQuery = (RandomVariableDifferentiable)factory.createRandomVariable(1);
		final RationalFunctionInterpolation linear = new RationalFunctionInterpolation(knots,ordinates);
		assertDerivative(((RandomVariableDifferentiable)linear.getValue(independentQuery)).getGradient(),independentQuery,2,0);
		final Map<Long,RandomVariable> movingNode = ((RandomVariableDifferentiable)linear.getValue(knots[1])).getGradient();
		assertDerivative(movingNode,knots[1],0,0);
		assertDerivative(movingNode,ordinates[1],1,0);
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			final RationalFunctionInterpolation interpolation = new RationalFunctionInterpolation(knots,ordinates,method,ExtrapolationMethod.CONSTANT);
			assertEquals(1,interpolation.getValue(knots[1]).doubleValue(),1E-14);
			if(method.name().startsWith("PIECEWISE")) {
				final Map<Long,RandomVariable> partials = ((RandomVariableDifferentiable)interpolation.getValue(independentQuery)).getGradient();
				assertDerivative(partials,ordinates[1],1,0);
				assertTrue(!partials.containsKey(independentQuery.getID()) || partials.get(independentQuery.getID()).doubleValue() == 0);
			}
			for(final int size : new int[] {1,2,3}) {
				final double[] smallX = new double[size], smallY = new double[size];
				System.arraycopy(X,0,smallX,0,size);
				System.arraycopy(Y,0,smallY,0,size);
				final RationalFunctionInterpolation small = new RationalFunctionInterpolation(passive(smallX),passive(smallY),method,ExtrapolationMethod.DEFAULT);
				for(final double x : new double[] {-.2,.2,.9,2}) { assertEquals(reference(smallX,smallY,method,ExtrapolationMethod.DEFAULT,x),small.getValue(x).doubleValue(),1E-13); }
			}
		}
	}

	@Test
	public void domainDiagnosticsAndDefensiveInputArrays() {
		final RandomVariable[] knots = passive(new double[] {0,1}), ordinates = passive(new double[] {2,3});
		final RationalFunctionInterpolation snapshot = new RationalFunctionInterpolation(knots,ordinates);
		knots[1] = new RandomVariableFromDoubleArray(2);
		ordinates[1] = new RandomVariableFromDoubleArray(100);
		assertEquals(2.5,snapshot.getValue(.5).doubleValue(),0);
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation(passive(new double[] {1,1}),passive(new double[] {1,2})));
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation(new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {0,2}),new RandomVariableFromDoubleArray(1)},passive(new double[] {1,2})));
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation(new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {0}),new RandomVariableFromDoubleArray(0,new double[] {1,2})},passive(new double[] {1,2})));
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation(passive(new double[] {0,Double.NaN}),passive(new double[] {1,2})));
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation((RandomVariable[])null,passive(new double[] {1,2})));
		final RationalFunctionInterpolation scenarios = new RationalFunctionInterpolation(new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {0,.1}),new RandomVariableFromDoubleArray(1)},passive(new double[] {1,2}));
		assertThrows(IllegalArgumentException.class, () -> scenarios.getValue(new RandomVariableFromDoubleArray(0,new double[] {0,1,2})));
		assertThrows(IllegalArgumentException.class, () -> scenarios.getValue(new RandomVariableFromDoubleArray(Double.POSITIVE_INFINITY)));
	}

	@Test
	public void passiveConstantsPreserveTheSelectedFloatBackend() {
		final RandomVariable[] nodes = new RandomVariable[X.length], ordinates = new RandomVariable[Y.length];
		for(int i=0; i<X.length; i++) {
			nodes[i] = new RandomVariableFromFloatArray(X[i]);
			ordinates[i] = new RandomVariableFromFloatArray(Y[i]);
		}
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			final RationalFunctionInterpolation variableGrid = new RationalFunctionInterpolation(nodes,ordinates,method,ExtrapolationMethod.LINEAR);
			final RationalFunctionInterpolation passiveGrid = new RationalFunctionInterpolation(X,ordinates,method,ExtrapolationMethod.LINEAR);
			for(final double x : new double[] {-.2,2.1,5.3}) {
				for(final RandomVariable value : new RandomVariable[] {variableGrid.getValue(x),variableGrid.getValue(new RandomVariableFromFloatArray(x)),passiveGrid.getValue(x),passiveGrid.getValue(new RandomVariableFromFloatArray(x))}) {
					assertTrue(value instanceof RandomVariableFromFloatArray,"Passive constants must not replace the selected FloatArray backend: "+method);
					assertFalseDifferentiable(value);
					assertEquals(reference(X,Y,method,ExtrapolationMethod.LINEAR,x),value.doubleValue(),1E-12);
				}
			}
			final double[] queries = {.2,2.1,4.1};
			final RandomVariable pathwise = variableGrid.getValue(new RandomVariableFromFloatArray(0,queries));
			assertTrue(pathwise instanceof RandomVariableFromFloatArray,"Pathwise dispatch must retain FloatArray.");
			assertFalseDifferentiable(pathwise);
			for(int path=0; path<queries.length; path++) { assertEquals(reference(X,Y,method,ExtrapolationMethod.LINEAR,queries[path]),pathwise.get(path),3E-5); }
		}
	}

	private static void assertFalseDifferentiable(final RandomVariable value) {
		assertTrue(!(value instanceof RandomVariableDifferentiable),"Passive valuation must create no AAD graph.");
	}

	private static RandomVariable[] passive(final double[] numbers) {
		final RandomVariable[] result = new RandomVariable[numbers.length];
		for(int i=0; i<numbers.length; i++) { result[i] = new RandomVariableFromDoubleArray(numbers[i]); }
		return result;
	}
	private static RandomVariable[] active(final RandomVariableDifferentiableAADFactory factory, final double[] numbers) {
		final RandomVariable[] result = new RandomVariable[numbers.length];
		for(int i=0; i<numbers.length; i++) { result[i] = factory.createRandomVariable(numbers[i]); }
		return result;
	}
	private static double reference(final double[] knots, final double[] ordinates, final InterpolationMethod method, final ExtrapolationMethod extrapolation, final double x) {
		return new RationalFunctionInterpolation(knots,passive(ordinates),method,extrapolation).getValue(x).doubleValue();
	}
	private static RandomVariable required(final Map<Long,RandomVariable> gradient, final RandomVariable input) {
		final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)input).getID());
		assertNotNull(derivative,"Required active-coordinate derivative absent.");
		return derivative;
	}
	private static void assertDerivative(final Map<Long,RandomVariable> gradient, final RandomVariable input, final double expected, final double tolerance) {
		assertEquals(expected,required(gradient,input).doubleValue(),tolerance);
	}
}

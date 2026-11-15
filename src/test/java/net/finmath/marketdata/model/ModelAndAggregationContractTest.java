package net.finmath.marketdata.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.calibration.ParameterAggregation;
import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.marketdata.calibration.ParameterObject;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson;
import net.finmath.marketdata.model.volatilities.AbstractVolatilitySurface;
import net.finmath.marketdata.model.volatilities.VolatilitySurface;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Reference-date and aggregate-dimension contracts for model snapshot construction. */
public class ModelAndAggregationContractTest {
	private static final LocalDate DATE = LocalDate.of(2026, 11, 13);

	@Test
	public void datedCloneRegistrationAndParameterReplacement() throws Exception {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final AnalyticModelFromCurvesAndVols original = new AnalyticModelFromCurvesAndVols(factory, DATE);
		final Curve curve = curve(DATE);
		final AnalyticModel populated = original.addCurve("alias", curve).addCurves(curve);
		assertEquals(DATE, populated.getReferenceDate());
		assertSame(curve, populated.getCurve("alias"));
		assertTrue(original.getCurves().isEmpty());
		assertTrue(populated.getRandomVariableForConstant(0) instanceof RandomVariableDifferentiable);
		final RandomVariableDifferentiable leaf = (RandomVariableDifferentiable)factory.createRandomVariable(0.04);
		final RandomVariable[] parameters = curve.getParameterAsRandomVariable();
		parameters[0] = leaf;
		final AnalyticModel clone = populated.getCloneForParameterAsRandomVariable(Collections.singletonMap((ParameterObject)curve, parameters));
		assertEquals(DATE, clone.getReferenceDate());
		assertSame(clone.getCurve("curve"), clone.getCurve("alias"), "All aliases must follow parameter replacement.");
		assertNotNull(((RandomVariableDifferentiable)clone.getCurve("curve").getValueAsRandomVariable(2)).getGradient().get(leaf.getID()));
		assertEquals(0.03, populated.getCurve("curve").getParameterAsRandomVariable()[0].doubleValue(), 0);
		assertTrue(clone.getRandomVariableForConstant(0) instanceof RandomVariableDifferentiable);
		assertThrows(UnsupportedOperationException.class, () -> clone.getCurves().clear());
	}

	@Test
	public void dateMismatchesRejectedAcrossRegistrationPaths() {
		final AnalyticModelFromCurvesAndVols model = new AnalyticModelFromCurvesAndVols(DATE);
		final Curve valid = curve(DATE);
		final Curve invalid = curve(DATE.plusDays(1));
		assertThrows(IllegalArgumentException.class, () -> model.addCurve("bad", invalid));
		assertThrows(IllegalArgumentException.class, () -> model.addCurves(valid, invalid));
		assertThrows(IllegalArgumentException.class, () -> model.addCurves(Collections.singleton(invalid)));
		assertThrows(IllegalArgumentException.class, () -> model.setCurve(invalid));
		assertThrows(IllegalArgumentException.class, () -> new AnalyticModelFromCurvesAndVols(DATE, new Curve[] {invalid}));
		assertThrows(IllegalArgumentException.class, () -> new AnalyticModelFromCurvesAndVols(DATE, Arrays.asList(invalid)));
		assertThrows(IllegalArgumentException.class, () -> new AnalyticModelFromCurvesAndVols(DATE, Collections.singletonMap("bad", invalid), Collections.emptyMap()));
		final VolatilitySurface surface = surface(DATE.plusDays(1));
		assertThrows(IllegalArgumentException.class, () -> model.addVolatilitySurface(surface));
		assertThrows(IllegalArgumentException.class, () -> model.addVolatilitySurfaces(surface));
		assertThrows(IllegalArgumentException.class, () -> model.addVolatilitySurfaces(Collections.singleton(surface)));
		assertThrows(IllegalArgumentException.class, () -> new AnalyticModelFromCurvesAndVols(DATE, Collections.emptyMap(), Collections.singletonMap("bad", surface)));
		assertEquals(DATE, model.addCurve("undated", curve(null)).getReferenceDate());
		assertSame(valid, new AnalyticModelFromCurvesAndVols(DATE, Arrays.asList(valid)).getCurve(valid.getName()));
		assertSame(invalid, new AnalyticModelFromCurvesAndVols().addCurve("undated-model", invalid).getCurve("undated-model"));
		assertEquals(DATE, model.clone().getReferenceDate());
		assertTrue(model.getCurves().isEmpty());
		assertTrue(model.getVolatilitySurfaces().isEmpty());
	}

	@Test
	public void parameterAggregationOrderingNullVectorsAndIdentity() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable a = factory.createRandomVariable(1);
		final RandomVariable b = factory.createRandomVariable(1);
		final MutableParameter first = new MutableParameter(new RandomVariable[] {a});
		final MutableParameter none = new MutableParameter(null);
		final MutableParameter second = new MutableParameter(new RandomVariable[] {b, new RandomVariableFromDoubleArray(2)});
		final MutableParameter empty = new MutableParameter(new RandomVariable[0]);
		final LinkedHashSet<MutableParameter> ordered = new LinkedHashSet<>(Arrays.asList(first, none, second, empty));
		final ParameterAggregation<MutableParameter> aggregate = new ParameterAggregation<>(ordered);
		ordered.clear();
		assertEquals(3, aggregate.getParameterAsRandomVariable().length);
		assertSame(a, aggregate.getParameterAsRandomVariable()[0]);
		assertSame(b, aggregate.getParameterAsRandomVariable()[1]);
		final RandomVariable fresh = factory.createRandomVariable(1);
		final RandomVariable[] replacement = {fresh, new RandomVariableFromDoubleArray(3), new RandomVariableFromDoubleArray(4)};
		final Map<MutableParameter, RandomVariable[]> mapping = aggregate.getObjectsToModifyForParameter(replacement);
		assertArrayEquals(new MutableParameter[] {first, second, empty}, mapping.keySet().toArray(new MutableParameter[0]));
		assertSame(fresh, mapping.get(first)[0]);
		assertFalse(mapping.containsKey(none));
		assertSame(a, first.getParameterAsRandomVariable()[0]);
		mapping.get(first)[0] = new RandomVariableFromDoubleArray(9);
		assertSame(a, first.getParameterAsRandomVariable()[0]);
		assertSame(fresh, replacement[0]);
		final ParameterAggregation<MutableParameter> arrayAggregate = new ParameterAggregation<>(new MutableParameter[] {second, first, second});
		assertSame(b, arrayAggregate.getParameterAsRandomVariable()[0]);
		assertSame(a, arrayAggregate.getParameterAsRandomVariable()[2]);
	}

	@Test
	public void parameterAggregationDimensionValidationAndMutation() {
		final MutableParameter first = new MutableParameter(new RandomVariable[] {new RandomVariableFromDoubleArray(1)});
		final MutableParameter none = new MutableParameter(null);
		final ParameterAggregation<MutableParameter> aggregate = new ParameterAggregation<>(new MutableParameter[] {first, none});
		assertThrows(IllegalArgumentException.class, () -> aggregate.getObjectsToModifyForParameter((RandomVariable[])null));
		assertThrows(IllegalArgumentException.class, () -> aggregate.getObjectsToModifyForParameter(new RandomVariable[0]));
		assertThrows(IllegalArgumentException.class, () -> aggregate.setParameter(new RandomVariable[2]));
		assertEquals(1, first.getParameterAsRandomVariable()[0].doubleValue(), 0);
		final RandomVariable replacement = new RandomVariableFromDoubleArray(2);
		aggregate.setParameter(new RandomVariable[] {replacement});
		assertSame(replacement, first.getParameterAsRandomVariable()[0]);
		aggregate.remove(first);
		assertEquals(0, aggregate.getParameterAsRandomVariable().length);
		assertTrue(aggregate.getObjectsToModifyForParameter(new RandomVariable[0]).isEmpty());
		aggregate.add(first);
		assertEquals(1, aggregate.getParameterAsRandomVariable().length);
	}

	@Test
	public void aggregateRejectedSetterDoesNotMutateExposedParameterArray() {
		final RandomVariable original = new RandomVariableFromDoubleArray(1);
		final RandomVariable[] backing = {original};
		final ParameterObject immutable = new ParameterObject() {
			@Override
			public RandomVariable[] getParameterAsRandomVariable() { return backing; }
			@Override public double[] getParameter() { return ScalarAdapter.toDoubleArray(backing); }
			@Override public void setParameter(final double[] parameter) { throw new UnsupportedOperationException("immutable"); }
			@Override public ParameterObject getCloneForParameter(final double[] parameter) { throw new UnsupportedOperationException("immutable"); }
			@Override
			public void setParameter(final RandomVariable[] parameter) { throw new UnsupportedOperationException("immutable"); }
			@Override
			public ParameterObject getCloneForParameter(final RandomVariable[] parameter) { throw new UnsupportedOperationException("immutable"); }
		};
		final ParameterAggregation<ParameterObject> aggregate = new ParameterAggregation<>(new ParameterObject[] {immutable});
		assertThrows(UnsupportedOperationException.class, () -> aggregate.setParameter(new RandomVariable[] {new RandomVariableFromDoubleArray(2)}));
		assertSame(original, backing[0]);
	}

	private static Curve curve(final LocalDate date) {
		return new DiscountCurveNelsonSiegelSvensson("curve", date, new RandomVariable[] {
				new RandomVariableFromDoubleArray(0.03), new RandomVariableFromDoubleArray(0), new RandomVariableFromDoubleArray(0),
				new RandomVariableFromDoubleArray(0), new RandomVariableFromDoubleArray(1), new RandomVariableFromDoubleArray(1) }, 1);
	}

	private static VolatilitySurface surface(final LocalDate date) {
		return new AbstractVolatilitySurface("surface", date) {
			@Override
			public double getValue(final double maturity, final double strike, final QuotingConvention convention) {
				return ScalarAdapter.toDouble(getValueAsRandomVariable(maturity, strike, convention));
			}
			@Override
			public double getValue(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) {
				return ScalarAdapter.toDouble(getValueAsRandomVariable(model, maturity, strike, convention));
			}
			@Override
			public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention convention) {
				return new RandomVariableFromDoubleArray(0.2);
			}
			@Override
			public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) {
				return getValueAsRandomVariable(maturity, strike, convention);
			}
		};
	}

	private static final class MutableParameter implements ParameterObject {
		private RandomVariable[] values;
		private MutableParameter(final RandomVariable[] values) { this.values = values; }
		@Override
		public RandomVariable[] getParameterAsRandomVariable() { return values; }
		@Override public double[] getParameter() { return ScalarAdapter.toDoubleArray(values); }
		@Override public void setParameter(final double[] parameters) { values = ScalarAdapter.toRandomVariableArray(parameters); }
		@Override public ParameterObject getCloneForParameter(final double[] parameters) { return new MutableParameter(ScalarAdapter.toRandomVariableArray(parameters)); }
		@Override
		public void setParameter(final RandomVariable[] parameters) { values = parameters; }
		@Override
		public ParameterObject getCloneForParameter(final RandomVariable[] parameters) { return new MutableParameter(parameters); }
	}
}

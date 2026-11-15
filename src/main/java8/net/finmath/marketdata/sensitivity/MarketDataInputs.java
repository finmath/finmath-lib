package net.finmath.marketdata.sensitivity;

import java.util.Objects;

import net.finmath.marketdata.model.MarketInput;
import net.finmath.montecarlo.AbstractRandomVariableFactory;
import net.finmath.montecarlo.RandomVariableFactory;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiableFactory;
import net.finmath.stochastic.RandomVariable;

/**
 * Explicit active-input seeding and passive constants using a selected RV backend.
 * An input is owned by one calculation and retains its graph until released. Its
 * economic identifier and unit, not its AAD node ID, belong in persistent reports.
 */
public final class MarketDataInputs {
	private MarketDataInputs() { }

	/**
	 * Creates a new independent active leaf, even for an equal numerical value.
	 * @param factory Selected differentiable backend.
	 * @param identifier Stable economic coordinate (curve/index, maturity, quote type).
	 * @param unit Unit of the input, e.g. decimal-rate, discount-factor or volatility.
	 * @param value Deterministic input value.
	 * @return Labelled active input.
	 */
	public static Input active(final RandomVariableDifferentiableFactory factory, final String identifier, final String unit, final double value) {
		return new Input(identifier, unit, activeValue(factory, value));
	}

	/**
	 * Seed an independent input using a typed market coordinate. The coordinate's
	 * collision-safe display label is preserved, including its unit.
	 * @param factory Selected differentiable backend.
	 * @param input Graph-free economic identity and unit.
	 * @param value Deterministic input value.
	 * @return Labelled active input matching canonical market/operator coordinates.
	 */
	public static Input active(final RandomVariableDifferentiableFactory factory, final MarketInput input, final double value) {
		Objects.requireNonNull(input, "input");
		return new Input(input.getIdentifier(), input.getUnit(), activeValue(factory, value), input.getCoordinate());
	}

	private static RandomVariableDifferentiable activeValue(final RandomVariableDifferentiableFactory factory, final double value) {
		if(!Double.isFinite(value)) {
			throw new IllegalArgumentException("An economic input must be finite.");
		}
		return factory.createRandomVariable(value);
	}

	/**
	 * Label an already selected independent input without changing its dependency
	 * identity or numeric backend. No new leaf is seeded and no scalar extraction
	 * is performed; scenario-valued inputs retain their original path semantics.
	 * @param identifier Stable economic coordinate.
	 * @param unit Unit of the selected input.
	 * @param value Existing independent differentiable input.
	 * @return Labelled input sharing exactly the supplied variable.
	 */
	public static Input of(final String identifier, final String unit, final RandomVariableDifferentiable value) {
		return new Input(identifier, unit, Objects.requireNonNull(value, "value"));
	}

	/**
	 * Label an existing selected variable using the typed coordinate's collision-safe
	 * display label. No leaf is reseeded and scenario semantics are preserved.
	 * @param input Graph-free economic identity and unit.
	 * @param value Existing independent differentiable input.
	 * @return Labelled input sharing exactly the supplied variable.
	 */
	public static Input of(final MarketInput input, final RandomVariableDifferentiable value) {
		Objects.requireNonNull(input, "input");
		return new Input(input.getIdentifier(), input.getUnit(), Objects.requireNonNull(value, "value"), input.getCoordinate());
	}

	/**
	 * Supplies model constants without seeding AAD leaves. For a differentiable
	 * factory this delegates to its own non-differentiable backend; otherwise the
	 * factory is returned unchanged. Cloning models preserves this factory instance.
	 * @param factory Selected value or differentiable backend.
	 * @return A factory suitable for passive model constants.
	 */
	public static RandomVariableFactory passiveFactory(final RandomVariableFactory factory) {
		Objects.requireNonNull(factory, "factory");
		if(!(factory instanceof RandomVariableDifferentiableFactory)) {
			return factory;
		}
		final RandomVariableDifferentiableFactory differentiable = (RandomVariableDifferentiableFactory)factory;
		return new AbstractRandomVariableFactory() {
			private static final long serialVersionUID = 1L;
			@Override
			public RandomVariable createRandomVariable(final double time, final double value) {
				return differentiable.createRandomVariableNonDifferentiable(time, value);
			}
			@Override
			public RandomVariable createRandomVariable(final double time, final double[] values) {
				return differentiable.createRandomVariableNonDifferentiable(time, values);
			}
		};
	}

	/** An immutable labelled input retaining a calculation-local active leaf. */
	public static final class Input {
		private final String identifier;
		private final String unit;
		private final String coordinate;
		private final RandomVariableDifferentiable value;

		private Input(final String identifier, final String unit, final RandomVariableDifferentiable value) {
			this(identifier, unit, value, identifier + "/" + unit);
		}

		private Input(final String identifier, final String unit, final RandomVariableDifferentiable value, final String coordinate) {
			if(identifier == null || identifier.trim().isEmpty() || unit == null || unit.trim().isEmpty()) {
				throw new IllegalArgumentException("Economic identifier and unit are required.");
			}
			this.identifier = identifier;
			this.unit = unit;
			this.coordinate = coordinate;
			this.value = value;
		}
		public String getIdentifier() { return identifier; }
		public String getUnit() { return unit; }
		public RandomVariableDifferentiable getValue() { return value; }
		/** @return A display coordinate including the derivative's input unit. */
		public String getCoordinate() { return coordinate; }
	}
}

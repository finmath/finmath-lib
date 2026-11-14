package net.finmath.marketdata2.calibration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * A labelled value and one explicitly named sensitivity layer, detached from its
 * AAD graph. Values and derivatives may be scenario-valued; implicit quote mapping
 * is deterministic. Coordinates include economic identity and input unit, in
 * insertion order. Results from different layers must not be summed as independent
 * risk factors. Neither this result nor its keys retain calculation-local node IDs.
 */
public final class SensitivityResult {
	/** Coordinate representation of the reported derivatives. */
	public enum Layer { OBSERVATION, PARAMETER, MARKET_QUOTE }
	private final RandomVariable value;
	private final Layer layer;
	private final Map<String,RandomVariable> sensitivities;

	private SensitivityResult(final RandomVariable value, final Layer layer, final Map<String,RandomVariable> sensitivities) {
		this.value=passive(value);
		this.layer=layer;
		this.sensitivities=Collections.unmodifiableMap(new LinkedHashMap<>(sensitivities));
	}

	/**
	 * Extract a parameter gradient; every required dependency must be present.
	 * @param value Valuation result.
	 * @param inputs Ordered selected parameter leaves with identifiers and units.
	 * @param dependencies True for required graph edges; false declares structural independence.
	 * @return Parameter report without retained AAD graph.
	 */
	public static SensitivityResult parameters(final RandomVariable value, final List<MarketDataInputs.Input> inputs, final boolean[] dependencies) {
		return extract(value,inputs,dependencies,Layer.PARAMETER);
	}

	/**
	 * Extract partials from a deliberately independent observation-stage valuation.
	 * @param value Observation-stage valuation result.
	 * @param inputs Ordered independent observation leaves and their declared units/representation.
	 * @param dependencies Required graph edges versus declared structural independence.
	 * @return Observation report. Map these partials through observation dependencies before aggregating market risk.
	 */
	public static SensitivityResult observations(final RandomVariable value, final List<MarketDataInputs.Input> inputs, final boolean[] dependencies) {
		return extract(value,inputs,dependencies,Layer.OBSERVATION);
	}

	/**
	 * Map deterministic solver-coordinate sensitivities to calibrated quote coordinates.
	 * @param operator Converged calibration operator with exactly matching ordered parameter labels.
	 * @param directQuoteSensitivity Direct quote partials, holding solver coordinates fixed, in operator order.
	 * @return Total market-quote report; the parameter report remains a separate layer.
	 */
	public SensitivityResult toMarketQuotes(final CalibrationSensitivity operator, final double[] directQuoteSensitivity) {
		if(layer!=Layer.PARAMETER || !operator.getParameterCoordinates().equals(new ArrayList<>(sensitivities.keySet()))) {
			throw new IllegalArgumentException("Quote mapping requires matching ordered solver-coordinate parameter sensitivities.");
		}
		final double[] adjoint=new double[sensitivities.size()];
		int i=0;
		for(final RandomVariable derivative:sensitivities.values()) {
			if(!derivative.isDeterministic()) { throw new IllegalArgumentException("Implicit quote mapping is deterministic."); }
			adjoint[i++]=derivative.doubleValue();
		}
		final double[] mapped=operator.totalQuoteSensitivity(adjoint,directQuoteSensitivity);
		final Map<String,RandomVariable> result=new LinkedHashMap<>();
		for(i=0;i<mapped.length;i++) { result.put(operator.getQuoteCoordinates().get(i),new Scalar(mapped[i])); }
		return new SensitivityResult(value,Layer.MARKET_QUOTE,result);
	}

	/** @return Passive value, with original scenario semantics. */
	public RandomVariable getValue() { return value; }
	/** @return Explicit coordinate representation. */
	public Layer getLayer() { return layer; }
	/** @return Immutable ordered map from economic coordinate/unit to passive derivative. */
	public Map<String,RandomVariable> getSensitivities() { return sensitivities; }

	private static SensitivityResult extract(final RandomVariable value, final List<MarketDataInputs.Input> inputs, final boolean[] dependencies, final Layer layer) {
		if(dependencies.length!=inputs.size()) { throw new IllegalArgumentException("Dependency mask has wrong size."); }
		final Map<Long,RandomVariable> gradient=value instanceof RandomVariableDifferentiable ? ((RandomVariableDifferentiable)value).getGradient() : Collections.emptyMap();
		final Map<String,RandomVariable> result=new LinkedHashMap<>();
		final HashSet<Long> identities=new HashSet<>();
		for(int i=0;i<inputs.size();i++) {
			final MarketDataInputs.Input input=inputs.get(i);
			if(!identities.add(input.getValue().getID())) { throw new IllegalArgumentException("A selected input identity may only appear once in a sensitivity layer."); }
			final RandomVariable derivative=gradient.get(input.getValue().getID());
			if(dependencies[i] && derivative==null) { throw new IllegalArgumentException("Missing required derivative for "+input.getCoordinate()); }
			if(!dependencies[i] && derivative!=null && derivative.abs().getMax()!=0) { throw new IllegalArgumentException("Nonzero derivative at declared structural zero."); }
			if(result.put(input.getCoordinate(),derivative==null ? new Scalar(0) : passive(derivative))!=null) { throw new IllegalArgumentException("Duplicate economic input coordinate."); }
		}
		return new SensitivityResult(value,layer,result);
	}
	private static RandomVariable passive(final RandomVariable value) {
		final RandomVariable result=value.getValues();
		if(result instanceof RandomVariableDifferentiable) { throw new IllegalArgumentException("Backend must expose passive values for graph-free reporting."); }
		return result;
	}
}

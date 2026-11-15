package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.finmath.marketdata.interpolation.RationalFunctionInterpolation;
import net.finmath.marketdata.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Caplet quotes with natural cubic interpolation of log quotes in strike and
 * constant extrapolation, using the primitive surface's advertised curve modes.
 * Natural endpoints intentionally correct the primitive cubic assembly bug;
 * interior quotes may consequently differ, as checked against an independent
 * natural-spline implementation.
 * Maturity selects the next available expiry (last expiry above the grid), with
 * iso-moneyness shift F(selected expiry)-F(requested expiry). That strike shift
 * remains RV-valued, retaining forward-curve risk. Maturity is passive; expiry
 * transitions use the selected expiry's local derivative. Input rows are copied.
 */
public class CapletVolatilities extends AbstractVolatilitySurface {
	private final TreeMap<Double, RationalFunctionInterpolation> smiles = new TreeMap<>();

	/**
	 * Create a quote surface.
	 * @param name Surface name.
	 * @param referenceDate Time origin.
	 * @param forwardCurve Forward curve used in iso-moneyness and quote conversion.
	 * @param maturities Expiry for each quote.
	 * @param strikes Passive strike for each quote.
	 * @param volatilities Selected quote RVs, required positive for log interpolation.
	 * @param volatilityConvention Input quote convention.
	 * @param discountCurve Discount curve for quote conversion.
	 */
	public CapletVolatilities(final String name, final LocalDate referenceDate, final ForwardCurve forwardCurve,
			final double[] maturities, final double[] strikes, final RandomVariable[] volatilities,
			final QuotingConvention volatilityConvention, final DiscountCurve discountCurve) {
		this(name,referenceDate,forwardCurve,maturities,strikes,null,volatilities,volatilityConvention,discountCurve);
	}

	/**
	 * Creates a surface with selected deterministic strike coordinates. Numerical
	 * strike snapshots are only sorting keys; RV coordinates enter all spline widths
	 * and polynomial offsets. Local derivatives hold their strict ordering fixed.
	 * Scenario-valued stored nodes are diagnosed because they have no unique map key;
	 * quote and query scenarios remain supported. Double-grid constructors retain
	 * the passive-geometry kernel.
	 * @param name Surface name.
	 * @param referenceDate Time origin.
	 * @param forwardCurve Forward curve for iso-moneyness and conversion.
	 * @param maturities Passive quote expiries.
	 * @param strikes Selected deterministic strike coordinates.
	 * @param volatilities Selected positive quote RVs.
	 * @param volatilityConvention Input quote convention.
	 * @param discountCurve Discount curve for conversion.
	 */
	public CapletVolatilities(final String name, final LocalDate referenceDate, final ForwardCurve forwardCurve,
			final double[] maturities, final RandomVariable[] strikes, final RandomVariable[] volatilities,
			final QuotingConvention volatilityConvention, final DiscountCurve discountCurve) {
		this(name,referenceDate,forwardCurve,maturities,strikeKeys(strikes),strikes,volatilities,volatilityConvention,discountCurve);
	}

	private CapletVolatilities(final String name, final LocalDate referenceDate, final ForwardCurve forwardCurve,
			final double[] maturities, final double[] strikes, final RandomVariable[] selectedStrikes, final RandomVariable[] volatilities,
			final QuotingConvention volatilityConvention, final DiscountCurve discountCurve) {
		super(name, referenceDate, forwardCurve, discountCurve, volatilityConvention, null);
		if(maturities == null || strikes == null || volatilities == null || maturities.length == 0 || maturities.length != strikes.length || strikes.length != volatilities.length) {
			throw new IllegalArgumentException("Nonempty quote vectors of equal length required.");
		}
		final TreeMap<Double, TreeMap<Double, Integer>> grouped = new TreeMap<>();
		for(int i = 0; i < maturities.length; i++) {
			if(!Double.isFinite(maturities[i]) || maturities[i] < 0 || !Double.isFinite(strikes[i]) || volatilities[i] == null) {
				throw new IllegalArgumentException("Invalid caplet quote coordinate.");
			}
			// Explicit domain validation; do not replace deterministic active quote values.
			for(int path = 0; path < volatilities[i].size(); path++) {
				if(!Double.isFinite(volatilities[i].get(path)) || volatilities[i].get(path) <= 0) {
					throw new IllegalArgumentException("Log-smile interpolation requires positive finite quotes.");
				}
			}
			final TreeMap<Double, Integer> smile = grouped.computeIfAbsent(maturities[i], key -> new TreeMap<>());
			if(smile.put(strikes[i], i) != null) {
				throw new IllegalArgumentException("Duplicate expiry/strike quote.");
			}
		}
		for(final Map.Entry<Double, TreeMap<Double, Integer>> expiry : grouped.entrySet()) {
			final double[] nodes = new double[expiry.getValue().size()];
			final RandomVariable[] values = new RandomVariable[nodes.length];
			final RandomVariable[] activeNodes = selectedStrikes == null ? null : new RandomVariable[nodes.length];
			int index = 0;
			for(final Map.Entry<Double, Integer> point : expiry.getValue().entrySet()) {
				nodes[index] = point.getKey();
				if(activeNodes != null) { activeNodes[index] = selectedStrikes[point.getValue()]; }
				values[index++] = volatilities[point.getValue()].log();
			}
			smiles.put(expiry.getKey(), activeNodes == null
					? new RationalFunctionInterpolation(nodes, values, InterpolationMethod.CUBIC_SPLINE, ExtrapolationMethod.CONSTANT)
					: new RationalFunctionInterpolation(activeNodes, values, InterpolationMethod.CUBIC_SPLINE, ExtrapolationMethod.CONSTANT));
		}
	}

	private static double[] strikeKeys(final RandomVariable[] strikes) {
		if(strikes == null) { throw new IllegalArgumentException("Selected strike array required."); }
		final double[] keys = new double[strikes.length];
		for(int i=0; i<strikes.length; i++) {
			if(strikes[i] == null || !strikes[i].isDeterministic() || !Double.isFinite(strikes[i].doubleValue())) {
				throw new IllegalArgumentException("Stored caplet strikes require finite deterministic snapshot keys; scenario-valued moving nodes are unsupported.");
			}
			keys[i] = strikes[i].doubleValue(); // Explicit sorting boundary; the selected node is retained separately.
		}
		return keys;
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention convention) {
		return getValueAsRandomVariable(null, maturity, strike, convention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) {
		return getValueAsRandomVariable(model, maturity, new Scalar(strike), convention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final RandomVariable strike, final QuotingConvention convention) {
		if(maturity <= 0) { return new Scalar(0); }
		Double selected = smiles.ceilingKey(maturity);
		if(selected == null) { selected = smiles.lastKey(); }
		RandomVariable adjustedStrike = strike;
		if(selected.doubleValue() != maturity) {
			if(getForwardCurve() == null) { throw new IllegalArgumentException("Off-expiry evaluation requires a forward curve for iso-moneyness."); }
			adjustedStrike = strike.add(getForwardCurve().getValueAsRandomVariable(model, selected)).sub(getForwardCurve().getValueAsRandomVariable(model, maturity));
		}
		final RandomVariable quote = smiles.get(selected).getValue(adjustedStrike).exp();
		return convertFromToAsRandomVariable(model, maturity, strike, quote, getQuotingConvention(), convention);
	}

	/**
	 * Load passive lognormal caplet quotes from tab-separated caplet/expiry/strike/value
	 * rows. Unlike the old primitive reader, malformed data and I/O failures are
	 * diagnosed; the convention defaults explicitly to lognormal. Add curves through
	 * the full constructor for off-expiry evaluation or convention conversion.
	 * @param inputFile UTF-8 quote file.
	 * @return Surface with passive quote values.
	 * @throws FileNotFoundException File does not exist.
	 */
	public static AbstractVolatilitySurface fromFile(final File inputFile) throws FileNotFoundException {
		if(!inputFile.isFile()) { throw new FileNotFoundException(inputFile.toString()); }
		final List<Double> maturities = new ArrayList<>();
		final List<Double> strikes = new ArrayList<>();
		final List<RandomVariable> values = new ArrayList<>();
		try(BufferedReader reader = Files.newBufferedReader(inputFile.toPath(), StandardCharsets.UTF_8)) {
			String line;
			while((line = reader.readLine()) != null) {
				if(!line.startsWith("caplet\t")) { continue; }
				final String[] fields = line.split("\t");
				if(fields.length != 4) { throw new IllegalArgumentException("Malformed caplet quote row: " + line); }
				maturities.add(Double.valueOf(fields[1]));
				strikes.add(Double.valueOf(fields[2]));
				values.add(new RandomVariableFromDoubleArray(Double.parseDouble(fields[3])));
			}
		} catch(final IOException exception) {
			throw new UncheckedIOException(exception);
		}
		return new CapletVolatilities(null, null, null, maturities.stream().mapToDouble(Double::doubleValue).toArray(),
				strikes.stream().mapToDouble(Double::doubleValue).toArray(), values.toArray(new RandomVariable[0]), QuotingConvention.VOLATILITYLOGNORMAL, null);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilities(final String name, final LocalDate referenceDate, final ForwardCurve forwardCurve,
			final double[] maturities,
			final double[] strikes,
			final double[] volatilities,
			final QuotingConvention volatilityConvention,
			final DiscountCurve discountCurve) {
		this(name, referenceDate, forwardCurve, maturities, strikes, ScalarAdapter.toRandomVariableArray(volatilities), volatilityConvention, discountCurve);
	}

	/** Scalar compatibility adapter. */
	@Override
	public double getValue(final double maturity, final double strike, final QuotingConvention convention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(maturity, strike, convention));
	}
	/** Scalar compatibility adapter. */
	@Override
	public double getValue(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(model, maturity, strike, convention));
	}
}

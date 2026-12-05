package net.finmath.marketdata.model.volatilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.model.volatility.caplet.tenorconversion.CorrelationProvider;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Scalar compatibility boundaries and additive RV rules. */
public class VolatilityScalarAdapterTest {

	@Test
	public void optionQuotesPreserveSelectedIdentityAndRejectScalarExtraction() {
		final RandomVariableDifferentiable active = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.2);
		final OptionData selected = new OptionData("equity", null, 100, 1, active, QuotingConvention.VOLATILITYLOGNORMAL);
		assertSame(active, selected.getValue());
		assertThrows(IllegalArgumentException.class, selected::getValueAsDouble);
		assertEquals(0.2, new OptionData("equity", null, 100, 1, 0.2, QuotingConvention.VOLATILITYLOGNORMAL).getValueAsDouble(), 0);
		final RandomVariable scenarios = new RandomVariableFromDoubleArray(0, new double[] {0.1,0.3});
		final OptionData scenarioQuote = new OptionData("equity", null, 100, 1, scenarios, QuotingConvention.VOLATILITYLOGNORMAL);
		assertSame(scenarios, scenarioQuote.getValue());
		assertThrows(IllegalArgumentException.class, scenarioQuote::getValueAsDouble);
	}

	@Test
	public void localVolatilityFunctionRetainsScenariosAndSelectedAsset() {
		final LocalVolatility local = (time, asset) -> asset.mult(.001).add(.1);
		final RandomVariable scenarios = new RandomVariableFromDoubleArray(0, new double[] {50,100});
		assertEquals(0.15, local.getValue(1, scenarios).get(0), 1E-15);
		assertEquals(0.2, local.getValue(1, scenarios).get(1), 1E-15);
		final RandomVariableDifferentiable active = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.2);
		final RandomVariableDifferentiable result = (RandomVariableDifferentiable)local.getValue(1, active);
		assertEquals(.001, result.getGradient().get(active.getID()).doubleValue(), 1E-15);
		final ConstantLocalVolatility selected = new ConstantLocalVolatility(active);
		assertSame(active, selected.getValue(1, scenarios));
		assertSame(active, selected.getLocalVolatility(1, scenarios));
		assertThrows(IllegalArgumentException.class, () -> selected.getValueAsDouble(1, 100));
	}

	@Test
	public void correlationRulesRetainPassiveAndSelectedInputs() throws Exception {
		final CorrelationProvider passive = (tenor, first, second, model, index) -> new net.finmath.stochastic.Scalar(.4);
		assertEquals(0.4, passive.getCorrelationAsDouble(3, 1, 2, null, "d"), 0);
		final RandomVariableDifferentiable active = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.4);
		final CorrelationProvider selected = CorrelationProvider.fromRandomVariable((tenor, first, second, model, index) -> active);
		assertSame(active, selected.getCorrelation(3, 1, 2, null, "d"));
		assertThrows(IllegalArgumentException.class, () -> selected.getCorrelationAsDouble(3, 1, 2, null, "d"));
	}

	@Test
	public void passiveIntrinsicInverseHasValueConventionButNoSelectedGradient() {
		final RandomVariable forward = new net.finmath.stochastic.Scalar(0.02);
		final RandomVariable strike = new net.finmath.stochastic.Scalar(0.001);
		final RandomVariable unit = new net.finmath.stochastic.Scalar(0.25);
		final RandomVariable intrinsic = new net.finmath.stochastic.Scalar(0.25*(0.02-0.001));
		assertEquals(0, OptionQuoteConversion.impliedVolatility(forward,intrinsic,1,strike,unit,true).doubleValue(),0);
		final RandomVariable selected = new RandomVariableDifferentiableAADFactory().createRandomVariable(intrinsic.doubleValue());
		assertThrows(IllegalArgumentException.class, () -> OptionQuoteConversion.impliedVolatility(forward,selected,1,strike,unit,true));
	}

	@Test
	public void originalSerializedLatticesRemainReadable() throws Exception {
		final String[] files = {"CashReceiverSwaptionPrice.sdl","CashPayerSwaptionPrice.sdl","PhysicalSwaptionPriceATM.sdl"};
		final int[] sizes = {124,125,25};
		final double[] sums = {4.230280000000003,4.83282,1.405015};
		for(int index=0; index<files.length; index++) {
			try(java.io.ObjectInputStream input = new java.io.ObjectInputStream(getClass().getResourceAsStream("/swaptions/"+files[index]))) {
				final SwaptionDataLattice lattice = (SwaptionDataLattice)input.readObject();
				assertEquals(sizes[index],lattice.size());
				double sum = 0;
				for(final int moneyness : lattice.getMoneyness()) {
					for(final int maturity : lattice.getMaturities(moneyness)) {
						for(final int tenor : lattice.getTenors(moneyness,maturity)) {
							sum += lattice.getValueAsDouble(maturity,tenor,moneyness);
						}
					}
				}
				assertEquals(sums[index],sum,1E-14);
			}
		}
	}

	@Test
	public void serializedScenariosRoundTripAndActiveGraphsAreRejected() throws Exception {
		final RandomVariable scenarios = new RandomVariableFromDoubleArray(0,new double[] {0.2,0.4});
		final RandomVariable shifts = new RandomVariableFromDoubleArray(0,new double[] {0.01,0.02});
		final SwaptionDataLattice lattice = new SwaptionDataLattice(null,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,
				shifts,"f","d",null,null,new int[] {12},new int[] {24},new int[] {0},new RandomVariable[] {scenarios});
		final byte[] stored = serialize(lattice);
		try(java.io.ObjectInputStream input = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(stored))) {
			final SwaptionDataLattice recovered = (SwaptionDataLattice)input.readObject();
			assertEquals(0.4,recovered.getValue(12,24,0).get(1),0);
			assertEquals(0.02,recovered.getDisplacement().get(1),0);
		}
		final RandomVariable active = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.2);
		final SwaptionDataLattice selected = new SwaptionDataLattice(null,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,
				"f","d",null,null,new int[] {12},new int[] {24},new int[] {0},new RandomVariable[] {active});
		assertThrows(java.io.NotSerializableException.class, () -> serialize(selected));
	}

	private static byte[] serialize(final Object value) throws java.io.IOException {
		final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		try(java.io.ObjectOutputStream output = new java.io.ObjectOutputStream(bytes)) { output.writeObject(value); }
		return bytes.toByteArray();
	}
}

package net.finmath.marketdata.calibration;

import static org.junit.Assert.*;
import net.finmath.marketdata.sensitivity.MarketDataInputs;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity;

import net.finmath.marketdata.sensitivity.SensitivityResult;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

public class SensitivityResultTest {
	@Test
	public void layersLabelsAndImplicitMappingDoNotRetainGraph() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final MarketDataInputs.Input f=MarketDataInputs.active(factory,"EUR/3M/1Y","decimal-rate",.04);
		final MarketDataInputs.Input d=MarketDataInputs.active(factory,"EUR/OIS/1Y","discount-factor",.95);
		final RandomVariable value=f.getValue().mult(d.getValue()).mult(100*.25);
		final SensitivityResult observation=SensitivityResult.observations(value,Arrays.asList(f,d),new boolean[] {true,true});
		assertEquals(SensitivityResult.Layer.OBSERVATION,observation.getLayer());
		assertEquals(23.75,observation.getSensitivities().get(f.getCoordinate()).doubleValue(),1E-14);
		assertEquals(1,observation.getSensitivities().get(d.getCoordinate()).doubleValue(),1E-14);
		assertFalse(observation.getValue() instanceof RandomVariableDifferentiable);
		assertFalse(observation.getSensitivities().get(f.getCoordinate()) instanceof RandomVariableDifferentiable);
		final SensitivityResult parameters=SensitivityResult.parameters(value,Arrays.asList(f,d),new boolean[] {true,true});
		final CalibrationSensitivity operator=new CalibrationSensitivity(Arrays.asList(f.getCoordinate(),d.getCoordinate()),
				Collections.singletonList("EUR/SWAP/1Y/decimal-rate"),new double[][] {{1,0},{0,1}},new double[][] {{-2},{-3}},
				new double[] {0,0},1E-12,1E8,CalibrationSensitivity.DerivativeMethod.ANALYTIC);
		final SensitivityResult quotes=parameters.toMarketQuotes(operator,new double[] {4});
		assertEquals(SensitivityResult.Layer.MARKET_QUOTE,quotes.getLayer());
		assertEquals(54.5,quotes.getSensitivities().values().iterator().next().doubleValue(),1E-14);
		assertThrows(IllegalArgumentException.class,()->observation.toMarketQuotes(operator,new double[] {0}));
		assertThrows(UnsupportedOperationException.class,()->quotes.getSensitivities().clear());
	}
	@Test
	public void missingRequiredEdgesFailAndScenarioReportsRemainPathwise() {
		final MarketDataInputs.Input input=MarketDataInputs.active(new RandomVariableDifferentiableAADFactory(),"curve/1Y","unit",2);
		final RandomVariable value=input.getValue().mult(new RandomVariableFromDoubleArray(0,new double[] {3,5}));
		final SensitivityResult result=SensitivityResult.parameters(value,Collections.singletonList(input),new boolean[] {true});
		assertEquals(3,result.getSensitivities().get(input.getCoordinate()).get(0),0);
		assertEquals(5,result.getSensitivities().get(input.getCoordinate()).get(1),0);
		assertThrows(IllegalArgumentException.class,()->SensitivityResult.parameters(value.getValues(),Collections.singletonList(input),new boolean[] {true}));
		assertThrows(IllegalArgumentException.class,()->SensitivityResult.parameters(value,Arrays.asList(input,input),new boolean[] {true,true}));
	}
}

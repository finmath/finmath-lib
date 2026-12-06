package net.finmath.marketdata.sensitivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Collections;

import org.junit.Test;

import net.finmath.marketdata.model.MarketInput;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Typed economic coordinates preserve identity and explicit rate units. */
public class MarketInputTest {
	@Test
	public void testTypedMarketCoordinatesMapToCanonicalQuoteLabels() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final MarketInput pCoordinate=new MarketInput("EUR/OIS/1Y","decimal-rate"),qCoordinate=new MarketInput("EUR/DEP/1Y","bp");
		final MarketDataInputs.Input p=MarketDataInputs.active(factory,pCoordinate,.03);
		final RandomVariableDifferentiable qLeaf=factory.createRandomVariable(300);
		final MarketDataInputs.Input q=MarketDataInputs.of(qCoordinate,qLeaf);
		assertSame(qLeaf,q.getValue());
		assertEquals(pCoordinate.getCoordinate(),p.getCoordinate());
		assertEquals(qCoordinate.getCoordinate(),q.getCoordinate());
		assertEquals(pCoordinate.getIdentifier(),p.getIdentifier());
		final CalibrationSensitivity operator=CalibrationSensitivity.fromAAD(Collections.singletonList(pCoordinate.getCoordinate()),
				Collections.singletonList(qCoordinate.getCoordinate()),new RandomVariableDifferentiable[] {p.getValue()},
				new RandomVariableDifferentiable[] {q.getValue()},new RandomVariable[] {p.getValue().sub(q.getValue().mult(1E-4))},
				new boolean[][] {{true,true}},1E-14,1E8);
		final SensitivityResult result=SensitivityResult.parameters(p.getValue().squared(),Collections.singletonList(p),new boolean[] {true})
				.toMarketQuotes(operator,new double[] {0});
		assertEquals(6E-6,result.getSensitivities().get(qCoordinate.getCoordinate()).doubleValue(),1E-16);
		// String/String overloads intentionally preserve historical unescaped labels.
		assertEquals("EUR/OIS/1Y/decimal-rate",MarketDataInputs.of(pCoordinate.getIdentifier(),pCoordinate.getUnit(),p.getValue()).getCoordinate());
	}
}

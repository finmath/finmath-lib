package net.finmath.marketdata.products;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.TimeDiscretizationFromArray;

public class CapInverseBoundaryTest {

	@Test
	public void passiveIntrinsicReportsMinimumVolatilityPerPath() {
		for(final QuotingConvention convention : new QuotingConvention[] {QuotingConvention.VOLATILITYNORMAL, QuotingConvention.VOLATILITYLOGNORMAL}) {
			final double sigma = convention == QuotingConvention.VOLATILITYNORMAL ? 0.01 : 0.2;
			final AnalyticModel model = model(new RandomVariableFromDoubleArray(0, new double[] {0, sigma}), convention);
			final Cap cap = cap(new Scalar(0.02));
			final RandomVariable result = cap.getImpliedVolatilityAsRandomVariable(0, model, convention);
			assertEquals(0, result.get(0), 0);
			assertEquals(sigma, result.get(1), 1E-12);
			assertEquals(0, cap.getImpliedVolatility(0, model(new Scalar(0), convention), convention), 0);
			assertThrows(IllegalArgumentException.class, () -> cap.getImpliedVolatilityAsRandomVariable(2, model, convention));
		}
	}

	@Test
	public void selectedInputAtIntrinsicRetainsExplicitInverseDiagnostic() {
		final RandomVariable strike = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.02);
		for(final QuotingConvention convention : new QuotingConvention[] {QuotingConvention.VOLATILITYNORMAL, QuotingConvention.VOLATILITYLOGNORMAL}) {
			final AnalyticModel model = model(new Scalar(0), convention);
			assertThrows(IllegalArgumentException.class, () -> cap(strike).getImpliedVolatilityAsRandomVariable(0, model, convention));
		}
	}

	private static Cap cap(final RandomVariable strike) {
		return new Cap(new RegularSchedule(new TimeDiscretizationFromArray(1.0, 1, 0.5)), "f", strike, false, "d", "v", QuotingConvention.PRICE);
	}

	private static AnalyticModel model(final RandomVariable volatility, final QuotingConvention convention) {
		final ForwardCurveInterpolation forward = ForwardCurveInterpolation.createForwardCurveFromForwards("f", new double[] {0, 2}, new double[] {0.03, 0.03}, 0.5);
		final DiscountCurveInterpolation discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d", new double[] {0, 2}, new double[] {1, 1});
		return new AnalyticModelFromCurvesAndVols(new Curve[] {forward, discount}).addVolatilitySurfaces(new CapletVolatilitiesParametric("v", null, forward, discount,
				new Scalar(0), new Scalar(0), new Scalar(0), volatility, 1, convention));
	}
}

package net.finmath.marketdata.calibration;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Vector;

import org.junit.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.products.AbstractAnalyticProduct;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

public class ParametricSurfaceCalibrationTest {
	private static final double[] MATURITIES={.5,2,5,10};

	@Test
	public void embeddedFitAndImplicitQuoteDirectionMatchIndependentRecalibrations() throws Exception {
		final CapletVolatilitiesParametric truth=surface(new double[] {.15,.04,.5,.05});
		final double[] quotes=new double[4];
		for(int i=0;i<4;i++) { quotes[i]=truth.getValueAsRandomVariable(MATURITIES[i],.02,QuotingConvention.VOLATILITYLOGNORMAL).doubleValue(); }
		final CapletVolatilitiesParametric fitted=fit(quotes);
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable[] p=new RandomVariableDifferentiable[4],q=new RandomVariableDifferentiable[4];
		for(int i=0;i<4;i++) { p[i]=factory.createRandomVariable(fitted.getParameterAsRandomVariable()[i].doubleValue()); q[i]=factory.createRandomVariable(quotes[i]); }
		final CapletVolatilitiesParametric connected=fitted.getCloneForParameter(p);
		final RandomVariable[] equations=new RandomVariable[4];
		final boolean[][] mask=new boolean[4][8];
		for(int i=0;i<4;i++) {
			equations[i]=connected.getValueAsRandomVariable(MATURITIES[i],.02,QuotingConvention.VOLATILITYLOGNORMAL).sub(q[i]);
			for(int j=0;j<4;j++) { mask[i][j]=true; } mask[i][i+4]=true;
			assertEquals(quotes[i],fitted.getValueAsRandomVariable(MATURITIES[i],.02,QuotingConvention.VOLATILITYLOGNORMAL).doubleValue(),1E-11);
		}
		final CalibrationSensitivity mapping=CalibrationSensitivity.fromAAD(Arrays.asList("a/volatility","b/volatility-per-year","c/per-year","d/volatility"),
				Arrays.asList("caplet/0.5Y/volatility","caplet/2Y/volatility","caplet/5Y/volatility","caplet/10Y/volatility"),p,q,equations,mask,1E-10,1E8);
		final RandomVariableDifferentiable value=(RandomVariableDifferentiable)connected.getValueAsRandomVariable(3.7,.02,QuotingConvention.VOLATILITYLOGNORMAL);
		final Map<Long,RandomVariable> gradient=value.getGradient();
		final double[] parameterAdjoint=new double[4];
		for(int i=0;i<4;i++) { assertNotNull(gradient.get(p[i].getID())); parameterAdjoint[i]=gradient.get(p[i].getID()).doubleValue(); }
		final double[] quoteAdjoint=mapping.applyAdjoint(parameterAdjoint),direction={.2,-.3,.4,-.1};
		double expected=0;
		for(int i=0;i<4;i++) { expected+=quoteAdjoint[i]*direction[i]; }
		for(final double step:new double[] {1E-4,1E-5,1E-6}) {
			final double[] up=quotes.clone(),down=quotes.clone();
			for(int i=0;i<4;i++) { up[i]+=step*direction[i]; down[i]-=step*direction[i]; }
			final double bumped=(fit(up).getValueAsRandomVariable(3.7,.02,QuotingConvention.VOLATILITYLOGNORMAL).doubleValue()
					-fit(down).getValueAsRandomVariable(3.7,.02,QuotingConvention.VOLATILITYLOGNORMAL).doubleValue())/(2*step);
			// The nonlinear fit has condition about 409: central-difference errors
			// decrease quadratically (1.53e-5, 1.53e-7, 1.51e-9 at these steps).
			assertEquals(bumped,expected,2000*step*step+1E-8);
		}
	}

	private static CapletVolatilitiesParametric fit(final double[] quotes) throws Exception {
		final Vector<AnalyticProduct> products=new Vector<>();
		final List<Double> targets=new ArrayList<>();
		for(int i=0;i<quotes.length;i++) {
			final double maturity=MATURITIES[i];
			products.add(new AbstractAnalyticProduct() {
				@Override
				public RandomVariable getValueAsRandomVariable(final double time, final AnalyticModel model) {
					return model.getVolatilitySurface("vol").getValueAsRandomVariable(model,maturity,.02,QuotingConvention.VOLATILITYLOGNORMAL);
				}
			});
			targets.add(quotes[i]);
		}
		final Map<String,Object> settings=new HashMap<>();
		settings.put("accuracy",1E-15); settings.put("maxIterations",1000);
		final CapletVolatilitiesParametric fitted=(CapletVolatilitiesParametric)surface(new double[] {.14,.045,.45,.055}).getCloneCalibrated(
				new AnalyticModelFromCurvesAndVols(),products,targets,settings);
		for(int i=0;i<4;i++) { assertEquals(quotes[i],fitted.getValueAsRandomVariable(MATURITIES[i],.02,QuotingConvention.VOLATILITYLOGNORMAL).doubleValue(),1E-12); }
		return fitted;
	}
	private static CapletVolatilitiesParametric surface(final double[] p) {
		return new CapletVolatilitiesParametric("vol",null,new Scalar(p[0]),new Scalar(p[1]),new Scalar(p[2]),new Scalar(p[3]));
	}
}

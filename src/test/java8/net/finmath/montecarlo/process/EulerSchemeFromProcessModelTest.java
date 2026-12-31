package net.finmath.montecarlo.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;

import net.finmath.montecarlo.BrownianMotionFromMersenneRandomNumbers;
import net.finmath.montecarlo.assetderivativevaluation.models.BlackScholesModel;
import net.finmath.montecarlo.assetderivativevaluation.models.MultiAssetBlackScholesModel;
import net.finmath.montecarlo.model.ProcessModel;
import net.finmath.montecarlo.process.EulerSchemeFromProcessModel.Scheme;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.TimeDiscretizationFromArray;

public class EulerSchemeFromProcessModelTest {

	private static EulerSchemeFromProcessModel createProcess(final ProcessModel model, final Scheme scheme) {
		return new EulerSchemeFromProcessModel(model, new BrownianMotionFromMersenneRandomNumbers(
				new TimeDiscretizationFromArray(0.0, 2, 0.25), 1, 10, 1234), scheme);
	}

	@Test
	public void failedStepPreservesCauseAndRejectsPartialResults() {
		final IllegalArgumentException cause = new IllegalArgumentException("Invalid factor loading");
		final AtomicBoolean failOnce = new AtomicBoolean(true);
		final ProcessModel model = new MultiAssetBlackScholesModel(new double[] { 100.0, 110.0 }, 0.02, new double[][] { { 0.2 }, { 0.3 } }) {
			@Override
			public RandomVariable[] getFactorLoading(final MonteCarloProcess process, final int timeIndex, final int component, final RandomVariable[] state) {
				if(timeIndex == 1 && component == 1 && failOnce.getAndSet(false)) {
					throw cause;
				}
				return super.getFactorLoading(process, timeIndex, component, state);
			}
		};
		final EulerSchemeFromProcessModel process = createProcess(model, Scheme.EULER);
		// Reading component 0 triggers the whole simulation. The failure must identify component 1.
		final RuntimeException failure = assertThrows(RuntimeException.class, () -> process.getProcessValue(2, 0));
		assertSame(cause, failure.getCause());
		assertTrue(failure.getMessage().contains("component 1"));
		assertTrue(failure.getMessage().contains("time index 2"));
		assertTrue(failure.getMessage().contains("time=0.5"));
		assertTrue(failure.getMessage().contains(cause.getMessage()));

		// Even earlier values and weights belong to an incomplete simulation.
		assertSame(failure, assertThrows(IllegalStateException.class, () -> process.getProcessValue(2, 0)).getCause());
		assertSame(failure, assertThrows(IllegalStateException.class, () -> process.getProcessValue(1, 0)).getCause());
		assertSame(failure, assertThrows(IllegalStateException.class, () -> process.getMonteCarloWeights(0)).getCause());
		assertEquals(0.1, process.clone().getMonteCarloWeights(2).doubleValue(), 1E-15);
	}

	@Test
	public void failedCorrectorDriftIsReportedWhenWeightsAreRequestedFirst() {
		final IllegalArgumentException cause = new IllegalArgumentException("Invalid drift");
		final BlackScholesModel model = new BlackScholesModel(100.0, 0.02, 0.2) {
			private int calls;

			@Override
			public RandomVariable[] getDrift(final MonteCarloProcess process, final int timeIndex, final RandomVariable[] state, final RandomVariable[] predictor) {
				if(++calls == 2) {
					throw cause;
				}
				return super.getDrift(process, timeIndex, state, predictor);
			}
		};
		final EulerSchemeFromProcessModel process = createProcess(model, Scheme.PREDICTOR_CORRECTOR);
		final RuntimeException failure = assertThrows(RuntimeException.class, () -> process.getMonteCarloWeights(1));
		assertSame(cause, failure.getCause());
		assertTrue(failure.getMessage().contains("drift"));
		assertTrue(failure.getMessage().contains("time index 0"));
		assertSame(failure, assertThrows(IllegalStateException.class, () -> process.getProcessValue(1, 0)).getCause());
	}

	@Test
	@DisabledIfSystemProperty(named = "net.finmath.montecarlo.process.EulerSchemeFromProcessModel.isUseMultiThreadding", matches = "(?i)false")
	public void interruptedWaitPreservesInterruptAndStopsWorker() throws InterruptedException {
		final Thread caller = Thread.currentThread();
		final CountDownLatch release = new CountDownLatch(1);
		final CountDownLatch workerInterrupted = new CountDownLatch(1);
		final BlackScholesModel model = new BlackScholesModel(100.0, 0.02, 0.2) {
			@Override
			public RandomVariable[] getFactorLoading(final MonteCarloProcess process, final int timeIndex, final int component, final RandomVariable[] state) {
				caller.interrupt();
				try {
					release.await(10, TimeUnit.SECONDS);
				} catch(final InterruptedException e) {
					workerInterrupted.countDown();
					Thread.currentThread().interrupt();
				}
				return super.getFactorLoading(process, timeIndex, component, state);
			}
		};
		final EulerSchemeFromProcessModel process = createProcess(model, Scheme.EULER);
		try {
			final RuntimeException failure = assertThrows(RuntimeException.class, () -> process.getProcessValue(1, 0));
			assertTrue(caller.isInterrupted());
			Thread.interrupted();
			assertTrue(failure.getCause() instanceof InterruptedException);
			assertTrue(workerInterrupted.await(5, TimeUnit.SECONDS));
		} finally {
			Thread.interrupted();
			release.countDown();
		}
	}
}

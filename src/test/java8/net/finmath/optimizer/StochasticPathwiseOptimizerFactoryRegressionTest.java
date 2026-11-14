package net.finmath.optimizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/** Regression tests for the pathwise factory's stopping and thread ownership contracts. */
public class StochasticPathwiseOptimizerFactoryRegressionTest {

	@Test
	public void configuredToleranceControlsImprovementAndRetainsIndependentPaths() throws SolverException {
		final StochasticOptimizer coarse = fitSquares(0.5), precise = fitSquares(1E-12);
		assertTrue(coarse.getIterations() < precise.getIterations(), "Configured tolerance must reach the actual optimizer.");
		assertTrue(coarse.getRootMeanSquaredError() > 1E-5);
		assertTrue(precise.getRootMeanSquaredError() < 1E-10);
		assertEquals(2, precise.getBestFitParameters()[0].get(0), 1E-10);
		assertEquals(3, precise.getBestFitParameters()[0].get(1), 1E-10);
	}

	@Test
	public void factoryRunsConcurrentDerivativesAndReleasesItsWorkers() throws Exception {
		final Thread caller = Thread.currentThread();
		final Set<Thread> workers = Collections.newSetFromMap(new ConcurrentHashMap<Thread, Boolean>());
		final CountDownLatch firstWorkers = new CountDownLatch(2);
		final AtomicInteger workerCalls = new AtomicInteger();
		final StochasticOptimizer optimizer = new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(30, 1E-12, 2).getOptimizer((parameters, values) -> {
			if(Thread.currentThread() != caller) {
				workers.add(Thread.currentThread());
				if(workerCalls.incrementAndGet() <= 2) {
					firstWorkers.countDown();
					try {
						if(!firstWorkers.await(5, TimeUnit.SECONDS)) { throw new SolverException("Configured derivative workers did not run concurrently."); }
					} catch(final InterruptedException exception) {
						Thread.currentThread().interrupt();
						throw new SolverException(exception);
					}
				}
			}
			values[0] = parameters[0]; values[1] = parameters[1];
		}, new RandomVariable[] { new Scalar(1), new Scalar(1) }, new RandomVariable[] { new Scalar(4), new Scalar(9) });
		optimizer.run();
		assertEquals(2, workers.size());
		assertEquals(4, optimizer.getBestFitParameters()[0].doubleValue(), 1E-10);
		assertEquals(9, optimizer.getBestFitParameters()[1].doubleValue(), 1E-10);
		for(final Thread worker : workers) {
			worker.join(2000);
			assertFalse(worker.isAlive(), "Internally owned derivative workers must terminate after run().");
		}
	}

	@Test
	public void callerOwnedExecutorRemainsAvailable() throws SolverException {
		final ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			final StochasticPathwiseLevenbergMarquardt optimizer = new StochasticPathwiseLevenbergMarquardt(
					new RandomVariable[] { new Scalar(1) }, new RandomVariable[] { new Scalar(2) }, null, null, 30, new Scalar(1E-12), executor) {
				private static final long serialVersionUID = 1L;
				@Override
				public void setValues(final RandomVariable[] parameters, final RandomVariable[] values) { values[0] = parameters[0]; }
			};
			optimizer.run();
			assertEquals(2, optimizer.getBestFitParameters()[0].doubleValue(), 1E-10);
			assertFalse(executor.isShutdown(), "An explicitly supplied executor belongs to its caller.");
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	public void unsupportedFiniteBoundsFailExplicitly() {
		final StochasticOptimizerFactory factory = new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(30, 1E-12, 1);
		final StochasticOptimizer.ObjectiveFunction objective = (parameters, values) -> values[0] = parameters[0];
		final RandomVariable[] initial = { new Scalar(1) }, target = { new Scalar(2) };
		assertThrows(IllegalArgumentException.class, () -> factory.getOptimizer(objective, initial, new RandomVariable[] { new Scalar(0) }, null, target));
		assertThrows(IllegalArgumentException.class, () -> factory.getOptimizer(objective, initial, null, new RandomVariable[] { new RandomVariableFromDoubleArray(0, new double[] { Double.POSITIVE_INFINITY, 3 }) }, target));
		factory.getOptimizer(objective, initial, new RandomVariable[] { new Scalar(Double.NEGATIVE_INFINITY) }, new RandomVariable[] { new Scalar(Double.POSITIVE_INFINITY) }, target);
		assertThrows(IllegalArgumentException.class, () -> new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(30, Double.NaN, 1));
	}

	private static StochasticOptimizer fitSquares(final double tolerance) throws SolverException {
		final StochasticOptimizer optimizer = new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(100, tolerance, 1).getOptimizer(
				(parameters, values) -> values[0] = parameters[0].squared(),
				new RandomVariable[] { new RandomVariableFromDoubleArray(0, new double[] { 1, 1 }) },
				new RandomVariable[] { new RandomVariableFromDoubleArray(0, new double[] { 4, 9 }) });
		optimizer.run();
		return optimizer;
	}
}

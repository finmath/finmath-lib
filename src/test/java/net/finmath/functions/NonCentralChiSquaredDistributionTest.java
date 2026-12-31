/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 16.12.2026
 */

package net.finmath.functions;

import org.apache.commons.math3.distribution.ChiSquaredDistribution;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link net.finmath.functions.NonCentralChiSquaredDistribution}.
 *
 * @author Christian Fries
 */
public class NonCentralChiSquaredDistributionTest {

	/**
	 * Tests the cumulative distribution function for non-centrality values below, at and above 1.
	 *
	 * The reference values are obtained from a Poisson mixture of central chi-square CDFs.
	 */
	@Test
	public void testCumulativeDistributionAcrossNonCentrality() {
		final double[][] referenceValues = {
				// { degreesOfFreedom, x, nonCentrality, reference value }
				{ 2.0, 2.0, 0.0,      0.6321205588 },
				{ 2.0, 2.0, 0.5,      0.5457370989 },
				{ 2.0, 2.0, 0.999999, 0.4698697797 },
				{ 2.0, 2.0, 1.0,      0.4698696378 },
				{ 4.0, 3.0, 0.3,      0.4059069520 },
				{ 3.0, 5.0, 0.8,      0.7312499166 },
				{ 2.0, 6.0, 0.1,      0.9426530715 }
		};

		for(final double[] referenceValue : referenceValues) {
			final double degreesOfFreedom = referenceValue[0];
			final double x = referenceValue[1];
			final double nonCentrality = referenceValue[2];
			final double expected = referenceValue[3];

			final double value = new NonCentralChiSquaredDistribution(degreesOfFreedom, nonCentrality).cumulativeDistribution(x);

			Assertions.assertEquals(expected, value, 1E-9, "CDF at df=" + degreesOfFreedom + ", x=" + x + ", non-centrality=" + nonCentrality);
		}
	}

	/**
	 * Tests that the cumulative distribution function with non-centrality 0 equals the central chi-square CDF.
	 */
	@Test
	public void testCumulativeDistributionWithZeroNonCentralityEqualsCentralChiSquared() {
		final double degreesOfFreedom = 2.0;
		final ChiSquaredDistribution centralChiSquared = new ChiSquaredDistribution(degreesOfFreedom);

		for(double x = 0.1; x <= 20.0; x += 0.1) {
			final double value = new NonCentralChiSquaredDistribution(degreesOfFreedom, 0.0).cumulativeDistribution(x);
			final double expected = centralChiSquared.cumulativeProbability(x);

			Assertions.assertEquals(expected, value, 1E-12, "CDF at x=" + x);
		}
	}
}

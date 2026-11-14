package net.finmath.marketdata2.model.curves.locallinearregression;

/**
 * Passive partition geometry shared with the primitive API. Arrays returned to
 * callers are copies; dates, interval boundaries and reference weights are not
 * differentiation inputs.
 */
public class Partition extends net.finmath.marketdata.model.curves.locallinearregression.Partition {
	/**
	 * Creates an immutable partition, sorting a copy of the supplied points.
	 * @param points Distinct finite partition points.
	 * @param weight Relative location of each interval reference point.
	 */
	public Partition(final double[] points, final double weight) {
		super(validatedCopy(points), weight);
		if(points.length < 2 || !Double.isFinite(weight)) {
			throw new IllegalArgumentException("Partition requires at least two points and a finite weight.");
		}
		for(int i=0; i<getLength(); i++) {
			if(!Double.isFinite(getPoint(i)) || (i>0 && getPoint(i) <= getPoint(i-1))) {
				throw new IllegalArgumentException("Partition points must be finite and distinct.");
			}
		}
	}

	/**
	 * Creates a partition with interval midpoints as reference points.
	 * @param points Distinct finite partition points.
	 */
	public Partition(final double[] points) {
		this(points, 0.5);
	}

	private static double[] validatedCopy(final double[] points) {
		if(points == null || points.length < 2) {
			throw new IllegalArgumentException("Partition requires at least two points.");
		}
		return points.clone();
	}

	@Override
	public double[] getPoints() {
		return super.getPoints().clone();
	}

	@Override
	public double[] getReferencePoints() {
		return super.getReferencePoints().clone();
	}
}

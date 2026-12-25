package com.livelyfishingspots;

import java.util.Random;

/**
 * Every fish's random numbers: a seedable Random with the range picks ThreadLocalRandom has. In game it's seeded at
 * random; the simulator seeds it to repeat a run exactly.
 */
final class FishRandom extends Random
{
	static final FishRandom SHARED = new FishRandom();

	/**
	 * A whole number from origin up to, not including, bound.
	 */
	public int nextInt(int origin, int bound)
	{
		if (origin >= bound)
		{
			throw new IllegalArgumentException("bound must be greater than origin");
		}
		return origin + nextInt(bound - origin);
	}

	/**
	 * A number from 0 up to, not including, bound.
	 */
	public double nextDouble(double bound)
	{
		if (!(bound > 0))
		{
			throw new IllegalArgumentException("bound must be positive");
		}
		return nextDouble() * bound;
	}

	/**
	 * A number from origin up to, not including, bound.
	 */
	public double nextDouble(double origin, double bound)
	{
		if (!(origin < bound))
		{
			throw new IllegalArgumentException("bound must be greater than origin");
		}
		// Rounding could reach bound.
		return Math.min(origin + nextDouble() * (bound - origin), Math.nextDown(bound));
	}
}

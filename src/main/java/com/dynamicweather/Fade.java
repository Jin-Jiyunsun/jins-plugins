package com.dynamicweather;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;

// How weather thins out from the player to nothing at its radius. Each drop, flake or speck only shows within its own
// distance of the player, picked so that together they're as dense as the fade at every distance.
// Distances here are squared, as a share of the radius squared.
class Fade
{
	// The distances looked up are evenly spaced.
	private static final int STEPS = 1024;

	// How much of the square around the player the fade leaves, from 0 to 1.
	final float share;
	// The share of drops, and of specks, which show no further than each distance.
	private final float[] drops = new float[STEPS + 1];
	private final float[] specks = new float[STEPS + 1];

	// Full density out to this share of the radius, then thinning out: a power of 1 is an even ease, higher drops off
	// sooner and leaves a long thin tail.
	Fade(float start, float power)
	{
		float inside = 1;
		float sum = 0;
		for (int i = 1; i <= STEPS; i++)
		{
			float density = i == STEPS ? 0 : density((float) Math.sqrt(i / (float) STEPS), start, power);
			specks[i] = 1 - density;
			// Drops are only placed where they show, so there are more of the ones showing over a wider area.
			sum += (inside - density) * (i - 0.5f) / STEPS;
			drops[i] = sum;
			inside = density;
		}
		for (int i = 1; i <= STEPS; i++)
		{
			drops[i] /= sum;
		}
		// The circle's share of the square around it, times the average density in it.
		share = (float) Math.PI / 4 * sum;
	}

	private static float density(float out, float start, float power)
	{
		if (out <= start)
		{
			return 1;
		}
		float t = (1 - out) / (1 - start);
		return (float) Math.pow(t * t * (3 - 2 * t), power);
	}

	// How far out a new drop shows. It should land evenly anywhere within that.
	float forDrop()
	{
		return pick(drops);
	}

	// The same for a speck, which can be anywhere in the square.
	float forSpeck()
	{
		return pick(specks);
	}

	// A random distance, given the share which are no further than each one.
	private static float pick(float[] shares)
	{
		float share = ThreadLocalRandom.current().nextFloat();
		int i = Arrays.binarySearch(shares, share);
		if (i < 0)
		{
			// Part of the way between two of them.
			i = Math.min(STEPS, -i - 1) - 1;
			return (i + (share - shares[i]) / (shares[i + 1] - shares[i])) / STEPS;
		}
		return i / (float) STEPS;
	}
}

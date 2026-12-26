package com.dynamicweather;

import java.util.Arrays;
import java.util.Random;
import net.runelite.api.Perspective;

// Gusts of wind: puffs and long blows, on their own or in bursts, with calm spells between and windier and quieter
// minutes. They sweep across the land, and follow the real time, so every player gets the same ones. How far a gust has
// carried things is known for any time, so drops can start where the wind will take them to their spot.
class Gusts
{
	// How long the shortest and longest gusts last and how long it can stay calm, in seconds, and the share of gusts
	// which come in bursts.
	static final float SHORTEST = 2;
	static final float LONGEST = 12;
	static final float CALM = 40;
	static final float BURSTS = 0.45f;
	// How fast they sweep, in tiles a second.
	static final float SWEEP = 14;
	// How far the wind swings to each side, as a share of the gusts' strength.
	static final float SWING = 0.3f;
	// They repeat after this many seconds.
	static final int PERIOD = 3600;
	// How far ahead or behind parts of a gust's front are, in seconds, and over how many tiles.
	private static final float RAGGED = 0.5f;
	private static final float RAGGED_TILES = 11;
	// How much of a second the clock may be put right by in each one.
	private static final double CORRECTION = 0.05;

	// Only the debug plugin changes these.
	float sweep = SWEEP;
	float swing = SWING;
	float strength = 1;

	// The wind over and under its average, up to about 1 at the peak of a strong gust, and how far it swings to a side.
	private final Track force = new Track(5);
	private final Track turn = new Track(2);
	// The wind at its weakest.
	private float least;
	private double time = -1;

	// Values at even steps through the period, and their sum so far in seconds.
	private static class Track
	{
		private final int steps;
		private final float[] values;
		private final float[] sums;

		private Track(int stepsPerSecond)
		{
			steps = stepsPerSecond;
			values = new float[PERIOD * steps + 1];
			sums = new float[PERIOD * steps + 1];
		}

		// Takes the average off, and adds up what's left.
		private void finish()
		{
			int length = values.length - 1;
			double average = 0;
			for (int i = 0; i < length; i++)
			{
				average += values[i];
			}
			average /= length;
			for (int i = 0; i < length; i++)
			{
				values[i] -= average;
			}
			values[length] = values[0];
			double sum = 0;
			for (int i = 0; i < length; i++)
			{
				sums[i] = (float) sum;
				sum += (values[i] + values[i + 1]) / 2 / steps;
			}
			sums[length] = sums[0];
		}

		private float at(double seconds)
		{
			double step = seconds * steps;
			double whole = Math.floor(step);
			int i = Math.floorMod((int) whole, values.length - 1);
			return values[i] + (values[i + 1] - values[i]) * (float) (step - whole);
		}

		// Exactly the sum of what at gives, so things it carries speed up and slow down smoothly.
		private float sumAt(double seconds)
		{
			double step = seconds * steps;
			double whole = Math.floor(step);
			int i = Math.floorMod((int) whole, values.length - 1);
			float in = (float) (step - whole);
			return sums[i] + (values[i] + (values[i + 1] - values[i]) * in / 2) * in / steps;
		}
	}

	Gusts()
	{
		build(SHORTEST, LONGEST, CALM, BURSTS);
	}

	void build(float shortest, float longest, float calm, float bursts)
	{
		float[] values = force.values;
		Arrays.fill(values, 0);
		Random r = new Random(117);
		float at = 0;
		while (at < PERIOD)
		{
			float windy = windiness(at);
			int count = r.nextFloat() < bursts ? 2 + r.nextInt(3) : 1;
			for (int gust = 0; gust < count; gust++)
			{
				float length = shortest + (longest - shortest) * (float) Math.pow(r.nextFloat(), 1.6);
				// They build up faster than they die down, some almost at once.
				float up = length * (0.2f + 0.25f * r.nextFloat());
				float peak = (0.4f + 0.7f * r.nextFloat()) * (0.7f + 0.3f * windy);
				blow(values, at, up, length, peak);
				// The next in a burst comes before this one is over, or soon after.
				at += length * (0.5f + 0.7f * r.nextFloat());
			}
			float wait = r.nextFloat();
			at += 1 + calm * wait * wait * (1 - 0.6f * windy);
		}
		for (int i = 0; i < values.length - 1; i++)
		{
			// Whole numbers of turns, so the end meets the start.
			double t = 2 * Math.PI * i / (values.length - 1);
			values[i] += 0.04 * Math.sin(t * 1261) + 0.03 * Math.sin(t * 2053 + 1);
		}
		force.finish();
		least = 0;
		for (float f : values)
		{
			least = Math.min(least, f);
		}
		for (int i = 0; i < turn.values.length - 1; i++)
		{
			double t = 2 * Math.PI * i / (turn.values.length - 1);
			turn.values[i] = (float) (0.45 * Math.sin(t * 217) + 0.35 * Math.sin(t * 431 + 2) + 0.2 * Math.sin(t * 773 + 4));
		}
		turn.finish();
	}

	private void blow(float[] values, float start, float up, float length, float peak)
	{
		int last = Math.min(values.length - 2, (int) ((start + length) * force.steps));
		for (int i = (int) Math.ceil(start * force.steps); i <= last; i++)
		{
			float t = i / (float) force.steps - start;
			values[i] = Math.max(values[i], peak * Quick.ease(t < up ? t / up : 1 - (t - up) / (length - up)));
		}
	}

	// How windy it is in general, from 0 to 1, changing over minutes.
	private static float windiness(float seconds)
	{
		double t = 2 * Math.PI * seconds / PERIOD;
		return (float) (0.5 + 0.3 * Math.sin(t * 7) + 0.2 * Math.sin(t * 17 + 2));
	}

	// Moves on by the time since the last frame. It's kept to the real time a little at a time, as putting it right at
	// once would show.
	void advance(float dt, long realMillis)
	{
		double real = realMillis / 1000.0 % PERIOD;
		double behind = Math.IEEEremainder(real - time, PERIOD);
		if (time < 0 || Math.abs(behind) > 20)
		{
			time = real;
			return;
		}
		double most = CORRECTION * dt;
		time = (time + dt + Math.max(-most, Math.min(most, behind - dt)) + PERIOD) % PERIOD;
	}

	// The gusts blowing in one direction, for this frame.
	Front front(float degrees, int baseX, int baseY)
	{
		return new Front(degrees, baseX, baseY);
	}

	class Front
	{
		// The way it blows, and to the side of that.
		final float east;
		final float north;
		private final double now;
		private final float delay;
		private final float ragged;
		private final float raggedFrom;

		private Front(float degrees, int baseX, int baseY)
		{
			east = (float) Math.cos(Math.toRadians(degrees));
			north = (float) Math.sin(Math.toRadians(degrees));
			// Measured across the world, so it's the same for every player and carries on through scene loads.
			now = time - (baseX * (double) east + baseY * (double) north) / sweep;
			delay = 1 / (sweep * Perspective.LOCAL_TILE_SIZE);
			ragged = 2 * Quick.PI / (RAGGED_TILES * Perspective.LOCAL_TILE_SIZE);
			raggedFrom = (float) ((baseY * (double) east - baseX * (double) north) / RAGGED_TILES % 1) * 2 * Quick.PI;
		}

		// How far through the gusts a place in the scene is. Later places have the gusts that earlier ones had before.
		double timeAt(float x, float y)
		{
			float across = y * east - x * north;
			return now - (x * east + y * north) * delay + RAGGED * Quick.sin(across * ragged + raggedFrom);
		}

		// How much stronger than its average the wind is, up to about 1; under 0 in a lull.
		float force(double time)
		{
			return force.at(time) * strength;
		}

		// The same from 0 at its weakest to about 1.
		float share(double time)
		{
			return Math.max(0, Math.min(1, (force.at(time) - least) / (1 - least)));
		}

		// How far a gust of one unit a second has carried things by a time, next to steady wind.
		float carried(double time)
		{
			return force.sumAt(time) * strength;
		}

		float turn(double time)
		{
			return turn.at(time) * swing * strength;
		}

		float turned(double time)
		{
			return turn.sumAt(time) * swing * strength;
		}
	}
}

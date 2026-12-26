package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class GustsTest
{
	private static Gusts at(long seconds)
	{
		Gusts gusts = new Gusts();
		gusts.advance(0, seconds * 1000);
		return gusts;
	}

	@Test
	public void carriedIsTheSumOfTheForce()
	{
		Gusts.Front wind = at(0).front(-5, 0, 0);
		double sum = wind.carried(100);
		for (double t = 100; t < 300; t += 0.01)
		{
			sum += wind.force(t + 0.005) * 0.01;
		}
		assertEquals(sum, wind.carried(300), 0.01);
	}

	@Test
	public void theyAverageOutAndRepeat()
	{
		Gusts.Front wind = at(0).front(-5, 0, 0);
		assertEquals(wind.carried(0), wind.carried(Gusts.PERIOD), 1e-4);
		assertEquals(wind.turned(0), wind.turned(Gusts.PERIOD), 1e-4);
		assertEquals(wind.force(12.3), wind.force(Gusts.PERIOD + 12.3), 1e-3);
		assertEquals(wind.force(Gusts.PERIOD - 0.01), wind.force(-0.01), 1e-3);
	}

	@Test
	public void thereAreGustsAndLulls()
	{
		Gusts.Front wind = at(0).front(-5, 0, 0);
		int strong = 0;
		int quiet = 0;
		int longest = 0;
		int shortest = Integer.MAX_VALUE;
		int spell = 0;
		int steps = Gusts.PERIOD * 10;
		for (int t = 0; t < steps; t++)
		{
			float share = wind.share(t / 10.0);
			strong += share > 0.5f ? 1 : 0;
			quiet += share < 0.2f ? 1 : 0;
			if (share < 0.2f)
			{
				spell++;
			}
			else if (spell > 0)
			{
				longest = Math.max(longest, spell);
				shortest = Math.min(shortest, spell);
				spell = 0;
			}
		}
		assertTrue("Strong " + strong, strong > steps / 12 && strong < steps / 3);
		assertTrue("Quiet " + quiet, quiet > steps / 4);
		// Calm spells last from a moment to half a minute.
		assertTrue("Longest calm " + longest, longest > 250);
		assertTrue("Shortest calm " + shortest, shortest < 20);
	}

	// A drop let go at any time must come down on its spot, moving smoothly all the way.
	@Test
	public void dropsStillEndOnTheirSpot()
	{
		Gusts gusts = at(1000);
		Drop drop = new Drop();
		drop.landEast = 5000;
		drop.landNorth = 7000;
		drop.ground = -200;
		drop.stopHeight = 400;
		drop.height = 3400;
		drop.driftEast = 0.8f;
		drop.pace = 1.1f;
		float fall = 2 * 128;
		float dt = 1 / 60f;
		long millis = 1_000_000;
		float lastEast = Float.NaN;
		while (drop.left() > 0)
		{
			Falling.move(drop, gusts.front(-5, 3200, 3200), 5 * 128, fall, 0);
			assertTrue(!(Math.abs(drop.east - lastEast) > (0.8f * fall * 1.1f + 1.5f * 5 * 128) * dt + 1));
			lastEast = drop.east;
			drop.height -= fall * drop.pace * dt;
			millis += 1000 / 60;
			gusts.advance(dt, millis);
		}
		drop.height = drop.stopHeight;
		Falling.move(drop, gusts.front(-5, 3200, 3200), 5 * 128, fall, 0);
		assertEquals(5000, drop.east, 0.01);
		assertEquals(7000, drop.north, 0.01);
		assertEquals(5000, lastEast, 20);
	}

	// Where a drop will be later on is where it then is, or it would be sent through walls it was meant to hit.
	@Test
	public void theWayDownIsKnownAhead()
	{
		Gusts gusts = at(1000);
		Drop drop = new Drop();
		drop.landEast = 5000;
		drop.landNorth = 7000;
		drop.height = 2000;
		drop.driftEast = 0.8f;
		float fall = 2 * 128;
		Drop ahead = new Drop();
		ahead.landEast = 5000;
		ahead.landNorth = 7000;
		ahead.driftEast = 0.8f;
		ahead.height = 500;
		Falling.move(ahead, gusts.front(-5, 3200, 3200), 5 * 128, fall, 1500 / fall);
		long millis = 1_000_000;
		while (drop.height > 500)
		{
			drop.height -= fall * 0.02f;
			millis += 20;
			gusts.advance(0.02f, millis);
		}
		Falling.move(drop, gusts.front(-5, 3200, 3200), 5 * 128, fall, 0);
		assertEquals(ahead.east, drop.east, 12);
		assertEquals(ahead.north, drop.north, 12);
	}

	@Test
	public void theyCarryOnThroughSceneLoads()
	{
		Gusts gusts = at(1234);
		double before = gusts.front(225, 3200, 3200).timeAt(6000, 8000);
		double after = gusts.front(225, 3240, 3160).timeAt(6000 - 40 * 128, 8000 + 40 * 128);
		assertEquals(before, after, 0.005);
	}

	@Test
	public void theyReachPlacesDownwindLater()
	{
		Gusts.Front wind = at(50).front(0, 0, 0);
		assertEquals(wind.timeAt(0, 0) - 1, wind.timeAt(14 * 128, 0), 1e-3);
	}
}

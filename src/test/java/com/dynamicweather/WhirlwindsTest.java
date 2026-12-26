package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class WhirlwindsTest
{
	private static final long TIME = 1_765_000_000_000L;

	// Blowing through at any angle, sand never gets far in a small step, even in and out of a whirlwind.
	@Test
	public void sandNeverJumps()
	{
		Whirlwinds whirlwinds = new Whirlwinds();
		whirlwinds.share = 1;
		whirlwinds.ready(3200, 2900, 104, TIME);
		int carried = 0;
		for (int degrees = 0; degrees < 360; degrees += 45)
		{
			float windEast = (float) Math.cos(Math.toRadians(degrees));
			float windNorth = (float) Math.sin(Math.toRadians(degrees));
			for (float side = -6000; side < 6000; side += 97)
			{
				float variety = Math.abs(side * 0.137f % 1);
				float lastEast = Float.NaN;
				float lastNorth = 0;
				for (float along = -6000; along < 6000; along += 2)
				{
					float x = 6656 + windEast * along - windNorth * side;
					float y = 6656 + windNorth * along + windEast * side;
					if (whirlwinds.carry(x, y, windEast, windNorth, variety))
					{
						carried++;
						x = whirlwinds.movedEast;
						y = whirlwinds.movedNorth;
						if (whirlwinds.shown < 0.05f)
						{
							lastEast = Float.NaN;
							continue;
						}
					}
					if (!Float.isNaN(lastEast))
					{
						float moved = (float) Math.hypot(x - lastEast, y - lastNorth);
						assertTrue("moved " + moved, moved < 7);
					}
					lastEast = x;
					lastNorth = y;
				}
			}
		}
		assertTrue(carried > 10_000);
	}

	@Test
	public void theyAreTheSameInEveryScene()
	{
		Whirlwinds one = new Whirlwinds();
		Whirlwinds other = new Whirlwinds();
		one.ready(3200, 2900, 104, TIME);
		other.ready(3240, 2860, 104, TIME);
		int carried = 0;
		for (int x = 45; x < 100; x++)
		{
			for (int y = 5; y < 60; y++)
			{
				boolean there = one.carry(x * 128, y * 128, 1, 0, 0.7f);
				assertEquals(there, other.carry((x - 40) * 128, (y + 40) * 128, 1, 0, 0.7f));
				if (there)
				{
					carried++;
					assertEquals(one.movedEast, other.movedEast + 40 * 128, 1);
					assertEquals(one.movedNorth, other.movedNorth - 40 * 128, 1);
				}
			}
		}
		assertTrue("carried " + carried, carried > 100);
	}
}

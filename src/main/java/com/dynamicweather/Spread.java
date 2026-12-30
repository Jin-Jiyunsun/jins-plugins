package com.dynamicweather;

import java.util.Arrays;
import net.runelite.api.Perspective;

// Remembers where drops were just sent, so new ones can go where there are none. Fully random spots leave clumps and gaps.
class Spread
{
	// In tiles. Weather reaches a little further than this, but there's hardly any that far out.
	private static final int SIZE = 128;
	// How many tiles around a spot are looked at.
	private static final int NEAR = 2;
	// How long a spot counts, in seconds. Longer evens them out less, as what landed there is gone by then.
	private static final float SECONDS = 0.35f;

	// The latest spot in each tile, in local units, and when it was picked.
	private final int[] east = new int[SIZE * SIZE];
	private final int[] north = new int[SIZE * SIZE];
	private final double[] picked = new double[SIZE * SIZE];
	private double now;

	Spread()
	{
		Arrays.fill(picked, Double.NEGATIVE_INFINITY);
	}

	void advance(float seconds)
	{
		now += seconds;
	}

	void add(int x, int y)
	{
		int i = index(x >> Perspective.LOCAL_COORD_BITS, y >> Perspective.LOCAL_COORD_BITS);
		east[i] = x;
		north[i] = y;
		picked[i] = now;
	}

	// The squared distance to the nearest recent spot, in local units, or the highest number if there's none nearby.
	long room(int x, int y)
	{
		int tileX = x >> Perspective.LOCAL_COORD_BITS;
		int tileY = y >> Perspective.LOCAL_COORD_BITS;
		long nearest = Long.MAX_VALUE;
		for (int dx = -NEAR; dx <= NEAR; dx++)
		{
			for (int dy = -NEAR; dy <= NEAR; dy++)
			{
				int i = index(tileX + dx, tileY + dy);
				if (now - picked[i] < SECONDS)
				{
					long toEast = east[i] - x;
					long toNorth = north[i] - y;
					nearest = Math.min(nearest, toEast * toEast + toNorth * toNorth);
				}
			}
		}
		return nearest;
	}

	private static int index(int tileX, int tileY)
	{
		return (tileX & SIZE - 1) * SIZE + (tileY & SIZE - 1);
	}
}

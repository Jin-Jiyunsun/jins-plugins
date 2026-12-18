package com.immersiveweather;

import static org.junit.Assert.assertSame;
import org.junit.Test;

public class RegionTest
{
	// A loaded scene with the margin Climate looks at, and the squares it looks up regions for, in tiles.
	private static final int SCENE = 184;
	private static final int SQUARE = 16;

	// Looking through only the regions and islands near an area must give the same answers as looking through them all.
	@Test
	public void lookingNearbyFindsTheSame()
	{
		for (int west = 1000; west < 4000; west += 64)
		{
			for (int south = 2500; south < 4200; south += 64)
			{
				check(west, south, SCENE, 7);
			}
		}
		for (int west = 1100; west < 3900; west += SQUARE)
		{
			for (int south = 2600; south < 4100; south += SQUARE)
			{
				check(west, south, SQUARE, 3);
			}
		}
	}

	// Every so many tiles across the area, and all along its edges, where it's closest.
	private static void check(int west, int south, int size, int step)
	{
		int east = west + size - 1;
		int north = south + size - 1;
		Region.Nearby regions = Region.nearby(west, south, east, north);
		Island[] islands = Island.within(west, south, east, north);
		for (int x = west; x <= east; x += step)
		{
			for (int y = south; y <= north; y += step)
			{
				same(x, y, regions, islands);
			}
		}
		for (int i = 0; i < size; i++)
		{
			same(west + i, south, regions, islands);
			same(west + i, north, regions, islands);
			same(west, south + i, regions, islands);
			same(east, south + i, regions, islands);
		}
	}

	private static void same(int x, int y, Region.Nearby regions, Island[] islands)
	{
		assertSame(x + "," + y, Region.at(x, y), regions.at(x, y));
		assertSame(x + "," + y, Island.at(x, y, Island.values()), Island.at(x, y, islands));
	}
}

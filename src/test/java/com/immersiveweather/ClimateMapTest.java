package com.immersiveweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import org.junit.BeforeClass;
import org.junit.Test;

public class ClimateMapTest
{
	private static ClimateMap map;

	@BeforeClass
	public static void load() throws Exception
	{
		map = ClimateMap.load();
	}

	// The shipped map reads back with the right places and water at a few well-known spots.
	@Test
	public void knownPlaces()
	{
		assertSame(Place.of(Region.MISTHALIN, false), place(3222, 3218));
		assertSame(Place.of(Region.DESERT, false), place(3293, 3174));
		assertSame(Place.of(Region.FROZEN_WASTES, true), place(2852, 3935));
		assertSame(Place.of(Region.ASGARNIA, true), place(3008, 3480));
		assertSame(Place.of(Island.LUNAR_ISLE), place(2104, 3912));
		assertEquals(true, water(3239, 3230));
		assertEquals(false, water(3222, 3218));
	}

	// Outside the map, nothing is known, so the plugin goes by the regions' marks.
	@Test
	public void outsideIsUnknown()
	{
		assertEquals(0, code(500, 3000));
		assertSame(Place.of(Region.at(500, 3000), false), new Climate(map, 500 - 52, 3000 - 52).at(52, 52));
	}

	private static Place place(int x, int y)
	{
		return ClimateMap.place(code(x, y) & ~ClimateMap.WATER);
	}

	private static boolean water(int x, int y)
	{
		return (code(x, y) & ClimateMap.WATER) != 0;
	}

	private static int code(int x, int y)
	{
		int[] codes = new int[1];
		map.column(x, y, codes);
		return codes[0];
	}
}

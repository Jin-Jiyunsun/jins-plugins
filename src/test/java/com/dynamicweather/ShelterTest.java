package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ShelterTest
{
	private static final int SIZE = 40;
	private static final float ROOF = 320;

	// A house of 6 by 6 tiles from 17, and how high the shelter reaches over a tile.
	private static float height(float degrees, int x, int y)
	{
		float[][] roofs = new float[SIZE][SIZE];
		for (int i = 0; i < SIZE; i++)
		{
			for (int j = 0; j < SIZE; j++)
			{
				roofs[i][j] = i >= 17 && i < 23 && j >= 17 && j < 23 ? ROOF : 0;
			}
		}
		double angle = Math.toRadians(degrees);
		return Shelter.behind(roofs, 2, (float) Math.cos(angle), (float) Math.sin(angle))[x][y];
	}

	// It slopes down behind the house and there's none in front of it or beside it, whichever way the wind blows.
	@Test
	public void onlyBehindTheHouse()
	{
		for (int turn = 0; turn < 4; turn++)
		{
			double angle = Math.toRadians(turn * 90);
			int east = (int) Math.round(Math.cos(angle));
			int north = (int) Math.round(Math.sin(angle));
			int middle = 20;
			// Even sizes have no middle tile, so it's 3 tiles to the edge one way and 4 the other.
			int edge = east + north > 0 ? 2 : 3;
			float last = ROOF;
			for (int d = 1; d <= 4; d++)
			{
				float height = height(turn * 90, middle + east * (edge + d), middle + north * (edge + d));
				assertEquals(ROOF - d * 64, height, 12);
				assertTrue(height < last);
				last = height;
			}
			assertTrue(height(turn * 90, middle + east * (edge + 7), middle + north * (edge + 7)) < 0);
			assertTrue(height(turn * 90, middle - east * 5, middle - north * 5) < 0);
			assertTrue(height(turn * 90, middle + north * 5, middle + east * 5) < 0);
		}
	}

	@Test
	public void southWestWind()
	{
		assertEquals(ROOF, height(225, 17, 17), 0);
		assertTrue(height(225, 15, 15) > 100);
		assertTrue(height(225, 11, 11) < 0);
		assertTrue(height(225, 24, 24) < 0);
		assertTrue(height(225, 24, 16) < 0);
	}
}

package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class LandingTest
{
	private static Landed landed()
	{
		return new Landed(0, 0, 0, 0, 1, 0, 1);
	}

	@Test
	public void slantedDropsEndOnTheirSpotOnRoofs()
	{
		Drop drop = new Drop();
		drop.landEast = 1000;
		drop.landNorth = 2000;
		drop.ground = -300;
		drop.driftEast = 1.2f;
		drop.driftNorth = -0.6f;
		for (int roof : new int[]{0, 700})
		{
			drop.stopHeight = roof;
			drop.height = roof;
			Falling.move(drop, null, 0, 1000, 0);
			assertEquals(1000, drop.east, 0);
			assertEquals(2000, drop.north, 0);
			assertEquals(-300 - roof, drop.down, 0);
		}
	}

	@Test
	public void liesAlongTheSlope()
	{
		// Heights count downwards: 64 lower to the east and 32 higher to the north over one tile.
		Landed l = landed();
		Terrain.tilt(l, -100, -36, -132, -68, 0.3f, 0.8f, 128);
		assertEquals(0.5f, l.slopeEast, 1e-6);
		assertEquals(-0.25f, l.slopeNorth, 1e-6);
		assertEquals(10 * 0.5f - 4 * 0.25f, l.drop(10, 4), 1e-6);
	}

	@Test
	public void liesLevelOnLevelGround()
	{
		Landed l = landed();
		Terrain.tilt(l, -100, -100, -100, -100, 0.5f, 0.5f, 128);
		assertEquals(0, l.drop(10, 4), 0);
	}

	@Test
	public void neverStandsOnEnd()
	{
		Landed l = landed();
		Terrain.tilt(l, 0, 5000, 0, 5000, 0.5f, 0.5f, 32);
		assertEquals(2, l.slopeEast, 0);
		assertEquals(0, l.slopeNorth, 0);
	}
}

package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class WallsTest
{
	// A wall 240 high and 16 thick on the west side of tile 10, 10, and one on its south side, a floor up.
	private static Walls walls()
	{
		Walls walls = new Walls(104, 104, null);
		walls.put(0, 10, 10, 0, -240, 0, 0, 16);
		walls.put(1, 10, 10, 1, -480, -240, -16, 0);
		return walls;
	}

	@Test
	public void dropsHitTheSideTheyComeFrom()
	{
		Walls walls = walls();
		assertEquals(Walls.WEST, walls.hit(1270, -110, 1340, 1300, -90, 1340));
		assertEquals(1280, walls.hitEast, 0);
		assertEquals(1340, walls.hitNorth, 0);
		assertEquals(-103, walls.hitDown);
		assertEquals(Roofs.pack(0, 10, 10), walls.hitTile);
		assertEquals(Walls.EAST, walls.hit(1300, -110, 1340, 1270, -90, 1340));
		assertEquals(1296, walls.hitEast, 0);
		assertEquals(Walls.SOUTH, walls.hit(1340, -310, 1270, 1340, -290, 1300));
		assertEquals(1264, walls.hitNorth, 0);
		assertEquals(Roofs.pack(1, 10, 10), walls.hitTile);
		assertEquals(Walls.NORTH, walls.hit(1340, -310, 1300, 1340, -290, 1270));
	}

	@Test
	public void dropsPassOverUnderAndBesideThem()
	{
		Walls walls = walls();
		assertEquals(Walls.NONE, walls.hit(1270, -300, 1340, 1300, -260, 1340));
		assertEquals(Walls.NONE, walls.hit(1340, -200, 1270, 1340, -190, 1300));
		assertEquals(Walls.NONE, walls.hit(1270, -110, 1500, 1300, -90, 1500));
		assertEquals(Walls.NONE, walls.hit(1290, -110, 1340, 1300, -90, 1340));
	}

	@Test
	public void theFirstOneCrossedCounts()
	{
		Walls walls = new Walls(104, 104, null);
		walls.put(0, 10, 9, 0, -240, 0, 0, 16);
		walls.put(0, 9, 10, 1, -240, 0, 0, 16);
		assertEquals(Walls.WEST, walls.hit(1275, -110, 1240, 1305, -90, 1285));
		assertEquals(Walls.SOUTH, walls.hit(1240, -110, 1275, 1285, -90, 1305));
	}

	@Test
	public void topsAreKnownOnlyAroundWalls()
	{
		Walls walls = walls();
		assertEquals(-480, walls.topNear(1300, 1300));
		assertEquals(-480, walls.topNear(2200, 1300));
		assertEquals(Roofs.NONE, walls.topNear(4000, 1300));
		assertEquals(Roofs.NONE, walls.topNear(-5000, 1300));
	}
}

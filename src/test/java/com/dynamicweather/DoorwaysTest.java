package com.dynamicweather;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.CollisionDataFlag;
import org.junit.Test;

public class DoorwaysTest
{
	@Test
	public void wallsBlockFromEitherSide()
	{
		int[][] flags = new int[3][3];
		assertFalse(Doorways.isWall(flags, 0, 1, 1, 1));
		flags[1][1] = CollisionDataFlag.BLOCK_MOVEMENT_WEST | CollisionDataFlag.BLOCK_MOVEMENT_NORTH;
		assertTrue(Doorways.isWall(flags, 0, 1, 1, 1));
		assertTrue(Doorways.isWall(flags, 1, 1, 0, 1));
		assertTrue(Doorways.isWall(flags, 1, 2, 1, 1));
		assertTrue(Doorways.isWall(flags, 1, 1, 1, 2));
		assertFalse(Doorways.isWall(flags, 2, 1, 1, 1));
		assertFalse(Doorways.isWall(flags, 1, 0, 1, 1));
	}
}

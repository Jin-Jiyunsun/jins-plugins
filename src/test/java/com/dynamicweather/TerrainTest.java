package com.dynamicweather;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class TerrainTest
{
	private static final int[] A = {0, 0};
	private static final int[] B = {1, 2};
	private static final int[] C = {2, 3};
	private static final int[] SHOWN = {0, 0};

	@Test
	public void planksAcrossATileAreAFloor()
	{
		assertTrue(isFloor(64, 8, SHOWN));
	}

	@Test
	public void smallHighAndHiddenThingsAreNot()
	{
		assertFalse("A small mat", isFloor(40, 8, SHOWN));
		assertFalse("Something overhead", isFloor(64, -200, SHOWN));
		assertFalse("Not drawn", isFloor(64, 8, new int[]{-2, -2}));
	}

	// A square lying flat, reaching this far each way from the middle of the tile.
	private static boolean isFloor(float reach, float down, int[] colours)
	{
		return Terrain.isFloor(new float[]{-reach, reach, reach, -reach}, new float[]{down, down, down, down},
			new float[]{-reach, -reach, reach, reach}, A, B, C, colours, 2);
	}
}

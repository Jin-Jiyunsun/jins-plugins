package com.immersiveweather;

import net.runelite.api.Constants;
import net.runelite.api.WorldView;

// Which region each tile of the loaded scene is in, whether it's cold enough there to snow, and whether it's water,
// read from the map worked out ahead. Anywhere the map doesn't cover goes by the nearest region's marks.
class Climate
{
	private static final int TILES = Constants.SCENE_SIZE;
	// Regions are looked up among those that could be nearest in each square of this many tiles.
	private static final int SQUARE = 16;
	private static final int SQUARES = (TILES + SQUARE - 1) / SQUARE;

	private final int baseX;
	private final int baseY;
	private final Place[][] places = new Place[TILES][TILES];
	private final boolean[][] water = new boolean[TILES][TILES];
	// Each square's regions, worked out only where the map doesn't cover.
	private final Region.Nearby[] regions = new Region.Nearby[SQUARES * SQUARES];

	// The scene with the given corner, in world coordinates. The map may be null if it couldn't be read.
	Climate(ClimateMap map, int baseX, int baseY)
	{
		this.baseX = baseX;
		this.baseY = baseY;
		int[] codes = new int[TILES];
		for (int x = 0; x < TILES; x++)
		{
			if (map != null)
			{
				map.column(baseX + x, baseY, codes);
			}
			for (int y = 0; y < TILES; y++)
			{
				Place place = ClimateMap.place(codes[y] & ~ClimateMap.WATER);
				places[x][y] = place != null ? place : Place.of(regionAt(x, y), false);
				water[x][y] = (codes[y] & ClimateMap.WATER) != 0;
			}
		}
	}

	// The place a tile of the scene is in, or the nearest tile that's in the scene.
	Place at(int sceneX, int sceneY)
	{
		return places[Math.max(0, Math.min(TILES - 1, sceneX))][Math.max(0, Math.min(TILES - 1, sceneY))];
	}

	boolean isWaterAt(int sceneX, int sceneY)
	{
		return sceneX >= 0 && sceneY >= 0 && sceneX < TILES && sceneY < TILES && water[sceneX][sceneY];
	}

	boolean isFor(WorldView wv)
	{
		return baseX == wv.getBaseX() && baseY == wv.getBaseY();
	}

	// The region of a tile of the scene, from the marks.
	private Region regionAt(int sceneX, int sceneY)
	{
		int square = sceneX / SQUARE * SQUARES + sceneY / SQUARE;
		if (regions[square] == null)
		{
			int west = baseX + sceneX / SQUARE * SQUARE;
			int south = baseY + sceneY / SQUARE * SQUARE;
			regions[square] = Region.nearby(west, south, west + SQUARE - 1, south + SQUARE - 1);
		}
		return regions[square].at(baseX + sceneX, baseY + sceneY);
	}
}

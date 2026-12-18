package com.immersiveweather;

import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;

// The loaded scene's ground and roofs on one floor, read once so they're quick to look up many times a frame.
// Places are in local coordinates; heights count downwards, as the game's do.
class Terrain
{
	// Roof heights aren't known, so a roof is taken to be about one storey above its top floor.
	private static final int ROOF_ABOVE_FLOOR = 300;
	private static final int TILE = Perspective.LOCAL_TILE_SIZE;

	final int plane;
	private final int sizeX;
	private final int sizeY;
	private final int[][][] heights;
	// The floor each tile's ground is on: the one above where a bridge crosses it.
	private final byte[][] level;
	private final boolean[][] roofed;
	// The height of the top roofed floor over each roofed tile.
	private final int[][] roofFloor;

	Terrain(WorldView wv)
	{
		plane = wv.getPlane();
		sizeX = wv.getSizeX();
		sizeY = wv.getSizeY();
		heights = wv.getTileHeights();
		byte[][][] settings = wv.getTileSettings();
		level = new byte[sizeX][sizeY];
		roofed = new boolean[sizeX][sizeY];
		roofFloor = new int[sizeX][sizeY];
		for (int x = 0; x < sizeX; x++)
		{
			for (int y = 0; y < sizeY; y++)
			{
				level[x][y] = (byte) (plane < 3 && (settings[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0 ? plane + 1 : plane);
				int top = plane;
				while (top < settings.length && (settings[top][x][y] & Constants.TILE_FLAG_UNDER_ROOF) != 0)
				{
					top++;
				}
				roofed[x][y] = top > plane;
				// The highest roofed floor is the one below where the flags stop. Floors above are hidden while
				// you're indoors, so the building's full height is used.
				roofFloor[x][y] = roofed[x][y] ? heights[top - 1][x][y] : 0;
			}
		}
	}

	// The height of the ground, worked out as the game does, or 0 off the scene.
	int height(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		if (sx < 0 || sy < 0 || sx >= sizeX || sy >= sizeY)
		{
			return 0;
		}
		int[][] h = heights[level[sx][sy]];
		int fx = x & (TILE - 1);
		int fy = y & (TILE - 1);
		int south = fx * h[sx + 1][sy] + (TILE - fx) * h[sx][sy] >> Perspective.LOCAL_COORD_BITS;
		int north = h[sx][sy + 1] * (TILE - fx) + fx * h[sx + 1][sy + 1] >> Perspective.LOCAL_COORD_BITS;
		return (TILE - fy) * south + fy * north >> Perspective.LOCAL_COORD_BITS;
	}

	boolean isRoofed(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		return sx >= 0 && sy >= 0 && sx < sizeX && sy < sizeY && roofed[sx][sy];
	}

	// Height above the given ground where something coming down meets the roof, or 0 if the tile is open.
	int roofHeight(int x, int y, int ground)
	{
		return isRoofed(x, y) ? ground - roofFloor[x >> Perspective.LOCAL_COORD_BITS][y >> Perspective.LOCAL_COORD_BITS] + ROOF_ABOVE_FLOOR : 0;
	}
}

package com.dynamicweather;

import net.runelite.api.Perspective;

// Where buildings keep the wind off: a wedge as high as the roof right behind them, sloping down to the ground further on.
// Sand only blows above it. It follows the ground, so houses below a slope have one too. It's worked out once for each
// scene, as the height above the ground in the middle of every tile.
class Shelter
{
	// How far behind a building it reaches, next to the building's height.
	static final float LENGTH = 2.5f;
	// How much of the wind on each side mixes in for every tile, which rounds the edges off and closes narrow ones sooner.
	private static final float MIXING = 0.12f;
	// Out in the open it counts as this high, well under the ground.
	private static final float OPEN = -150;
	private static final int TILE = Perspective.LOCAL_TILE_SIZE;

	// Only the debug plugin changes this.
	float length = LENGTH;

	private float[][] heights;
	// What it was worked out from.
	private Terrain terrain;
	private boolean roofsKnown;
	private float forLength;
	private float forEast;
	private float forNorth;

	// Works it out again if anything it goes by is different, or once the roofs are all read.
	void find(Terrain terrain, int sizeX, int sizeY, float windEast, float windNorth)
	{
		if (terrain == this.terrain && roofsKnown == terrain.hasRoofs() && forLength == length && forEast == windEast && forNorth == windNorth)
		{
			return;
		}
		this.terrain = terrain;
		roofsKnown = terrain.hasRoofs();
		forLength = length;
		forEast = windEast;
		forNorth = windNorth;
		float[][] roofs = new float[sizeX][sizeY];
		for (int x = 0; x < sizeX; x++)
		{
			for (int y = 0; y < sizeY; y++)
			{
				int east = x * TILE + TILE / 2;
				int north = y * TILE + TILE / 2;
				roofs[x][y] = terrain.isRoofedTile(x, y) ? terrain.roofHeight(east, north, terrain.height(east, north)) : 0;
			}
		}
		heights = behind(roofs, length, windEast, windNorth);
	}

	// How high the shelter is on each tile, going downwind row by row from the roofs, which are given as 0 where there's none.
	static float[][] behind(float[][] roofs, float length, float windEast, float windNorth)
	{
		int sizeX = roofs.length;
		int sizeY = roofs[0].length;
		boolean alongX = Math.abs(windEast) >= Math.abs(windNorth);
		float major = alongX ? windEast : windNorth;
		float minor = alongX ? windNorth : windEast;
		int rows = alongX ? sizeX : sizeY;
		int columns = alongX ? sizeY : sizeX;
		int step = major > 0 ? 1 : -1;
		float aside = minor / Math.abs(major);
		float drop = length <= 0 ? Short.MAX_VALUE : TILE / Math.abs(major) / length;
		float[][] heights = new float[sizeX][sizeY];
		for (int i = 0; i < rows; i++)
		{
			int row = step > 0 ? i : rows - 1 - i;
			for (int column = 0; column < columns; column++)
			{
				int x = alongX ? row : column;
				int y = alongX ? column : row;
				float height = roofs[x][y] > 0 ? roofs[x][y] : OPEN;
				if (i > 0)
				{
					float from = column - aside;
					float before = (1 - 2 * MIXING) * at(heights, alongX, row - step, from)
						+ MIXING * (at(heights, alongX, row - step, from - 1) + at(heights, alongX, row - step, from + 1));
					height = Math.max(height, before - drop);
				}
				heights[x][y] = height;
			}
		}
		return heights;
	}

	// The height between two tiles of a row.
	private static float at(float[][] heights, boolean alongX, int row, float column)
	{
		int last = (alongX ? heights[0].length : heights.length) - 1;
		float in = Math.max(0, Math.min(last, column));
		int first = Math.min(last - 1, (int) in);
		float a = alongX ? heights[row][first] : heights[first][row];
		float b = alongX ? heights[row][first + 1] : heights[first + 1][row];
		return a + (b - a) * (in - first);
	}

	// How high it is at a spot, under 0 where there's none.
	float heightAt(float east, float north)
	{
		return Sand.sample(heights, east - TILE / 2f, north - TILE / 2f);
	}

	void forget()
	{
		terrain = null;
	}
}

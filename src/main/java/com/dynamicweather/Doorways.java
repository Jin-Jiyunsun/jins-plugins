package com.dynamicweather;

import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

// How far inside buildings the wind reaches: in through open doorways it blows at, and on from there. It goes by what
// the game blocks walking with, so walls, windows and closed doors keep it out.
class Doorways
{
	// How many tiles in it can get.
	static final int DEEPEST = 4;
	// The wind only turns into directions it blows at least this much towards.
	private static final float LEAST_SHARE = 0.3f;

	// Tiles from the nearest doorway, counting from 1, or 0 where the wind doesn't reach. The first tile is west and
	// south of the player.
	private byte[][] depths = new byte[0][];
	private int firstX;
	private int firstY;

	void find(WorldView wv, Terrain terrain, LocalPoint centre, int reach, float windEast, float windNorth)
	{
		int size = 2 * reach + 1;
		depths = new byte[size][size];
		firstX = centre.getSceneX() - reach;
		firstY = centre.getSceneY() - reach;
		CollisionData[] maps = wv.getCollisionMaps();
		CollisionData map = maps == null ? null : maps[wv.getPlane()];
		if (map == null)
		{
			return;
		}
		int[][] flags = map.getFlags();
		int stepX = Math.abs(windEast) >= LEAST_SHARE ? (int) Math.signum(windEast) : 0;
		int stepY = Math.abs(windNorth) >= LEAST_SHARE ? (int) Math.signum(windNorth) : 0;
		for (int depth = 1; depth <= DEEPEST; depth++)
		{
			for (int i = 0; i < size; i++)
			{
				for (int j = 0; j < size; j++)
				{
					int x = firstX + i;
					int y = firstY + j;
					if (depths[i][j] == 0 && terrain.isRoofedTile(x, y)
						&& (stepX != 0 && lets(flags, terrain, x - stepX, y, x, y, depth) || stepY != 0 && lets(flags, terrain, x, y - stepY, x, y, depth)))
					{
						depths[i][j] = (byte) depth;
					}
				}
			}
		}
	}

	// Whether the wind gets from a tile to the one next to it, having come this deep.
	private boolean lets(int[][] flags, Terrain terrain, int fromX, int fromY, int toX, int toY, int depth)
	{
		if (fromX < 0 || fromY < 0 || toX < 0 || toY < 0 || Math.max(fromX, toX) >= flags.length || Math.max(fromY, toY) >= flags[0].length)
		{
			return false;
		}
		boolean there = depth == 1 ? !terrain.isRoofedTile(fromX, fromY) : at(fromX, fromY) == depth - 1;
		return there && !isWall(flags, fromX, fromY, toX, toY);
	}

	static boolean isWall(int[][] flags, int fromX, int fromY, int toX, int toY)
	{
		int from = flags[fromX][fromY];
		int to = flags[toX][toY];
		if (toX > fromX)
		{
			return (from & CollisionDataFlag.BLOCK_MOVEMENT_EAST) != 0 || (to & CollisionDataFlag.BLOCK_MOVEMENT_WEST) != 0;
		}
		if (toX < fromX)
		{
			return (from & CollisionDataFlag.BLOCK_MOVEMENT_WEST) != 0 || (to & CollisionDataFlag.BLOCK_MOVEMENT_EAST) != 0;
		}
		if (toY > fromY)
		{
			return (from & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) != 0 || (to & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) != 0;
		}
		return (from & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) != 0 || (to & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) != 0;
	}

	private int at(int sceneX, int sceneY)
	{
		int i = sceneX - firstX;
		int j = sceneY - firstY;
		return i < 0 || j < 0 || i >= depths.length || j >= depths.length ? 0 : depths[i][j];
	}

	// How many tiles in from a doorway a roofed place is, or 0 if the wind doesn't reach it.
	int depthAt(float east, float north)
	{
		return at((int) east >> Perspective.LOCAL_COORD_BITS, (int) north >> Perspective.LOCAL_COORD_BITS);
	}
}

package com.dynamicweather;

import java.util.Arrays;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Renderable;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;

// The loaded scene's straight walls, tall enough to be a building's, read a few columns of tiles a frame as roofs are.
// Places are in local coordinates; heights count downwards, as the game's do.
@Slf4j
class Walls
{
	// Which way a wall faces the drop that hit it.
	static final int NONE = 0;
	static final int WEST = 1;
	static final int EAST = 2;
	static final int SOUTH = 3;
	static final int NORTH = 4;
	// Lower ones are fences and such.
	private static final int LEAST_HEIGHT = 160;
	// A model is a straight wall if it's no thicker than this, at least this long, and this far from its tile's middle.
	private static final float MOST_THICKNESS = 50;
	private static final float LEAST_LENGTH = 90;
	private static final float LEAST_OFFSET = 30;
	private static final int TILE = Perspective.LOCAL_TILE_SIZE;
	private static final int CHUNK_BITS = 3;
	// Numbers kept for each wall: its top, its bottom, and its two faces, from the line between the tiles.
	private static final int NUMBERS = 4;

	private final int sizeX;
	private final int sizeY;
	private final Tile[][][] tiles;
	private final int floors;
	// For each tile with walls, on each floor, the one on its west side and then the one on its south side.
	private final short[][][] walls;
	// The top of the highest one in or beside each square of 8 tiles.
	private final short[][] tops;
	private int floor;
	private int column;
	private long spent;
	private int frames;
	private int objects;

	// Where the last drop checked hit one.
	float hitEast;
	float hitNorth;
	int hitDown;
	int hitTile;
	// How far along the line it was given that was, from 0 to 1.
	float hitShare;

	Walls(WorldView wv)
	{
		this(wv.getSizeX(), wv.getSizeY(), wv.getScene() == null ? null : wv.getScene().getTiles());
	}

	Walls(int sizeX, int sizeY, Tile[][][] tiles)
	{
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		this.tiles = tiles;
		floors = tiles == null ? 0 : tiles.length;
		walls = new short[sizeX + 1][sizeY + 1][];
		tops = new short[(sizeX >> CHUNK_BITS) + 1][(sizeY >> CHUNK_BITS) + 1];
		for (short[] column : tops)
		{
			Arrays.fill(column, Roofs.NONE);
		}
	}

	boolean isRead()
	{
		return floor >= floors;
	}

	// Reads columns of tiles until the time given, in nanoseconds, is used up or every wall is read.
	void read(long budget)
	{
		if (isRead())
		{
			return;
		}
		long start = System.nanoTime();
		do
		{
			for (int y = 0; y < sizeY; y++)
			{
				Tile tile = tiles[floor][column][y];
				WallObject wall = tile == null ? null : tile.getWallObject();
				if (wall != null)
				{
					add(wall, floor, column, y);
				}
			}
			if (++column == sizeX)
			{
				column = 0;
				floor++;
			}
		}
		while (!isRead() && System.nanoTime() - start < budget);
		spent += System.nanoTime() - start;
		frames++;
		if (isRead())
		{
			log.debug("Walls read: {} in {} ms over {} frames", objects, spent / 100_000 / 10.0, frames);
		}
	}

	// Whether a tile has a tall wall on a side, given as the game does: 1 for west, 2 north, 4 east and 8 south.
	static boolean isWalled(Tile tile, int side)
	{
		WallObject wall = tile == null ? null : tile.getWallObject();
		return wall != null && (wall.getOrientationA() == side && isTall(wall.getRenderable1())
			|| wall.getOrientationB() == side && isTall(wall.getRenderable2()));
	}

	private static boolean isTall(Renderable renderable)
	{
		if (!(renderable instanceof Model))
		{
			return false;
		}
		Model model = (Model) renderable;
		float top = 0;
		for (int v = 0; v < model.getVerticesCount(); v++)
		{
			top = Math.min(top, model.getVerticesY()[v]);
		}
		return top <= -LEAST_HEIGHT;
	}

	// Puts in a wall which has appeared, such as a door closing.
	void add(WallObject wall, int plane, int x, int y)
	{
		add(wall.getRenderable1(), wall, plane, x, y);
		add(wall.getRenderable2(), wall, plane, x, y);
	}

	// Takes out the walls around a tile, for one of them that has gone, and puts back the others.
	void remove(int plane, int x, int y)
	{
		clear(plane, x, y, 0);
		clear(plane, x, y, 1);
		clear(plane, x + 1, y, 0);
		clear(plane, x, y + 1, 1);
		for (int[] side : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}})
		{
			int otherX = x + side[0];
			int otherY = y + side[1];
			if (otherX >= 0 && otherY >= 0 && otherX < sizeX && otherY < sizeY && tiles != null)
			{
				Tile tile = tiles[plane][otherX][otherY];
				if (tile != null && tile.getWallObject() != null)
				{
					add(tile.getWallObject(), plane, otherX, otherY);
				}
			}
		}
	}

	private void clear(int plane, int x, int y, int side)
	{
		if (x <= sizeX && y <= sizeY && walls[x][y] != null)
		{
			int i = (plane * 2 + side) * NUMBERS;
			walls[x][y][i] = walls[x][y][i + 1] = 0;
		}
	}

	private void add(Renderable renderable, WallObject wall, int plane, int x, int y)
	{
		Model model = renderable instanceof Model ? (Model) renderable : renderable == null ? null : renderable.getModel();
		if (model == null)
		{
			return;
		}
		float[] vx = model.getVerticesX();
		float[] vy = model.getVerticesY();
		float[] vz = model.getVerticesZ();
		float west = Float.MAX_VALUE, east = -Float.MAX_VALUE, south = Float.MAX_VALUE, north = -Float.MAX_VALUE;
		float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
		for (int v = 0; v < model.getVerticesCount(); v++)
		{
			west = Math.min(west, vx[v]);
			east = Math.max(east, vx[v]);
			south = Math.min(south, vz[v]);
			north = Math.max(north, vz[v]);
			top = Math.min(top, vy[v]);
			bottom = Math.max(bottom, vy[v]);
		}
		if (bottom - top < LEAST_HEIGHT)
		{
			return;
		}
		// Where the model's middle is in its tile.
		float offX = wall.getX() - (x * TILE + TILE / 2f);
		float offY = wall.getY() - (y * TILE + TILE / 2f);
		if (east - west <= MOST_THICKNESS && north - south >= LEAST_LENGTH && Math.abs(west + east) / 2 >= LEAST_OFFSET)
		{
			int side = west + east > 0 ? 1 : 0;
			float line = side * TILE - TILE / 2f;
			put(plane, x + side, y, 0, wall.getZ() + top, wall.getZ() + bottom, west + offX - line, east + offX - line);
		}
		else if (north - south <= MOST_THICKNESS && east - west >= LEAST_LENGTH && Math.abs(south + north) / 2 >= LEAST_OFFSET)
		{
			int side = south + north > 0 ? 1 : 0;
			float line = side * TILE - TILE / 2f;
			put(plane, x, y + side, 1, wall.getZ() + top, wall.getZ() + bottom, south + offY - line, north + offY - line);
		}
	}

	void put(int plane, int x, int y, int side, float top, float bottom, float from, float to)
	{
		if (walls[x][y] == null)
		{
			walls[x][y] = new short[4 * 2 * NUMBERS];
		}
		int i = (plane * 2 + side) * NUMBERS;
		short[] w = walls[x][y];
		w[i] = (short) top;
		w[i + 1] = (short) bottom;
		w[i + 2] = (short) from;
		w[i + 3] = (short) to;
		objects++;
		// Drops coming from the next square over can hit it too.
		int chunkX = x >> CHUNK_BITS;
		int chunkY = y >> CHUNK_BITS;
		for (int cx = Math.max(0, chunkX - 1); cx <= Math.min(tops.length - 1, chunkX + 1); cx++)
		{
			for (int cy = Math.max(0, chunkY - 1); cy <= Math.min(tops[0].length - 1, chunkY + 1); cy++)
			{
				tops[cx][cy] = (short) Math.min(tops[cx][cy], top);
			}
		}
	}

	// The top of the highest wall somewhere around a place, or Roofs.NONE without any.
	int topNear(float east, float north)
	{
		int x = (int) east >> Perspective.LOCAL_COORD_BITS + CHUNK_BITS;
		int y = (int) north >> Perspective.LOCAL_COORD_BITS + CHUNK_BITS;
		return x >= 0 && y >= 0 && x < tops.length && y < tops[0].length ? tops[x][y] : Roofs.NONE;
	}

	// Whether something going down in a straight line between two places, less than a tile apart, hits a wall. Which way
	// the wall faces it is returned, and where it hit is kept.
	int hit(float fromEast, float fromDown, float fromNorth, float toEast, float toDown, float toNorth)
	{
		int fromX = (int) Math.floor(fromEast / TILE);
		int toX = (int) Math.floor(toEast / TILE);
		int fromY = (int) Math.floor(fromNorth / TILE);
		int toY = (int) Math.floor(toNorth / TILE);
		int facing = NONE;
		float first = 2;
		if (fromX != toX)
		{
			int x = Math.max(fromX, toX);
			float t = (x * TILE - fromEast) / (toEast - fromEast);
			float down = fromDown + (toDown - fromDown) * t;
			int y = (int) Math.floor((fromNorth + (toNorth - fromNorth) * t) / TILE);
			int i = find(x, y, 0, down);
			if (i >= 0)
			{
				first = t;
				hitShare = t;
				facing = toX > fromX ? WEST : EAST;
				hitEast = x * TILE + walls[x][y][i + (toX > fromX ? 2 : 3)];
				// Its face is a little before or after the line between the tiles.
				float at = (hitEast - fromEast) / (toEast - fromEast);
				hitNorth = fromNorth + (toNorth - fromNorth) * at;
				hitDown = (int) (fromDown + (toDown - fromDown) * at);
				hitTile = Roofs.pack(i / (2 * NUMBERS), x, y);
			}
		}
		if (fromY != toY)
		{
			int y = Math.max(fromY, toY);
			float t = (y * TILE - fromNorth) / (toNorth - fromNorth);
			float down = fromDown + (toDown - fromDown) * t;
			int x = (int) Math.floor((fromEast + (toEast - fromEast) * t) / TILE);
			int i = t < first ? find(x, y, 1, down) : -1;
			if (i >= 0)
			{
				hitShare = t;
				facing = toY > fromY ? SOUTH : NORTH;
				hitNorth = y * TILE + walls[x][y][i + (toY > fromY ? 2 : 3)];
				float at = (hitNorth - fromNorth) / (toNorth - fromNorth);
				hitEast = fromEast + (toEast - fromEast) * at;
				hitDown = (int) (fromDown + (toDown - fromDown) * at);
				hitTile = Roofs.pack(i / (2 * NUMBERS), x, y);
			}
		}
		return facing;
	}

	// The wall on one side of a tile that reaches a height, on any floor, or -1.
	private int find(int x, int y, int side, float down)
	{
		if (x < 0 || y < 0 || x > sizeX || y > sizeY || walls[x][y] == null)
		{
			return -1;
		}
		short[] w = walls[x][y];
		for (int i = side * NUMBERS; i < w.length; i += 2 * NUMBERS)
		{
			if (w[i] != w[i + 1] && down >= w[i] && down <= w[i + 1])
			{
				return i;
			}
		}
		return -1;
	}

	// Which way is out from a wall, to the east and to the north.
	static int outEast(int facing)
	{
		return facing == WEST ? -1 : facing == EAST ? 1 : 0;
	}

	static int outNorth(int facing)
	{
		return facing == SOUTH ? -1 : facing == NORTH ? 1 : 0;
	}
}

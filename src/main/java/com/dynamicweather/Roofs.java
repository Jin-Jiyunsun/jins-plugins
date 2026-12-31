package com.dynamicweather;

import java.util.Arrays;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Renderable;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;

// The top of the loaded scene's roof models, and the leaves of its trees, read a few columns of tiles a frame so a scene load never waits on it.
// Places are in local coordinates; heights count downwards, as the game's do.
@Slf4j
class Roofs
{
	static final short NONE = Short.MAX_VALUE;
	// The object types used for roofs.
	private static final int FIRST_ROOF_TYPE = 12;
	private static final int LAST_ROOF_TYPE = 21;
	// Heights are sampled on a grid this many units apart, 4 a tile each way.
	private static final int STEP_BITS = 5;
	static final int STEP = 1 << STEP_BITS;
	private static final int STEPS = Perspective.LOCAL_TILE_SIZE / STEP;
	// Roofs rise no more than this between two of those points; anything more is a step up to another roof.
	private static final int STEEPEST = 90;

	private final int sizeX;
	private final int sizeY;
	private final Tile[][][] tiles;
	private final int[][][] heights;
	private final byte[][][] marks;
	// The highest roof over each tile, at the grid points on its south-west side, or null for none.
	private final short[][][] top;
	// The tile each of those roofs belongs to, packed, as eaves reach past it.
	private final int[][] owner;
	private final Eaves eaves;
	final Leaves leaves;
	private boolean eavesRead;
	// How far reading has got: the floor and column next read.
	private int floor;
	private int column;
	private long spent;
	private int frames;
	private int objects;

	Roofs(WorldView wv)
	{
		sizeX = wv.getSizeX();
		sizeY = wv.getSizeY();
		tiles = wv.getScene() == null ? null : wv.getScene().getTiles();
		heights = wv.getTileHeights();
		marks = wv.getTileSettings();
		top = new short[sizeX][sizeY][];
		owner = new int[sizeX][sizeY];
		eaves = new Eaves(wv.getBaseX(), wv.getBaseY());
		leaves = new Leaves(sizeX, sizeY);
		if (tiles == null)
		{
			floor = Integer.MAX_VALUE;
		}
	}

	// A floor and a tile on it as one number.
	static int pack(int plane, int sceneX, int sceneY)
	{
		return plane << 16 | sceneX << 8 | sceneY;
	}

	boolean isRead()
	{
		return tiles == null || floor >= tiles.length;
	}

	// The roofs' lower edges, or null until they're found.
	Eaves eaves()
	{
		return eavesRead ? eaves : null;
	}

	// Reads columns of tiles until the time given, in nanoseconds, is used up or every roof is read.
	void read(long budget)
	{
		if (isRead())
		{
			long start = System.nanoTime();
			while (!eavesRead && System.nanoTime() - start < budget)
			{
				eavesRead = eaves.check(this);
				if (eavesRead)
				{
					log.debug("Eaves found: {} spots", eaves.count);
				}
			}
			return;
		}
		long start = System.nanoTime();
		do
		{
			readColumn(tiles[floor], column);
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
			log.debug("Roofs read: {} objects and {} trees in {} ms over {} frames", objects, leaves.trees, spent / 100_000 / 10.0, frames);
		}
	}

	private void readColumn(Tile[][] tiles, int x)
	{
		for (int y = 0; y < sizeY; y++)
		{
			Tile tile = tiles[x][y];
			if (tile == null)
			{
				continue;
			}
			if (floor > 0 && !Terrain.isPainted(tile) && Terrain.hasPlanks(tile.getGroundObject()))
			{
				readDeck(tile.getGroundObject(), x, y);
			}
			for (GameObject object : tile.getGameObjects())
			{
				if (object == null)
				{
					continue;
				}
				int type = object.getConfig() & 0x3f;
				// Objects covering several tiles are listed on each; they're read once, from their first.
				boolean first = object.getSceneMinLocation().getX() == x && object.getSceneMinLocation().getY() == y;
				if (first && type >= FIRST_ROOF_TYPE && type <= LAST_ROOF_TYPE)
				{
					readRoof(object, pack(floor, x, y));
				}
				else if (first && isTreeType(type))
				{
					leaves.add(object, pack(floor, x, y), isHanging(floor, x, y), eaves);
				}
			}
		}
	}

	// Notes the sides of a floor made of planks where nothing carries on beside it.
	private void readDeck(GroundObject planks, int x, int y)
	{
		Model model = (Model) planks.getRenderable();
		float under = 0;
		for (int i = 0; i < model.getVerticesCount(); i++)
		{
			under = Math.max(under, model.getVerticesY()[i]);
		}
		int[][] h = heights[Math.min(heights.length - 1, floor + ((marks[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0 ? 1 : 0))];
		int west = x * Perspective.LOCAL_TILE_SIZE;
		int south = y * Perspective.LOCAL_TILE_SIZE;
		int east = west + Perspective.LOCAL_TILE_SIZE;
		int north = south + Perspective.LOCAL_TILE_SIZE;
		int tile = pack(floor, x, y);
		if (isOpen(x, y, -1, 0, 1, 4))
		{
			eaves.addDeckSide(west, south, h[x][y] + under, west, north, h[x][y + 1] + under, -1, 0, tile);
		}
		if (isOpen(x, y, 1, 0, 4, 1))
		{
			eaves.addDeckSide(east, south, h[x + 1][y] + under, east, north, h[x + 1][y + 1] + under, 1, 0, tile);
		}
		if (isOpen(x, y, 0, -1, 8, 2))
		{
			eaves.addDeckSide(west, south, h[x][y] + under, east, south, h[x + 1][y] + under, 0, -1, tile);
		}
		if (isOpen(x, y, 0, 1, 2, 8))
		{
			eaves.addDeckSide(west, north, h[x][y + 1] + under, east, north, h[x + 1][y + 1] + under, 0, 1, tile);
		}
	}

	// Whether a floor ends on one side of a tile without a wall there, given which side that is for it and for the next.
	private boolean isOpen(int x, int y, int east, int north, int side, int otherSide)
	{
		int nextX = x + east;
		int nextY = y + north;
		return nextX >= 0 && nextY >= 0 && nextX < sizeX && nextY < sizeY && !Terrain.hasFloor(tiles, floor, nextX, nextY)
			&& !Walls.isWalled(tiles[floor][x][y], side) && !Walls.isWalled(tiles[floor][nextX][nextY], otherSide);
	}

	private boolean isHanging(int plane, int x, int y)
	{
		return plane > 0 && !Terrain.hasFloor(tiles, plane, x, y);
	}

	private static boolean isTreeType(int type)
	{
		return type == 10 || type == 11;
	}

	// Keeps up with trees being felled and growing back. Ones not read yet are read as they are by then.
	void change(GameObject object, int plane, boolean gone)
	{
		int x = object.getSceneMinLocation().getX();
		int y = object.getSceneMinLocation().getY();
		if (!isTreeType(object.getConfig() & 0x3f) || !isRead() && (plane > floor || plane == floor && x >= column))
		{
			return;
		}
		if (gone)
		{
			leaves.remove(pack(plane, x, y));
			eaves.removeLeaves(pack(plane, x, y));
		}
		else
		{
			leaves.add(object, pack(plane, x, y), isHanging(plane, x, y), eaves);
		}
	}

	private void readRoof(GameObject object, int tile)
	{
		Renderable renderable = object.getRenderable();
		Model model = renderable instanceof Model ? (Model) renderable : renderable == null ? null : renderable.getModel();
		if (model == null)
		{
			return;
		}
		objects++;
		float[] vx = model.getVerticesX();
		float[] vy = model.getVerticesY();
		float[] vz = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int[] colours = model.getFaceColors3();
		int turn = object.getModelOrientation();
		float sin = Perspective.SINE[turn] / 65536f;
		float cos = Perspective.COSINE[turn] / 65536f;
		float baseX = object.getX();
		float baseY = object.getY();
		float baseDown = object.getZ();
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			if (colours[f] == -2)
			{
				continue;
			}
			// Model z runs north; turned the way the game turns models.
			float x1 = baseX + vx[a[f]] * cos + vz[a[f]] * sin, y1 = baseY + vz[a[f]] * cos - vx[a[f]] * sin;
			float x2 = baseX + vx[b[f]] * cos + vz[b[f]] * sin, y2 = baseY + vz[b[f]] * cos - vx[b[f]] * sin;
			float x3 = baseX + vx[c[f]] * cos + vz[c[f]] * sin, y3 = baseY + vz[c[f]] * cos - vx[c[f]] * sin;
			layFace(x1, y1, baseDown + vy[a[f]], x2, y2, baseDown + vy[b[f]], x3, y3, baseDown + vy[c[f]], tile);
		}
	}

	// Marks the grid points under one face with its height there, where it's higher than what's marked.
	private void layFace(float x1, float y1, float d1, float x2, float y2, float d2, float x3, float y3, float d3,
		int tile)
	{
		float area = (x2 - x1) * (y3 - y1) - (x3 - x1) * (y2 - y1);
		// Upright faces have no top.
		if (Math.abs(area) < 1)
		{
			return;
		}
		eaves.addFace(x1, y1, d1, x2, y2, d2, x3, y3, d3, tile);
		int minX = Math.max(0, (int) Math.ceil(Math.min(x1, Math.min(x2, x3)) / STEP));
		int maxX = Math.min(sizeX * STEPS - 1, (int) Math.floor(Math.max(x1, Math.max(x2, x3)) / STEP));
		int minY = Math.max(0, (int) Math.ceil(Math.min(y1, Math.min(y2, y3)) / STEP));
		int maxY = Math.min(sizeY * STEPS - 1, (int) Math.floor(Math.max(y1, Math.max(y2, y3)) / STEP));
		for (int gx = minX; gx <= maxX; gx++)
		{
			float px = gx * STEP;
			for (int gy = minY; gy <= maxY; gy++)
			{
				float py = gy * STEP;
				float w1 = ((x2 - px) * (y3 - py) - (x3 - px) * (y2 - py)) / area;
				float w2 = ((x3 - px) * (y1 - py) - (x1 - px) * (y3 - py)) / area;
				float w3 = 1 - w1 - w2;
				// A little slack, so points on the seam between two faces aren't missed.
				if (w1 < -0.001f || w2 < -0.001f || w3 < -0.001f)
				{
					continue;
				}
				int down = Math.round(w1 * d1 + w2 * d2 + w3 * d3);
				short[] points = top[gx / STEPS][gy / STEPS];
				if (points == null)
				{
					points = new short[STEPS * STEPS];
					Arrays.fill(points, NONE);
					top[gx / STEPS][gy / STEPS] = points;
				}
				int i = gx % STEPS * STEPS + gy % STEPS;
				if (down < points[i])
				{
					points[i] = (short) Math.max(Short.MIN_VALUE, down);
					owner[gx / STEPS][gy / STEPS] = tile;
				}
			}
		}
	}

	short point(int gx, int gy)
	{
		if (gx < 0 || gy < 0 || gx >= sizeX * STEPS || gy >= sizeY * STEPS)
		{
			return NONE;
		}
		short[] points = top[gx / STEPS][gy / STEPS];
		return points == null ? NONE : points[gx % STEPS * STEPS + gy % STEPS];
	}

	// The tile the roof over a tile belongs to, packed.
	int ownerAt(int sceneX, int sceneY)
	{
		return owner[sceneX][sceneY];
	}

	// Whether a low roof meets a higher one between these points, rather than one roof sloping.
	static boolean isStep(short a, short b, short c, short d)
	{
		return Math.max(Math.max(a, b), Math.max(c, d)) - Math.min(Math.min(a, b), Math.min(c, d)) > STEEPEST;
	}

	// The height of a roof's top over a spot, or NONE where there's none all round it.
	int topAt(int x, int y)
	{
		int gx = x >> STEP_BITS;
		int gy = y >> STEP_BITS;
		short sw = point(gx, gy);
		short se = point(gx + 1, gy);
		short nw = point(gx, gy + 1);
		short ne = point(gx + 1, gy + 1);
		if (sw == NONE || se == NONE || nw == NONE || ne == NONE)
		{
			return NONE;
		}
		float fx = (x & (STEP - 1)) / (float) STEP;
		float fy = (y & (STEP - 1)) / (float) STEP;
		if (isStep(sw, se, nw, ne))
		{
			return fx < 0.5f ? fy < 0.5f ? sw : nw : fy < 0.5f ? se : ne;
		}
		return Math.round((sw * (1 - fx) + se * fx) * (1 - fy) + (nw * (1 - fx) + ne * fx) * fy);
	}

	// Lays something landed along the roof's slope at a spot which has a roof all round it.
	void tilt(Landed l, int x, int y)
	{
		int gx = x >> STEP_BITS;
		int gy = y >> STEP_BITS;
		short sw = point(gx, gy);
		short se = point(gx + 1, gy);
		short nw = point(gx, gy + 1);
		short ne = point(gx + 1, gy + 1);
		if (!isStep(sw, se, nw, ne))
		{
			Terrain.tilt(l, sw, se, nw, ne, (x & (STEP - 1)) / (float) STEP, (y & (STEP - 1)) / (float) STEP, STEP);
		}
	}
}

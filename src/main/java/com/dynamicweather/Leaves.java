package com.dynamicweather;

import java.util.Arrays;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Renderable;

// Where the leaves of the loaded scene's trees are, by the textures the game draws them with.
// Places are in local coordinates; heights count downwards, as the game's do.
class Leaves
{
	// The game's leaf textures, those of palms, willows, maples and sick, frosty and autumn trees included.
	private static final boolean[] LEAFY = new boolean[256];
	// Kept for squares this size, 4 a tile each way.
	private static final int CELL_BITS = 5;
	private static final int CELL = 1 << CELL_BITS;
	private static final int CELLS = Perspective.LOCAL_TILE_SIZE / CELL;
	private static final int CHUNK_BITS = 3;
	// The widest tree there's room for, in cells.
	private static final int WIDEST = 48;
	// Water only drips from leaves at least this far above the foot of a tree, so not from bushes.
	private static final int LEAST_HEIGHT = 100;

	static
	{
		int[][] ranges = {{8, 8}, {29, 30}, {33, 33}, {41, 41}, {58, 58}, {60, 60}, {89, 90}, {123, 124}, {127, 128}, {190, 205}, {209, 214}};
		for (int[] range : ranges)
		{
			Arrays.fill(LEAFY, range[0], range[1] + 1, true);
		}
	}

	private final int sizeX;
	private final int sizeY;
	// The top and the bottom of the leaves in each cell of each tile, or null for none, and the tile of the tree they're on.
	private final short[][][] cells;
	private final int[][] owner;
	// The highest leaves in or beside each square of 8 tiles.
	private final short[][] tops;
	int trees;

	// The tree being read: the top of its leaves in each cell, and their lowest point there.
	private final float[] top = new float[WIDEST * WIDEST];
	private final float[] bottom = new float[WIDEST * WIDEST];
	private final float[] bottomX = new float[WIDEST * WIDEST];
	private final float[] bottomY = new float[WIDEST * WIDEST];

	Leaves(int sizeX, int sizeY)
	{
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		cells = new short[sizeX][sizeY][];
		owner = new int[sizeX][sizeY];
		tops = new short[(sizeX >> CHUNK_BITS) + 1][(sizeY >> CHUNK_BITS) + 1];
		for (short[] column : tops)
		{
			Arrays.fill(column, Roofs.NONE);
		}
	}

	// Reads an object, if it has leaves, and notes where water drips from it. One that hangs in the air, as the tops of
	// the largest trees do, drips from its lowest edges too.
	void add(GameObject object, int tile, boolean hanging, Eaves eaves)
	{
		Renderable renderable = object.getRenderable();
		Model model = renderable instanceof Model ? (Model) renderable : renderable == null ? null : renderable.getModel();
		short[] textures = model == null ? null : model.getFaceTextures();
		if (textures == null)
		{
			return;
		}
		int fromX = (object.getX() >> CELL_BITS) - WIDEST / 2;
		int fromY = (object.getY() >> CELL_BITS) - WIDEST / 2;
		boolean leafy = false;
		float[] vx = model.getVerticesX();
		float[] vy = model.getVerticesY();
		float[] vz = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int turn = object.getModelOrientation();
		float sin = Perspective.SINE[turn] / 65536f;
		float cos = Perspective.COSINE[turn] / 65536f;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			if (textures[f] < 0 || textures[f] >= LEAFY.length || !LEAFY[textures[f]])
			{
				continue;
			}
			if (!leafy)
			{
				leafy = true;
				Arrays.fill(top, Float.MAX_VALUE);
				Arrays.fill(bottom, -Float.MAX_VALUE);
			}
			float x1 = object.getX() - fromX * CELL + vx[a[f]] * cos + vz[a[f]] * sin, y1 = object.getY() - fromY * CELL + vz[a[f]] * cos - vx[a[f]] * sin;
			float x2 = object.getX() - fromX * CELL + vx[b[f]] * cos + vz[b[f]] * sin, y2 = object.getY() - fromY * CELL + vz[b[f]] * cos - vx[b[f]] * sin;
			float x3 = object.getX() - fromX * CELL + vx[c[f]] * cos + vz[c[f]] * sin, y3 = object.getY() - fromY * CELL + vz[c[f]] * cos - vx[c[f]] * sin;
			layFace(x1, y1, vy[a[f]], x2, y2, vy[b[f]], x3, y3, vy[c[f]]);
		}
		if (leafy)
		{
			trees++;
			keep(object.getX(), object.getY(), object.getZ(), fromX, fromY, tile, hanging, eaves);
		}
	}

	// Goes over a face in even steps, a little in from its corners, which are see-through.
	private void layFace(float x1, float y1, float d1, float x2, float y2, float d2, float x3, float y3, float d3)
	{
		float longest = Math.max(Math.max(Math.abs(x2 - x1) + Math.abs(y2 - y1), Math.abs(x3 - x2) + Math.abs(y3 - y2)), Math.abs(x1 - x3) + Math.abs(y1 - y3));
		int steps = Math.min(12, 1 + (int) (longest / CELL));
		for (int i = 0; i <= steps; i++)
		{
			for (int j = 0; j <= steps - i; j++)
			{
				float w1 = 0.05f + 0.85f * i / steps;
				float w2 = 0.05f + 0.85f * j / steps;
				float w3 = 1 - w1 - w2;
				float x = x1 * w1 + x2 * w2 + x3 * w3;
				float y = y1 * w1 + y2 * w2 + y3 * w3;
				float down = d1 * w1 + d2 * w2 + d3 * w3;
				int cellX = (int) x >> CELL_BITS;
				int cellY = (int) y >> CELL_BITS;
				if (x < 0 || y < 0 || cellX >= WIDEST || cellY >= WIDEST)
				{
					continue;
				}
				int at = cellX * WIDEST + cellY;
				top[at] = Math.min(top[at], down);
				if (down > bottom[at])
				{
					bottom[at] = down;
					bottomX[at] = x;
					bottomY[at] = y;
				}
			}
		}
	}

	private void keep(int middleX, int middleY, int foot, int fromX, int fromY, int tile, boolean hanging, Eaves eaves)
	{
		for (int at = 0; at < top.length; at++)
		{
			int cellX = at / WIDEST + fromX;
			int cellY = at % WIDEST + fromY;
			if (top[at] == Float.MAX_VALUE || cellX < 0 || cellY < 0 || cellX >= sizeX * CELLS || cellY >= sizeY * CELLS)
			{
				continue;
			}
			if (hanging || bottom[at] <= -LEAST_HEIGHT)
			{
				float lowX = bottomX[at] + fromX * CELL;
				float lowY = bottomY[at] + fromY * CELL;
				eaves.addSpot(lowX, lowY, foot + bottom[at], tile, true, middleX - lowX, middleY - lowY);
			}
			int x = cellX / CELLS;
			int y = cellY / CELLS;
			if (cells[x][y] == null)
			{
				cells[x][y] = new short[2 * CELLS * CELLS];
			}
			short[] tileCells = cells[x][y];
			int i = 2 * (cellX % CELLS * CELLS + cellY % CELLS);
			short highest = (short) (foot + top[at]);
			short lowest = (short) (foot + bottom[at]);
			boolean empty = tileCells[i] == 0 && tileCells[i + 1] == 0;
			tileCells[i] = empty ? highest : (short) Math.min(tileCells[i], highest);
			tileCells[i + 1] = empty ? lowest : (short) Math.max(tileCells[i + 1], lowest);
			owner[x][y] = tile;
			int chunkX = x >> CHUNK_BITS;
			int chunkY = y >> CHUNK_BITS;
			for (int cx = Math.max(0, chunkX - 1); cx <= Math.min(tops.length - 1, chunkX + 1); cx++)
			{
				for (int cy = Math.max(0, chunkY - 1); cy <= Math.min(tops[0].length - 1, chunkY + 1); cy++)
				{
					tops[cx][cy] = (short) Math.min(tops[cx][cy], highest);
				}
			}
		}
	}

	// Forgets the leaves over the tiles that belong to a tree which was felled.
	void remove(int tile)
	{
		int x = tile >> 8 & 0xFF;
		int y = tile & 0xFF;
		int reach = WIDEST / CELLS / 2 + 1;
		for (int tx = Math.max(0, x - reach); tx <= Math.min(sizeX - 1, x + reach); tx++)
		{
			for (int ty = Math.max(0, y - reach); ty <= Math.min(sizeY - 1, y + reach); ty++)
			{
				if (cells[tx][ty] != null && owner[tx][ty] == tile)
				{
					cells[tx][ty] = null;
				}
			}
		}
	}

	// The top of the highest leaves somewhere around a place, or Roofs.NONE without any.
	int topNear(float east, float north)
	{
		int x = (int) east >> Perspective.LOCAL_COORD_BITS + CHUNK_BITS;
		int y = (int) north >> Perspective.LOCAL_COORD_BITS + CHUNK_BITS;
		return x >= 0 && y >= 0 && x < tops.length && y < tops[0].length ? tops[x][y] : Roofs.NONE;
	}

	// Whether something going down between two heights at a place gets into leaves, and how far down that is, or Roofs.NONE.
	int hit(float east, float north, float from, float to)
	{
		int cellX = (int) east >> CELL_BITS;
		int cellY = (int) north >> CELL_BITS;
		if (cellX < 0 || cellY < 0 || cellX >= sizeX * CELLS || cellY >= sizeY * CELLS || cells[cellX / CELLS][cellY / CELLS] == null)
		{
			return Roofs.NONE;
		}
		short[] tileCells = cells[cellX / CELLS][cellY / CELLS];
		int i = 2 * (cellX % CELLS * CELLS + cellY % CELLS);
		if (tileCells[i] == 0 && tileCells[i + 1] == 0 || to < tileCells[i] || from > tileCells[i + 1])
		{
			return Roofs.NONE;
		}
		return Math.round(Math.max(from, tileCells[i]));
	}

	// The tile of the tree with leaves over a place, packed as in Roofs.
	int treeAt(float east, float north)
	{
		return owner[(int) east >> Perspective.LOCAL_COORD_BITS][(int) north >> Perspective.LOCAL_COORD_BITS];
	}
}

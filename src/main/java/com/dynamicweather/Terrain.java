package com.dynamicweather;

import java.util.Arrays;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Constants;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;

// The loaded scene's ground, roofs and higher floors as seen from one floor, read once so they're quick to look up many times a frame.
// Places are in local coordinates; heights count downwards, as the game's do.
@Slf4j
class Terrain
{
	// Where no roof model is found over a roofed tile, the roof is taken to be about one storey above its top floor.
	private static final int ROOF_ABOVE_FLOOR = 300;
	private static final int TILE = Perspective.LOCAL_TILE_SIZE;
	// Things landed are tilted no more than this, as with 1 for 45 degrees.
	private static final float STEEPEST = 2;
	// Floor paint in this colour isn't drawn.
	private static final int HIDDEN_COLOUR = 12345678;
	// An object is a floor when its faces cover this share of its tile, no further than this above or below it.
	private static final float LEAST_PLANKS = 0.6f;
	private static final int FURTHEST_PLANKS = 100;

	// The floor paint of the lava in the Wilderness, as the scene numbers it. It isn't drawn: it leaves a gap in the
	// ground, which the lava under it shows through.
	private static final int LAVA = 152;
	// Which of a tile's triangles have its paint rather than the ground around it, for each shape from 1 on.
	private static final boolean[][] PAINTED = {
		{true, true},
		{false, true},
		{false, false, true},
		{false, false, true},
		{false, true, true},
		{false, true, true},
		{false, false, true, true},
		{false, false, false, true},
		{false, true, true, true},
		{false, false, false, true, true, true},
		{true, true, true, false, false, false},
		{true, true, false, false, false, false},
	};
	// The scene's floors are kept with a margin of this many tiles around it.
	private static final int FLOOR_MARGIN = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;

	final int plane;
	private final int sizeX;
	private final int sizeY;
	private final int[][][] heights;
	// The floor each tile's ground is on: the one above where a bridge crosses it.
	private final byte[][] level;
	private final boolean[][] roofed;
	private final boolean[][] upstairs;
	// The height of the top roofed floor over each roofed tile.
	private final int[][] roofFloor;
	private final Roofs roofs;
	final Walls walls;
	// The heights of the highest floor drawn above each tile's ground, such as a castle's upper levels, or null.
	private final int[][][][] upper;
	private final byte[][] upperPlane;
	// The floor the roof over each roofed tile is on, where it has to be guessed.
	private final byte[][] roofPlane;
	// The corners of the painted triangles of each tile that's only partly painted, six numbers for each, or null.
	private final int[][][] painted;
	private final boolean[][] lava;
	// The same tiles, packed as x << 8 | y.
	private final int[] lavaTiles;

	Terrain(WorldView wv, Roofs roofs, Walls walls)
	{
		this.roofs = roofs;
		this.walls = walls;
		long start = System.nanoTime();
		plane = wv.getPlane();
		sizeX = wv.getSizeX();
		sizeY = wv.getSizeY();
		heights = wv.getTileHeights();
		byte[][][] settings = wv.getTileSettings();
		Scene scene = wv.getScene();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		level = new byte[sizeX][sizeY];
		roofed = new boolean[sizeX][sizeY];
		upstairs = new boolean[sizeX][sizeY];
		roofFloor = new int[sizeX][sizeY];
		upper = new int[sizeX][sizeY][][];
		upperPlane = new byte[sizeX][sizeY];
		roofPlane = new byte[sizeX][sizeY];
		painted = new int[sizeX][sizeY][];
		for (int x = 0; x < sizeX; x++)
		{
			for (int y = 0; y < sizeY; y++)
			{
				int floor = groundFloor(tiles, plane, x, y);
				upstairs[x][y] = floor > 0;
				level[x][y] = (byte) (floor < 3 && (settings[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0 ? floor + 1 : floor);
				painted[x][y] = tiles == null || tiles[floor][x][y] == null ? null : paintedParts(tiles[floor][x][y].getSceneTileModel());
				int top = floor;
				// Nothing can be over the top floor.
				while (top < settings.length - 1 && (settings[top][x][y] & Constants.TILE_FLAG_UNDER_ROOF) != 0)
				{
					top++;
				}
				roofed[x][y] = top > floor;
				roofPlane[x][y] = (byte) top;
				// The highest roofed floor is the one below where the flags stop.
				roofFloor[x][y] = roofed[x][y] ? heights[top - 1][x][y] : 0;
				for (int above = settings.length - 1; above > floor; above--)
				{
					if (hasFloor(tiles, above, x, y))
					{
						upperPlane[x][y] = (byte) above;
						upper[x][y] = heights[above < 3 && (settings[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0 ? above + 1 : above];
						break;
					}
				}
			}
		}
		lava = findLava(scene);
		lavaTiles = IntStream.range(0, sizeX * sizeY).filter(i -> lava[i / sizeY][i % sizeY]).map(i -> i / sizeY << 8 | i % sizeY).toArray();
		log.debug("Terrain read in {} ms", (System.nanoTime() - start) / 100_000 / 10.0);
	}

	// Whether there's lava anywhere in a scene, for skipping everything else where there's none.
	static boolean hasLava(Scene scene)
	{
		short[][][] floors = scene == null ? null : scene.getOverlayIds();
		for (int x = 0; floors != null && x < Constants.SCENE_SIZE; x++)
		{
			for (int y = 0; y < Constants.SCENE_SIZE; y++)
			{
				if (floors[0][x + FLOOR_MARGIN][y + FLOOR_MARGIN] == LAVA)
				{
					return true;
				}
			}
		}
		return false;
	}

	private boolean[][] findLava(Scene scene)
	{
		boolean[][] lava = new boolean[sizeX][sizeY];
		short[][][] floors = scene == null ? null : scene.getOverlayIds();
		for (int x = 0; floors != null && x < sizeX; x++)
		{
			for (int y = 0; y < sizeY; y++)
			{
				// Where something crosses over it, as the floor of the Mage Arena does, it's out of sight.
				lava[x][y] = level[x][y] == 0 && floors[0][x + FLOOR_MARGIN][y + FLOOR_MARGIN] == LAVA;
			}
		}
		return lava;
	}

	private static int[] paintedParts(SceneTileModel model)
	{
		int shape = model == null ? 0 : model.getShape();
		if (shape < 2 || shape > PAINTED.length)
		{
			return null;
		}
		boolean[] has = PAINTED[shape - 1];
		int[][] corners = {model.getFaceX(), model.getFaceY(), model.getFaceZ()};
		int[] parts = new int[6 * has.length];
		int at = 0;
		for (int i = 0; i < Math.min(has.length, corners[0].length); i++)
		{
			for (int corner = 0; has[i] && corner < 3; corner++)
			{
				parts[at++] = model.getVertexX()[corners[corner][i]];
				parts[at++] = model.getVertexZ()[corners[corner][i]];
			}
		}
		return Arrays.copyOf(parts, at);
	}

	// Whether a spot is on the painted part of its tile, such as the water of one the shore runs through.
	boolean isPaintedAt(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		if (sx < 0 || sy < 0 || sx >= sizeX || sy >= sizeY || painted[sx][sy] == null)
		{
			return true;
		}
		int[] parts = painted[sx][sy];
		for (int i = 0; i < parts.length; i += 6)
		{
			int a = side(parts, i, i + 2, x, y);
			int b = side(parts, i + 2, i + 4, x, y);
			int c = side(parts, i + 4, i, x, y);
			if (a >= 0 && b >= 0 && c >= 0 || a <= 0 && b <= 0 && c <= 0)
			{
				return true;
			}
		}
		return false;
	}

	// Which side of the line from one corner to another a spot is on.
	private static int side(int[] parts, int from, int to, int x, int y)
	{
		return (parts[to] - parts[from]) * (y - parts[from + 1]) - (parts[to + 1] - parts[from + 1]) * (x - parts[from]);
	}

	// Whether lava can be seen at a spot.
	boolean isLavaAt(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		return sx >= 0 && sy >= 0 && sx < sizeX && sy < sizeY && lava[sx][sy] && isPaintedAt(x, y);
	}

	// The tiles with any lava.
	int[] lavaTiles()
	{
		return lavaTiles;
	}

	// The floor a tile's ground is on. Upstairs, tiles outside have no floor, so it's one of those below.
	private static int groundFloor(Tile[][][] tiles, int plane, int x, int y)
	{
		int floor = plane;
		while (floor > 0 && !hasFloor(tiles, floor, x, y))
		{
			floor--;
		}
		return floor;
	}

	static boolean hasFloor(Tile[][][] tiles, int plane, int x, int y)
	{
		if (tiles == null)
		{
			return true;
		}
		Tile tile = tiles[plane][x][y];
		return tile != null && (isPainted(tile) || plane > 0 && hasPlanks(tile.getGroundObject()));
	}

	static boolean isPainted(Tile tile)
	{
		return tile.getSceneTilePaint() != null && tile.getSceneTilePaint().getNeColor() != HIDDEN_COLOUR || tile.getSceneTileModel() != null;
	}

	// Some upper floors, such as the decks between trees in the Gnome Stronghold, are objects on tiles that aren't drawn.
	static boolean hasPlanks(GroundObject object)
	{
		if (object == null || !(object.getRenderable() instanceof Model))
		{
			return false;
		}
		Model model = (Model) object.getRenderable();
		return isFloor(model.getVerticesX(), model.getVerticesY(), model.getVerticesZ(),
			model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3(), model.getFaceColors3(), model.getFaceCount());
	}

	// Whether a model lies flat over most of a tile, seen from above.
	static boolean isFloor(float[] vx, float[] vy, float[] vz, int[] a, int[] b, int[] c, int[] colours, int faces)
	{
		float covered = 0;
		for (int f = 0; f < faces; f++)
		{
			if (colours[f] == -2 || Math.max(Math.abs(vy[a[f]]), Math.max(Math.abs(vy[b[f]]), Math.abs(vy[c[f]]))) > FURTHEST_PLANKS)
			{
				continue;
			}
			covered += Math.abs((vx[b[f]] - vx[a[f]]) * (vz[c[f]] - vz[a[f]]) - (vx[c[f]] - vx[a[f]]) * (vz[b[f]] - vz[a[f]])) / 2;
		}
		return covered >= LEAST_PLANKS * TILE * TILE;
	}

	// Whether the ground at a spot is an upper floor, with whatever is on the lowest one out of sight below it.
	boolean isUpstairs(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		return sx >= 0 && sy >= 0 && sx < sizeX && sy < sizeY && upstairs[sx][sy];
	}

	// The ground's height at each tile corner, from the floor of the tile to its north-east.
	int[][] corners()
	{
		int[][] corners = new int[sizeX + 1][sizeY + 1];
		for (int x = 0; x <= sizeX; x++)
		{
			for (int y = 0; y <= sizeY; y++)
			{
				corners[x][y] = heights[level[Math.min(x, sizeX - 1)][Math.min(y, sizeY - 1)]][x][y];
			}
		}
		return corners;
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
		return heightOn(heights[level[sx][sy]], x, y);
	}

	// The height at a spot on one floor's corner heights, worked out as the game does.
	private static int heightOn(int[][] h, int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		int fx = x & (TILE - 1);
		int fy = y & (TILE - 1);
		int south = fx * h[sx + 1][sy] + (TILE - fx) * h[sx][sy] >> Perspective.LOCAL_COORD_BITS;
		int north = h[sx][sy + 1] * (TILE - fx) + fx * h[sx + 1][sy + 1] >> Perspective.LOCAL_COORD_BITS;
		return (TILE - fy) * south + fy * north >> Perspective.LOCAL_COORD_BITS;
	}

	// Whether someone on the scene's current floor is under a roof at a tile, by the mark the game itself goes by. It's
	// only on the floor they're on, so standing on top of a roof doesn't count.
	static boolean isRoofed(WorldView wv, int sceneX, int sceneY)
	{
		if (sceneX < 0 || sceneY < 0 || sceneX >= wv.getSizeX() || sceneY >= wv.getSizeY())
		{
			return false;
		}
		return (wv.getTileSettings()[wv.getPlane()][sceneX][sceneY] & Constants.TILE_FLAG_UNDER_ROOF) != 0;
	}

	private boolean isRoofed(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		return isRoofedTile(sx, sy);
	}

	boolean isRoofedTile(int sceneX, int sceneY)
	{
		return sceneX >= 0 && sceneY >= 0 && sceneX < sizeX && sceneY < sizeY && roofed[sceneX][sceneY];
	}

	Leaves leaves()
	{
		return roofs.leaves;
	}

	// Whether the roof models are all read, or some roofs may still be guesses.
	boolean hasRoofs()
	{
		return roofs.isRead();
	}

	// Height above the given ground of a roof model or a higher floor that something coming down meets, or 0 for
	// neither. Roof models can reach past the roofed tiles, as eaves do.
	int surfaceHeight(int x, int y, int ground)
	{
		int top = roofs.topAt(x, y);
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		if (sx >= 0 && sy >= 0 && sx < sizeX && sy < sizeY && upper[sx][sy] != null)
		{
			top = Math.min(top, heightOn(upper[sx][sy], x, y));
		}
		return Math.max(0, ground - top);
	}

	// Lays something landed along the ground's slope, or that of the roof or higher floor it's on.
	void tilt(Landed l, int x, int y, boolean onRoof)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		if (sx < 0 || sy < 0 || sx >= sizeX || sy >= sizeY)
		{
			return;
		}
		int[][] floor = onRoof ? upper[sx][sy] : heights[level[sx][sy]];
		int roof = onRoof ? roofs.topAt(x, y) : Roofs.NONE;
		if (roof != Roofs.NONE && (floor == null || roof <= heightOn(floor, x, y)))
		{
			roofs.tilt(l, x, y);
		}
		else if (floor != null)
		{
			tilt(l, floor[sx][sy], floor[sx + 1][sy], floor[sx][sy + 1], floor[sx + 1][sy + 1],
				(x & (TILE - 1)) / (float) TILE, (y & (TILE - 1)) / (float) TILE, TILE);
		}
	}

	// The slope at a spot in a square with these heights at its corners, given how far across and up it the spot is.
	static void tilt(Landed l, int sw, int se, int nw, int ne, float across, float up, int size)
	{
		l.slopeEast = steepness((se - sw) * (1 - up) + (ne - nw) * up, size);
		l.slopeNorth = steepness((nw - sw) * (1 - across) + (ne - se) * across, size);
	}

	private static float steepness(float change, int size)
	{
		return Math.max(-STEEPEST, Math.min(STEEPEST, change / size));
	}

	// The same as surfaceHeight for a roofed tile where no roof was found, or 0 if it's open.
	int guessedRoofHeight(int x, int y, int ground)
	{
		return isRoofed(x, y)
			? ground - roofFloor[x >> Perspective.LOCAL_COORD_BITS][y >> Perspective.LOCAL_COORD_BITS] + ROOF_ABOVE_FLOOR : 0;
	}

	// The tile that whatever roofHeight finds belongs to, packed as in Roofs.
	int roofTile(int x, int y)
	{
		int sx = x >> Perspective.LOCAL_COORD_BITS;
		int sy = y >> Perspective.LOCAL_COORD_BITS;
		if (sx < 0 || sy < 0 || sx >= sizeX || sy >= sizeY)
		{
			return 0;
		}
		int top = roofs.topAt(x, y);
		if (upper[sx][sy] != null && heightOn(upper[sx][sy], x, y) < top)
		{
			return Roofs.pack(upperPlane[sx][sy], sx, sy);
		}
		return top != Roofs.NONE ? roofs.ownerAt(sx, sy) : Roofs.pack(roofPlane[sx][sy], sx, sy);
	}

	int roofHeight(int x, int y, int ground)
	{
		int surface = surfaceHeight(x, y, ground);
		return surface > 0 ? surface : guessedRoofHeight(x, y, ground);
	}
}

package com.immersiveweather;

import net.runelite.api.Constants;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;

// Which region each tile of the loaded scene is in, and whether it's cold enough there to snow.
// Cold places are found from the ground itself: where it's snow, and the paths, rock and water in between.
class Climate
{
	private static final int TILES = Constants.SCENE_SIZE;
	private static final int WIDE_TILES = Constants.EXTENDED_SCENE_SIZE;
	private static final int MARGIN = (WIDE_TILES - TILES) / 2;
	// The game's floor types for snow. Underlays are the ground itself, and overlays are painted on top.
	private static final int[] SNOW_UNDERLAYS = {58, 59, 60, 151, 159, 218};
	private static final int[] SNOW_OVERLAYS = {30, 247};
	// Pale floors found both in snow and in warm towns, which say nothing either way.
	private static final int[] UNSURE_OVERLAYS = {1, 9, 33, 271};
	// A tile is cold if this much of the ground a few tiles around it is snow, which takes in paths and speckled edges.
	private static final int NEAR = 4;
	private static final float NEAR_SHARE = 0.2f;
	// Cold patches with fewer tiles than this don't count, as a lone column of snow in the rain looks wrong.
	private static final int SMALLEST_PATCH = 200;
	// Places are cold too if half of what's this far around them is, so bare spots enclosed by snow are filled in.
	private static final int[] ENCLOSED = {10, 32};
	// The sea is cold this far out from a cold coast, which is further than the weather is drawn.
	private static final int SEA_REACH = 30;
	// Unless other land is closer by more than this. A cold coast often has a rim of bare rock about this wide.
	private static final int RIM = 8;
	// Only open water counts, where at least a third of what's this far around isn't land. Rivers stay as they are.
	private static final int OPEN = 15;

	// Islands which are cold all over though only some of their ground is snow, as the west, south, east and north
	// edges in world coordinates.
	private static final int[][] COLD_ISLANDS = {
		// Lunar Isle
		{2046, 3836, 2180, 3972},
		// Pirates' Cove
		{2168, 3774, 2246, 3846},
		// Waterbirth Island
		{2494, 3706, 2564, 3777},
		// The Island of Stone
		{2435, 3983, 2493, 4034},
		// The arch-shaped island north-west of Weiss
		{2738, 3961, 2826, 4043},
		// The four islands north of Neitiznot and Jatizso
		{2300, 3843, 2430, 3909},
		// Ungael
		{2235, 4028, 2305, 4100},
	};

	private final int baseX;
	private final int baseY;
	private final Place[][] places = new Place[TILES][TILES];
	private final boolean[][] water = new boolean[WIDE_TILES][WIDE_TILES];

	Climate(WorldView wv)
	{
		baseX = wv.getBaseX();
		baseY = wv.getBaseY();
		boolean[][] land = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] known = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] snow = new boolean[WIDE_TILES][WIDE_TILES];
		readGround(wv.getScene(), land, water, known, snow);

		int[][] snowCount = count(snow);
		int[][] knownCount = count(known);
		boolean[][] cold = new boolean[WIDE_TILES][WIDE_TILES];
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				cold[x][y] = around(snowCount, x, y, NEAR) >= NEAR_SHARE * Math.max(1, around(knownCount, x, y, NEAR));
			}
		}
		dropSmallPatches(cold);

		int[][] landCount = count(land);
		for (int reach : ENCLOSED)
		{
			fillEnclosed(cold, landCount, reach);
		}

		int[] coasts = spreadToSea(cold, land, water);
		for (int x = 0; x < TILES; x++)
		{
			for (int y = 0; y < TILES; y++)
			{
				int tile = (x + MARGIN) * WIDE_TILES + y + MARGIN;
				int from = coasts[tile] >= 0 ? coasts[tile] : tile;
				Region region = Region.at(baseX - MARGIN + from / WIDE_TILES, baseY - MARGIN + from % WIDE_TILES);
				places[x][y] = Place.of(region, cold[x + MARGIN][y + MARGIN]);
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
		return sceneX >= 0 && sceneY >= 0 && sceneX < TILES && sceneY < TILES && water[sceneX + MARGIN][sceneY + MARGIN];
	}

	boolean isFor(WorldView wv)
	{
		return baseX == wv.getBaseX() && baseY == wv.getBaseY();
	}

	private static boolean isColdIsland(int x, int y)
	{
		for (int[] island : COLD_ISLANDS)
		{
			if (x >= island[0] && y >= island[1] && x <= island[2] && y <= island[3])
			{
				return true;
			}
		}
		return false;
	}

	private static void readGround(Scene scene, boolean[][] land, boolean[][] water, boolean[][] known,
		boolean[][] snow)
	{
		short[][][] underlays = scene.getUnderlayIds();
		short[][][] overlays = scene.getOverlayIds();
		byte[][][] settings = scene.getExtendedTileSettings();
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				int plane = (settings[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0 ? 1 : 0;
				int under = underlays[plane][x][y];
				int over = overlays[plane][x][y];
				land[x][y] = under != 0 || over != 0;
				water[x][y] = isWater(over);
				known[x][y] = land[x][y] && !contains(UNSURE_OVERLAYS, over);
				snow[x][y] = contains(SNOW_OVERLAYS, over) || over == 0 && contains(SNOW_UNDERLAYS, under);
			}
		}
	}

	private static boolean isWater(int overlay)
	{
		return overlay == 6 || overlay >= 442 && overlay <= 625;
	}

	private static void fillEnclosed(boolean[][] cold, int[][] landCount, int reach)
	{
		int[][] coldCount = count(cold);
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				cold[x][y] |= around(coldCount, x, y, reach) * 2 >= Math.max(1, around(landCount, x, y, reach));
			}
		}
	}

	// Makes the sea off cold coasts cold too. Returns the coast each of those tiles belongs to, or -1 for the rest.
	private int[] spreadToSea(boolean[][] cold, boolean[][] land, boolean[][] water)
	{
		boolean[][] coldLand = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] otherLand = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] sea = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] all = new boolean[WIDE_TILES][WIDE_TILES];
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				boolean dry = land[x][y] && !water[x][y];
				cold[x][y] |= dry && isColdIsland(baseX - MARGIN + x, baseY - MARGIN + y);
				coldLand[x][y] = dry && cold[x][y];
				otherLand[x][y] = dry && !cold[x][y];
				all[x][y] = true;
			}
		}
		// Lone rocks and boats go with the sea around them.
		dropSmallPatches(otherLand);

		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				sea[x][y] = !coldLand[x][y] && !otherLand[x][y];
			}
		}

		int[][] seaCount = count(sea);
		int[][] allCount = count(all);
		int[] toCold = nearest(coldLand);
		int[] toOther = nearest(otherLand);
		int[] coasts = new int[WIDE_TILES * WIDE_TILES];
		for (int tile = 0; tile < coasts.length; tile++)
		{
			int x = tile / WIDE_TILES;
			int y = tile % WIDE_TILES;
			double distance = Math.sqrt(squared(tile, toCold[tile]));
			boolean offCold = sea[x][y] && distance <= SEA_REACH && distance <= Math.sqrt(squared(tile, toOther[tile])) + RIM
				&& around(seaCount, x, y, OPEN) * 3 >= around(allCount, x, y, OPEN);
			cold[x][y] |= offCold;
			coasts[tile] = offCold ? toCold[tile] : -1;
		}
		// Fills in the rim between the snow and the sea.
		fillEnclosed(cold, allCount, ENCLOSED[0]);
		return coasts;
	}

	// The marked tile nearest to each tile, or -1 if there are none. Neighbours pass theirs on, sweeping once each way.
	private static int[] nearest(boolean[][] marked)
	{
		int[] nearest = new int[WIDE_TILES * WIDE_TILES];
		for (int tile = 0; tile < nearest.length; tile++)
		{
			nearest[tile] = marked[tile / WIDE_TILES][tile % WIDE_TILES] ? tile : -1;
		}
		for (int step = 1; step >= -1; step -= 2)
		{
			for (int i = 0; i < nearest.length; i++)
			{
				int tile = step > 0 ? i : nearest.length - 1 - i;
				int x = tile / WIDE_TILES;
				int y = tile % WIDE_TILES;
				for (int side = -1; side <= 1; side++)
				{
					pass(nearest, tile, x - step, y + side);
				}
				pass(nearest, tile, x, y - step);
			}
			// The sweep only passes along each row one way, so this does the other.
			for (int i = nearest.length - 1; i >= 0; i--)
			{
				int tile = step > 0 ? i : nearest.length - 1 - i;
				pass(nearest, tile, tile / WIDE_TILES, tile % WIDE_TILES + step);
			}
		}
		return nearest;
	}

	private static void pass(int[] nearest, int tile, int fromX, int fromY)
	{
		if (fromX < 0 || fromY < 0 || fromX >= WIDE_TILES || fromY >= WIDE_TILES)
		{
			return;
		}
		int other = nearest[fromX * WIDE_TILES + fromY];
		if (squared(tile, other) < squared(tile, nearest[tile]))
		{
			nearest[tile] = other;
		}
	}

	// The distance between two tiles, squared.
	private static int squared(int tile, int other)
	{
		if (other < 0)
		{
			return Integer.MAX_VALUE;
		}
		int dx = tile / WIDE_TILES - other / WIDE_TILES;
		int dy = tile % WIDE_TILES - other % WIDE_TILES;
		return dx * dx + dy * dy;
	}

	private static void dropSmallPatches(boolean[][] marked)
	{
		boolean[][] seen = new boolean[WIDE_TILES][WIDE_TILES];
		int[] patch = new int[WIDE_TILES * WIDE_TILES];
		for (int start = 0; start < patch.length; start++)
		{
			if (!marked[start / WIDE_TILES][start % WIDE_TILES] || seen[start / WIDE_TILES][start % WIDE_TILES])
			{
				continue;
			}
			// Spreads out from the first tile to everything joined to it.
			int size = 0;
			boolean atEdge = false;
			patch[size++] = start;
			seen[start / WIDE_TILES][start % WIDE_TILES] = true;
			for (int i = 0; i < size; i++)
			{
				int x = patch[i] / WIDE_TILES;
				int y = patch[i] % WIDE_TILES;
				atEdge |= x == 0 || y == 0 || x == WIDE_TILES - 1 || y == WIDE_TILES - 1;
				for (int side = 0; side < 4; side++)
				{
					int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0);
					int ny = y + (side == 2 ? 1 : side == 3 ? -1 : 0);
					if (nx >= 0 && ny >= 0 && nx < WIDE_TILES && ny < WIDE_TILES && marked[nx][ny] && !seen[nx][ny])
					{
						seen[nx][ny] = true;
						patch[size++] = nx * WIDE_TILES + ny;
					}
				}
			}
			// One at the edge may be part of something larger that isn't loaded.
			for (int i = 0; i < size && size < SMALLEST_PATCH && !atEdge; i++)
			{
				marked[patch[i] / WIDE_TILES][patch[i] % WIDE_TILES] = false;
			}
		}
	}

	private static boolean contains(int[] ids, int id)
	{
		for (int i : ids)
		{
			if (i == id)
			{
				return true;
			}
		}
		return false;
	}

	// Running totals, for counting the marked tiles in any square at once.
	private static int[][] count(boolean[][] marked)
	{
		int[][] totals = new int[WIDE_TILES + 1][WIDE_TILES + 1];
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				totals[x + 1][y + 1] = totals[x][y + 1] + totals[x + 1][y] - totals[x][y] + (marked[x][y] ? 1 : 0);
			}
		}
		return totals;
	}

	private static int around(int[][] totals, int x, int y, int reach)
	{
		int fromX = Math.max(0, x - reach);
		int fromY = Math.max(0, y - reach);
		int toX = Math.min(WIDE_TILES, x + reach + 1);
		int toY = Math.min(WIDE_TILES, y + reach + 1);
		return totals[toX][toY] - totals[fromX][toY] - totals[toX][fromY] + totals[fromX][fromY];
	}
}

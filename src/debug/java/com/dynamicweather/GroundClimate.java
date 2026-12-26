package com.dynamicweather;

import net.runelite.api.Constants;

// Dev-only, for ClimateMapMaker: which region each tile of a scene is in, and whether it's cold enough there to snow,
// worked out from the floor ids of the scene and the margin around it, as the game would load them. Cold places are
// found from the ground itself: where it's snow, and the paths, rock and water in between.
class GroundClimate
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

	// Islands which are cold all over but share their region's weather, though only some of their ground is snow, as the west, south, east and north
	// edges in world coordinates.
	private static final int[][] COLD_ISLANDS = {
		// The Island of Stone
		{2435, 3983, 2493, 4034},
	};
	// Regions are looked up among those that could be nearest in each square of this many tiles.
	private static final int SQUARE = 16;
	private static final int SQUARES = (WIDE_TILES + SQUARE - 1) / SQUARE;

	private final int baseX;
	private final int baseY;
	private final Place[][] places = new Place[TILES][TILES];
	// How uneven the edges around islands are, as a share of how uneven the borders between regions are.
	private static final float ISLAND_WANDER = 0.5f;
	// The desert's sandy floors, and how far around a tile they're counted to tell whether it's desert.
	private static final int[] SAND_UNDERLAYS = {61, 62, 68, 99, 124, 126, 129};
	private static final int SAND_REACH = 5;

	private final boolean[][] water = new boolean[WIDE_TILES][WIDE_TILES];
	// The islands in the scene, and each square's regions, worked out as they're needed.
	private final Island[] islands;
	private final int[][] landCount;
	private final int[][] sandCount;
	private final Region.Nearby[] regions = new Region.Nearby[SQUARES * SQUARES];

	// The floors of the scene with the given corner and its margin, on the plane shown (the bridge's, over a bridge).
	GroundClimate(int baseX, int baseY, short[][] underlays, short[][] overlays)
	{
		this.baseX = baseX;
		this.baseY = baseY;
		int west = baseX - MARGIN;
		int south = baseY - MARGIN;
		int east = west + WIDE_TILES - 1;
		int north = south + WIDE_TILES - 1;
		islands = Island.within(west, south, east, north);
		boolean[][] land = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] known = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] snow = new boolean[WIDE_TILES][WIDE_TILES];
		boolean anySnow = readGround(underlays, overlays, land, water, known, snow);
		boolean[][] sand = new boolean[WIDE_TILES][WIDE_TILES];
		boolean[][] dry = new boolean[WIDE_TILES][WIDE_TILES];
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				dry[x][y] = land[x][y] && !water[x][y];
				sand[x][y] = dry[x][y] && contains(SAND_UNDERLAYS, underlays[x][y]);
			}
		}
		landCount = count(dry);
		sandCount = count(sand);

		// Most scenes have no snow and no cold island, and then nothing in them can be cold.
		boolean[][] cold = null;
		int[] coasts = null;
		if (anySnow || islands.length > 0 || hasColdIsland(west, south, east, north))
		{
			cold = findCold(land, known, snow);
			coasts = spreadToSea(cold, land, water);
		}
		for (int x = 0; x < TILES; x++)
		{
			for (int y = 0; y < TILES; y++)
			{
				int tile = (x + MARGIN) * WIDE_TILES + y + MARGIN;
				int from = coasts != null && coasts[tile] >= 0 ? coasts[tile] : tile;
				int worldX = baseX - MARGIN + from / WIDE_TILES;
				int worldY = baseY - MARGIN + from % WIDE_TILES;
				boolean isCold = cold != null && cold[x + MARGIN][y + MARGIN];
				Island island = Island.at(worldX + Wander.shift(worldX, worldY, true, ISLAND_WANDER),
					worldY + Wander.shift(worldX, worldY, false, ISLAND_WANDER), islands);
				if (island != null && island.isCold() && !isCold)
				{
					island = null;
				}
				places[x][y] = island != null ? Place.of(island) : Place.of(regionAt(worldX, worldY), isCold);
			}
		}
	}

	// Where it's snowy, with the paths, rock and water in between.
	private static boolean[][] findCold(boolean[][] land, boolean[][] known, boolean[][] snow)
	{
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
		return cold;
	}

	// The place a tile of the scene is in, or the nearest tile that's in the scene.
	Place at(int sceneX, int sceneY)
	{
		return places[Math.max(0, Math.min(TILES - 1, sceneX))][Math.max(0, Math.min(TILES - 1, sceneY))];
	}

	static boolean isWater(int overlay)
	{
		return overlay == 6 || overlay >= 442 && overlay <= 625;
	}

	// The region a place in world coordinates in the wide scene is in, with uneven borders.
	private Region regionAt(int x, int y)
	{
		int squareX = (x - (baseX - MARGIN)) / SQUARE;
		int squareY = (y - (baseY - MARGIN)) / SQUARE;
		int square = squareX * SQUARES + squareY;
		if (regions[square] == null)
		{
			int west = baseX - MARGIN + squareX * SQUARE;
			int south = baseY - MARGIN + squareY * SQUARE;
			regions[square] = Region.nearby(west - Wander.MOST, south - Wander.MOST, west + SQUARE - 1 + Wander.MOST, south + SQUARE - 1 + Wander.MOST);
		}
		Region straight = regions[square].at(x, y);
		Region bent = regions[square].at(x + Wander.shift(x, y, true, 1), y + Wander.shift(x, y, false, 1));
		if ((straight == Region.DESERT) == (bent == Region.DESERT))
		{
			return bent;
		}
		// Along the edge of the desert, the ground decides where there is any.
		int sceneX = x - (baseX - MARGIN);
		int sceneY = y - (baseY - MARGIN);
		int ground = around(landCount, sceneX, sceneY, SAND_REACH);
		if (ground == 0)
		{
			return bent;
		}
		boolean sandy = around(sandCount, sceneX, sceneY, SAND_REACH) * 2 >= ground;
		return sandy == (bent == Region.DESERT) ? bent : straight;
	}

	// Whether any of the islands that are cold all over has a part in the area, given in world coordinates.
	private static boolean hasColdIsland(int west, int south, int east, int north)
	{
		for (int[] island : COLD_ISLANDS)
		{
			if (island[0] <= east && island[2] >= west && island[1] <= north && island[3] >= south)
			{
				return true;
			}
		}
		return false;
	}

	private boolean isColdIsland(int x, int y)
	{
		for (int[] island : COLD_ISLANDS)
		{
			if (x >= island[0] && y >= island[1] && x <= island[2] && y <= island[3])
			{
				return true;
			}
		}
		Island island = Island.at(x, y, islands);
		return island != null && island.isCold();
	}

	// Returns whether any of the ground is snow.
	private static boolean readGround(short[][] underlays, short[][] overlays, boolean[][] land, boolean[][] water,
		boolean[][] known, boolean[][] snow)
	{
		boolean anySnow = false;
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				int under = underlays[x][y];
				int over = overlays[x][y];
				land[x][y] = under != 0 || over != 0;
				water[x][y] = isWater(over);
				known[x][y] = land[x][y] && !contains(UNSURE_OVERLAYS, over);
				snow[x][y] = contains(SNOW_OVERLAYS, over) || over == 0 && contains(SNOW_UNDERLAYS, under);
				anySnow |= snow[x][y];
			}
		}
		return anySnow;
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
	// Worked out with tiles packed as x << 8 | y, as dividing to find x and y again was most of the time it took.
	private static int[] nearest(boolean[][] marked)
	{
		int[] nearest = new int[WIDE_TILES * WIDE_TILES];
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				nearest[x * WIDE_TILES + y] = marked[x][y] ? x << 8 | y : -1;
			}
		}
		// Forwards, from the row before and the tile before.
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				for (int side = -1; side <= 1; side++)
				{
					pass(nearest, x, y, x - 1, y + side);
				}
				pass(nearest, x, y, x, y - 1);
			}
		}
		// The sweep only passes along each row one way, so this does the other.
		for (int x = WIDE_TILES - 1; x >= 0; x--)
		{
			for (int y = WIDE_TILES - 1; y >= 0; y--)
			{
				pass(nearest, x, y, x, y + 1);
			}
		}
		// Backwards, from the row after and the tile after.
		for (int x = WIDE_TILES - 1; x >= 0; x--)
		{
			for (int y = WIDE_TILES - 1; y >= 0; y--)
			{
				for (int side = -1; side <= 1; side++)
				{
					pass(nearest, x, y, x + 1, y + side);
				}
				pass(nearest, x, y, x, y + 1);
			}
		}
		for (int x = 0; x < WIDE_TILES; x++)
		{
			for (int y = 0; y < WIDE_TILES; y++)
			{
				pass(nearest, x, y, x, y - 1);
			}
		}
		for (int tile = 0; tile < nearest.length; tile++)
		{
			nearest[tile] = nearest[tile] < 0 ? -1 : (nearest[tile] >> 8) * WIDE_TILES + (nearest[tile] & 0xFF);
		}
		return nearest;
	}

	private static void pass(int[] nearest, int x, int y, int fromX, int fromY)
	{
		if (fromX < 0 || fromY < 0 || fromX >= WIDE_TILES || fromY >= WIDE_TILES)
		{
			return;
		}
		int other = nearest[fromX * WIDE_TILES + fromY];
		if (other < 0)
		{
			return;
		}
		int tile = x * WIDE_TILES + y;
		int here = nearest[tile];
		if (here < 0 || packedSquared(x, y, other) < packedSquared(x, y, here))
		{
			nearest[tile] = other;
		}
	}

	// The distance from a tile to a packed one, squared.
	private static int packedSquared(int x, int y, int packed)
	{
		int dx = x - (packed >> 8);
		int dy = y - (packed & 0xFF);
		return dx * dx + dy * dy;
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

package com.dynamicweather;

import java.util.IdentityHashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

// Which region each tile of the loaded scene is in, whether it's cold enough there to snow, and whether it's water,
// read from the map worked out ahead. On the surface, anywhere the map doesn't cover goes by the nearest region's marks.
class Climate
{
	// The surface's north edge in world coordinates. Past it are caves, and some outdoor places which the map knows.
	static final int SURFACE_MAX_Y = 4224;
	private static final int TILES = Constants.SCENE_SIZE;
	private static final int CHUNK = Constants.CHUNK_SIZE;
	// Real ground has a square this many tiles wide without any water. Docks and boats are narrower.
	private static final int GROUND_WIDTH = 9;
	// Neighbouring weathers overlap this many tiles to either side of the border between them, in two rounds of smoothing.
	static final int OVERLAP = 10;
	// How much further each reaches at full strength than if they just took turns, so there's plenty of both in between.
	private static final float OVERLAP_STRENGTH = 1.5f;
	private static final Island[] COVE = {Island.TEMPOROSS_COVE};
	// Regions are looked up among those that could be nearest in each square of this many tiles.
	private static final int SQUARE = 16;
	private static final int SQUARES = (TILES + SQUARE - 1) / SQUARE;

	private final int baseX;
	private final int baseY;
	private final boolean winter;
	private final ClimateMap map;
	// The floor a copy was read for, or -1 for the world itself.
	private final int plane;
	private final Place[][] places = new Place[TILES][TILES];
	private final boolean[][] water = new boolean[TILES][TILES];
	// Its real ground, found when sand first asks.
	private boolean[][] ground;
	// How much of each place's weather there is on each tile, worked out when it's first asked for, and the last one asked for.
	private final Map<Place, float[][]> shares = new IdentityHashMap<>();
	private Place sharesFor;
	private float[][] lastShares;
	// Each square's regions, worked out only where the map doesn't cover.
	private final Region.Nearby[] regions = new Region.Nearby[SQUARES * SQUARES];

	// The scene with the given corner, in world coordinates. The map may be null if it couldn't be read. In winter,
	// everywhere that turns white has its winter weather.
	Climate(ClimateMap map, int baseX, int baseY, boolean winter)
	{
		this.baseX = baseX;
		this.baseY = baseY;
		this.winter = winter;
		this.map = map;
		plane = -1;
		int[] codes = new int[TILES];
		for (int x = 0; x < TILES; x++)
		{
			if (map != null)
			{
				map.column(baseX + x, baseY, codes);
			}
			for (int y = 0; y < TILES; y++)
			{
				places[x][y] = codes[y] == 0 && baseY + y < SURFACE_MAX_Y ? inSeason(Place.of(regionAt(x, y), false), baseY + y, winter)
					: placeOf(codes[y], baseY + y, winter);
				water[x][y] = (codes[y] & ClimateMap.WATER) != 0;
			}
		}
	}

	// A loaded copy of other places, which the game puts together from squares of 8 by 8 tiles: each has the weather of
	// where it's from, and where one was left out it's as where the player is. The Tempoross fight has the cove's weather
	// all over, with sea where squares were left out.
	Climate(ClimateMap map, Client client, WorldView wv, Place here, boolean winter)
	{
		baseX = wv.getBaseX();
		baseY = wv.getBaseY();
		this.winter = winter;
		this.map = map;
		plane = wv.getPlane();
		int[][][] copied = wv.getInstanceTemplateChunks();
		boolean cove = here.island == Island.TEMPOROSS_COVE;
		for (int x = 0; x < TILES; x++)
		{
			for (int y = 0; y < TILES; y++)
			{
				int floor = floorAt(copied, plane, x / CHUNK, y / CHUNK);
				places[x][y] = here;
				water[x][y] = cove;
				if (map != null && floor >= 0)
				{
					WorldPoint from = WorldPoint.fromLocalInstance(client, LocalPoint.fromScene(x, y, wv), floor);
					int code = map.at(from.getX(), from.getY());
					places[x][y] = cove ? here : from.getY() < SURFACE_MAX_Y ? Place.NONE : placeOf(code, from.getY(), winter);
					water[x][y] = (code & ClimateMap.WATER) != 0;
				}
			}
		}
	}

	// The floor of a copy to go by for a square: the player's, or else the nearest one below with anything there, or
	// above. It's -1 if there's nothing. Houses have their dungeon under the garden.
	private static int floorAt(int[][][] copied, int plane, int x, int y)
	{
		for (int floor = plane; floor >= 0; floor--)
		{
			if (copied[floor][x][y] != -1)
			{
				return floor;
			}
		}
		for (int floor = plane + 1; floor < copied.length; floor++)
		{
			if (copied[floor][x][y] != -1)
			{
				return floor;
			}
		}
		return -1;
	}

	// The place of a tile with the given code on the map, this far north.
	static Place placeOf(int code, int worldY, boolean winter)
	{
		Place place = ClimateMap.place(code & ~ClimateMap.WATER);
		return place == null ? Place.NONE : inSeason(place, worldY, winter);
	}

	private static Place inSeason(Place place, int worldY, boolean winter)
	{
		return winter && place.region != null && place.region.turnsWhite(worldY) ? Place.inWinter(place.region) : place;
	}

	// Whether a scene is a copy of Tempoross Cove, going by where its squares are from.
	static boolean isCoveCopy(int[][][] copied)
	{
		for (int[] column : copied[0])
		{
			for (int chunk : column)
			{
				// The square's place in the world, counted in squares.
				if (chunk != -1 && Island.at((chunk >> 14 & 0x3FF) * CHUNK + CHUNK / 2, (chunk >> 3 & 0x7FF) * CHUNK + CHUNK / 2, COVE) != null)
				{
					return true;
				}
			}
		}
		return false;
	}

	// The place a tile of the scene is in, or the nearest tile that's in the scene.
	Place at(int sceneX, int sceneY)
	{
		return places[Math.max(0, Math.min(TILES - 1, sceneX))][Math.max(0, Math.min(TILES - 1, sceneY))];
	}

	// How much of a place's weather there is at a spot in scene coordinates, from 0 to 1. Without a place it's everywhere
	// but in caves.
	float shareAt(Place place, float east, float north)
	{
		if (at((int) east >> Perspective.LOCAL_COORD_BITS, (int) north >> Perspective.LOCAL_COORD_BITS) == Place.NONE)
		{
			return 0;
		}
		if (place == null)
		{
			return 1;
		}
		if (place != sharesFor)
		{
			sharesFor = place;
			lastShares = shares.computeIfAbsent(place, p -> sharesOf(places, p));
		}
		float middle = Perspective.LOCAL_TILE_SIZE / 2f;
		return Sand.sample(lastShares, east - middle, north - middle);
	}

	// All of a place's weather well inside it, thinning out past its border. Caves nearby don't thin it.
	static float[][] sharesOf(Place[][] places, Place place)
	{
		int size = places.length;
		float[][] inside = new float[size][size];
		float[][] outdoors = new float[size][size];
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				inside[x][y] = places[x][y] == place ? 1 : 0;
				outdoors[x][y] = places[x][y] == Place.NONE ? 0 : 1;
			}
		}
		// Each round goes along one way and then the other.
		for (int i = 0; i < 4; i++)
		{
			inside = smoothAndTurn(inside, OVERLAP / 2);
			outdoors = smoothAndTurn(outdoors, OVERLAP / 2);
		}
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				inside[x][y] = inside[x][y] < 1e-4f ? 0 : Quick.ease(Math.min(1, OVERLAP_STRENGTH * inside[x][y] / outdoors[x][y]));
			}
		}
		return inside;
	}

	// Averages each value with the ones up to this far off in its column, and swaps columns and rows.
	private static float[][] smoothAndTurn(float[][] from, int reach)
	{
		int size = from.length;
		float[][] to = new float[size][size];
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				int first = Math.max(0, y - reach);
				int last = Math.min(size - 1, y + reach);
				float sum = 0;
				for (int i = first; i <= last; i++)
				{
					sum += from[x][i];
				}
				to[y][x] = sum / (last - first + 1);
			}
		}
		return to;
	}

	boolean isWaterAt(int sceneX, int sceneY)
	{
		return sceneX >= 0 && sceneY >= 0 && sceneX < TILES && sceneY < TILES && water[sceneX][sceneY];
	}

	// Whether it's real ground, so not water, nor a dock or a moored boat. Anywhere off the scene counts as ground.
	boolean isGroundAt(int sceneX, int sceneY)
	{
		if (ground == null)
		{
			ground = wideParts(waterAround(), GROUND_WIDTH);
		}
		return sceneX < 0 || sceneY < 0 || sceneX >= TILES || sceneY >= TILES || ground[sceneX + GROUND_WIDTH][sceneY + GROUND_WIDTH];
	}

	// The scene's water with a margin around it, so that what's cut off by its edge still counts as wide as it is.
	private boolean[][] waterAround()
	{
		int size = TILES + 2 * GROUND_WIDTH;
		boolean[][] around = new boolean[size][size];
		int[] codes = new int[size];
		for (int x = 0; x < size; x++)
		{
			boolean known = plane == -1 && map != null;
			if (known)
			{
				map.column(baseX - GROUND_WIDTH + x, baseY - GROUND_WIDTH, codes);
			}
			for (int y = 0; y < size; y++)
			{
				// Copies end at their edge.
				around[x][y] = known ? (codes[y] & ClimateMap.WATER) != 0
					: water[Math.max(0, Math.min(TILES - 1, x - GROUND_WIDTH))][Math.max(0, Math.min(TILES - 1, y - GROUND_WIDTH))];
			}
		}
		return around;
	}

	// The tiles which are part of a square of this width with no water in it.
	static boolean[][] wideParts(boolean[][] water, int width)
	{
		int size = water.length;
		boolean[][] wide = new boolean[size][size];
		int[][] squares = new int[size][size];
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				// The widest square without water that has this tile as its north-east corner.
				squares[x][y] = water[x][y] ? 0
					: x == 0 || y == 0 ? 1 : 1 + Math.min(squares[x - 1][y - 1], Math.min(squares[x - 1][y], squares[x][y - 1]));
			}
		}
		// How many tiles of the rows west from here the nearest such square to the east covers, then the same southwards.
		int[][] left = new int[size][size];
		for (int x = size - 1; x >= 0; x--)
		{
			for (int y = size - 1; y >= 0; y--)
			{
				left[x][y] = squares[x][y] >= width ? width : x == size - 1 ? 0 : Math.max(0, left[x + 1][y] - 1);
			}
		}
		for (int x = 0; x < size; x++)
		{
			int rows = 0;
			for (int y = size - 1; y >= 0; y--)
			{
				rows = left[x][y] > 0 ? width : Math.max(0, rows - 1);
				wide[x][y] = rows > 0;
			}
		}
		return wide;
	}

	boolean isFor(WorldView wv, boolean winter)
	{
		return baseX == wv.getBaseX() && baseY == wv.getBaseY() && this.winter == winter && (plane == -1 || plane == wv.getPlane());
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

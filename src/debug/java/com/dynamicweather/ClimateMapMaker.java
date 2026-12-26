package com.dynamicweather;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

// Dev-only: works out climate.dat from a dump of every tile's floors.
// Usage: ClimateMapMaker <ground.bin> <out climate.dat>, where ground.bin comes from dev-tools' Ground with "all": each
// tile as x, y, underlay and overlay shorts, with the bridge's floor where there's a bridge. Run it again after game updates
// that change the map.
public class ClimateMapMaker
{
	// The area covered, in world coordinates: all of the surface, and the caves north of it as far as there are
	// extensions of the surface among them.
	private static final int WEST = 960;
	private static final int SOUTH = 1216;
	private static final int WIDTH = 3072;
	private static final int HEIGHT = 6848;
	private static final int WORLD = 4400;
	private static final int WORLD_HEIGHT = 8400;
	private static final int SURFACE = Climate.SURFACE_MAX_Y - SOUTH;
	// How far weather goes on over the nothing around extensions and off the north edge of the surface, as far as it's drawn.
	private static final int BEYOND = 72;
	// Scenes as the game loads them: their corner, size and the margin read around them.
	private static final int TILES = 104;
	private static final int MARGIN = 40;
	private static final int WIDE_TILES = TILES + 2 * MARGIN;
	// Each tile is taken from a scene where it's in the middle part, this far in from the edges.
	private static final int INSET = 24;
	private static final int STEP = TILES - 2 * INSET;
	// Where lava country can be, and all of it from about the given row north. Elsewhere it reaches about this far from lava.
	private static final int[] WILDERNESS = {2930, 3518, 3430, 4030};
	private static final int LAVA_NORTH = 3770;
	// About where it ends out at sea.
	private static final int SEA_EAST = 3412;
	private static final int SEA_NORTH = 4008;
	private static final int LAVA_REACH = 25;
	private static final int LAVA = 152;
	// The sizes in tiles of what counts as an island, and how much of the water around one goes with it.
	private static final int LEAST_ISLAND = 100;
	private static final int MOST_ISLAND = 30000;
	private static final int AROUND_ISLAND = 14;
	// About where the green south of the Wilderness ends, and a row well inside it.
	private static final int GREEN_NORTH = 3576;
	private static final int GREEN = 3545;

	public static void main(String[] args) throws Exception
	{
		short[][] underlays = new short[WORLD][WORLD_HEIGHT];
		short[][] overlays = new short[WORLD][WORLD_HEIGHT];
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Paths.get(args[0])))))
		{
			while (true)
			{
				int x = in.readShort();
				int y = in.readShort();
				short underlay = in.readShort();
				short overlay = in.readShort();
				if (y < WORLD_HEIGHT)
				{
					underlays[x][y] = underlay;
					overlays[x][y] = overlay;
				}
			}
		}
		catch (EOFException done)
		{
			// The whole dump is read.
		}

		int[][] map = new int[WIDTH][HEIGHT];
		boolean[][] set = new boolean[WIDTH][HEIGHT];
		fill(map, set, underlays, overlays, 0, SURFACE);
		roughenGreenSouth(map);
		addLavaCountry(map, overlays);
		keepIslandsWhole(map, underlays, overlays);
		fill(map, set, underlays, overlays, SURFACE, HEIGHT);
		spread(map, underlays, overlays);

		int runs = 0;
		try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
			new GZIPOutputStream(Files.newOutputStream(Paths.get(args[1]))))))
		{
			out.writeInt(ClimateMap.VERSION);
			out.writeInt(WEST);
			out.writeInt(SOUTH);
			out.writeInt(WIDTH);
			out.writeInt(HEIGHT);
			for (int x = 0; x < WIDTH; x++)
			{
				int count = 0;
				for (int y = 0; y < HEIGHT; y++)
				{
					if (!set[x][y] && y < SURFACE)
					{
						throw new IllegalStateException("Tile " + (WEST + x) + "," + (SOUTH + y) + " was missed");
					}
					count += y == 0 || map[x][y] != map[x][y - 1] ? 1 : 0;
				}
				out.writeShort(count);
				for (int y = 0; y < HEIGHT; )
				{
					int from = y;
					while (y < HEIGHT && map[x][y] == map[x][from])
					{
						y++;
					}
					out.writeByte(map[x][from]);
					out.writeShort(y - from);
				}
				runs += count;
			}
		}
		System.out.printf("%d tiles in %d runs, %d bytes%n", WIDTH * HEIGHT, runs, Files.size(Paths.get(args[1])));
	}
	// Gives each island on the surface that's cut between regions, with the water around it, to the one with most of it.
	private static void keepIslandsWhole(int[][] map, short[][] underlays, short[][] overlays)
	{
		int[][] island = new int[WIDTH][SURFACE];
		int count = 0;
		for (int startX = 0; startX < WIDTH; startX++)
		{
			for (int startY = 0; startY < SURFACE; startY++)
			{
				if (island[startX][startY] != 0 || !isLand(map, underlays, overlays, startX, startY))
				{
					continue;
				}
				count++;
				List<int[]> tiles = new ArrayList<>();
				tiles.add(new int[]{startX, startY});
				island[startX][startY] = count;
				int[] places = new int[ClimateMap.WATER];
				for (int i = 0; i < tiles.size(); i++)
				{
					int x = tiles.get(i)[0];
					int y = tiles.get(i)[1];
					places[map[x][y]]++;
					for (int side = 0; side < 9; side++)
					{
						int nextX = x + side / 3 - 1;
						int nextY = y + side % 3 - 1;
						if (nextX >= 0 && nextY >= 0 && nextX < WIDTH && nextY < SURFACE && island[nextX][nextY] == 0
							&& isLand(map, underlays, overlays, nextX, nextY))
						{
							island[nextX][nextY] = count;
							tiles.add(new int[]{nextX, nextY});
						}
					}
				}
				if (tiles.size() >= LEAST_ISLAND && tiles.size() < MOST_ISLAND)
				{
					makeWhole(map, island, tiles, places);
				}
			}
		}
	}

	private static void makeWhole(int[][] map, int[][] island, List<int[]> tiles, int[] places)
	{
		int most = 0;
		int cut = 0;
		for (int place = 0; place < places.length; place++)
		{
			if (isRegion(place))
			{
				cut += places[place] > 0 ? 1 : 0;
				most = places[place] > places[most] ? place : most;
			}
		}
		if (cut < 2)
		{
			return;
		}
		int own = island[tiles.get(0)[0]][tiles.get(0)[1]];
		for (int[] tile : tiles)
		{
			for (int x = Math.max(0, tile[0] - AROUND_ISLAND); x <= Math.min(WIDTH - 1, tile[0] + AROUND_ISLAND); x++)
			{
				for (int y = Math.max(0, tile[1] - AROUND_ISLAND); y <= Math.min(SURFACE - 1, tile[1] + AROUND_ISLAND); y++)
				{
					int place = map[x][y] & ~ClimateMap.WATER;
					boolean water = (map[x][y] & ClimateMap.WATER) != 0;
					int dx = x - tile[0];
					int dy = y - tile[1];
					if (isRegion(place) && place != most && (island[x][y] == own || water && dx * dx + dy * dy <= AROUND_ISLAND * AROUND_ISLAND))
					{
						map[x][y] = most | map[x][y] & ClimateMap.WATER;
					}
				}
			}
		}
	}

	private static boolean isLand(int[][] map, short[][] underlays, short[][] overlays, int x, int y)
	{
		return (map[x][y] & ClimateMap.WATER) == 0 && (underlays[WEST + x][SOUTH + y] != 0 || overlays[WEST + x][SOUTH + y] != 0);
	}

	// A region that isn't snowy, or lava country, which only reaches islands by accident.
	private static boolean isRegion(int place)
	{
		return place > 0 && place < ClimateMap.code(Place.of(Island.values()[0])) && place % 2 == 1
			|| place == ClimateMap.code(Place.of(Island.LAVA_COUNTRY));
	}

	// Makes the straight border between the green south of the Wilderness and the rest of it an uneven one.
	private static void roughenGreenSouth(int[][] map)
	{
		int plain = ClimateMap.code(Place.of(Region.WILDERNESS, false));
		List<Integer> greens = List.of(ClimateMap.code(Place.of(Region.MISTHALIN, false)), ClimateMap.code(Place.of(Region.ASGARNIA, false)));
		int[] row = new int[WIDTH];
		for (int x = 0; x < WIDTH; x++)
		{
			row[x] = map[x][GREEN - SOUTH] & ~ClimateMap.WATER;
		}
		for (int x = WILDERNESS[0]; x <= WILDERNESS[2]; x++)
		{
			for (int y = GREEN; y < GREEN_NORTH + 40; y++)
			{
				// The border between the two greens carries on north, bending sideways.
				int green = row[x - WEST + Math.round(Wander.along(y, x, 5) / 2 * Math.min(1, (y - GREEN) / 10f))];
				if (!greens.contains(green))
				{
					continue;
				}
				int code = map[x - WEST][y - SOUTH];
				int place = code & ~ClimateMap.WATER;
				if (place == plain || greens.contains(place))
				{
					map[x - WEST][y - SOUTH] = (y >= GREEN_NORTH + Wander.along(x, y, 1) ? plain : green) | code & ClimateMap.WATER;
				}
			}
		}
	}

	// The Wilderness north of an uneven line and around the rest of its lava. Its snowy parts stay as they are.
	private static void addLavaCountry(int[][] map, short[][] overlays)
	{
		int plain = ClimateMap.code(Place.of(Region.WILDERNESS, false));
		int green = ClimateMap.code(Place.of(Region.MISTHALIN, false));
		int lavaCountry = ClimateMap.code(Place.of(Island.LAVA_COUNTRY));
		List<int[]> lava = new ArrayList<>();
		for (int x = WILDERNESS[0]; x <= WILDERNESS[2]; x++)
		{
			for (int y = WILDERNESS[1]; y <= WILDERNESS[3]; y++)
			{
				if (overlays[x][y] == LAVA)
				{
					lava.add(new int[]{x, y});
				}
			}
		}
		for (int x = WILDERNESS[0]; x <= WILDERNESS[2]; x++)
		{
			for (int y = WILDERNESS[1]; y <= WILDERNESS[3]; y++)
			{
				int code = map[x - WEST][y - SOUTH];
				int place = code & ~ClimateMap.WATER;
				boolean atSea = x > SEA_EAST + Wander.along(y, x, 6) / 2 || y > SEA_NORTH + Wander.along(x, y, 7) / 2;
				if ((place == plain || place == green) && !atSea && (y >= LAVA_NORTH + Wander.along(x, y, 2) || isNear(lava, x, y)))
				{
					map[x - WEST][y - SOUTH] = lavaCountry | code & ClimateMap.WATER;
				}
			}
		}
	}

	private static boolean isNear(List<int[]> lava, int x, int y)
	{
		float reach = LAVA_REACH + 7 * Wander.noise(x / 17f, y / 17f, 3) + 3 * Wander.noise(x / 7f, y / 7f, 4);
		return lava.stream().anyMatch(l -> (l[0] - x) * (l[0] - x) + (l[1] - y) * (l[1] - y) <= reach * reach);
	}

	// Works out the rows from one up to another. The surface and what's north of it don't count for each other, and of
	// the north only extensions count.
	private static void fill(int[][] map, boolean[][] set, short[][] underlays, short[][] overlays, int from, int to)
	{
		boolean surface = to == SURFACE;
		short[][] wideUnder = new short[WIDE_TILES][WIDE_TILES];
		short[][] wideOver = new short[WIDE_TILES][WIDE_TILES];
		Region[][] extension = new Region[WIDE_TILES][WIDE_TILES];
		for (int baseX = WEST - INSET; baseX + INSET < WEST + WIDTH; baseX += STEP)
		{
			for (int baseY = SOUTH + from - INSET; baseY + INSET < SOUTH + to; baseY += STEP)
			{
				boolean any = surface;
				for (int x = 0; x < WIDE_TILES; x++)
				{
					for (int y = 0; y < WIDE_TILES; y++)
					{
						int worldX = baseX - MARGIN + x;
						int worldY = baseY - MARGIN + y;
						boolean inWorld = worldX >= 0 && worldY >= 0 && worldX < WORLD && worldY < WORLD_HEIGHT;
						extension[x][y] = surface || worldY < SOUTH + from ? null : Extensions.at(worldX, worldY);
						any |= extension[x][y] != null;
						boolean counts = inWorld && (surface ? worldY < SOUTH + to : extension[x][y] != null);
						wideUnder[x][y] = counts ? underlays[worldX][worldY] : 0;
						wideOver[x][y] = counts ? overlays[worldX][worldY] : 0;
					}
				}
				if (!any)
				{
					continue;
				}
				GroundClimate climate = new GroundClimate(baseX, baseY, wideUnder, wideOver);
				for (int x = 0; x < TILES; x++)
				{
					for (int y = 0; y < TILES; y++)
					{
						int column = baseX + x - WEST;
						int row = baseY + y - SOUTH;
						Region region = extension[x + MARGIN][y + MARGIN];
						if (column < 0 || row < from || column >= WIDTH || row >= to || !surface && region == null)
						{
							continue;
						}
						boolean middle = x >= INSET && y >= INSET && x < TILES - INSET && y < TILES - INSET;
						if (!set[column][row] || middle)
						{
							Place place = climate.at(x, y);
							// It never snows in the desert, not even in the Sorceress's winter garden.
							place = surface ? place : Place.of(region, place.cold && region != Region.DESERT);
							boolean water = GroundClimate.isWater(overlays[baseX + x][baseY + y]);
							map[column][row] = ClimateMap.code(place) | (water ? ClimateMap.WATER : 0);
							set[column][row] = true;
						}
					}
				}
			}
		}
	}

	// Gives tiles without a floor north of the surface the weather of the nearest place that has any.
	private static void spread(int[][] map, short[][] underlays, short[][] overlays)
	{
		List<int[]> edge = new ArrayList<>();
		for (int x = 0; x < WIDTH; x++)
		{
			for (int y = SURFACE - 1; y < HEIGHT; y++)
			{
				if (map[x][y] != 0)
				{
					edge.add(new int[]{x, y});
				}
			}
		}
		for (int step = 0; step < BEYOND; step++)
		{
			List<int[]> next = new ArrayList<>();
			for (int[] tile : edge)
			{
				for (int side = 0; side < 4; side++)
				{
					int x = tile[0] + (side == 0 ? 1 : side == 1 ? -1 : 0);
					int y = tile[1] + (side == 2 ? 1 : side == 3 ? -1 : 0);
					if (x >= 0 && x < WIDTH && y >= SURFACE && y < HEIGHT && map[x][y] == 0
						&& underlays[WEST + x][SOUTH + y] == 0 && overlays[WEST + x][SOUTH + y] == 0)
					{
						map[x][y] = map[tile[0]][tile[1]] & ~ClimateMap.WATER;
						next.add(new int[]{x, y});
					}
				}
			}
			edge = next;
		}
	}
}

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

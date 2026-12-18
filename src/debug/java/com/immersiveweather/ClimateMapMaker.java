package com.immersiveweather;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.zip.GZIPOutputStream;

// Dev-only: works out climate.dat from a dump of every surface tile's floors.
// Usage: ClimateMapMaker <ground.bin> <out climate.dat>, where ground.bin comes from dev-tools' Ground: each tile as
// x, y, underlay and overlay shorts, with the bridge's floor where there's a bridge. Run it again after game updates
// that change the map.
public class ClimateMapMaker
{
	// The area covered, in world coordinates: all of the surface the dump has.
	private static final int WEST = 960;
	private static final int SOUTH = 1216;
	private static final int WIDTH = 3072;
	private static final int HEIGHT = 2944;
	private static final int WORLD = 4400;
	// Scenes as the game loads them: their corner, size and the margin read around them.
	private static final int TILES = 104;
	private static final int MARGIN = 40;
	private static final int WIDE_TILES = TILES + 2 * MARGIN;
	// Each tile is taken from a scene where it's in the middle part, this far in from the edges.
	private static final int INSET = 24;
	private static final int STEP = TILES - 2 * INSET;

	public static void main(String[] args) throws Exception
	{
		short[][] underlays = new short[WORLD][WORLD];
		short[][] overlays = new short[WORLD][WORLD];
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Paths.get(args[0])))))
		{
			while (true)
			{
				int x = in.readShort();
				int y = in.readShort();
				underlays[x][y] = in.readShort();
				overlays[x][y] = in.readShort();
			}
		}
		catch (EOFException done)
		{
			// The whole dump is read.
		}

		int[][] map = new int[WIDTH][HEIGHT];
		boolean[][] set = new boolean[WIDTH][HEIGHT];
		short[][] wideUnder = new short[WIDE_TILES][WIDE_TILES];
		short[][] wideOver = new short[WIDE_TILES][WIDE_TILES];
		for (int baseX = WEST - INSET; baseX + INSET < WEST + WIDTH; baseX += STEP)
		{
			for (int baseY = SOUTH - INSET; baseY + INSET < SOUTH + HEIGHT; baseY += STEP)
			{
				for (int x = 0; x < WIDE_TILES; x++)
				{
					for (int y = 0; y < WIDE_TILES; y++)
					{
						int worldX = baseX - MARGIN + x;
						int worldY = baseY - MARGIN + y;
						boolean inWorld = worldX >= 0 && worldY >= 0 && worldX < WORLD && worldY < WORLD;
						wideUnder[x][y] = inWorld ? underlays[worldX][worldY] : 0;
						wideOver[x][y] = inWorld ? overlays[worldX][worldY] : 0;
					}
				}
				GroundClimate climate = new GroundClimate(baseX, baseY, wideUnder, wideOver);
				for (int x = 0; x < TILES; x++)
				{
					for (int y = 0; y < TILES; y++)
					{
						int column = baseX + x - WEST;
						int row = baseY + y - SOUTH;
						if (column < 0 || row < 0 || column >= WIDTH || row >= HEIGHT)
						{
							continue;
						}
						boolean middle = x >= INSET && y >= INSET && x < TILES - INSET && y < TILES - INSET;
						if (!set[column][row] || middle)
						{
							boolean water = GroundClimate.isWater(overlays[baseX + x][baseY + y]);
							map[column][row] = ClimateMap.code(climate.at(x, y)) | (water ? ClimateMap.WATER : 0);
							set[column][row] = true;
						}
					}
				}
			}
		}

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
					if (!set[x][y])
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
}

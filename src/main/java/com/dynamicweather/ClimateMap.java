package com.dynamicweather;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;

// The place and water of every surface tile, and of the outdoor places the game keeps among the caves north of it (such
// as Prifddinas), worked out ahead from the game's floors by the dev-only ClimateMapMaker
// and read from climate.dat. Each tile is a code: its place, plus WATER if it's water.
final class ClimateMap
{
	static final String FILE = "climate.dat";
	static final int VERSION = 1;
	static final int WATER = 0x80;
	// Place codes: 0 for none, a region 1 + its ordinal * 2, plus 1 if cold, an island ISLAND + its ordinal.
	private static final int ISLAND = 0x40;

	// The area covered, in world coordinates.
	private final int west;
	private final int south;
	private final int width;
	private final int height;
	// Each column is runs of tiles with the same code, northwards from the south edge: where each one ends, and its code.
	private final short[][] ends;
	private final byte[][] codes;

	private ClimateMap(int west, int south, int width, int height, short[][] ends, byte[][] codes)
	{
		this.west = west;
		this.south = south;
		this.width = width;
		this.height = height;
		this.ends = ends;
		this.codes = codes;
	}

	static int code(Place place)
	{
		return place.island != null ? ISLAND + place.island.ordinal() : 1 + place.region.ordinal() * 2 + (place.cold ? 1 : 0);
	}

	// The place with the given code, without its water, or null for none.
	static Place place(int code)
	{
		if (code == 0)
		{
			return null;
		}
		if (code >= ISLAND)
		{
			return Place.of(Island.values()[code - ISLAND]);
		}
		return Place.of(Region.values()[(code - 1) / 2], (code - 1) % 2 == 1);
	}

	static ClimateMap load() throws IOException
	{
		InputStream file = ClimateMap.class.getResourceAsStream(FILE);
		if (file == null)
		{
			throw new IOException(FILE + " is missing");
		}
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(new BufferedInputStream(file))))
		{
			if (in.readInt() != VERSION)
			{
				throw new IOException(FILE + " is from another version");
			}
			int west = in.readInt();
			int south = in.readInt();
			int width = in.readInt();
			int height = in.readInt();
			short[][] ends = new short[width][];
			byte[][] codes = new byte[width][];
			for (int x = 0; x < width; x++)
			{
				int runs = in.readUnsignedShort();
				ends[x] = new short[runs];
				codes[x] = new byte[runs];
				int end = 0;
				for (int i = 0; i < runs; i++)
				{
					codes[x][i] = in.readByte();
					end += in.readUnsignedShort();
					ends[x][i] = (short) end;
				}
			}
			return new ClimateMap(west, south, width, height, ends, codes);
		}
	}

	// The code of one tile, or 0 if it has no weather or is outside the area.
	int at(int x, int y)
	{
		int[] code = new int[1];
		column(x, y, code);
		return code[0];
	}

	// Fills in the codes of a column of tiles, northwards from the given one, with 0 for any outside the area.
	void column(int x, int y, int[] out)
	{
		int column = x - west;
		int from = y - south;
		if (column < 0 || column >= width)
		{
			Arrays.fill(out, 0);
			return;
		}
		short[] end = ends[column];
		byte[] code = codes[column];
		// The first run reaching past the first tile.
		int run = 0;
		int high = end.length;
		while (run < high)
		{
			int middle = (run + high) >>> 1;
			if (end[middle] <= from)
			{
				run = middle + 1;
			}
			else
			{
				high = middle;
			}
		}
		for (int i = 0; i < out.length; i++)
		{
			int at = from + i;
			if (at < 0 || at >= height)
			{
				out[i] = 0;
				continue;
			}
			while (end[run] <= at)
			{
				run++;
			}
			out[i] = code[run] & 0xFF;
		}
	}
}

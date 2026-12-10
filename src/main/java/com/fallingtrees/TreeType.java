package com.fallingtrees;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * How the game builds a tree object's model, read from trees.txt (generated from the game cache by dev-tools
 * TreeTable).
 */
final class TreeType
{
	final int[] models;
	final short[] recolourFrom;
	final short[] recolourTo;
	final short[] retextureFrom;
	final short[] retextureTo;
	final int sizeX;
	final int sizeHeight;
	final int sizeY;
	final int offsetX;
	final int offsetHeight;
	final int offsetY;
	final boolean mirrored;
	final int ambient;
	final int contrast;

	private TreeType(String[] f)
	{
		models = ints(f[1]);
		recolourFrom = shorts(f[2]);
		recolourTo = shorts(f[3]);
		retextureFrom = shorts(f[4]);
		retextureTo = shorts(f[5]);
		int[] size = ints(f[6]);
		sizeX = size[0];
		sizeHeight = size[1];
		sizeY = size[2];
		int[] offset = ints(f[7]);
		offsetX = offset[0];
		offsetHeight = offset[1];
		offsetY = offset[2];
		mirrored = f[8].equals("1");
		ambient = Integer.parseInt(f[9]);
		contrast = Integer.parseInt(f[10]);
	}

	/**
	 * Every tree in the table, by object id.
	 */
	static Map<Integer, TreeType> load(String file) throws IOException
	{
		Map<Integer, TreeType> types = new HashMap<>();
		try (InputStream in = TreeType.class.getResourceAsStream(file))
		{
			if (in == null)
			{
				throw new IOException(file + " missing");
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			for (String line; (line = reader.readLine()) != null; )
			{
				if (line.isEmpty() || line.startsWith("#"))
				{
					continue;
				}
				String[] f = line.split(" ");
				types.put(Integer.parseInt(f[0]), new TreeType(f));
			}
		}
		return types;
	}

	private static int[] ints(String list)
	{
		if (list.equals("-"))
		{
			return new int[0];
		}
		String[] parts = list.split(",");
		int[] values = new int[parts.length];
		for (int i = 0; i < parts.length; i++)
		{
			values[i] = Integer.parseInt(parts[i]);
		}
		return values;
	}

	private static short[] shorts(String list)
	{
		int[] values = ints(list);
		short[] result = new short[values.length];
		for (int i = 0; i < values.length; i++)
		{
			result[i] = (short) values[i];
		}
		return result;
	}
}

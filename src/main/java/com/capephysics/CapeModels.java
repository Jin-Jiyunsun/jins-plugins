package com.capephysics;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/**
 * Every cape's worn models, read from capes.txt, which is made from the game cache by the
 * WornCapes dev tool. The API gives no worn model ids, so this list has to be shipped.
 */
@Slf4j
final class CapeModels
{
	/** One body type's models for a cape: the model ids (-1 for none) and its height offset. */
	static final class Worn
	{
		final int model0;
		final int model1;
		final int offset;

		Worn(int model0, int model1, int offset)
		{
			this.model0 = model0;
			this.model1 = model1;
			this.offset = offset;
		}
	}

	private final Map<Integer, Worn[]> capes = new HashMap<>();
	// Tassel faces by model id, from tassels.txt (made by the TasselColours dev tool).
	private final Map<Integer, int[]> tassels = new HashMap<>();

	CapeModels()
	{
		try (InputStream in = CapeModels.class.getResourceAsStream("capes.txt"))
		{
			if (in == null)
			{
				log.warn("capes.txt is missing");
				return;
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			while ((line = reader.readLine()) != null)
			{
				if (line.isEmpty() || line.startsWith("#"))
				{
					continue;
				}
				String[] f = line.trim().split(" ");
				int[] v = new int[f.length];
				for (int i = 0; i < f.length; i++)
				{
					v[i] = Integer.parseInt(f[i]);
				}
				capes.put(v[0], new Worn[]{new Worn(v[1], v[2], v[5]), new Worn(v[3], v[4], v[6])});
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("Couldn't read capes.txt", e);
		}
		readTassels();
	}

	private void readTassels()
	{
		try (InputStream in = CapeModels.class.getResourceAsStream("tassels.txt"))
		{
			if (in == null)
			{
				return;
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			while ((line = reader.readLine()) != null)
			{
				if (line.isEmpty() || line.startsWith("#"))
				{
					continue;
				}
				String[] f = line.trim().split(" ");
				int[] faces = new int[f.length - 1];
				for (int i = 1; i < f.length; i++)
				{
					faces[i - 1] = Integer.parseInt(f[i]);
				}
				tassels.put(Integer.parseInt(f[0]), faces);
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("Couldn't read tassels.txt", e);
		}
	}

	/** The model's tassel faces (hanging over the cape), by face index; empty if it has none. */
	int[] tassels(int modelId)
	{
		return tassels.getOrDefault(modelId, new int[0]);
	}

	/** The cape's models for body type 0 or 1, falling back to the other type's; null if unknown. */
	Worn get(int itemId, int bodyType)
	{
		Worn[] worn = capes.get(itemId);
		if (worn == null)
		{
			return null;
		}
		Worn own = worn[bodyType == 1 ? 1 : 0];
		return own.model0 >= 0 ? own : worn[bodyType == 1 ? 0 : 1];
	}
}

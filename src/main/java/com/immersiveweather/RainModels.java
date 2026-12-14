package com.immersiveweather;

import java.awt.Color;
import net.runelite.api.Client;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;

// Builds the rain models from one tiny quad, all solid so nothing needs depth sorting.
class RainModels
{
	// A 4-vertex, 2-face quad (cave-wall slope filler): v0 and v1 are the top edge, v2 and v3 the bottom.
	private static final int QUAD_MODEL = 812;
	private static final short QUAD_COLOUR = 6689;

	// The splash shape which follows the wind; the others look alike from all around.
	static final int SIDEWAYS = 1;
	// Each splash shape is a set of droplets: direction in degrees, how far out and up it's thrown, and its length.
	private static final float[][][] SPLASHES = {
		// Crown: four droplets thrown evenly outwards.
		{{0, 16, 8, 6}, {90, 16, 8, 6}, {180, 16, 8, 6}, {270, 16, 8, 6}},
		// Sideways: most of it thrown downwind.
		{{325, 20, 9, 6}, {0, 24, 13, 7}, {40, 15, 7, 5}, {180, 7, 4, 4}},
		// Plip: two little droplets.
		{{0, 9, 6, 4}, {150, 7, 5, 4}},
	};
	// Per frame, as shares of each droplet's own values.
	private static final float[] SPLASH_OUT = {0.25f, 0.55f, 0.8f, 1};
	private static final float[] SPLASH_UP = {0.4f, 1, 1, 0.4f};
	private static final float[] SPLASH_LENGTH = {1, 1, 0.8f, 0.5f};

	private final Client client;
	private final short colour;

	RainModels(Client client, Color colour)
	{
		this.client = client;
		this.colour = JagexColor.rgbToHSL(colour.getRGB(), 1.0);
	}

	// A falling streak, its top trailing by (leanX, leanZ).
	Model drop(float length, float leanX, float leanZ)
	{
		ModelData[] parts = crossed(1, length, leanX, leanZ, 0, 0, 0);
		return parts == null ? null : light(parts);
	}

	// A model with every point in one place, so nothing of it shows.
	Model empty()
	{
		ModelData piece = piece(0, true, 0, 0, 0, 0, 0, 0);
		return piece == null ? null : light(new ModelData[]{piece});
	}

	// The frames of each splash shape: droplets thrown up and out from where a drop lands.
	// The wind blows towards windDegrees, counted from east to north.
	Model[][] splashes(double windDegrees)
	{
		Model[][] splashes = new Model[SPLASHES.length][];
		for (int s = 0; s < splashes.length; s++)
		{
			splashes[s] = splash(SPLASHES[s], windDegrees);
			if (splashes[s] == null)
			{
				return null;
			}
		}
		return splashes;
	}

	private Model[] splash(float[][] droplets, double windDegrees)
	{
		Model[] frames = new Model[SPLASH_OUT.length];
		for (int f = 0; f < frames.length; f++)
		{
			ModelData[] parts = new ModelData[droplets.length * 4];
			for (int d = 0; d < droplets.length; d++)
			{
				double angle = Math.toRadians(windDegrees + droplets[d][0]);
				float out = droplets[d][1] * SPLASH_OUT[f];
				float up = droplets[d][2] * SPLASH_UP[f];
				float length = droplets[d][3] * SPLASH_LENGTH[f];
				ModelData[] droplet = crossed(1, length, 0, 0, (float) Math.cos(angle) * out, -up, (float) Math.sin(angle) * out);
				if (droplet == null)
				{
					return null;
				}
				System.arraycopy(droplet, 0, parts, d * 4, 4);
			}
			frames[f] = light(parts);
		}
		return frames;
	}

	private Model light(ModelData[] parts)
	{
		return client.mergeModels(parts).light(ModelData.DEFAULT_AMBIENT + 10, ModelData.DEFAULT_CONTRAST,
			ModelData.DEFAULT_X, ModelData.DEFAULT_Y, ModelData.DEFAULT_Z);
	}

	// Two crossed streaks, each with a mirrored back, so they show from every side.
	private ModelData[] crossed(float halfWidth, float length, float leanX, float leanZ, float x, float y, float z)
	{
		ModelData[] parts = {
			piece(halfWidth, true, length, leanX, leanZ, x, y, z),
			piece(-halfWidth, true, length, leanX, leanZ, x, y, z),
			piece(halfWidth, false, length, leanX, leanZ, x, y, z),
			piece(-halfWidth, false, length, leanX, leanZ, x, y, z),
		};
		for (ModelData part : parts)
		{
			if (part == null)
			{
				return null;
			}
		}
		return parts;
	}

	// The quad as one flat streak with its bottom centre at (x, y, z), y being down;
	// a negative halfWidth mirrors it so its back face shows.
	private ModelData piece(float halfWidth, boolean acrossX, float length, float leanX, float leanZ, float x, float y, float z)
	{
		ModelData md = client.loadModelData(QUAD_MODEL);
		if (md == null || md.getVerticesCount() != 4)
		{
			return null;
		}
		md = md.cloneVertices().cloneColors();
		float[] vx = md.getVerticesX();
		float[] vy = md.getVerticesY();
		float[] vz = md.getVerticesZ();
		float[] across = {halfWidth, -halfWidth, -halfWidth, halfWidth};
		for (int i = 0; i < 4; i++)
		{
			boolean top = i < 2;
			vx[i] = x + (acrossX ? across[i] : 0) + (top ? leanX : 0);
			vy[i] = y - (top ? length : 0);
			vz[i] = z + (acrossX ? 0 : across[i]) + (top ? leanZ : 0);
		}
		md.recolor(QUAD_COLOUR, colour);
		return md;
	}
}

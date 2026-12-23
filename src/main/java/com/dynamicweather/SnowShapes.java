package com.dynamicweather;

import java.util.concurrent.ThreadLocalRandom;

// The snowflakes: flat six-pointed shapes of as few triangles as possible, for Batches.
class SnowShapes
{
	// Each shape is a set of parts, as shares of the flake's size. Points are given along an arm, then to its side,
	// and each part ends with how many times it's repeated around the flake.
	// A part of 4 numbers is a bar of two triangles: its start and end along the arm, and half its width.
	// A part of 7 numbers is one triangle: its corners, which all have to go round the same way for Batches.
	private static final float[][][] PARTS = {
		// Branched: a small arrowhead on each arm.
		{{-1, 1, 0.1f, 3}, {0.62f, -0.22f, 0.94f, 0, 0.62f, 0.22f, 6}},
		// Tipped: arms flaring out at the end.
		{{-1, 1, 0.08f, 3}, {0.62f, 0, 1, -0.24f, 1, 0.24f, 6}},
		// Centred: a solid star in the middle with thin arms.
		{{-1, 1, 0.1f, 3}, {0.6f, 0, -0.3f, 0.52f, -0.3f, -0.52f, 2}},
		// Feathered: a pair of branches angled outwards on each arm.
		{{-1, 1, 0.08f, 3}, {0.3f, 0, 0.5f, 0, 0.78f, 0.32f, 6}, {0.3f, 0, 0.78f, -0.32f, 0.5f, 0, 6}},
		// Simpler stand-ins for flakes some way off, with the same outline. Branched: plain arms a little wider.
		{{-1, 1, 0.13f, 3}},
		// Tipped: each arm one narrow wedge, widest at the end.
		{{0, 0, 1, -0.15f, 1, 0.15f, 6}},
		// Feathered: each pair of branches filled in as one triangle.
		{{-1, 1, 0.08f, 3}, {0.3f, 0, 0.8f, -0.32f, 0.8f, 0.32f, 6}},
		// For flakes far off, only a few pixels wide: a single triangle.
		{{0.9f, 0, -0.45f, 0.78f, -0.45f, -0.78f, 1}},
	};
	// The most common shape, and the percent of flakes it makes up; the others share the rest evenly.
	private static final int FEATHERED = 3;
	private static final int FEATHERED_SHARE = 40;
	// The stand-in for each shape some way off; centred is simple enough to stay as it is.
	static final int[] MIDDLE = {4, 5, 2, 6};
	static final int FAR = PARTS.length - 1;

	// Every shape as its triangles' corners, two numbers each.
	static final float[][] SHAPES = new float[PARTS.length][];

	static
	{
		for (int i = 0; i < PARTS.length; i++)
		{
			SHAPES[i] = build(PARTS[i]);
		}
	}

	static int random()
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		return r.nextInt(100) < FEATHERED_SHARE ? FEATHERED : r.nextInt(FEATHERED);
	}

	private static float[] build(float[][] parts)
	{
		int length = 0;
		for (float[] part : parts)
		{
			length += corners(part).length * repeats(part);
		}
		float[] shape = new float[length];
		int at = 0;
		for (float[] part : parts)
		{
			float[] corners = corners(part);
			int repeats = repeats(part);
			// Two repeats are half a turn apart, as for the triangles of a star; more are a sixth.
			double step = repeats == 2 ? Math.PI : Math.PI / 3;
			for (int n = 0; n < repeats; n++)
			{
				float cos = (float) Math.cos(step * n);
				float sin = (float) Math.sin(step * n);
				for (int i = 0; i < corners.length; i += 2)
				{
					shape[at++] = corners[i] * cos - corners[i + 1] * sin;
					shape[at++] = corners[i] * sin + corners[i + 1] * cos;
				}
			}
		}
		return shape;
	}

	private static int repeats(float[] part)
	{
		return (int) part[part.length - 1];
	}

	private static float[] corners(float[] p)
	{
		if (p.length == 7)
		{
			return new float[]{p[0], p[1], p[2], p[3], p[4], p[5]};
		}
		float start = p[0];
		float end = p[1];
		float side = p[2];
		return new float[]{start, side, start, -side, end, -side, start, side, end, -side, end, side};
	}
}

package com.dynamicweather;

import java.util.concurrent.ThreadLocalRandom;

// The flakes of ash: flat ragged scraps of a few triangles, for Batches.
class AshShapes
{
	// Each outline is the angle in degrees and the distance from the middle of every corner, as a share of the flake's size.
	// All of it can be seen from the first corner, which the triangles fan out from.
	private static final float[][] OUTLINES = {
		{0, 1, 70, 0.55f, 130, 0.9f, 215, 0.6f, 290, 0.85f},
		{0, 0.9f, 50, 0.8f, 150, 0.6f, 200, 1, 300, 0.5f},
		// Long and narrow
		{0, 1, 60, 0.4f, 165, 0.95f, 200, 0.8f, 290, 0.35f},
		// Simpler ones for flakes some way off, and a triangle for those far off.
		{0, 0.9f, 95, 0.65f, 180, 0.9f, 270, 0.6f},
		{0, 0.9f, 120, 0.9f, 240, 0.9f},
	};
	private static final int KINDS = 3;
	static final int[] MIDDLE = {3, 3, 3};
	static final int FAR = OUTLINES.length - 1;

	// Every shape as its triangles' corners, two numbers each.
	static final float[][] SHAPES = new float[OUTLINES.length][];

	static
	{
		for (int i = 0; i < OUTLINES.length; i++)
		{
			SHAPES[i] = build(OUTLINES[i]);
		}
	}

	static int random()
	{
		return ThreadLocalRandom.current().nextInt(KINDS);
	}

	private static float[] build(float[] outline)
	{
		int corners = outline.length / 2;
		float[] shape = new float[(corners - 2) * 6];
		int at = 0;
		for (int i = 1; i < corners - 1; i++)
		{
			for (int corner : new int[]{0, i, i + 1})
			{
				double angle = Math.toRadians(outline[corner * 2]);
				shape[at++] = (float) Math.cos(angle) * outline[corner * 2 + 1];
				shape[at++] = (float) Math.sin(angle) * outline[corner * 2 + 1];
			}
		}
		return shape;
	}
}

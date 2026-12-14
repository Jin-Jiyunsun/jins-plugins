package com.immersiveweather;

// The streaks and splashes, as triangles for Batches. Places are east, down and north of where a shape stands.
class RainShapes
{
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
	static final int SPLASH_FRAMES = SPLASH_OUT.length;
	// Two crossed strips of two triangles each.
	private static final int CROSSED = 4 * 9;

	// A falling streak, its top trailing by the given distances.
	static float[] streak(float length, float leanEast, float leanNorth)
	{
		float[] shape = new float[CROSSED];
		crossed(shape, 0, length, leanEast, leanNorth, 0, 0, 0);
		return shape;
	}

	// The frames of each splash shape: droplets thrown up and out from where a drop lands.
	// The wind's direction is in radians, counted from east to north.
	static float[][][] splashes(double wind)
	{
		float[][][] splashes = new float[SPLASHES.length][SPLASH_FRAMES][];
		for (int s = 0; s < splashes.length; s++)
		{
			float[][] droplets = SPLASHES[s];
			for (int f = 0; f < SPLASH_FRAMES; f++)
			{
				float[] shape = new float[droplets.length * CROSSED];
				for (int d = 0; d < droplets.length; d++)
				{
					double direction = wind + Math.toRadians(droplets[d][0]);
					float out = droplets[d][1] * SPLASH_OUT[f];
					crossed(shape, d * CROSSED, droplets[d][3] * SPLASH_LENGTH[f], 0, 0,
						(float) Math.cos(direction) * out, -droplets[d][2] * SPLASH_UP[f], (float) Math.sin(direction) * out);
				}
				splashes[s][f] = shape;
			}
		}
		return splashes;
	}

	// Two crossed upright strips, 2 wide, so they show from all around. Their bottom centre is at the given place.
	private static void crossed(float[] shape, int at, float length, float leanEast, float leanNorth, float east, float down, float north)
	{
		strip(shape, at, 1, 0, length, leanEast, leanNorth, east, down, north);
		strip(shape, at + CROSSED / 2, 0, 1, length, leanEast, leanNorth, east, down, north);
	}

	private static void strip(float[] shape, int at, float sideEast, float sideNorth, float length, float leanEast, float leanNorth,
		float east, float down, float north)
	{
		float top = down - length;
		float topEast = east + leanEast;
		float topNorth = north + leanNorth;
		float[] corners = {
			topEast + sideEast, top, topNorth + sideNorth,
			topEast - sideEast, top, topNorth - sideNorth,
			east - sideEast, down, north - sideNorth,
			topEast + sideEast, top, topNorth + sideNorth,
			east - sideEast, down, north - sideNorth,
			east + sideEast, down, north + sideNorth,
		};
		System.arraycopy(corners, 0, shape, at, corners.length);
	}
}

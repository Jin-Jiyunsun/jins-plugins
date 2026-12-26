package com.dynamicweather;

// The splashes, as where each one's droplets are as it spreads out, and the ring of a ripple.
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
	// No droplet gets further than this from where the drop landed.
	static final float SPLASH_REACH = 30;
	// How far droplets off a wall fall besides being thrown, and the furthest any of them gets.
	private static final float WALL_FALL = 14;
	static final float WALL_REACH = 45;

	// Fills in a flat ring, with two triangles of 6 numbers each for every side.
	static void ring(float[] ring, float reach, float width)
	{
		float inner = reach - width;
		int sides = ring.length / 12;
		float[] circle = Batches.circle(sides);
		for (int i = 0; i < sides; i++)
		{
			int next = (i + 1) % sides * 2;
			float cos = circle[i * 2];
			float sin = circle[i * 2 + 1];
			float nextCos = circle[next];
			float nextSin = circle[next + 1];
			int at = i * 12;
			corner(ring, at, cos, sin, reach);
			corner(ring, at + 2, nextCos, nextSin, reach);
			corner(ring, at + 4, nextCos, nextSin, inner);
			corner(ring, at + 6, cos, sin, reach);
			corner(ring, at + 8, nextCos, nextSin, inner);
			corner(ring, at + 10, cos, sin, inner);
		}
	}

	private static void corner(float[] ring, int at, float cos, float sin, float reach)
	{
		ring[at] = cos * reach;
		ring[at + 1] = sin * reach;
	}

	// The frames of each splash shape, as 4 numbers for each droplet: how far east, down and north its bottom is from
	// where the drop landed, and its length. The ones which follow the wind are built for wind blowing east.
	static float[][][] splashes()
	{
		float[][][] splashes = new float[SPLASHES.length][SPLASH_FRAMES][];
		for (int s = 0; s < splashes.length; s++)
		{
			float[][] droplets = SPLASHES[s];
			for (int f = 0; f < SPLASH_FRAMES; f++)
			{
				float[] frame = new float[droplets.length * 4];
				for (int d = 0; d < droplets.length; d++)
				{
					double direction = Math.toRadians(droplets[d][0]);
					float out = droplets[d][1] * SPLASH_OUT[f];
					frame[d * 4] = (float) Math.cos(direction) * out;
					frame[d * 4 + 1] = -droplets[d][2] * SPLASH_UP[f];
					frame[d * 4 + 2] = (float) Math.sin(direction) * out;
					frame[d * 4 + 3] = droplets[d][3] * SPLASH_LENGTH[f];
				}
				splashes[s][f] = frame;
			}
		}
		return splashes;
	}

	// The same shapes coming off a wall, where every droplet is thrown out and falls. There are 4 numbers for each: how far
	// along the wall, out from it and down it is, and its length.
	static float[][][] wallSplashes()
	{
		float[][][] splashes = new float[SPLASHES.length][SPLASH_FRAMES][];
		for (int s = 0; s < splashes.length; s++)
		{
			float[][] droplets = SPLASHES[s];
			for (int f = 0; f < SPLASH_FRAMES; f++)
			{
				float t = SPLASH_OUT[f];
				float[] frame = new float[droplets.length * 4];
				for (int d = 0; d < droplets.length; d++)
				{
					double direction = Math.toRadians(droplets[d][0]);
					// How far it gets each way over the whole splash, before falling.
					float along = (float) Math.cos(direction) * droplets[d][1] * 0.8f;
					float down = droplets[d][1] * (0.3f + 0.25f * (1 + (float) Math.sin(direction)));
					float out = droplets[d][2] / 2;
					int at = d * 4;
					frame[at] = along * t;
					frame[at + 1] = out * (1 + t);
					frame[at + 2] = down * t + WALL_FALL * t * t;
					frame[at + 3] = droplets[d][3] * SPLASH_LENGTH[f];
				}
				splashes[s][f] = frame;
			}
		}
		return splashes;
	}
}

package com.dynamicweather;

import java.util.Random;

// The splashes, as where each one's droplets are as it spreads out, and the ring of a ripple.
class RainShapes
{
	// The kind of splash which follows the wind; the others look alike from all around.
	static final int SIDEWAYS = 1;
	// Each kind of splash is a set of droplets: direction in degrees, and how far out and up it's thrown.
	private static final float[][][] SPLASHES = {
		// Crown: droplets thrown all round.
		{{0, 16, 9}, {90, 16, 9}, {180, 16, 9}, {270, 16, 9}},
		// Sideways: most of it thrown downwind.
		{{325, 18, 10}, {0, 20, 12}, {40, 14, 8}, {180, 7, 5}},
		// Plip: two little droplets.
		{{0, 9, 7}, {150, 7, 6}},
	};
	static final int SPLASH_KINDS = SPLASHES.length;
	// How many different splashes there are of each kind.
	static final int SPLASH_VERSIONS = 12;
	static final int SPLASH_FRAMES = 6;
	// No droplet gets further than this from where the drop landed.
	static final float SPLASH_REACH = 30;
	// How many different splashes there are on walls.
	private static final int WALL_SHAPES = 24;
	static final int WALL_FRAMES = 6;
	// The furthest any droplet off a wall gets.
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

	// The frames of each splash, as 5 numbers for each droplet: how far east, down and north its bottom is from where the
	// drop landed, its length and its width, or no width while it doesn't show. The kinds take turns. The ones which follow
	// the wind are built for wind blowing east. As on walls, every droplet goes its own way at its own time.
	static float[][][] splashes()
	{
		Random r = new Random(SPLASH_VERSIONS);
		float[][][] splashes = new float[SPLASH_KINDS * SPLASH_VERSIONS][SPLASH_FRAMES][];
		for (int s = 0; s < splashes.length; s++)
		{
			float[][] droplets = SPLASHES[s % SPLASH_KINDS];
			for (int f = 0; f < SPLASH_FRAMES; f++)
			{
				splashes[s][f] = new float[droplets.length * 5];
			}
			for (int d = 0; d < droplets.length; d++)
			{
				double direction = Math.toRadians(droplets[d][0] + (r.nextFloat() * 2 - 1) * 35);
				float out = droplets[d][1] * (0.55f + r.nextFloat() * 0.65f);
				float up = droplets[d][2] * (0.6f + r.nextFloat() * 0.7f);
				float size = 0.65f + r.nextFloat() * 0.5f;
				float start = d == 0 ? 0 : r.nextFloat() * 0.3f;
				float lasting = 0.55f + r.nextFloat() * 0.45f;
				for (int f = 0; f < SPLASH_FRAMES; f++)
				{
					float t = ((f + 0.5f) / SPLASH_FRAMES - start) / lasting;
					if (t < 0 || t > 1)
					{
						continue;
					}
					// Thrown up fast, then falling faster and faster, all the way back down.
					float thrown = t * (1.6f - 0.6f * t);
					float[] frame = splashes[s][f];
					frame[d * 5] = (float) Math.cos(direction) * out * thrown;
					frame[d * 5 + 1] = -up * 4 * t * (1 - t);
					frame[d * 5 + 2] = (float) Math.sin(direction) * out * thrown;
					frame[d * 5 + 3] = size * (6 - 2 * t);
					frame[d * 5 + 4] = size * (1 - 0.4f * t);
				}
			}
		}
		return splashes;
	}

	// The frames of each splash on a wall, as 5 numbers for each droplet: how far along the wall, out from it and down its
	// bottom is, its length and its width, or no width while it doesn't show. Every droplet goes its own way at its own
	// time, or together they'd look like a wave.
	static float[][][] wallSplashes()
	{
		Random r = new Random(WALL_SHAPES);
		float[][][] splashes = new float[WALL_SHAPES][WALL_FRAMES][];
		for (float[][] frames : splashes)
		{
			int count = 2 + r.nextInt(3);
			for (int f = 0; f < WALL_FRAMES; f++)
			{
				frames[f] = new float[count * 5];
			}
			for (int d = 0; d < count; d++)
			{
				float along = (r.nextFloat() * 2 - 1) * 17;
				float out = 3 + r.nextFloat() * 8;
				float down = 2 + r.nextFloat() * 8;
				float fall = 8 + r.nextFloat() * 18;
				float size = 0.6f + r.nextFloat() * 0.45f;
				float start = d == 0 ? 0 : r.nextFloat() * 0.3f;
				float lasting = 0.55f + r.nextFloat() * 0.45f;
				for (int f = 0; f < WALL_FRAMES; f++)
				{
					float t = ((f + 0.5f) / WALL_FRAMES - start) / lasting;
					if (t < 0 || t > 1)
					{
						continue;
					}
					float thrown = t * (1.6f - 0.6f * t);
					float[] frame = frames[f];
					frame[d * 5] = along * thrown;
					frame[d * 5 + 1] = 1 + out * thrown;
					frame[d * 5 + 2] = down * t + fall * t * t;
					frame[d * 5 + 3] = size * (6 - 2 * t);
					frame[d * 5 + 4] = size * (1 - 0.4f * t);
				}
			}
		}
		return splashes;
	}
}

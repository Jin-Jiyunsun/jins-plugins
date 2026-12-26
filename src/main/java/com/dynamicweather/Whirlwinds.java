package com.dynamicweather;

import net.runelite.api.Perspective;

// Places in the world where passing sand makes a loop on the spot. The world is cut into squares, and now and then each
// has a whirlwind somewhere in it for a while, on the shared clock.
class Whirlwinds
{
	// The size of the squares, in tiles.
	private static final int SQUARE = 18;
	// How far out they start to move sand, in tiles.
	private static final float SMALLEST = 7;
	private static final float LARGEST = 9;
	// The share of squares that have one at a time, and about how many seconds each lasts.
	static final float SHARE = 0.85f;
	static final float SECONDS = 40;
	// How wide a loop is from its middle, as a share of the reach, and how much that differs between specks.
	static final float LOOP = 0.14f;
	private static final float LOOP_VARIATION = 0.35f;
	// How high it's lifted halfway round, in local units.
	static final float LIFT = 180;
	// The share of its time a whirlwind takes to build up, and to die down.
	private static final float BUILD_UP = 0.2f;
	// Sand passing this near the middle, as a share of the reach, makes a full loop. Loops get smaller further out, until
	// it's only blown aside a little, and less and less so up to the edge.
	static final float CORE = 0.35f;
	private static final float CURLS = 0.4f;
	// Where on its way through sand starts to slow down, how much, and where it starts and ends its loop, from -1 where it
	// enters to 1 where it leaves. After that it drifts off with the wind and shrinks away, and from here on it's back where
	// it would have been. It never has to catch up, which would look far too fast.
	private static final float SLOWS = -0.3f;
	private static final float HELD = 0.9f;
	private static final float STARTS = -0.25f;
	private static final float ENDS = 0.68f;
	private static final float BACK = 0.78f;
	// Sand that makes less of a loop than this isn't slowed down, so it needn't shrink away all the way.
	private static final float SLIGHT = 0.12f;
	// The share of sand near the middle that loops. The rest blows on, or there'd be a hole behind the whirlwind.
	private static final float LOOPING = 0.55f;
	// How far around the loop from its nearest point specks join it at most, as an angle.
	private static final float JOINS = 1.3f;

	// Only the debug plugin changes these.
	float share = SHARE;
	float seconds = SECONDS;
	float loop = LOOP;
	float core = CORE;
	float lift = LIFT;
	float size = 1;

	// For each square in the scene: the middle and reach of its whirlwind in scene coordinates, and how strong it is, from
	// 0 for none to 1, or under 0 when it goes round the other way.
	private int west;
	private int south;
	private int wide;
	private float[] east = new float[0];
	private float[] north = new float[0];
	private float[] reach = new float[0];
	private float[] strength = new float[0];

	// Where the last sand was moved to, how far it was lifted and its size next to its own.
	float movedEast;
	float movedNorth;
	float lifted;
	float shown;

	// Works out the whirlwinds in the scene with the given corner, at a time in milliseconds.
	void ready(int baseX, int baseY, int tiles, long time)
	{
		west = Math.floorDiv(baseX, SQUARE) * SQUARE - baseX;
		south = Math.floorDiv(baseY, SQUARE) * SQUARE - baseY;
		wide = (tiles - Math.min(west, south)) / SQUARE + 1;
		if (east.length < wide * wide)
		{
			east = new float[wide * wide];
			north = new float[wide * wide];
			reach = new float[wide * wide];
			strength = new float[wide * wide];
		}
		for (int i = 0; i < wide; i++)
		{
			for (int j = 0; j < wide; j++)
			{
				int square = ((baseX + west) / SQUARE + i) * 4099 + (baseY + south) / SQUARE + j;
				place(i * wide + j, square, west + i * SQUARE, south + j * SQUARE, time);
			}
		}
	}

	private void place(int i, int square, int x, int y, long time)
	{
		double turn = time / 1000.0 / (seconds * (0.7f + 0.6f * Quick.random(square, 1))) + Quick.random(square, 2);
		int which = (int) Math.floor(turn);
		float in = (float) (turn - which);
		strength[i] = 0;
		if (Quick.random(square, which * 8 + 3) >= share)
		{
			return;
		}
		float r = Math.min(SQUARE / 2f, size * (SMALLEST + (LARGEST - SMALLEST) * Quick.random(square, which * 8 + 4)));
		// All of it stays inside its square, so sand only has to look at its own.
		east[i] = (x + r + (SQUARE - 2 * r) * Quick.random(square, which * 8 + 5)) * Perspective.LOCAL_TILE_SIZE;
		north[i] = (y + r + (SQUARE - 2 * r) * Quick.random(square, which * 8 + 6)) * Perspective.LOCAL_TILE_SIZE;
		reach[i] = r * Perspective.LOCAL_TILE_SIZE;
		strength[i] = Quick.ease(Math.min(in, 1 - in) / BUILD_UP) * (Quick.random(square, which * 8 + 7) < 0.5f ? -1 : 1);
	}

	// Carries sand at a place through the whirlwind it's in, if any, given the way the wind blows: near the middle it
	// drifts in and makes one loop, and further out it's only blown aside. It never jumps while it's shown. The variety, from 0 to 1, has to
	// stay the same for each speck.
	boolean carry(float x, float y, float windEast, float windNorth, float variety)
	{
		int i = Math.floorDiv((int) x - west * Perspective.LOCAL_TILE_SIZE, SQUARE * Perspective.LOCAL_TILE_SIZE);
		int j = Math.floorDiv((int) y - south * Perspective.LOCAL_TILE_SIZE, SQUARE * Perspective.LOCAL_TILE_SIZE);
		if (i < 0 || j < 0 || i >= wide || j >= wide || strength[i * wide + j] == 0)
		{
			return false;
		}
		int at = i * wide + j;
		float dx = x - east[at];
		float dy = y - north[at];
		float r = reach[at];
		if (dx * dx + dy * dy >= r * r)
		{
			return false;
		}
		float across = dy * windEast - dx * windNorth;
		float half = (float) Math.sqrt(r * r - across * across);
		// How far through it is, from -1 where it enters to 1 where it leaves.
		float through = Math.max(-1, Math.min(1, (dx * windEast + dy * windNorth) / half));
		float hold = Math.abs(strength[at]);
		float side = Math.abs(across) / r;
		// How much of a loop it makes, and how far it's drawn towards the middle.
		float curl = variety * 13.7f % 1 < LOOPING ? hold * Quick.ease((core + CURLS - side) / CURLS) : 0;
		shown = 1;
		if (curl > 0 && through > ENDS - 0.1f)
		{
			float away = through < BACK ? Quick.ease((through - ENDS + 0.1f) / 0.17f) : 1 - Quick.ease((through - BACK - 0.03f) / 0.2f);
			shown = 1 - away * Quick.ease(curl / SLIGHT);
		}
		if (through > BACK)
		{
			curl = 0;
		}
		float near = Quick.ease(1 - Math.abs(through));
		float drawn = hold * Quick.ease((1 - side) / (1 - core)) * (0.35f + 0.65f * curl) * near;
		float slowed = Math.max(0, (curl - SLIGHT) / (1 - SLIGHT));
		float along = half * (through - slowed * HELD * (0.3f * eased((through - SLOWS) / 0.3f) - 0.2f * eased((through - ENDS + 0.1f) / 0.2f)));
		// Their middle is the whirlwind's, and each speck joins and leaves its loop somewhere else along the near side. Loops
		// are smaller where the way through is shorter, or they'd be faster.
		float width = loop * half * curl * (1 + LOOP_VARIATION * (2 * variety - 1));
		float way = Math.signum(strength[at]);
		float joins = JOINS * (2 * (variety * 7.3f % 1) - 1);
		// At an even speed, but for the first and last quarter.
		float round = (through - STARTS) / (ENDS - STARTS);
		float angle = joins + 2 * Quick.PI * (eased(round * 4) - eased(round * 4 - 3)) / 3;
		float level = -Quick.sin(angle + Quick.PI / 2);
		along += width * (Quick.sin(angle) - (1 - near) * Quick.sin(joins));
		float beside = across * (1 - drawn) + way * width * (level + (1 - near) * Quick.sin(joins + Quick.PI / 2));
		movedEast = x + along * windEast - beside * windNorth - dx;
		movedNorth = y + along * windNorth + beside * windEast - dy;
		lifted = lift * curl * near * (1 + level) / 2;
		return true;
	}

	// How much Quick.ease adds up to by a time, carrying on at full speed after 1.
	private static float eased(float t)
	{
		return t <= 0 ? 0 : t >= 1 ? t - 0.5f : t * t * t * (1 - t / 2);
	}
}

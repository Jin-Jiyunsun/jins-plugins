package com.dynamicweather;

// Makes straight borders on the map uneven, always in the same way.
class Wander
{
	// The most a spot is moved by, in tiles.
	static final int MOST = 16;

	// How far north or south of its row a border runs at a spot: wide bends with smaller ones on them.
	static float along(int x, int y, int border)
	{
		float along = x + 9 * noise(y / 19f, 0, border);
		return 15 * noise(along / 47, 1, border) + 8 * noise(along / 19, 2, border) + 4 * noise(along / 8, 3, border);
	}

	// Smooth noise from -1 to 1, always the same for the same numbers.
	static float noise(float x, float y, int seed)
	{
		int wholeX = (int) Math.floor(x);
		int wholeY = (int) Math.floor(y);
		float inX = smooth(x - wholeX);
		float inY = smooth(y - wholeY);
		float south = value(wholeX, wholeY, seed) * (1 - inX) + value(wholeX + 1, wholeY, seed) * inX;
		float north = value(wholeX, wholeY + 1, seed) * (1 - inX) + value(wholeX + 1, wholeY + 1, seed) * inX;
		return south * (1 - inY) + north * inY;
	}

	private static float smooth(float t)
	{
		return t * t * (3 - 2 * t);
	}

	private static float value(int x, int y, int seed)
	{
		int hash = x * 374761393 + y * 668265263 + seed * 974634777;
		hash = (hash ^ hash >>> 13) * 1274126177;
		return ((hash ^ hash >>> 16) & 0xFFFF) / 32767.5f - 1;
	}

	// How far east, or else north, of itself a spot is looked up, to bend whatever border runs there. The size is a share of the usual.
	static int shift(int x, int y, boolean east, float size)
	{
		int seed = east ? 11 : 21;
		return Math.round(size * (10 * noise(x / 47f, y / 47f, seed) + 4 * noise(x / 21f, y / 21f, seed + 1) + 1.5f * noise(x / 9f, y / 9f, seed + 2)));
	}
}

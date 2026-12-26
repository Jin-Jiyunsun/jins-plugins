package com.dynamicweather;

// Sums needed several times for every speck or drop, quicker than Java's own and close enough.
class Quick
{
	static final float PI = (float) Math.PI;
	// One turn in even steps; the number of them is a power of two.
	private static final float[] SINES = new float[1024];

	static
	{
		for (int i = 0; i < SINES.length; i++)
		{
			SINES[i] = (float) Math.sin(2 * Math.PI * i / SINES.length);
		}
	}

	static float sin(float angle)
	{
		float step = angle * (SINES.length / (2 * PI));
		int i = (int) Math.floor(step);
		float from = SINES[i & SINES.length - 1];
		return from + (SINES[i + 1 & SINES.length - 1] - from) * (step - i);
	}

	// From 0 to 1, starting and ending gently.
	static float ease(float t)
	{
		return t <= 0 ? 0 : t >= 1 ? 1 : t * t * (3 - 2 * t);
	}

	// A number from 0 to 1 which is always the same for the same two.
	static float random(int a, int b)
	{
		int h = a * 374761393 + b * 668265263;
		h = (h ^ h >>> 13) * 1274126177;
		return ((h ^ h >>> 16) & 0xFFFF) / 65536f;
	}
}

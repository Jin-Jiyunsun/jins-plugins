package com.dynamicweather;

import net.runelite.api.Perspective;

// Small whirlwinds with sand of their own, spinning whatever the wind does and wandering a little around their spot. They
// form out of loose sand now and then, and scatter again after a while.
// Everything about them comes from their square of the world and the shared clock, so there's nothing to keep track of.
class DustDevils
{
	// The size of the squares of the world that can have one, in tiles.
	private static final int SQUARE = 20;
	// About every how many seconds a square may get one, the share of times it does, and about how many seconds it lasts.
	static final float SECONDS = 60;
	static final float SHARE = 0.5f;
	static final float LIFE = 30;
	// How many seconds they take to form and to scatter, and from how far around sand is drawn in, in tiles.
	static final float FORM = 3.5f;
	static final float SCATTER = 7;
	static final float SPREAD = 3.5f;
	// The most specks in one, how far out it reaches at the top and how high, in tiles.
	static final int SPECKS = 450;
	static final float WIDTH = 1.2f;
	static final float HEIGHT = 3;
	// Turns a second, and how many seconds specks take to rise to the top.
	static final float SPIN = 0.7f;
	static final float RISE = 5;
	// How far they wander from their spot, in tiles, and about how many seconds a round of it takes.
	static final float WANDER = 1.5f;
	static final float WANDER_SECONDS = 20;
	// How wide they are at the bottom, next to the top.
	private static final float FOOT = 0.45f;
	// How fast loose sand goes round, next to the column.
	private static final float LOOSE_SPIN = 0.2f;
	// How far the wind takes it as it scatters, in tiles.
	private static final float BLOWN = 3;
	// Over how many tiles they fade towards the edge of the sand.
	private static final float EDGE = 8;

	// Only the debug plugin changes these.
	float share = SHARE;
	float seconds = SECONDS;
	float life = LIFE;
	float form = FORM;
	float scatter = SCATTER;
	float spread = SPREAD;
	int specks = SPECKS;
	float width = WIDTH;
	float height = HEIGHT;
	float spin = SPIN;
	float rise = RISE;
	float wander = WANDER;
	float wanderSeconds = WANDER_SECONDS;

	// Something that draws a speck at a place in the scene, this far above the ground, with a size next to the usual.
	interface Drawer
	{
		void draw(float east, float north, float up, float size);
	}

	// Whether there's land at a place in the scene.
	interface Land
	{
		boolean at(float east, float north);
	}

	// Draws the ones around a place in the scene with the given corner, at a time in milliseconds. The amount is how much
	// of their sand they have, from 0 to 1.
	void draw(int baseX, int baseY, float middleEast, float middleNorth, float tiles, float amount, float windEast, float windNorth, long time, Land land, Drawer drawer)
	{
		int reach = (int) Math.ceil(tiles);
		int x = baseX + ((int) middleEast >> Perspective.LOCAL_COORD_BITS);
		int y = baseY + ((int) middleNorth >> Perspective.LOCAL_COORD_BITS);
		for (int i = Math.floorDiv(x - reach, SQUARE); i <= Math.floorDiv(x + reach, SQUARE); i++)
		{
			for (int j = Math.floorDiv(y - reach, SQUARE); j <= Math.floorDiv(y + reach, SQUARE); j++)
			{
				int square = i * 4099 + j;
				float every = seconds * (0.7f + 0.6f * Quick.random(square, 11));
				double turn = time / 1000.0 / every + Quick.random(square, 12);
				int which = (int) Math.floor(turn);
				if (Quick.random(square, which * 8 + 13) >= share)
				{
					continue;
				}
				// Somewhere within its turn, so there's no telling when one comes or goes.
				float lasts = Math.min(every, Math.max(form + scatter, life * (0.5f + Quick.random(square, which * 8 + 17))));
				float age = (float) (turn - which) * every - (every - lasts) * Quick.random(square, which * 8 + 18);
				if (age <= 0 || age >= lasts)
				{
					continue;
				}
				float spotEast = (i * SQUARE - baseX) + SQUARE * Quick.random(square, which * 8 + 14);
				float spotNorth = (j * SQUARE - baseY) + SQUARE * Quick.random(square, which * 8 + 15);
				if (!isDry(spotEast, spotNorth, land))
				{
					continue;
				}
				float east = wandered(spotEast, time, 1, square);
				float north = wandered(spotNorth, time, 1.37f, square + 1);
				float away = (float) Math.hypot(east - middleEast, north - middleNorth) / Perspective.LOCAL_TILE_SIZE;
				float strength = Quick.ease((tiles - away) / EDGE) * amount;
				if (strength > 0)
				{
					float gone = Math.max(0, (age - lasts + scatter) / scatter);
					float blown = gone * gone * BLOWN * Perspective.LOCAL_TILE_SIZE;
					drawOne(square * 31 + which, east, north, blown * windEast, blown * windNorth, strength, 0.75f + 0.5f * Quick.random(square, which * 8 + 16), age, gone, drawer);
				}
			}
		}
	}

	// Whether there's land all around a spot, given in tiles, as far as a dust devil there wanders and reaches.
	private boolean isDry(float east, float north, Land land)
	{
		float reach = wander * 1.5f + width + 0.5f;
		for (int i = 0; i <= 8; i++)
		{
			float out = i == 8 ? 0 : reach;
			float angle = i * Quick.PI / 4;
			if (!land.at((east + out * Quick.sin(angle + Quick.PI / 2)) * Perspective.LOCAL_TILE_SIZE, (north + out * Quick.sin(angle)) * Perspective.LOCAL_TILE_SIZE))
			{
				return false;
			}
		}
		return true;
	}

	// Where it is along one side, in local units, given its spot in tiles.
	private float wandered(float spot, long time, float pace, int seed)
	{
		double round = time / 1000.0 * pace / wanderSeconds + Quick.random(seed, 17);
		return (spot + wander * Quick.sin((float) (round - Math.floor(round)) * 2 * Quick.PI)) * Perspective.LOCAL_TILE_SIZE;
	}

	// Its age is in seconds, and gone is how far it has scattered, from 0 to 1.
	private void drawOne(int seed, float east, float north, float blownEast, float blownNorth, float strength, float size, float age, float gone, Drawer drawer)
	{
		float count = specks * size * strength;
		float direction = Quick.random(seed, 0) < 0.5f ? -1 : 1;
		float formed = Quick.ease(age / form);
		float scattered = Quick.ease(gone);
		// Loose sand goes round slowly: this is how many seconds' worth of the column's spin there has been.
		float spun = LOOSE_SPIN * age + (1 - LOOSE_SPIN) * (form * eased(age / form) + Math.max(0, age - form) - scatter * eased(gone));
		float lean = age * 0.23f * 2 * Quick.PI;
		for (int i = 1; i < count; i++)
		{
			float r = Quick.random(seed, i);
			float other = Quick.random(seed, -i);
			float risen = age / (rise * (0.8f + 0.4f * other)) + r;
			float through = risen - (float) Math.floor(risen);
			// Wider and slower further up, and more sand near the ground. It rises as it forms and sinks as it scatters.
			float column = through * (0.5f + 0.5f * through);
			float up = column * formed * (1 - 0.6f * scattered);
			float angle = direction * 2 * Quick.PI * (spun * spin * (0.8f + 0.4f * r) + other);
			float held = width * size * (FOOT + (1 - FOOT) * column) * (0.75f + 0.5f * r);
			float loose = spread * (0.4f + 0.6f * other);
			float out = (held + (loose - held) * (1 - formed) + loose * scattered) * Perspective.LOCAL_TILE_SIZE;
			// The top sways a little.
			float sway = 0.5f * up * Perspective.LOCAL_TILE_SIZE;
			float turned = lean + column * 2;
			// Specks come in at the bottom of the column and leave at its top little by little. All of them do as it forms and
			// scatters, and the last ones where there's less sand.
			float shown = Quick.ease(Math.min(column, 1 - column) * 8) * Quick.ease((count - i) / (1 + specks * 0.05f)) * Quick.ease(age / form * 2.5f) * (1 - scattered);
			drawer.draw(east + blownEast * (0.5f + r) + out * Quick.sin(angle + Quick.PI / 2) + sway * Quick.sin(turned),
				north + blownNorth * (0.5f + r) + out * Quick.sin(angle) + sway * Quick.sin(turned + Quick.PI / 2),
				up * height * size * Perspective.LOCAL_TILE_SIZE, (0.6f + 0.8f * other) * shown);
		}
	}

	// How much Quick.ease adds up to by a time, from 0 to half by 1.
	private static float eased(float t)
	{
		t = Math.max(0, Math.min(1, t));
		return t * t * t * (1 - t / 2);
	}
}

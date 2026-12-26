package com.dynamicweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.coords.LocalPoint;

// Glowing specks rising off lava near the player in any weather, and more of them in heavy ash. They sway, blow along with the wind and burn out.
class Embers
{
	static final Color COLOUR = new Color(0xFF7A1E);
	static final Color HOT_COLOUR = new Color(0xFFC04A);
	// How many tiles from the player they rise.
	static final float RADIUS = 30;
	// How many there are for each tile of lava that near as usual, and at most.
	static final float PER_TILE = 0.22f;
	static final int MOST = 150;
	// How many times as many there are in the heaviest ash.
	static final float STRONGEST = 1.6f;
	// How long they last on average, in seconds, and how fast they rise and blow along, in tiles a second.
	static final float SECONDS = 3.5f;
	static final float RISE = 0.9f;
	static final float WIND = 0.5f;
	// How much gusts add to that.
	static final float GUST = 1;
	static final float SWAY = 18;
	static final float SIZE = 4.2f;
	// How much their size flickers either way, as a share of it, and how many times a second.
	static final float FLICKER = 0.08f;
	static final float FLICKERS = 2.7f;
	// How they shrink as they rise: 1 is steadily all the way up, less is mostly near the top and more is mostly low down.
	static final float SHRINK = 1;
	// From this far off they're drawn with fewer sides.
	private static final float SIMPLER_DISTANCE = 1000;
	private static final int MOST_TRIES = 20;

	// Only the debug plugin changes these.
	Color colour = COLOUR;
	Color hotColour = HOT_COLOUR;
	float radius = RADIUS;
	float perTile = PER_TILE;
	int most = MOST;
	float seconds = SECONDS;
	float rise = RISE;
	float wind = WIND;
	float gust = GUST;
	float sway = SWAY;
	float size = SIZE;
	float flicker = FLICKER;
	float flickers = FLICKERS;
	float shrink = SHRINK;
	int drawn;

	// Hot ones are drawn from the first of the two and the rest from the other.
	private final DayNight models;
	private final List<Ember> embers = new ArrayList<>();
	// The lava tiles near the player, packed as x << 8 | y, and the ground and spot they were found for.
	private int[] lava = new int[0];
	private int lavaCount;
	private Terrain lavaIn;
	private LocalPoint lavaNear;

	private static class Ember
	{
		private float east;
		private float down;
		private float north;
		private float age;
		private float life;
		private float pace;
		private float size;
		private float phase;
		private boolean hot;
	}

	@Inject
	Embers(Client client)
	{
		models = new DayNight(client);
	}

	void build()
	{
		models.build(HdColour.even(hotColour), HdColour.even(colour));
	}

	// Moves and draws them. The strength is 0 for none, 1 as usual and more in heavy ash.
	void update(View view, float strength, Gusts gusts)
	{
		models.begin(view);
		drawn = 0;
		if (strength > 0)
		{
			findLava(view);
			ThreadLocalRandom r = ThreadLocalRandom.current();
			int target = Math.min(most, Math.round(lavaCount * perTile * Math.min(STRONGEST, strength)));
			// Lava that just came into view already has embers at every height over it.
			boolean many = target - embers.size() > 20;
			while (embers.size() < target)
			{
				Ember ember = light(view, r);
				if (ember == null)
				{
					break;
				}
				ember.age = many ? r.nextFloat() * ember.life : 0;
				ember.down -= ember.age * ember.pace * rise * Perspective.LOCAL_TILE_SIZE;
				embers.add(ember);
			}
		}
		Gusts.Front front = gusts.front(Falling.windDegrees, view.wv.getBaseX(), view.wv.getBaseY());
		float reach = (radius + 4) * Perspective.LOCAL_TILE_SIZE;
		Iterator<Ember> it = embers.iterator();
		while (it.hasNext())
		{
			Ember ember = it.next();
			ember.age += view.dt;
			float dx = ember.east - view.centre.getX();
			float dy = ember.north - view.centre.getY();
			if (ember.age >= ember.life || dx * dx + dy * dy > reach * reach)
			{
				it.remove();
				continue;
			}
			float blown = Math.max(0, wind + gust * front.force(front.timeAt(ember.east, ember.north))) * Perspective.LOCAL_TILE_SIZE * view.dt;
			// The higher, the more it's out in the wind.
			blown *= Math.min(1, 0.3f + ember.age);
			ember.east += front.east * blown;
			ember.north += front.north * blown;
			ember.down -= rise * ember.pace * Perspective.LOCAL_TILE_SIZE * view.dt;
			draw(ember, view);
		}
		models.end();
	}

	private void draw(Ember ember, View view)
	{
		float swing = sway * Math.min(1, ember.age);
		float east = ember.east + swing * Quick.sin(ember.phase + ember.age * 2.1f);
		float north = ember.north + swing * Quick.sin(ember.phase * 1.7f + ember.age * 1.6f);
		float distance = view.distance(east, ember.down, north, 2 * size);
		if (distance < 0)
		{
			return;
		}
		// Flares up, then shrinks all the way up until it has burnt out.
		float shown = Quick.ease(ember.age * 4) * (float) Math.pow(1 - ember.age / ember.life, shrink);
		shown *= 1 - flicker + flicker * Quick.sin(ember.phase + ember.age * flickers * 6.28f);
		float r = size * ember.size * shown;
		if (shown > 0.05f)
		{
			// The hot ones cool down halfway.
			models.of(!ember.hot || ember.age > ember.life / 2).addBall(east, ember.down, north, r, distance < SIMPLER_DISTANCE ? 6 : 4);
			drawn++;
		}
	}

	// One over a random spot of lava, or null if none was found.
	private Ember light(View view, ThreadLocalRandom r)
	{
		Ember ember = new Ember();
		int tries = 0;
		// Tiles at the edge are only partly lava.
		do
		{
			if (tries++ == MOST_TRIES)
			{
				return null;
			}
			int tile = lava[r.nextInt(lavaCount)];
			ember.east = ((tile >> 8) + r.nextFloat()) * Perspective.LOCAL_TILE_SIZE;
			ember.north = ((tile & 0xFF) + r.nextFloat()) * Perspective.LOCAL_TILE_SIZE;
		}
		while (!view.terrain.isLavaAt((int) ember.east, (int) ember.north));
		ember.down = view.terrain.height((int) ember.east, (int) ember.north);
		ember.life = seconds * (0.6f + 0.8f * r.nextFloat());
		ember.pace = 0.7f + 0.6f * r.nextFloat();
		ember.size = 0.7f + 0.6f * r.nextFloat();
		ember.phase = r.nextFloat() * 6.28f;
		ember.hot = r.nextInt(3) == 0;
		return ember;
	}

	private void findLava(View view)
	{
		if (lavaIn == view.terrain && view.centre.equals(lavaNear))
		{
			return;
		}
		lavaIn = view.terrain;
		lavaNear = view.centre;
		int[] all = view.terrain.lavaTiles();
		if (lava.length < all.length)
		{
			lava = new int[all.length];
		}
		lavaCount = 0;
		for (int tile : all)
		{
			int dx = (tile >> 8) - view.centre.getSceneX();
			int dy = (tile & 0xFF) - view.centre.getSceneY();
			if (dx * dx + dy * dy <= radius * radius)
			{
				lava[lavaCount++] = tile;
			}
		}
	}

	void shift(int east, int north)
	{
		for (Ember ember : embers)
		{
			ember.east += east;
			ember.north += north;
		}
	}

	void forget()
	{
		embers.clear();
	}

	// Takes the objects out of a scene that's being loaded.
	void leaveScene()
	{
		drawn = 0;
		lavaIn = null;
		models.clear();
	}

	void discard()
	{
		forget();
		leaveScene();
		models.discard();
	}

	int count()
	{
		return embers.size();
	}

	int objects()
	{
		return models.objects();
	}

	int faces()
	{
		return models.faces();
	}
}

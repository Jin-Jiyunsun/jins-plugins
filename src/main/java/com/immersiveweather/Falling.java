package com.immersiveweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;

// Drops falling around the player, and what they leave on the ground.
// Rain and snow differ in how they look, move and land.
abstract class Falling
{
	// Where the wind blows to, counted from east to north: two tiles east for each tile north.
	static final float WIND_DEGREES = 26.565f;
	// How many tiles from the player rain lands.
	static final float RADIUS = 72;
	// Counts in the weather types are for an area this many tiles from the player; wider areas get more, as dense.
	private static final float COUNT_RADIUS = 20;
	// Weather is at its full density out to this share of the radius, then thins out to nothing at the edge.
	// Past 1.42 the whole square is at full density, with no fade.
	static final float FADE_START = 0;
	// How steeply it thins out: 1 is an even ease, higher drops off sooner and leaves a long thin tail.
	static final float FADE_POWER = 3;
	// Splashes, ripples and resting flakes are only left within this many tiles of the player.
	static final float LANDED_TILES = 20;
	// How many spots a drop tries before taking one where the weather is thin, and the grid the area is measured on.
	private static final int PICK_TRIES = 100;
	private static final int SHARE_STEPS = 64;
	// The density at evenly spaced squared distances from the player, out to the radius.
	private static final int DENSITY_STEPS = 1024;
	private static final float[] densities = new float[DENSITY_STEPS + 1];
	// How much of the square the fade leaves, for the fade it was measured for.
	private static float share = 1;
	private static float shareStart = Float.NaN;
	private static float sharePower = Float.NaN;
	// Only the debug plugin changes these.
	static float windDegrees = WIND_DEGREES;
	static float fadeStart = FADE_START;
	static float fadePower = FADE_POWER;
	static float landedTiles = LANDED_TILES;
	float radius = RADIUS;
	int startHeight;
	// Drops drawn this frame, for the debug plugin.
	int drawn;

	private static final int MAX_ANGLE = 60;
	// While you're indoors a drop looks this many times for an open spot.
	private static final int PLACE_TRIES = 5;
	// Adding more drops than this in one frame spreads them through the air instead of starting them at the top.
	private static final int BURST = 50;

	private final Client client;

	private Batches batches;
	private final List<Landed> landed = new ArrayList<>();
	// In tiles per second, for the drops being drawn.
	float speed;

	Falling(Client client, int startHeight)
	{
		this.client = client;
		this.startHeight = startHeight;
	}

	// One sky's drops.
	@RequiredArgsConstructor
	static class Layer
	{
		private final Sky sky;
		private final List<Drop> drops = new ArrayList<>();
		// How many of them are on their last fall.
		private int last;

		boolean isEmpty()
		{
			return drops.isEmpty();
		}

		void clear()
		{
			drops.clear();
			last = 0;
		}

		int count()
		{
			return drops.size();
		}
	}

	// Readies a drop which was just given a new place to fall.
	abstract void dress(Drop drop);

	// Draws a drop, given how many screen pixels one local unit spans where it is.
	abstract void draw(Drop drop, float pixels, Batches batches);

	// What a drop reaching open ground leaves behind, or null.
	abstract Landed land(Drop drop);

	// How long something landed lasts, in seconds.
	abstract float lifetime(Landed l);

	abstract void draw(Landed l, float pixels, Batches batches);

	// Readies the models in the given colour, replacing any in another.
	void build(Color colour, Consumer<Model[]> onBuild)
	{
		if (batches != null && batches.isFor(colour))
		{
			return;
		}
		if (batches != null)
		{
			batches.clear();
		}
		batches = new Batches(client, colour, onBuild);
	}

	// Starts a frame, with what's on the ground.
	void begin(View view)
	{
		batches.begin(view);
		drawn = 0;
		updateLanded(view);
	}

	void end()
	{
		batches.end();
	}

	// Moves and draws one sky's drops. The target is how many there should be, speed is in tiles per second,
	// and the angle, in degrees from vertical, is for drops starting now.
	void update(View view, Layer layer, int target, float speed, float angle)
	{
		this.speed = speed;
		angle = Math.min(MAX_ANGLE, angle);
		matchDropCount(view, layer, forArea(target, radius), angle);

		Iterator<Drop> it = layer.drops.iterator();
		while (it.hasNext())
		{
			Drop drop = it.next();
			drop.height -= speed * drop.pace * Perspective.LOCAL_TILE_SIZE * view.dt;
			if (drop.height <= drop.stopHeight)
			{
				Landed l = drop.stopHeight == 0 && !drop.absent && nearPlayer(view, drop)
					&& density(view, drop.landEast, drop.landNorth, radius) > drop.keep * drop.placed ? land(drop) : null;
				if (l != null)
				{
					landed.add(l);
				}
				if (drop.last)
				{
					it.remove();
					layer.last--;
					continue;
				}
				// Carries on from how far past the ground it got, so drops landing in the same frame stay apart.
				place(drop, view, layer, startHeight + drop.height - drop.stopHeight, angle);
			}
			keepNear(drop, view, layer);
			if (drop.absent)
			{
				continue;
			}
			move(drop);
			if (density(view, drop.east, drop.north, radius) <= drop.keep * drop.placed)
			{
				continue;
			}
			float distance = view.distance(drop.east, drop.down, drop.north);
			if (distance >= 0)
			{
				draw(drop, view.scale / distance, batches);
				drawn++;
			}
		}
	}

	private static void move(Drop drop)
	{
		drop.east = drop.landEast - drop.driftEast * drop.height;
		drop.north = drop.landNorth - drop.driftNorth * drop.height;
		drop.down = drop.ground - drop.height;
	}

	// Ends drops already over a roof; they're placed again next frame, and leave nothing behind.
	void leaveRoofs(Layer layer)
	{
		for (Drop drop : layer.drops)
		{
			if (drop.stopHeight > 0)
			{
				// Scattered, as a whole roof's worth would otherwise fall together from now on.
				drop.height = drop.stopHeight - ThreadLocalRandom.current().nextInt(startHeight);
			}
		}
	}

	// Takes the objects out of a scene that's being loaded; everything is put back on the next frame drawn.
	void leaveScene()
	{
		if (batches != null)
		{
			batches.clear();
		}
	}

	// Moves what's landed by the given local units, as the scene's corner moved the other way.
	void shift(int east, int north)
	{
		for (Landed l : landed)
		{
			l.east += east;
			l.north += north;
		}
	}

	// The same for one sky's drops. Where they are now is worked out from where they land.
	static void shift(Layer layer, int east, int north)
	{
		for (Drop drop : layer.drops)
		{
			drop.landEast += east;
			drop.landNorth += north;
		}
	}

	// Takes it all out of the scene and forgets what's landed, keeping the models to use again.
	void clear()
	{
		landed.clear();
		leaveScene();
	}

	// The same, letting go of the models.
	void discard()
	{
		clear();
		batches = null;
	}

	private void updateLanded(View view)
	{
		// In one pass, as the ones that are done are usually at the front.
		landed.removeIf(l ->
		{
			l.age += view.dt;
			return l.age >= lifetime(l);
		});
		for (Landed l : landed)
		{
			float distance = view.distance(l.east, l.down, l.north);
			if (distance >= 0)
			{
				draw(l, view.scale / distance, batches);
			}
		}
	}

	// Whether a drop lands close enough to the player to leave a splash or resting flake.
	private static boolean nearPlayer(View view, Drop drop)
	{
		float dx = drop.landEast - view.centre.getX();
		float dy = drop.landNorth - view.centre.getY();
		float reach = landedTiles * Perspective.LOCAL_TILE_SIZE;
		return dx * dx + dy * dy <= reach * reach;
	}

	// A count given for the usual area, for a square this many tiles from the player at full density.
	static int forSquare(int count, float radius)
	{
		float scale = radius / COUNT_RADIUS;
		return Math.round(count * scale * scale);
	}

	// The same for an area this many tiles from the player that thins out with the fade.
	static int forArea(int count, float radius)
	{
		return Math.round(forSquare(count, radius) * areaShare());
	}

	// How much of the square around the player the fade leaves, from 0 to 1.
	private static float areaShare()
	{
		measureFade();
		return share;
	}

	// Works out the fade's table and share again when the fade has changed.
	private static void measureFade()
	{
		if (shareStart == fadeStart && sharePower == fadePower)
		{
			return;
		}
		shareStart = fadeStart;
		sharePower = fadePower;
		for (int i = 0; i <= DENSITY_STEPS; i++)
		{
			densities[i] = densityAt((float) Math.sqrt(i / (float) DENSITY_STEPS));
		}
		float sum = 0;
		for (int i = 0; i < SHARE_STEPS; i++)
		{
			for (int j = 0; j < SHARE_STEPS; j++)
			{
				float x = (i + 0.5f) / SHARE_STEPS * 2 - 1;
				float y = (j + 0.5f) / SHARE_STEPS * 2 - 1;
				sum += densityAt((float) Math.sqrt(x * x + y * y));
			}
		}
		share = sum / (SHARE_STEPS * SHARE_STEPS);
	}

	// How dense the weather is at a place, from 1 near the player down to 0 at the given radius in tiles.
	// Looked up by the squared distance, as this is done for every drop every frame.
	static float density(View view, float east, float north, float radius)
	{
		measureFade();
		float dx = east - view.centre.getX();
		float dy = north - view.centre.getY();
		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		float at = (dx * dx + dy * dy) / (reach * reach) * DENSITY_STEPS;
		if (at >= DENSITY_STEPS)
		{
			// Past the radius, only in the square's corners with no fade.
			return at <= fadeStart * fadeStart * DENSITY_STEPS ? 1 : 0;
		}
		int i = (int) at;
		float part = at - i;
		return densities[i] + (densities[i + 1] - densities[i]) * part;
	}

	// The same, given how far out the place is as a share of the radius.
	private static float densityAt(float out)
	{
		if (out <= fadeStart)
		{
			return 1;
		}
		if (out >= 1)
		{
			return 0;
		}
		float t = (1 - out) / (1 - fadeStart);
		float smooth = t * t * (3 - 2 * t);
		return fadePower == 1 ? smooth : (float) Math.pow(smooth, fadePower);
	}

	// Rain drops all take the same time to fall, so any that bunch up stay bunched up.
	// Drops are therefore let go at random, and new ones start at random heights.
	private void matchDropCount(View view, Layer layer, int target, float angle)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		List<Drop> drops = layer.drops;
		while (drops.size() - layer.last > target)
		{
			Drop drop = drops.get(r.nextInt(drops.size()));
			if (!drop.last)
			{
				drop.last = true;
				layer.last++;
			}
		}
		// A few new drops start out of sight above the others; a lot at once fill the air right away.
		int above = target - (drops.size() - layer.last) > BURST ? 0 : startHeight;
		while (drops.size() - layer.last < target)
		{
			Drop drop = new Drop();
			place(drop, view, layer, above + r.nextInt(startHeight), angle);
			drops.add(drop);
		}
	}

	// Moves a drop the player has left behind to the other side of them, still at the same height.
	// Snow falls so slowly that a boat would otherwise sail out of it.
	private void keepNear(Drop drop, View view, Layer layer)
	{
		int reach = Math.round(radius * Perspective.LOCAL_TILE_SIZE);
		int dx = Math.round(drop.landEast) - view.centre.getX();
		int dy = Math.round(drop.landNorth) - view.centre.getY();
		if (Math.max(Math.abs(dx), Math.abs(dy)) <= reach + Perspective.LOCAL_TILE_SIZE)
		{
			return;
		}
		int x = view.centre.getX() + Math.floorMod(dx + reach, 2 * reach) - reach;
		int y = view.centre.getY() + Math.floorMod(dy + reach, 2 * reach) - reach;
		int ground = view.terrain.height(x, y);
		setSpot(drop, view, layer, x, y, ground, view.terrain.roofHeight(x, y, ground));
	}

	private static void setSpot(Drop drop, View view, Layer layer, int x, int y, int ground, int stop)
	{
		int sceneX = x >> Perspective.LOCAL_COORD_BITS;
		int sceneY = y >> Perspective.LOCAL_COORD_BITS;
		drop.absent = !layer.sky.covers(view.climate.at(sceneX, sceneY));
		drop.onWater = view.climate.isWaterAt(sceneX, sceneY);
		drop.ground = ground;
		drop.landEast = x;
		drop.landNorth = y;
		drop.stopHeight = stop;
	}

	// The angle is in degrees from vertical.
	private void place(Drop drop, View view, Layer layer, float height, float angle)
	{
		pickSpot(drop, view, layer);
		drop.height = height;
		// Kept for the whole fall, so a streak always points the way it moves.
		double drift = Math.tan(Math.toRadians(angle));
		double wind = Math.toRadians(windDegrees);
		drop.driftEast = (float) (drift * Math.cos(wind));
		drop.driftNorth = (float) (drift * Math.sin(wind));
		dress(drop);
	}

	// Gives every drop a new spot around the player, still at its height, after a jump such as a teleport.
	// Otherwise they'd stay thickest around where the player was, until each one lands.
	void scatter(View view, Layer layer)
	{
		for (Drop drop : layer.drops)
		{
			pickSpot(drop, view, layer);
		}
	}

	// Forgets what's landed, as it was left where the player was.
	void forgetLanded()
	{
		landed.clear();
	}

	// Picks where a drop lands, as often as the weather is dense there.
	private void pickSpot(Drop drop, View view, Layer layer)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		int reach = Math.round(radius * Perspective.LOCAL_TILE_SIZE);
		int x;
		int y;
		int ground;
		int stop;
		float density;
		int tries = 0;
		do
		{
			// Spots are kept as often as the weather is dense there, so it thins out towards the edge.
			int picks = 0;
			do
			{
				x = view.centre.getX() + r.nextInt(-reach, reach + 1);
				y = view.centre.getY() + r.nextInt(-reach, reach + 1);
				density = density(view, x, y, radius);
			}
			while (r.nextFloat() >= density && ++picks < PICK_TRIES);
			ground = view.terrain.height(x, y);
			stop = view.terrain.roofHeight(x, y, ground);
		}
		while (view.indoors && stop > 0 && ++tries < PLACE_TRIES);
		// Picked from the whole area around the player, so a sky over part of it is as dense as one over all of it.
		setSpot(drop, view, layer, x, y, ground, stop);
		drop.placed = density;
		drop.keep = r.nextFloat();
	}

	// For the debug plugin.
	int landedCount()
	{
		return landed.size();
	}

	int objects()
	{
		return batches == null ? 0 : batches.objects();
	}

	int faces()
	{
		return batches == null ? 0 : batches.faces();
	}
}

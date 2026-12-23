package com.dynamicweather;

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
import net.runelite.api.coords.LocalPoint;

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
	static final float FADE_START = 0;
	// How steeply it thins out: 1 is an even ease, higher drops off sooner and leaves a long thin tail.
	static final float FADE_POWER = 3;
	// Splashes, ripples and resting flakes are only left within this many tiles of the player.
	static final float LANDED_TILES = 20;
	// They thin out from this share of that distance, so there's no hard edge.
	static final float LANDED_FADE_START = 0.5f;
	// Only the debug plugin changes these.
	static float windDegrees = WIND_DEGREES;
	static Fade fade = new Fade(FADE_START, FADE_POWER);
	static float landedTiles = LANDED_TILES;
	static float landedFadeStart = LANDED_FADE_START;
	float radius = RADIUS;
	int startHeight;
	// Drops drawn this frame, for the debug plugin.
	int drawn;

	private static final int MAX_ANGLE = 60;
	// Adding more drops than this in one frame spreads them through the air instead of starting them at the top.
	private static final int BURST = 50;

	private final Client client;

	private Batches batches;
	private final List<Landed> landed = new ArrayList<>();
	// In tiles per second, for the drops being drawn.
	float speed;
	// How far drops starting now travel sideways, and in all, for each unit they fall.
	private float driftEast;
	private float driftNorth;
	float lean;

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
		// The player's tile when they were last kept near it.
		private LocalPoint centre;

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

	// How far any part of a drop can be from its place, in local units.
	abstract float reach();

	// Draws a drop that may be on screen, given how far it is from the camera, and returns whether it was.
	abstract boolean draw(Drop drop, float distance, View view, Batches batches);

	// What a drop reaching open ground leaves behind, or null.
	abstract Landed land(Drop drop);

	// Whether drops leave something behind on roofs too.
	boolean landsOnRoofs()
	{
		return false;
	}

	// How long something landed lasts, in seconds.
	abstract float lifetime(Landed l);

	// How far any part of something landed can be from its place, in local units.
	abstract float landedReach();

	// Draws something landed, given how many screen pixels one local unit spans where it is.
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
		double drift = Math.tan(Math.toRadians(Math.min(MAX_ANGLE, angle)));
		double wind = Math.toRadians(windDegrees);
		driftEast = (float) (drift * Math.cos(wind));
		driftNorth = (float) (drift * Math.sin(wind));
		lean = (float) Math.sqrt(1 + drift * drift);
		matchDropCount(view, layer, forArea(target, radius));

		boolean walked = !view.centre.equals(layer.centre);
		layer.centre = view.centre;
		float fall = speed * Perspective.LOCAL_TILE_SIZE * view.dt;
		float reach = reach();
		Iterator<Drop> it = layer.drops.iterator();
		while (it.hasNext())
		{
			Drop drop = it.next();
			drop.height -= fall * drop.pace;
			if (drop.height <= drop.stopHeight)
			{
				Landed l = leavesMark(drop, view) ? land(drop) : null;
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
				place(drop, view, layer, startHeight + drop.height - drop.stopHeight);
			}
			else if (walked)
			{
				keepNear(drop, view, layer);
			}
			move(drop);
			// Most drops are off screen, so that's checked first.
			float distance = view.distance(drop.east, drop.down, drop.north, reach);
			if (distance < 0 || drop.absent || !shows(drop, drop.east, drop.north, view))
			{
				continue;
			}
			// Over a roof that's hidden, it would show falling into the building.
			if (drop.stopHeight > 0 && view.isRoofHidden(drop.roofTile))
			{
				continue;
			}
			if (draw(drop, distance, view, batches))
			{
				drawn++;
			}
		}
	}

	// Whether a place is close enough to the player for a drop to show there.
	private static boolean shows(Drop drop, float east, float north, View view)
	{
		float dx = east - view.centre.getX();
		float dy = north - view.centre.getY();
		return dx * dx + dy * dy < drop.within;
	}

	// Whether a drop that has come down leaves something behind.
	private boolean leavesMark(Drop drop, View view)
	{
		if (drop.absent || !shows(drop, drop.landEast, drop.landNorth, view) || !nearPlayer(view, drop))
		{
			return false;
		}
		return drop.stopHeight == 0
			|| drop.onRoof && landsOnRoofs() && !view.isRoofHidden(drop.roofTile);
	}

	private static void move(Drop drop)
	{
		drop.east = drop.landEast - drop.driftEast * drop.height;
		drop.north = drop.landNorth - drop.driftNorth * drop.height;
		drop.down = drop.ground - drop.height;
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
		float reach = landedReach();
		for (Landed l : landed)
		{
			float distance = view.distance(l.east, l.down, l.north, reach);
			if (distance >= 0)
			{
				draw(l, view.scale / distance, batches);
			}
		}
	}

	// Whether a drop lands close enough to the player to leave a splash or resting flake: always near them, then
	// less and less often out to the edge.
	private static boolean nearPlayer(View view, Drop drop)
	{
		float dx = drop.landEast - view.centre.getX();
		float dy = drop.landNorth - view.centre.getY();
		float reach = landedTiles * Perspective.LOCAL_TILE_SIZE;
		float out = (float) Math.sqrt(dx * dx + dy * dy) / reach;
		if (out >= 1)
		{
			return false;
		}
		if (out <= landedFadeStart)
		{
			return true;
		}
		float t = (out - landedFadeStart) / (1 - landedFadeStart);
		return ThreadLocalRandom.current().nextFloat() >= t * t * (3 - 2 * t);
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
		return Math.round(forSquare(count, radius) * fade.share);
	}

	// Rain drops all take the same time to fall, so any that bunch up stay bunched up.
	// Drops are therefore let go at random, and new ones start at random heights.
	private void matchDropCount(View view, Layer layer, int target)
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
			place(drop, view, layer, above + r.nextInt(startHeight));
			drops.add(drop);
		}
	}

	// Moves a drop the player has left behind to the other side of them, still at the same height.
	// Snow falls so slowly that a boat would otherwise sail out of it.
	private void keepNear(Drop drop, View view, Layer layer)
	{
		int reach = Math.round(radius * Perspective.LOCAL_TILE_SIZE);
		int dx = drop.landEast - view.centre.getX();
		int dy = drop.landNorth - view.centre.getY();
		if (Math.max(Math.abs(dx), Math.abs(dy)) > reach + Perspective.LOCAL_TILE_SIZE)
		{
			setSpot(drop, view, layer,
				view.centre.getX() + Math.floorMod(dx + reach, 2 * reach) - reach,
				view.centre.getY() + Math.floorMod(dy + reach, 2 * reach) - reach);
		}
	}

	private static void setSpot(Drop drop, View view, Layer layer, int x, int y)
	{
		int sceneX = x >> Perspective.LOCAL_COORD_BITS;
		int sceneY = y >> Perspective.LOCAL_COORD_BITS;
		drop.landEast = x;
		drop.landNorth = y;
		drop.ground = view.terrain.height(x, y);
		int surface = view.terrain.surfaceHeight(x, y, drop.ground);
		drop.onRoof = surface > 0;
		drop.stopHeight = drop.onRoof ? surface : view.terrain.guessedRoofHeight(x, y, drop.ground);
		drop.roofTile = drop.stopHeight > 0 ? view.terrain.roofTile(x, y) : 0;
		drop.onWater = drop.stopHeight == 0 && view.climate.isWaterAt(sceneX, sceneY);
		drop.absent = !layer.sky.covers(view.climate.at(sceneX, sceneY));
	}

	private void place(Drop drop, View view, Layer layer, float height)
	{
		pickSpot(drop, view, layer);
		drop.height = height;
		// Kept for the whole fall, so a streak always points the way it moves.
		drop.driftEast = driftEast;
		drop.driftNorth = driftNorth;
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

	// Picks how far from the player a drop shows, and where within that it lands.
	private void pickSpot(Drop drop, View view, Layer layer)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		drop.within = fade.forDrop() * reach * reach;
		double out = Math.sqrt(drop.within * r.nextDouble());
		double way = r.nextDouble(2 * Math.PI);
		// Picked from the whole area around the player, so a sky over part of it is as dense as one over all of it.
		setSpot(drop, view, layer,
			view.centre.getX() + (int) Math.round(out * Math.cos(way)),
			view.centre.getY() + (int) Math.round(out * Math.sin(way)));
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

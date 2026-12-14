package com.immersiveweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

// Drops falling around the player, and what they leave on the ground.
// Rain and snow differ in how they look, move and land.
abstract class Falling
{
	// Where the wind blows to, counted from east to north: two tiles east for each tile north.
	static final float WIND_DEGREES = 26.565f;
	// How many tiles from the player drops land.
	static final float RADIUS = 20;
	// Only the debug plugin changes these.
	static float windDegrees = WIND_DEGREES;
	float radius = RADIUS;
	int startHeight;

	// Roof heights aren't known, so a roof is taken to be about one storey above its top floor.
	private static final int ROOF_ABOVE_FLOOR = 300;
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
		// How many of them are on their last fall, and how many there should be without those.
		private int last;
		private int target;
		private float angle;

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

		int target()
		{
			return target;
		}
	}

	// Readies a drop which was just given a new place to fall.
	abstract void dress(Drop drop);

	// Draws a drop, given its distance from the camera.
	abstract void draw(Drop drop, float distance, Batches batches);

	// What a drop reaching open ground leaves behind, or null.
	abstract Landed land(Drop drop);

	// How long something landed lasts, in seconds.
	abstract float lifetime(Landed l);

	abstract void draw(Landed l, float distance, Batches batches);

	void build(Color colour, Consumer<Model[]> onBuild)
	{
		batches = new Batches(client, colour, onBuild);
	}

	// Starts a frame, with what's on the ground.
	void begin(View view)
	{
		batches.begin(view);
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
		layer.target = target;
		layer.angle = Math.min(MAX_ANGLE, angle);
		matchDropCount(view, layer);

		Iterator<Drop> it = layer.drops.iterator();
		while (it.hasNext())
		{
			Drop drop = it.next();
			drop.height -= speed * drop.pace * Perspective.LOCAL_TILE_SIZE * view.dt;
			if (drop.height <= drop.stopHeight)
			{
				Landed l = drop.stopHeight == 0 && !drop.absent ? land(drop) : null;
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
			keepNear(drop, view, layer);
			if (drop.absent)
			{
				continue;
			}
			move(drop);
			float distance = view.distance(drop.east, drop.down, drop.north);
			if (distance >= 0)
			{
				draw(drop, distance, batches);
			}
		}
	}

	void move(Drop drop)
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

	void clear()
	{
		landed.clear();
		if (batches != null)
		{
			batches.clear();
		}
	}

	private void updateLanded(View view)
	{
		Iterator<Landed> it = landed.iterator();
		while (it.hasNext())
		{
			Landed l = it.next();
			l.age += view.dt;
			if (l.age >= lifetime(l))
			{
				it.remove();
				continue;
			}
			float distance = view.distance(l.east, l.down, l.north);
			if (distance >= 0)
			{
				draw(l, distance, batches);
			}
		}
	}

	// Rain drops all take the same time to fall, so any that bunch up stay bunched up.
	// Drops are therefore let go at random, and new ones start at random heights.
	private void matchDropCount(View view, Layer layer)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		List<Drop> drops = layer.drops;
		while (drops.size() - layer.last > layer.target)
		{
			Drop drop = drops.get(r.nextInt(drops.size()));
			if (!drop.last)
			{
				drop.last = true;
				layer.last++;
			}
		}
		// A few new drops start out of sight above the others; a lot at once fill the air right away.
		int above = layer.target - (drops.size() - layer.last) > BURST ? 0 : startHeight;
		while (drops.size() - layer.last < layer.target)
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
		int dx = Math.round(drop.landEast) - view.centre.getX();
		int dy = Math.round(drop.landNorth) - view.centre.getY();
		if (Math.max(Math.abs(dx), Math.abs(dy)) <= reach + Perspective.LOCAL_TILE_SIZE)
		{
			return;
		}
		int x = view.centre.getX() + Math.floorMod(dx + reach, 2 * reach) - reach;
		int y = view.centre.getY() + Math.floorMod(dy + reach, 2 * reach) - reach;
		LocalPoint lp = new LocalPoint(x, y, view.wv);
		int ground = Perspective.getTileHeight(client, lp, view.wv.getPlane());
		setSpot(drop, view, layer, x, y, ground, roofHeight(view.wv, lp, view.wv.getPlane(), ground));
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

	private void place(Drop drop, View view, Layer layer, float height)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		int plane = view.wv.getPlane();
		int reach = Math.round(radius * Perspective.LOCAL_TILE_SIZE);
		int x;
		int y;
		int ground;
		int stop;
		int tries = 0;
		do
		{
			x = view.centre.getX() + r.nextInt(-reach, reach + 1);
			y = view.centre.getY() + r.nextInt(-reach, reach + 1);
			LocalPoint lp = new LocalPoint(x, y, view.wv);
			ground = Perspective.getTileHeight(client, lp, plane);
			stop = roofHeight(view.wv, lp, plane, ground);
		}
		while (view.indoors && stop > 0 && ++tries < PLACE_TRIES);
		// Picked from the whole area around the player, so a sky over part of it is as dense as one over all of it.
		setSpot(drop, view, layer, x, y, ground, stop);
		drop.height = height;
		// Kept for the whole fall, so a streak always points the way it moves.
		drop.angle = layer.angle;
		double drift = Math.tan(Math.toRadians(layer.angle));
		double wind = Math.toRadians(windDegrees);
		drop.driftEast = (float) (drift * Math.cos(wind));
		drop.driftNorth = (float) (drift * Math.sin(wind));
		dress(drop);
	}

	// Height above the ground where a drop meets the roof, or 0 if the tile is open.
	// Floors above are hidden while you're indoors, so the building's full height is used.
	static int roofHeight(WorldView wv, LocalPoint lp, int plane, int ground)
	{
		int sx = lp.getSceneX();
		int sy = lp.getSceneY();
		if (sx < 0 || sy < 0 || sx >= wv.getSizeX() || sy >= wv.getSizeY())
		{
			return 0;
		}
		byte[][][] settings = wv.getTileSettings();
		int top = plane;
		while (top < settings.length && (settings[top][sx][sy] & Constants.TILE_FLAG_UNDER_ROOF) != 0)
		{
			top++;
		}
		if (top == plane)
		{
			return 0;
		}
		// The highest roofed floor is the one below where the flags stop.
		int topFloor = wv.getTileHeights()[top - 1][sx][sy];
		return ground - topFloor + ROOF_ABOVE_FLOOR;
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

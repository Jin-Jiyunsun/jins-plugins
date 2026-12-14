package com.immersiveweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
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
	// While you're indoors a drop looks this many times for an open spot.
	private static final int PLACE_TRIES = 5;
	// Adding more drops than this in one frame spreads them through the air instead of starting them at the top.
	private static final int BURST = 50;

	private final Client client;

	private Batches batches;
	private final List<Drop> drops = new ArrayList<>();
	private final List<Landed> landed = new ArrayList<>();
	// How many of the drops are on their last fall.
	private int lastDrops;
	private int target;
	private float angle;
	// In tiles per second.
	float speed;

	Falling(Client client, int startHeight)
	{
		this.client = client;
		this.startHeight = startHeight;
	}

	// Readies a drop which was just given a new place to fall.
	abstract void dress(Drop drop);

	// Draws a drop, given its distance from the camera.
	abstract void draw(Drop drop, float distance, Batches batches);

	// What a drop reaching open ground leaves behind, or null.
	abstract Landed land(Drop drop);

	// How long something landed lasts, in seconds.
	abstract float lifetime();

	abstract void draw(Landed l, float distance, Batches batches);

	void build(Color colour, Consumer<Model[]> onBuild)
	{
		batches = new Batches(client, colour, onBuild);
	}

	// Moves and draws everything for one frame. The target is how many drops there should be, speed is in tiles per
	// second, and the angle, in degrees from vertical, is for drops starting now.
	void update(View view, int target, float speed, float angle)
	{
		this.target = target;
		this.angle = angle;
		this.speed = speed;
		batches.begin(view);
		updateLanded(view);
		matchDropCount(view);

		Iterator<Drop> it = drops.iterator();
		while (it.hasNext())
		{
			Drop drop = it.next();
			drop.height -= speed * drop.pace * Perspective.LOCAL_TILE_SIZE * view.dt;
			if (drop.height <= drop.stopHeight)
			{
				Landed l = drop.stopHeight == 0 ? land(drop) : null;
				if (l != null)
				{
					landed.add(l);
				}
				if (drop.last)
				{
					it.remove();
					lastDrops--;
					continue;
				}
				// Carries on from how far past the ground it got, so drops landing in the same frame stay apart.
				place(drop, view, startHeight + drop.height - drop.stopHeight);
			}
			move(drop);
			float distance = view.distance(drop.east, drop.down, drop.north);
			if (distance >= 0)
			{
				draw(drop, distance, batches);
			}
		}
		batches.end();
	}

	void move(Drop drop)
	{
		drop.east = drop.landEast - drop.driftEast * drop.height;
		drop.north = drop.landNorth - drop.driftNorth * drop.height;
		drop.down = drop.ground - drop.height;
	}

	// Ends drops already over a roof; they're placed again next frame, and leave nothing behind.
	void leaveRoofs()
	{
		for (Drop drop : drops)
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
		drops.clear();
		landed.clear();
		lastDrops = 0;
		target = 0;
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
			if (l.age >= lifetime())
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
	private void matchDropCount(View view)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		while (drops.size() - lastDrops > target)
		{
			Drop drop = drops.get(r.nextInt(drops.size()));
			if (!drop.last)
			{
				drop.last = true;
				lastDrops++;
			}
		}
		// A few new drops start out of sight above the others; a lot at once fill the air right away.
		int above = target - (drops.size() - lastDrops) > BURST ? 0 : startHeight;
		while (drops.size() - lastDrops < target)
		{
			Drop drop = new Drop();
			place(drop, view, above + r.nextInt(startHeight));
			drops.add(drop);
		}
	}

	private void place(Drop drop, View view, float height)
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
		drop.ground = ground;
		drop.landEast = x;
		drop.landNorth = y;
		drop.stopHeight = stop;
		drop.height = height;
		// Kept for the whole fall, so a streak always points the way it moves.
		drop.angle = angle;
		double drift = Math.tan(Math.toRadians(angle));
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
	int count()
	{
		return drops.size();
	}

	int landedCount()
	{
		return landed.size();
	}

	int target()
	{
		return target;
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

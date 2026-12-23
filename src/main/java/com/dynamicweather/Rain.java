package com.dynamicweather;

import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;

// Straight streaks, some making a splash where they land, or a ripple on water.
class Rain extends Falling
{
	static final int START_HEIGHT = 3000;
	static final float LENGTH = 60;
	// The speed, in tiles per second, at which a streak is its usual length; faster drops are longer.
	private static final float LENGTH_SPEED = 20;
	static final float WIDTH = 1.5f;
	static final float WIDEST_PIXELS = 1.5f;
	// Faces in each streak: one tapers from the drop to a point at its tail, two is an even strip.
	static final int FACES = 1;
	static final float LENGTH_VARIATION = 15;
	static final float SPEED_VARIATION = 10;
	static final float SPLASH_MILLIS = 200;
	static final float DROPLET_WIDTH = 3;
	static final float RIPPLE_SIZE = 20;
	static final float RIPPLE_MILLIS = 450;
	static final float RIPPLE_WIDTH = 6;
	// Marks a ripple among the splash shapes.
	private static final int RIPPLE = -1;
	// How far a ripple lies above the water.
	private static final float RIPPLE_HEIGHT = 1;
	// Ripples reaching fewer screen pixels from their middle than this have fewer sides, and fewer again under half.
	static final float RIPPLE_PIXELS = 6.5f;
	// A ring thinner than this can't be seen, so it isn't drawn.
	private static final float LEAST_WIDTH = 0.5f;
	// How far ripples can differ from their usual size, as a share of it.
	private static final float RIPPLE_VARIATION = 0.25f;

	// The frames of each splash shape.
	private final float[][][] splashShapes = RainShapes.splashes();
	// Percent of drops landing on open ground.
	float splashes;
	// The shape every splash uses, or -1 for a random one; only the debug plugin changes it.
	int splashShape = -1;
	// The size of a streak in local units, and how much the drops' lengths and speeds differ, in percent either way.
	// Only the debug plugin changes these.
	float length = LENGTH;
	float width = WIDTH;
	float widestPixels = WIDEST_PIXELS;
	int faces = FACES;
	float lengthVariation = LENGTH_VARIATION;
	float speedVariation = SPEED_VARIATION;
	// Splash size in percent, how long one lasts and how wide its droplets are.
	float splashSize = 100;
	float splashMillis = SPLASH_MILLIS;
	float dropletWidth = DROPLET_WIDTH;
	// How far ripples spread, how long they last and how thick they start.
	float rippleSize = RIPPLE_SIZE;
	float rippleMillis = RIPPLE_MILLIS;
	float rippleWidth = RIPPLE_WIDTH;
	float ripplePixels = RIPPLE_PIXELS;
	// The rings being drawn, with 14, 10 and 6 sides.
	private final float[] nearRing = new float[14 * 12];
	private final float[] farRing = new float[10 * 12];
	private final float[] smallRing = new float[6 * 12];

	@Inject
	Rain(Client client)
	{
		super(client, START_HEIGHT);
	}

	@Override
	void dress(Drop drop)
	{
		drop.size = vary(lengthVariation);
		drop.pace = vary(speedVariation);
	}

	// A random factor within this many percent of 1.
	private static float vary(float percent)
	{
		return 1 + (ThreadLocalRandom.current().nextFloat() * 2 - 1) * percent / 100;
	}

	// The longest a streak gets.
	@Override
	float reach()
	{
		return length * (1 + lengthVariation / 100) * (1 + speedVariation / 100) * speed / LENGTH_SPEED * lean;
	}

	@Override
	boolean draw(Drop drop, float distance, View view, Batches batches)
	{
		float l = length * drop.size * drop.pace * speed / LENGTH_SPEED;
		// Never wider on screen than widestPixels, so streaks stay thin up close and zoomed in.
		float w = Math.min(width, widestPixels * distance / view.scale);
		// The top trails the bottom, against the direction of travel.
		batches.addLine(drop.east, drop.down, drop.north,
			drop.east - drop.driftEast * l, drop.down - l, drop.north - drop.driftNorth * l, w, faces == 1);
		return true;
	}

	@Override
	Landed land(Drop drop)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		if (r.nextFloat() * 100 >= splashes)
		{
			return null;
		}
		if (drop.onWater)
		{
			double turn = r.nextDouble(2 * Math.PI);
			return new Landed(drop.landEast, drop.ground, drop.landNorth, RIPPLE, 1 + (r.nextFloat() * 2 - 1) * RIPPLE_VARIATION,
				(float) Math.sin(turn), (float) Math.cos(turn));
		}
		int shape = splashShape >= 0 ? splashShape : r.nextInt(splashShapes.length);
		// Slanted rain splashes onwards, give or take 15 degrees; otherwise any way round will do.
		boolean downwind = shape == RainShapes.SIDEWAYS && (drop.driftEast != 0 || drop.driftNorth != 0);
		double turn = Math.toRadians(downwind ? r.nextDouble(-15, 15) - windDegrees : r.nextDouble(360));
		return new Landed(drop.landEast, drop.ground - drop.stopHeight, drop.landNorth, shape, splashSize / 100, (float) Math.sin(turn), (float) Math.cos(turn));
	}

	@Override
	boolean landsOnRoofs()
	{
		return true;
	}

	@Override
	float lifetime(Landed l)
	{
		return (l.shape == RIPPLE ? rippleMillis : splashMillis) / 1000;
	}

	@Override
	float landedReach()
	{
		return Math.max(RainShapes.SPLASH_REACH * splashSize / 100, rippleSize * (1 + RIPPLE_VARIATION));
	}

	@Override
	void draw(Landed l, float pixels, Batches batches)
	{
		if (l.shape == RIPPLE)
		{
			drawRipple(l, pixels, batches);
			return;
		}
		int frame = Math.min((int) (l.age / lifetime(l) * RainShapes.SPLASH_FRAMES), RainShapes.SPLASH_FRAMES - 1);
		float[] droplets = splashShapes[l.shape][frame];
		for (int i = 0; i < droplets.length; i += 4)
		{
			float east = l.east + (droplets[i + 2] * l.sin + droplets[i] * l.cos) * l.size;
			float down = l.down + droplets[i + 1] * l.size;
			float north = l.north + (droplets[i + 2] * l.cos - droplets[i] * l.sin) * l.size;
			batches.addLine(east, down, north, east, down - droplets[i + 3] * l.size, north, dropletWidth * l.size, true);
		}
	}

	// A flat ring which spreads quickly at first, thinning away to nothing.
	private void drawRipple(Landed l, float pixels, Batches batches)
	{
		float left = 1 - l.age / lifetime(l);
		float reach = rippleSize * l.size * (1 - 0.8f * left * left);
		float width = Math.min(reach, rippleWidth * left);
		if (width < LEAST_WIDTH)
		{
			return;
		}
		float seen = reach * pixels;
		float[] ring = seen >= ripplePixels ? nearRing : seen >= ripplePixels / 2 ? farRing : smallRing;
		RainShapes.ring(ring, reach, width);
		batches.addFlat(ring, l.east, l.down - RIPPLE_HEIGHT, l.north, l.cos, 0, -l.sin, l.sin, 0, l.cos);
	}
}

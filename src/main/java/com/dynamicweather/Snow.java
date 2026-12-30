package com.dynamicweather;

import java.awt.Color;
import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;

// Tumbling six-pointed flakes, swaying as they fall and resting a moment where they land.
class Snow extends Falling
{
	static final Color COLOUR = new Color(0xE8ECF2);
	static final int START_HEIGHT = 2000;
	// How many tiles from the player flakes land.
	static final float RADIUS = 90;
	// How far the flakes reach out from their middle, in local units.
	private static final float[] SIZES = {5, 6.5f, 8};
	// How far a flake falls for each radian of its tumble, and of its sway.
	private static final float TUMBLE_FALL = 150;
	private static final float SWAY_FALL = 120;
	// How much wider flakes swing in the strongest gusts, as a share.
	private static final float GUST_SWAY = 0.5f;
	// How far a resting flake lies above the ground.
	private static final float LIE_HEIGHT = 2;
	private static final float SHRINK_SECONDS = 0.5f;
	// Past this many resting flakes, the next ones vanish as they land.
	private static final int MAX_RESTING = 1000;
	// Flakes reaching fewer screen pixels from their middle than this are drawn as simpler stand-ins, and fewer than
	// the second as triangles.
	static final float FULL_PIXELS = 2.3f;
	static final float FAR_PIXELS = 1.05f;

	// With 117 HD, in dimmed and in full sun and at night: the colour's brightness, as a share, and its tint, as in HdColour.
	static final float HD_BRIGHTNESS = 0.68f;
	static final int HD_TINT = 0;
	static final float HD_SUN_BRIGHTNESS = 0.64f;
	static final int HD_SUN_TINT = 1;
	static final float HD_NIGHT_BRIGHTNESS = 1.07f;
	static final int HD_NIGHT_TINT = -2;
	static final int HD_WARMTH = 5;

	static final int SIZE = 100;
	static final int REST_MILLIS = 1000;
	static final int DETAIL = 100;
	// Flake size in percent, the shape of every flake or -1 for random ones, how long flakes rest, and how far off
	// they keep their detail in percent. Only the debug plugin changes them.
	int size = SIZE;
	int shape = -1;
	int restMillis = REST_MILLIS;
	int detail = DETAIL;
	float fullPixels = FULL_PIXELS;
	float farPixels = FAR_PIXELS;
	// What the flakes look like; ash has its own.
	float[] sizes = SIZES;
	float[][] shapes = SnowShapes.SHAPES;
	int[] middleShapes = SnowShapes.MIDDLE;
	int farShape = SnowShapes.FAR;
	// How far flakes swing to each side, in local units.
	float sway;

	@Inject
	Snow(Client client)
	{
		this(client, START_HEIGHT);
	}

	Snow(Client client, int startHeight)
	{
		super(client, startHeight, 0);
		colour = COLOUR;
		radius = RADIUS;
		hdBrightness = HD_BRIGHTNESS;
		hdNightBrightness = HD_NIGHT_BRIGHTNESS;
		hdTint = HD_TINT;
		hdNightTint = HD_NIGHT_TINT;
		hdWarmth = HD_WARMTH;
		hdSunBrightness = HD_SUN_BRIGHTNESS;
		hdSunTint = HD_SUN_TINT;
	}

	int randomShape()
	{
		return SnowShapes.random();
	}

	@Override
	void dress(Drop drop)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		drop.shape = shape >= 0 ? shape : randomShape();
		drop.size = sizes[r.nextInt(sizes.length)];
		drop.pace = 0.75f + r.nextFloat() * 0.5f;
		drop.phase = r.nextFloat() * (float) (2 * Math.PI);
		drop.phaseSin = (float) Math.sin(drop.phase);
		drop.phaseCos = (float) Math.cos(drop.phase);
		double turn = r.nextDouble(2 * Math.PI);
		drop.sin = (float) Math.sin(turn);
		drop.cos = (float) Math.cos(turn);
	}

	@Override
	float reach()
	{
		return 2 * (1 + 1.5f * GUST_SWAY) * sway + landedReach();
	}

	// Tipped up, a flake's middle is raised by as much as it reaches.
	@Override
	float landedReach()
	{
		return 2 * sizes[sizes.length - 1] * size / 100 + LIE_HEIGHT;
	}

	@Override
	boolean draw(Drop drop, float distance, View view, Batches batches)
	{
		// The sway is only worked out for flakes that may be on screen. It's measured from where the sway is at the
		// end, so the flake still lands on its spot.
		double at = drop.left() / SWAY_FALL + drop.phase;
		// It swings wider in a gust.
		float sway = this.sway * (1 + GUST_SWAY * drop.force);
		float east = drop.east + sway * ((float) Math.sin(at) - drop.phaseSin);
		float north = drop.north + sway * ((float) Math.cos(at) - drop.phaseCos);
		distance = view.distance(east, drop.down, north, landedReach());
		if (distance < 0)
		{
			return false;
		}
		// Measured from where it lands, so it gets there lying flat.
		double tumble = drop.left() / TUMBLE_FALL;
		draw(drop.shape, drop.size, (float) Math.sin(tumble), (float) Math.cos(tumble), drop.sin, drop.cos, null,
			east, drop.down, north, view.scale / distance, batches);
		return true;
	}

	@Override
	Landed land(Drop drop, View view)
	{
		if (landedCount() >= forArea(MAX_RESTING, radius))
		{
			return null;
		}
		Landed l = new Landed(drop.landEast, drop.ground - drop.stopHeight, drop.landNorth, drop.shape, drop.size, drop.sin, drop.cos);
		if (drop.onWater || drop.onLava)
		{
			// Melts or burns up right away.
			l.age = restMillis / 1000f;
		}
		return l;
	}

	@Override
	float lifetime(Landed l)
	{
		return restMillis / 1000f + SHRINK_SECONDS;
	}

	@Override
	void draw(Landed l, float pixels, Batches batches)
	{
		float left = Math.min(1, (lifetime(l) - l.age) / SHRINK_SECONDS);
		if (l.wall != Walls.NONE)
		{
			stick(l, l.size * left * size / 100, pixels, batches);
			return;
		}
		draw(l.shape, l.size * left, 0, 1, l.sin, l.cos, l, l.east, l.down, l.north, pixels, batches);
	}

	// A flake stuck flat to a wall.
	private void stick(Landed l, float r, float pixels, Batches batches)
	{
		int east = Walls.outEast(l.wall);
		int north = Walls.outNorth(l.wall);
		float across = r * l.cos;
		float up = r * l.sin;
		batches.addFlat(shapes[shapeFor(l.shape, r * pixels)], l.east + east * LIE_HEIGHT, l.down, l.north + north * LIE_HEIGHT,
			-north * across, -up, east * across,
			north * up, -across, -east * up);
	}

	// The shape to draw for a flake reaching this many pixels on screen.
	private int shapeFor(int shape, float pixels)
	{
		float seen = pixels * detail;
		return seen >= fullPixels * 100 ? shape : seen >= farPixels * 100 ? middleShapes[shape] : farShape;
	}

	// A flake standing on the given place, tipped up from lying flat and then turned around the upright axis,
	// each by the angle with the given sine and cosine. One that has landed lies along the slope it's on.
	private void draw(int shape, float reach, float tipSin, float tipCos, float sin, float cos, Landed on,
		float east, float down, float north, float pixels, Batches batches)
	{
		float r = reach * size / 100;
		batches.addFlat(shapes[shapeFor(shape, r * pixels)], east, down - LIE_HEIGHT - r * Math.abs(tipSin), north,
			r * cos, on == null ? 0 : on.drop(r * cos, -r * sin), -r * sin,
			r * tipCos * sin, on == null ? r * tipSin : on.drop(r * sin, r * cos), r * tipCos * cos);
	}
}

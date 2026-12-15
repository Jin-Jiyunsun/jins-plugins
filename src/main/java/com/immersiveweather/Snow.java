package com.immersiveweather;

import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;

// Tumbling six-pointed flakes, swaying as they fall and resting a moment where they land.
class Snow extends Falling
{
	static final int START_HEIGHT = 2000;
	// How far the flakes reach out from their middle, in local units.
	private static final float[] SIZES = {5, 6.5f, 8};
	// How far a flake falls for each radian of its tumble, and of its sway.
	private static final float TUMBLE_FALL = 150;
	private static final float SWAY_FALL = 120;
	// How far a resting flake lies above the ground.
	private static final float LIE_HEIGHT = 2;
	private static final float SHRINK_SECONDS = 0.5f;
	// Past this many resting flakes, the next ones vanish as they land.
	private static final int MAX_RESTING = 1000;
	// Flakes further than this from the camera are drawn as plain stars, and further still as triangles.
	private static final float MIDDLE_DISTANCE = 1600;
	private static final float FAR_DISTANCE = 3000;

	static final int SIZE = 100;
	static final int REST_MILLIS = 1000;
	static final int DETAIL = 100;
	// Flake size in percent, the shape of every flake or -1 for random ones, how long flakes rest, and how far off
	// they keep their detail in percent. Only the debug plugin changes them.
	int size = SIZE;
	int shape = -1;
	int restMillis = REST_MILLIS;
	int detail = DETAIL;
	// How far flakes swing to each side, in local units.
	float sway;

	@Inject
	Snow(Client client)
	{
		super(client, START_HEIGHT);
	}

	@Override
	void dress(Drop drop)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		drop.shape = shape >= 0 ? shape : SnowShapes.random();
		drop.size = SIZES[r.nextInt(SIZES.length)];
		drop.pace = 0.75f + r.nextFloat() * 0.5f;
		drop.phase = r.nextFloat() * (float) (2 * Math.PI);
		double turn = r.nextDouble(2 * Math.PI);
		drop.sin = (float) Math.sin(turn);
		drop.cos = (float) Math.cos(turn);
	}

	@Override
	void move(Drop drop)
	{
		super.move(drop);
		// Measured from where the sway is at the ground, so the flake still lands on its spot.
		double at = drop.height / SWAY_FALL + drop.phase;
		drop.east += sway * (Math.sin(at) - Math.sin(drop.phase));
		drop.north += sway * (Math.cos(at) - Math.cos(drop.phase));
	}

	@Override
	void draw(Drop drop, float distance, Batches batches)
	{
		// Measured from the ground, so the flake lands lying flat.
		double tumble = drop.height / TUMBLE_FALL;
		draw(drop.shape, drop.size, (float) Math.sin(tumble), (float) Math.cos(tumble), drop.sin, drop.cos,
			drop.east, drop.down, drop.north, distance, batches);
	}

	@Override
	Landed land(Drop drop)
	{
		if (landedCount() >= MAX_RESTING)
		{
			return null;
		}
		Landed l = new Landed(drop.landEast, drop.ground, drop.landNorth, drop.shape, drop.size, drop.sin, drop.cos);
		if (drop.onWater)
		{
			// Melts right away.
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
	void draw(Landed l, float distance, Batches batches)
	{
		float left = Math.min(1, (lifetime(l) - l.age) / SHRINK_SECONDS);
		draw(l.shape, l.size * left, 0, 1, l.sin, l.cos, l.east, l.down, l.north, distance, batches);
	}

	// A flake standing on the given place, tipped up from lying flat and then turned around the upright axis,
	// each by the angle with the given sine and cosine.
	private void draw(int shape, float reach, float tipSin, float tipCos, float sin, float cos,
		float east, float down, float north, float distance, Batches batches)
	{
		float r = reach * size / 100;
		int shown = distance * 100 < MIDDLE_DISTANCE * detail ? shape
			: distance * 100 < FAR_DISTANCE * detail ? SnowShapes.MIDDLE : SnowShapes.FAR;
		batches.addFlat(SnowShapes.SHAPES[shown], east, down - LIE_HEIGHT - r * Math.abs(tipSin), north,
			r * cos, 0, -r * sin,
			r * tipCos * sin, r * tipSin, r * tipCos * cos);
	}
}

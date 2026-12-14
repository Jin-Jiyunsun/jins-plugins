package com.immersiveweather;

import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;

// Straight streaks, some making a splash where they land.
class Rain extends Falling
{
	static final int MAX_ANGLE = 60;
	static final int START_HEIGHT = 3000;
	static final float LENGTH = 60;
	// The speed, in tiles per second, at which a streak is its usual length; faster drops are longer.
	private static final float LENGTH_SPEED = 20;
	static final float WIDTH = 2;
	static final float LENGTH_VARIATION = 15;
	static final float SPEED_VARIATION = 10;
	static final float SPLASH_MILLIS = 200;
	static final float DROPLET_WIDTH = 3;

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
	float lengthVariation = LENGTH_VARIATION;
	float speedVariation = SPEED_VARIATION;
	// Splash size in percent, how long one lasts and how wide its droplets are.
	float splashSize = 100;
	float splashMillis = SPLASH_MILLIS;
	float dropletWidth = DROPLET_WIDTH;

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

	@Override
	void draw(Drop drop, float distance, Batches batches)
	{
		float l = length * drop.size * drop.pace * speed / LENGTH_SPEED;
		// The top trails the bottom, against the direction of travel.
		batches.addLine(drop.east, drop.down, drop.north,
			drop.east - drop.driftEast * l, drop.down - l, drop.north - drop.driftNorth * l, width, false);
	}

	@Override
	Landed land(Drop drop)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		if (r.nextFloat() * 100 >= splashes)
		{
			return null;
		}
		int shape = splashShape >= 0 ? splashShape : r.nextInt(splashShapes.length);
		// Slanted rain splashes onwards, give or take 15 degrees; otherwise any way round will do.
		boolean downwind = shape == RainShapes.SIDEWAYS && drop.angle != 0;
		double turn = Math.toRadians(downwind ? r.nextDouble(-15, 15) - windDegrees : r.nextDouble(360));
		return new Landed(drop.landEast, drop.ground, drop.landNorth, shape, splashSize / 100, (float) Math.sin(turn), (float) Math.cos(turn));
	}

	@Override
	float lifetime()
	{
		return splashMillis / 1000;
	}

	@Override
	void draw(Landed l, float distance, Batches batches)
	{
		int frame = Math.min((int) (l.age / lifetime() * RainShapes.SPLASH_FRAMES), RainShapes.SPLASH_FRAMES - 1);
		float[] droplets = splashShapes[l.shape][frame];
		for (int i = 0; i < droplets.length; i += 4)
		{
			float east = l.east + (droplets[i + 2] * l.sin + droplets[i] * l.cos) * l.size;
			float down = l.down + droplets[i + 1] * l.size;
			float north = l.north + (droplets[i + 2] * l.cos - droplets[i] * l.sin) * l.size;
			batches.addLine(east, down, north, east, down - droplets[i + 3] * l.size, north, dropletWidth * l.size, true);
		}
	}
}

package com.immersiveweather;

import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;

// Straight streaks, some making a splash where they land.
class Rain extends Falling
{
	static final int MAX_ANGLE = 60;
	private static final int START_HEIGHT = 3000;
	private static final int STREAK_LENGTH = 60;
	private static final float SPLASH_FRAME_SECONDS = 0.05f;

	// A streak for each whole degree of lean.
	private final float[][] streaks = new float[MAX_ANGLE + 1][];
	// The frames of each splash shape.
	private final float[][][] splashShapes = RainShapes.splashes(Math.atan2(WIND_NORTH, WIND_EAST));
	// Percent of drops landing on open ground.
	float splashes;
	// The shape every splash uses, or -1 for a random one; only the debug plugin changes it.
	int splashShape = -1;

	@Inject
	Rain(Client client)
	{
		super(client, START_HEIGHT);
		for (int angle = 0; angle <= MAX_ANGLE; angle++)
		{
			// The top trails the bottom, against the direction of travel.
			streaks[angle] = RainShapes.streak(STREAK_LENGTH, -drift(angle, WIND_EAST) * STREAK_LENGTH, -drift(angle, WIND_NORTH) * STREAK_LENGTH);
		}
	}

	@Override
	void dress(Drop drop)
	{
	}

	@Override
	void draw(Drop drop, float distance, Batches batches)
	{
		batches.add(streaks[drop.angle], drop.east, drop.down, drop.north, 0, 1);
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
		double turn = Math.toRadians(downwind ? r.nextDouble(-15, 15) : r.nextDouble(360));
		return new Landed(drop.landEast, drop.ground, drop.landNorth, shape, 1, (float) Math.sin(turn), (float) Math.cos(turn));
	}

	@Override
	float lifetime()
	{
		return RainShapes.SPLASH_FRAMES * SPLASH_FRAME_SECONDS;
	}

	@Override
	void draw(Landed l, float distance, Batches batches)
	{
		int frame = Math.min((int) (l.age / SPLASH_FRAME_SECONDS), RainShapes.SPLASH_FRAMES - 1);
		batches.add(splashShapes[l.shape][frame], l.east, l.down, l.north, l.sin, l.cos);
	}
}

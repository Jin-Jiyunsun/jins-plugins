package com.fallingtrees;

import java.util.Random;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * One twig in the air or on the ground: drops tumbling end over end, bounces once, lies a while, then shrinks away.
 */
final class Twig
{
	// Seconds per client tick.
	private static final double TICK = 0.02;
	private static final double GRAVITY = 900;
	private static final double AIR_DRAG = 0.5;
	// Share of its falling speed it keeps going up after the bounce, and of its other speeds.
	private static final double BOUNCE = 0.35;
	private static final double BOUNCE_KEEP = 0.5;
	// Slower than this off the ground, it doesn't bounce.
	private static final double MIN_BOUNCE_SPEED = 40;
	// Raised off the ground so it isn't hidden in it; the twig models are a few units thick.
	private static final int LIFT = 3;
	// Client ticks it takes to shrink away at the end of its rest.
	private static final int SHRINK_TICKS = 25;

	private final RuneLiteObject object;
	private final Model[] frames;
	private double x;
	private double y;
	private double height;
	private double vx;
	private double vy;
	private double vh;
	// Tumble angle in turns, and turns a second.
	private double tumble;
	private double tumbleSpeed;
	private double yaw;
	private final double spin;
	private int restTicks;
	private boolean bounced;
	private boolean landed;
	private boolean flipped;

	/**
	 * A twig at local (x, y), height above the ground, moving at (vx, vy, vh) units a second.
	 */
	Twig(Client client, Model[] frames, double x, double y, double height, double vx, double vy, double vh,
		Random random)
	{
		this.frames = frames;
		this.x = x;
		this.y = y;
		this.height = height;
		this.vx = vx;
		this.vy = vy;
		this.vh = vh;
		tumble = random.nextDouble();
		tumbleSpeed = (random.nextBoolean() ? 1 : -1) * (1.5 + random.nextDouble() * 2);
		yaw = random.nextInt(2048);
		spin = (random.nextBoolean() ? 1 : -1) * (100 + random.nextDouble() * 300);
		restTicks = 150 + random.nextInt(150);
		object = client.createRuneLiteObject();
	}

	/**
	 * Moves the twig one client tick on. False once it is gone.
	 */
	boolean update(Client client, WorldView view, int plane)
	{
		if (landed)
		{
			restTicks--;
			if (restTicks < SHRINK_TICKS)
			{
				int step = (SHRINK_TICKS - 1 - restTicks) * TwigModels.SHRINK_FRAMES / SHRINK_TICKS;
				object.setModel(frames[(flipped ? TwigModels.SHRINK_FLIPPED_FROM : TwigModels.SHRINK_FROM) + step]);
			}
			return restTicks > 0;
		}
		vh -= GRAVITY * TICK;
		double drag = 1 - AIR_DRAG * TICK;
		vx *= drag;
		vy *= drag;
		x += vx * TICK;
		y += vy * TICK;
		height += vh * TICK;
		tumble += tumbleSpeed * TICK;
		yaw += spin * TICK;
		LocalPoint at = new LocalPoint((int) x, (int) y, view);
		if (!view.contains(at))
		{
			return false;
		}
		int frame = Math.floorMod((int) Math.round(tumble * TwigModels.TUMBLE_FRAMES), TwigModels.TUMBLE_FRAMES);
		if (height <= 0)
		{
			height = 0;
			if (!bounced && -vh > MIN_BOUNCE_SPEED)
			{
				bounced = true;
				vh = -vh * BOUNCE;
				vx *= BOUNCE_KEEP;
				vy *= BOUNCE_KEEP;
				tumbleSpeed *= BOUNCE_KEEP;
			}
			else
			{
				// Settles on whichever flat side it is nearer
				landed = true;
				int quarter = TwigModels.TUMBLE_FRAMES / 4;
				flipped = frame > quarter && frame < TwigModels.FLAT_FLIPPED + quarter;
				frame = flipped ? TwigModels.FLAT_FLIPPED : TwigModels.FLAT;
			}
		}
		object.setModel(frames[frame]);
		object.setLocation(at, plane);
		object.setZ(Perspective.getTileHeight(client, at, plane) - (int) height - LIFT);
		object.setOrientation((int) yaw & 2047);
		if (!object.isActive())
		{
			object.setActive(true);
		}
		return true;
	}

	void remove()
	{
		object.setActive(false);
	}
}

package com.fallingtrees;

import java.util.Random;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * One leaf in the air or on the ground: drifts down swaying and fluttering, lies a while, then shrinks away.
 */
final class Leaf
{
	// Seconds per client tick.
	private static final double TICK = 0.02;
	private static final double GRAVITY = 500;
	private static final double FALL_SPEED = 90;
	private static final double AIR_DRAG = 1.5;
	private static final double SWAY = 60;
	// Raised off the ground so it isn't hidden in it.
	private static final int LIFT = 2;
	// Client ticks it takes to shrink away at the end of its rest.
	private static final int SHRINK_TICKS = 25;

	// The tree another player's hit knocked it from, to share their leaves out between trees; null otherwise.
	Object source;
	private final RuneLiteObject object;
	private final Frames frames;
	private double x;
	private double y;
	private double height;
	private double vx;
	private double vy;
	private double vh;
	private double yaw;
	private final double spin;
	private double phase;
	private final double phaseSpeed;
	private final double swayX;
	private final double swayY;
	private int restTicks;
	private boolean landed;

	/**
	 * A leaf at local (x, y), height above the ground, moving at (vx, vy, vh) units a second.
	 */
	Leaf(Client client, Frames frames, double x, double y, double height, double vx, double vy, double vh,
		Random random)
	{
		this.frames = frames;
		this.x = x;
		this.y = y;
		this.height = height;
		this.vx = vx;
		this.vy = vy;
		this.vh = vh;
		yaw = random.nextInt(2048);
		spin = (random.nextBoolean() ? 1 : -1) * (200 + random.nextDouble() * 600);
		phase = random.nextDouble() * Math.PI * 2;
		phaseSpeed = 3 + random.nextDouble() * 3;
		double swayWay = random.nextDouble() * Math.PI * 2;
		swayX = Math.cos(swayWay);
		swayY = Math.sin(swayWay);
		restTicks = 150 + random.nextInt(150);
		object = client.createRuneLiteObject();
	}

	/**
	 * Whether it's still in the air (not yet resting on the ground).
	 */
	boolean falling()
	{
		return !landed;
	}

	/**
	 * Moves the leaf one client tick on. False once it is gone.
	 */
	boolean update(Client client, WorldView view, int plane)
	{
		if (landed)
		{
			restTicks--;
			if (restTicks < SHRINK_TICKS)
			{
				int step = (SHRINK_TICKS - 1 - restTicks) * LeafModels.SHRINK_FRAMES / SHRINK_TICKS;
				object.setModel(frames.get(LeafModels.SHRINK_FROM + step));
			}
			return restTicks > 0;
		}
		vh = Math.max(vh - GRAVITY * TICK, -FALL_SPEED);
		double drag = 1 - AIR_DRAG * TICK;
		vx *= drag;
		vy *= drag;
		phase += phaseSpeed * TICK;
		double sway = Math.cos(phase) * SWAY;
		x += (vx + swayX * sway) * TICK;
		y += (vy + swayY * sway) * TICK;
		height += vh * TICK;
		yaw += spin * TICK;
		LocalPoint at = new LocalPoint((int) x, (int) y, view);
		if (!view.contains(at))
		{
			return false;
		}
		int frame;
		if (height <= 0)
		{
			height = 0;
			landed = true;
			frame = LeafModels.FLAT;
		}
		else
		{
			frame = (int) Math.round((Math.sin(phase) * 0.5 + 0.5) * (LeafModels.PITCH_FRAMES - 1));
		}
		object.setModel(frames.get(frame));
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

package com.capephysics;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;

/**
 * The real cape's pose for the cloth to follow. Game animations jump from frame to frame, which
 * jolts a cloth pinned to them, so the pose is moved part way towards the next frame, by how far
 * into the current frame the animation is.
 */
final class CapePose
{
	// Length of a client cycle, in nanoseconds; animation frame lengths count these.
	private static final double CYCLE_NANOS = 20_000_000;

	// The pose blended towards the next frame, for the cloth to follow.
	float[] x = new float[0];
	float[] y = new float[0];
	float[] z = new float[0];
	// The pose as drawn this frame, for what stays fixed to the body.
	float[] rawX = new float[0];
	float[] rawY = new float[0];
	float[] rawZ = new float[0];

	private final Map<Integer, Animation> animations = new HashMap<>();
	// The animation and frame being timed, and when that frame was first seen, in client cycles.
	private int leadAnimation = -2;
	private int leadFrame = -1;
	private double frameStart;
	private int lastCycle = -1;
	private long cycleNanos;

	/**
	 * Fills x, y, z with the player's model's vertices, moved towards the next animation frame when
	 * {@code blend} is on. The next frame is read by setting the animation one frame on for a moment.
	 */
	void update(Client client, Player player, Model model, boolean blend)
	{
		int count = model.getVerticesCount();
		rawX = copy(model.getVerticesX(), rawX, count);
		rawY = copy(model.getVerticesY(), rawY, count);
		rawZ = copy(model.getVerticesZ(), rawZ, count);
		x = copy(rawX, x, count);
		y = copy(rawY, y, count);
		z = copy(rawZ, z, count);
		if (!blend)
		{
			return;
		}

		int action = player.getAnimation();
		int movement = player.getPoseAnimation();
		int actionFrame = player.getAnimationFrame();
		int movementFrame = player.getPoseAnimationFrame();
		boolean actionLeads = action != -1;
		int lead = actionLeads ? action : movement;
		int frame = actionLeads ? actionFrame : movementFrame;
		Animation leadAnim = lead == -1 ? null : animation(client, lead);
		int[] lengths = leadAnim == null || leadAnim.isMayaAnim() ? null : leadAnim.getFrameLengths();
		if (lengths == null || frame < 0 || frame >= lengths.length || lengths[frame] <= 0)
		{
			return;
		}

		// How far into the frame: whole client cycles since it was first seen, plus the part of this one.
		int cycle = client.getGameCycle();
		long now = System.nanoTime();
		if (cycle != lastCycle)
		{
			lastCycle = cycle;
			cycleNanos = now;
		}
		double time = cycle + Math.min(1, (now - cycleNanos) / CYCLE_NANOS);
		if (lead != leadAnimation || frame != leadFrame)
		{
			leadAnimation = lead;
			leadFrame = frame;
			frameStart = time;
		}
		float along = (float) Math.max(0, Math.min(1, (time - frameStart) / lengths[frame]));
		int next = frame + 1;
		if (next >= lengths.length)
		{
			if (actionLeads)
			{
				// An action's last frame: what comes next is up to the game.
				return;
			}
			next = 0;
		}

		// The next frame's pose, read with the leading animation set one frame on, then put straight back.
		Model ahead;
		if (actionLeads)
		{
			player.setAnimationFrame(next);
			ahead = player.getModel();
			player.setAnimationFrame(actionFrame);
		}
		else
		{
			player.setPoseAnimationFrame(next);
			ahead = player.getModel();
			player.setPoseAnimationFrame(movementFrame);
		}
		if (ahead == null)
		{
			return;
		}
		int n = Math.min(count, ahead.getVerticesCount());
		float[] ax = ahead.getVerticesX();
		float[] ay = ahead.getVerticesY();
		float[] az = ahead.getVerticesZ();
		for (int v = 0; v < n; v++)
		{
			x[v] += (ax[v] - x[v]) * along;
			y[v] += (ay[v] - y[v]) * along;
			z[v] += (az[v] - z[v]) * along;
		}
	}

	private Animation animation(Client client, int id)
	{
		return animations.computeIfAbsent(id, client::loadAnimation);
	}

	private static float[] copy(float[] from, float[] to, int count)
	{
		if (to.length < count)
		{
			to = new float[count];
		}
		System.arraycopy(from, 0, to, 0, Math.min(count, from.length));
		return to;
	}
}

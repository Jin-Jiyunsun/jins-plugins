package com.fallingtrees;

import java.util.Arrays;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * A felled tree's copy: tips over away from the player, bounces, lies a moment, then sinks into the ground.
 */
final class FallingTree
{
	// Client ticks (20 ms) for each part.
	static final int FALL_TICKS = 55;
	private static final int BOUNCE_TICKS = 12;
	private static final int LIE_TICKS = 100;
	private static final int SINK_TICKS = 50;
	private static final double BOUNCE_DEGREES = 5;
	private static final int TILT_FRAMES = 30;
	// Bare poses from this tilt frame on, enough for the bounce at the steepest landing.
	private static final int BARE_FROM = TILT_FRAMES - 5;
	// Ground is sampled this far apart along the fall, and a slope can change the landing by at most this much.
	private static final int GROUND_STEP = 32;
	private static final double MOST_SLOPE = Math.toRadians(30);
	// How far it slips back off the stump's edge by landing, against the trunk's radius.
	private static final double SLIP = 0.7;

	private final RuneLiteObject object;
	private final Model[] tilt;
	// Poses without the canopy, shown once it has landed and its leaves burst out.
	private final Model[] bare;
	// Ground height under it, and how far the lying tree must go down to be out of sight.
	private final int groundZ;
	private final float sinkDepth;
	// Height of the stump it was cut from, and how far ahead of its middle the front edge of the cut is: it hinges
	// on that edge, so the rest of its base swings up clear of the stump.
	private final float cut;
	private final double hinge;
	// Angle (radians from upright) it lands at: a right angle on flat ground, less uphill, more downhill.
	private final double landing;
	final LocalPoint at;
	final int plane;
	final double wayX;
	final double wayY;
	final TreeShape shape;
	final Model[][] leaves;
	private int ticks;

	/**
	 * Builds every pose up front; (wayX, wayY) is the unit direction it falls in, cut the stump's height, and
	 * landed the model it lies as.
	 */
	FallingTree(Client client, ModelData model, ModelData landed, TreeType type, LocalPoint at, int plane,
		double wayX, double wayY, float cut, TreeShape shape, Model[][] leaves)
	{
		this.cut = cut;
		this.at = at;
		this.plane = plane;
		this.wayX = wayX;
		this.wayY = wayY;
		this.shape = shape;
		this.leaves = leaves;
		groundZ = Perspective.getTileHeight(client, at, plane);
		hinge = frontOfCut(model);
		landing = landingAngle(client);
		tilt = new Model[TILT_FRAMES + 1];
		for (int k = 0; k <= TILT_FRAMES; k++)
		{
			tilt[k] = TreeModels.light(tipped(model, landing * k / TILT_FRAMES), type);
		}
		bare = new Model[TILT_FRAMES + 1 - BARE_FROM];
		for (int k = BARE_FROM; k <= TILT_FRAMES; k++)
		{
			bare[k - BARE_FROM] = TreeModels.light(tipped(landed, landing * k / TILT_FRAMES), type);
		}
		float highest = 0;
		for (float y : bare[bare.length - 1].getVerticesY())
		{
			highest = Math.max(highest, -y);
		}
		sinkDepth = highest + 8;
		object = client.createRuneLiteObject();
		object.setModel(tilt[0]);
		object.setLocation(at, plane);
		object.setZ(groundZ);
		object.setActive(true);
	}

	/**
	 * How far along the fall the cut's front edge is: the furthest corner of drawn faces at the cut.
	 */
	private double frontOfCut(ModelData model)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[][] corners = {model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
		double front = 0;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			if (corners[0][f] == corners[1][f] && corners[0][f] == corners[2][f])
			{
				continue;
			}
			for (int[] corner : corners)
			{
				int v = corner[f];
				if (-y[v] <= cut + 2)
				{
					front = Math.max(front, x[v] * wayX + z[v] * wayY);
				}
			}
		}
		return front;
	}

	/**
	 * The angle it comes to rest at, hinged on the stump: lying with its top on the ground, turned by the steepest rise
	 * of the ground from the hinge along the fall (a fall downhill has only drops, so it tips further).
	 */
	private double landingAngle(Client client)
	{
		WorldView view = client.getTopLevelWorldView();
		double steepest = Double.NEGATIVE_INFINITY;
		for (int d = GROUND_STEP; d <= shape.height; d += GROUND_STEP)
		{
			LocalPoint over = new LocalPoint(at.getX() + (int) Math.round(wayX * d), at.getY() + (int) Math.round(wayY * d), view);
			if (!view.contains(over))
			{
				break;
			}
			// Tile heights grow downwards.
			double rise = groundZ - Perspective.getTileHeight(client, over, plane);
			if (d > hinge)
			{
				steepest = Math.max(steepest, Math.atan2(rise - cut, d - hinge));
			}
		}
		if (steepest == Double.NEGATIVE_INFINITY)
		{
			// No ground sampled: as if flat.
			steepest = Math.atan2(-cut, shape.height);
		}
		return Math.PI / 2 - Math.max(-MOST_SLOPE, Math.min(steepest, MOST_SLOPE));
	}

	/**
	 * A copy tipped by angle (radians) towards the fall direction, hinged on the front edge of the cut, slipping back
	 * off that edge near the end so it doesn't end up balanced on it.
	 */
	private ModelData tipped(ModelData model, double angle)
	{
		ModelData copy = model.shallowCopy().cloneVertices();
		float[] x = copy.getVerticesX();
		float[] y = copy.getVerticesY();
		float[] z = copy.getVerticesZ();
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		double share = angle / landing;
		// Mostly late in the fall.
		double slip = SLIP * hinge * share * share * share;
		for (int v = 0; v < copy.getVerticesCount(); v++)
		{
			// Model z runs north, as local y does.
			double along = x[v] * wayX + z[v] * wayY;
			double ahead = along - hinge;
			double up = -y[v] - cut;
			double newAlong = hinge - slip + ahead * cos + up * sin;
			double newUp = cut - ahead * sin + up * cos;
			x[v] += (float) ((newAlong - along) * wayX);
			z[v] += (float) ((newAlong - along) * wayY);
			y[v] = (float) -newUp;
		}
		return copy;
	}

	/**
	 * Moves it one client tick on. False once it has sunk away.
	 */
	boolean update()
	{
		ticks++;
		Model model;
		if (ticks <= FALL_TICKS)
		{
			double share = (double) ticks / FALL_TICKS;
			model = tilt[(int) Math.round(share * share * TILT_FRAMES)];
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS)
		{
			double share = (double) (ticks - FALL_TICKS) / BOUNCE_TICKS;
			double angle = landing - Math.toRadians(BOUNCE_DEGREES) * Math.sin(Math.PI * share);
			model = bare[Math.max(0, (int) Math.round(angle / landing * TILT_FRAMES) - BARE_FROM)];
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS + LIE_TICKS)
		{
			model = bare[bare.length - 1];
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS + LIE_TICKS + SINK_TICKS)
		{
			// Lowered whole into the ground, slowly at first.
			double share = (double) (ticks - FALL_TICKS - BOUNCE_TICKS - LIE_TICKS) / SINK_TICKS;
			object.setZ(groundZ + (int) (sinkDepth * share * share));
			model = bare[bare.length - 1];
		}
		else
		{
			return false;
		}
		object.setModel(model);
		return true;
	}

	/**
	 * Every pose it can show.
	 */
	Model[] models()
	{
		Model[] all = Arrays.copyOf(tilt, tilt.length + bare.length);
		System.arraycopy(bare, 0, all, tilt.length, bare.length);
		return all;
	}

	/**
	 * The pose standing upright.
	 */
	Model upright()
	{
		return tilt[0];
	}

	/**
	 * Whether it hit the ground this tick.
	 */
	boolean justLanded()
	{
		return ticks == FALL_TICKS;
	}

	void remove()
	{
		object.setActive(false);
	}
}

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
 * A felled tree's copy: tips over to the right of whoever cut it, bounces, lies a moment, then sinks into the ground.
 */
final class FallingTree
{
	// Client ticks (20 ms) for each part.
	static final int FALL_TICKS = 55;
	private static final int BOUNCE_TICKS = 12;
	private static final int LIE_TICKS = 200;
	private static final int SINK_TICKS = 100;
	// Share of the sink's average speed it starts at; it speeds up from there.
	private static final double SINK_START = 0.3;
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
	// The models it tips over as, standing, and without the canopy for once it has landed and its leaves burst out.
	// Null until it's ready to fall, and again once it lies still.
	private ModelData model;
	private ModelData landed;
	private final TreeType type;
	// Its poses, each built the first time it is shown, so the work is spread over the fall.
	private final Model[] tilt = new Model[TILT_FRAMES + 1];
	private final Model[] bare = new Model[TILT_FRAMES + 1 - BARE_FROM];
	// Ground height under it, and how far the lying tree must go down to be out of sight (worked out as it starts
	// sinking).
	private final int groundZ;
	private float sinkDepth = -1;
	// Height of the stump it was cut from, and how far ahead of its middle the front edge of the cut is: it hinges
	// on that edge, so the rest of its base swings up clear of the stump.
	private float cut;
	private double hinge;
	// Angle (radians from upright) it lands at: a right angle on flat ground, less uphill, more downhill.
	private double landing;
	private final Client client;
	final LocalPoint at;
	final int plane;
	final double wayX;
	final double wayY;
	final TreeShape shape;
	final Frames[] leaves;
	private int ticks;

	/**
	 * A copy shown standing as it is, until ready; (wayX, wayY) is the unit direction it will fall in.
	 */
	FallingTree(Client client, ModelData standing, TreeType type, LocalPoint at, int plane, double wayX, double wayY,
		TreeShape shape, Frames[] leaves)
	{
		this.client = client;
		this.type = type;
		this.at = at;
		this.plane = plane;
		this.wayX = wayX;
		this.wayY = wayY;
		this.shape = shape;
		this.leaves = leaves;
		groundZ = Perspective.getTileHeight(client, at, plane);
		object = client.createRuneLiteObject();
		object.setModel(TreeModels.light(standing, type));
		object.setLocation(at, plane);
		object.setZ(groundZ);
		object.setActive(true);
	}

	/**
	 * Sets it to fall from the next update: model is what it tips over as, landed what it lies as once its canopy is
	 * gone, and cut the stump's height.
	 */
	void ready(ModelData model, ModelData landed, float cut)
	{
		this.model = model;
		this.landed = landed;
		this.cut = cut;
		hinge = frontOfCut(model);
		landing = landingAngle(client);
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
	 * The pose tipped k of TILT_FRAMES of the way to its landing angle.
	 */
	private Model tiltPose(int k)
	{
		if (tilt[k] == null)
		{
			tilt[k] = TreeModels.light(tipped(model, landing * k / TILT_FRAMES), type);
		}
		return tilt[k];
	}

	/**
	 * The same without the canopy, for k from BARE_FROM.
	 */
	private Model barePose(int k)
	{
		if (bare[k - BARE_FROM] == null)
		{
			bare[k - BARE_FROM] = TreeModels.light(tipped(landed, landing * k / TILT_FRAMES), type);
		}
		return bare[k - BARE_FROM];
	}

	/**
	 * Moves it one client tick on. False once it has sunk away.
	 */
	boolean update()
	{
		ticks++;
		Model pose;
		if (ticks <= FALL_TICKS)
		{
			double share = (double) ticks / FALL_TICKS;
			pose = tiltPose((int) Math.round(share * share * TILT_FRAMES));
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS)
		{
			double share = (double) (ticks - FALL_TICKS) / BOUNCE_TICKS;
			double angle = landing - Math.toRadians(BOUNCE_DEGREES) * Math.sin(Math.PI * share);
			pose = barePose(Math.max(BARE_FROM, (int) Math.round(angle / landing * TILT_FRAMES)));
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS + LIE_TICKS)
		{
			pose = barePose(TILT_FRAMES);
			if (model != null)
			{
				// Only the lying pose is shown from here on, so the rest can go.
				model = null;
				landed = null;
				Arrays.fill(tilt, null);
				Arrays.fill(bare, 0, bare.length - 1, null);
			}
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS + LIE_TICKS + SINK_TICKS)
		{
			pose = barePose(TILT_FRAMES);
			if (sinkDepth < 0)
			{
				float highest = 0;
				for (float y : pose.getVerticesY())
				{
					highest = Math.max(highest, -y);
				}
				sinkDepth = highest + 8;
			}
			// Lowered whole into the ground, moving from the start and speeding up the whole way.
			double share = (double) (ticks - FALL_TICKS - BOUNCE_TICKS - LIE_TICKS) / SINK_TICKS;
			object.setZ(groundZ + (int) (sinkDepth * (SINK_START * share + (1 - SINK_START) * share * share * share)));
		}
		else
		{
			return false;
		}
		object.setModel(pose);
		return true;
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

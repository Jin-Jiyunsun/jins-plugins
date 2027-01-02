package com.fallingtrees;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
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
	// Ground further along the fall than this share of its height is under its branches rather than its trunk.
	private static final double TRUNK_SHARE = 0.5;
	// Ground nearer than this share of its bare height is short of its balance point, so it tips over it.
	private static final double BALANCE_SHARE = 0.3;
	// Landing angles are tried this far apart, and ground this close to its underside counts as touching.
	private static final double SEARCH_STEP = Math.toRadians(0.25);
	private static final double TOUCH = 1;
	private static final int PROFILE_STEP = 16;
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
	// 117 HD's plugin API (null without it), the tree it draws the poses as, and the poses it knows of.
	@Nullable
	private final HdModels hd;
	private final int treeId;
	private final List<Model> known = new ArrayList<>();
	// The upright tree and bare trunk 117 HD places the bark by, kept until it's gone. Each matches only its own poses.
	private Model upright;
	private Model uprightBare;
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
	// Ground along the fall (distance, height above its base), sampled once it's ready to fall.
	private double[] groundAlong;
	private double[] groundUp;
	private int grounds;
	// How far the trunk's front reaches along the fall, every PROFILE_STEP up from the cut: its underside once lying.
	private double[] front;
	// Working space for depths.
	private double[] depth;
	private double[] depthAlong;
	// Lift of the lying pose, and of each tilt frame once worked out (NaN until then).
	private double lyingLift;
	private final double[] liftAt = new double[TILT_FRAMES + 1];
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
	FallingTree(Client client, @Nullable HdModels hd, int treeId, ModelData standing, TreeType type, LocalPoint at,
		int plane, double wayX, double wayY, TreeShape shape, Frames[] leaves)
	{
		this.client = client;
		this.hd = hd;
		this.treeId = treeId;
		this.type = type;
		this.at = at;
		this.plane = plane;
		this.wayX = wayX;
		this.wayY = wayY;
		this.shape = shape;
		this.leaves = leaves;
		groundZ = Perspective.getTileHeight(client, at, plane);
		object = client.createRuneLiteObject();
		object.setModel(shown(TreeModels.light(standing, type), null));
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
		front = frontProfile(landed);
		depth = new double[front.length];
		depthAlong = new double[front.length];
		groundAlong = new double[(int) (shape.height / GROUND_STEP) + 2];
		groundUp = new double[groundAlong.length];
		landing = landingAngle(client);
		Arrays.fill(liftAt, Double.NaN);
		lyingLift = liftAt(TILT_FRAMES);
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
	 * The angle it comes to rest at. Hinged on the stump it tips until ground past its balance point holds it; ground
	 * short of that it rocks over, lifting off the stump. Branches give way, so ground past the trunk holds it up no
	 * higher than the highest ground under the trunk.
	 */
	private double landingAngle(Client client)
	{
		WorldView view = client.getTopLevelWorldView();
		double trunk = shape.height * TRUNK_SHARE;
		double highestUnderTrunk = 0;
		// The stump's own ground, so the stretch before the first sample is checked too.
		groundAlong[0] = 0;
		groundUp[0] = 0;
		int count = 1;
		StringBuilder samples = log.isDebugEnabled() ? new StringBuilder() : null;
		for (int d = GROUND_STEP; d <= shape.height + GROUND_STEP; d += GROUND_STEP)
		{
			LocalPoint over = new LocalPoint(at.getX() + (int) Math.round(wayX * d), at.getY() + (int) Math.round(wayY * d), view);
			if (!view.contains(over))
			{
				break;
			}
			// Tile heights grow downwards.
			double rise = groundZ - Perspective.getTileHeight(client, over, plane);
			if (samples != null)
			{
				samples.append(' ').append(d).append(':').append((int) rise);
			}
			if (d <= trunk)
			{
				highestUnderTrunk = Math.max(highestUnderTrunk, rise);
			}
			else
			{
				rise = Math.min(rise, highestUnderTrunk);
			}
			if (count < groundAlong.length)
			{
				groundAlong[count] = d;
				groundUp[count] = rise;
				count++;
			}
		}
		grounds = count;
		double angle;
		if (count == 1 || front.length < 2)
		{
			// No ground sampled, or no trunk above the cut: as if flat.
			angle = Math.PI / 2 + Math.atan2(cut, shape.height);
		}
		else
		{
			// Of what lies there once the canopy is gone.
			double balance = hinge + (cut + (front.length - 1) * PROFILE_STEP) * BALANCE_SHARE;
			double slip = SLIP * hinge;
			angle = Math.PI / 2 + MOST_SLOPE;
			for (double a = Math.PI / 2 - MOST_SLOPE; a < Math.PI / 2 + MOST_SLOPE; a += SEARCH_STEP)
			{
				double lift = lift(a, slip);
				if (heldPast(a, slip, lift, balance))
				{
					angle = a;
					break;
				}
			}
		}
		if (samples != null)
		{
			log.debug("Landing {} deg, lift {}: height {} cut {} hinge {} ground{}", Math.round(Math.toDegrees(angle)),
				(int) lift(angle, SLIP * hinge), (int) shape.height, (int) cut, (int) hinge, samples);
		}
		return angle;
	}

	/**
	 * The trunk's front along the fall at each step up from the cut: the furthest drawn corner within the trunk's base
	 * width of its middle, so branches reaching out (which would point down once it lies) don't count.
	 */
	private double[] frontProfile(ModelData model)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[][] corners = {model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
		double[] profile = new double[(int) (shape.height / PROFILE_STEP) + 1];
		Arrays.fill(profile, Double.NaN);
		int top = 0;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			if (corners[0][f] == corners[1][f] && corners[0][f] == corners[2][f])
			{
				continue;
			}
			for (int[] corner : corners)
			{
				int v = corner[f];
				double along = x[v] * wayX + z[v] * wayY;
				double across = z[v] * wayX - x[v] * wayY;
				int step = (int) Math.round((-y[v] - cut) / PROFILE_STEP);
				top = Math.max(top, Math.min(step, profile.length - 1));
				if (step >= 0 && step < profile.length && along <= hinge && Math.abs(across) <= hinge
					&& !(along <= profile[step]))
				{
					profile[step] = along;
				}
			}
		}
		// It ends at its highest drawn corner; steps with no trunk take the one below; the cut is the front edge.
		profile = Arrays.copyOf(profile, top + 1);
		profile[0] = hinge;
		for (int step = 1; step < profile.length; step++)
		{
			if (Double.isNaN(profile[step]))
			{
				profile[step] = profile[step - 1];
			}
		}
		return profile;
	}

	/**
	 * Ground height this far along the fall, between the samples either side, or NaN outside them.
	 */
	private double groundAt(double along)
	{
		// Samples are GROUND_STEP apart from the stump, so the pair either side is found directly.
		int i = (int) Math.floor(along / GROUND_STEP);
		if (along < 0 || i + 1 >= grounds)
		{
			return grounds > 0 && along == groundAlong[grounds - 1] ? groundUp[grounds - 1] : Double.NaN;
		}
		double share = (along - groundAlong[i]) / GROUND_STEP;
		return groundUp[i] + (groundUp[i + 1] - groundUp[i]) * share;
	}

	/**
	 * How far each point of its underside, tipped by angle and slipped back by slip, is below the ground under it
	 * (NaN where there's no ground sampled); points are every PROFILE_STEP up the trunk.
	 */
	private void depths(double angle, double slip, double[] depth, double[] along)
	{
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		for (int step = 0; step < front.length; step++)
		{
			double ahead = front[step] - hinge;
			double up = step * PROFILE_STEP;
			along[step] = hinge - slip + ahead * cos + up * sin;
			depth[step] = groundAt(along[step]) - (cut - ahead * sin + up * cos);
		}
	}

	/**
	 * How far its underside, tipped by angle and slipped back by slip, must rise to clear the ground along the fall.
	 */
	private double lift(double angle, double slip)
	{
		depths(angle, slip, depth, depthAlong);
		double lift = 0;
		for (double d : depth)
		{
			if (d == d)
			{
				lift = Math.max(lift, d);
			}
		}
		return lift;
	}

	/**
	 * Whether ground at or past the balance point touches its underside, so it rests there.
	 */
	private boolean heldPast(double angle, double slip, double lift, double balance)
	{
		depths(angle, slip, depth, depthAlong);
		for (int step = 0; step < depth.length; step++)
		{
			if (depthAlong[step] >= balance && depth[step] >= lift - TOUCH)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Lift for the pose tipped k of TILT_FRAMES of the way to its landing angle.
	 */
	private double liftAt(int k)
	{
		// Worked out once per frame: the fall and bounce show each a few times.
		if (Double.isNaN(liftAt[k]))
		{
			double share = (double) k / TILT_FRAMES;
			liftAt[k] = lift(landing * share, SLIP * hinge * share * share * share);
		}
		return liftAt[k];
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
	 * A pose about to be shown, made known to 117 HD with the upright model its bark is placed by.
	 */
	private Model shown(Model pose, @Nullable Model upright)
	{
		if (hd != null)
		{
			hd.drawAs(pose, treeId, upright);
			known.add(pose);
		}
		return pose;
	}

	/**
	 * The pose tipped k of TILT_FRAMES of the way to its landing angle.
	 */
	private Model tiltPose(int k)
	{
		if (tilt[k] == null)
		{
			if (hd != null && upright == null)
			{
				upright = TreeModels.light(model, type);
			}
			tilt[k] = shown(TreeModels.light(tipped(model, landing * k / TILT_FRAMES), type), upright);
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
			if (hd != null && uprightBare == null)
			{
				uprightBare = TreeModels.light(landed, type);
			}
			bare[k - BARE_FROM] = shown(TreeModels.light(tipped(landed, landing * k / TILT_FRAMES), type), uprightBare);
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
		int frame = TILT_FRAMES;
		double sunk = 0;
		if (ticks <= FALL_TICKS)
		{
			double share = (double) ticks / FALL_TICKS;
			frame = (int) Math.round(share * share * TILT_FRAMES);
			pose = tiltPose(frame);
		}
		else if (ticks <= FALL_TICKS + BOUNCE_TICKS)
		{
			double share = (double) (ticks - FALL_TICKS) / BOUNCE_TICKS;
			double angle = landing - Math.toRadians(BOUNCE_DEGREES) * Math.sin(Math.PI * share);
			frame = Math.max(BARE_FROM, (int) Math.round(angle / landing * TILT_FRAMES));
			pose = barePose(frame);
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
				upright = null;
				if (hd != null)
				{
					known.remove(pose);
					hd.forget(known);
					known.clear();
					known.add(pose);
				}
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
				sinkDepth = (float) (highest + lyingLift + 8);
			}
			// Lowered whole into the ground, moving from the start and speeding up the whole way.
			double share = (double) (ticks - FALL_TICKS - BOUNCE_TICKS - LIE_TICKS) / SINK_TICKS;
			sunk = sinkDepth * (SINK_START * share + (1 - SINK_START) * share * share * share);
		}
		else
		{
			return false;
		}
		// Raised off the stump where it rests on ground short of its balance point.
		object.setZ(groundZ + (int) (sunk - (frame == TILT_FRAMES ? lyingLift : liftAt(frame))));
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
		if (hd != null)
		{
			hd.forget(known);
			known.clear();
		}
	}
}

package com.jinjiyunsun.immersivecooking;

import java.util.Map;
import net.runelite.api.gameval.ItemID;

// How a food lies at the cook spot, compared with its plain item model, for a player facing north. Angles are in
// degrees, distances in local units (128 per tile).
class FoodPose
{
	static final FoodPose PLAIN = new FoodPose(0, 0, 0, 0, 0, 0, 100);
	private static final FoodPose ANGLERFISH = new FoodPose(80, 0, 0, 0, 11, 0, 100);
	// Standing in the Tempoross shrine's alcove, leaning on its back wall.
	private static final FoodPose HARPOONFISH = new FoodPose(31, 54, -54, -2, 10, 2, 80);

	// Completely flat models, lifted clear of the surface they lie on.
	private static final FoodPose FLAT = new FoodPose(0, 0, 0, 0, 0, 2, 100);

	// By item id: raw, cooked and burnt each have their own. Foods not listed lie as their model does.
	static final Map<Integer, FoodPose> POSES = Map.ofEntries(
		Map.entry(ItemID.RAW_ANGLERFISH, ANGLERFISH), Map.entry(ItemID.ANGLERFISH, ANGLERFISH),
		Map.entry(ItemID.BURNT_ANGLERFISH, ANGLERFISH),
		Map.entry(ItemID.TEMPOROSS_RAW_HARPOONFISH, HARPOONFISH), Map.entry(ItemID.TEMPOROSS_HARPOONFISH, HARPOONFISH),
		Map.entry(ItemID.GIANT_SEAWEED, FLAT), Map.entry(ItemID.XBOWS_SINEW, FLAT)
	);

	// Clockwise, seen from above. Applied after tilt and roll.
	final float turn;
	// Lifts the north side.
	final float tilt;
	// Lifts the east side.
	final float roll;
	final float east;
	final float north;
	final float up;
	final float sizePercent;

	FoodPose(float turn, float tilt, float roll, float east, float north, float up, float sizePercent)
	{
		this.turn = turn;
		this.tilt = tilt;
		this.roll = roll;
		this.east = east;
		this.north = north;
		this.up = up;
		this.sizePercent = sizePercent;
	}

	// Turns the model about its middle, keeping its lowest point at the same height, then moves it. The move is
	// multiplied by fade, so a food still growing in moves less. Last, all of it turns sideTurn degrees clockwise
	// about the cook spot.
	void apply(float[] x, float[] y, float[] z, int count, float fade, float sideTurn)
	{
		float midX = middle(x, count), midY = middle(y, count), midZ = middle(z, count);
		float lowest = highest(y, count);
		float turnSin = sin(turn), turnCos = cos(turn);
		float tiltSin = sin(tilt), tiltCos = cos(tilt);
		float rollSin = sin(roll), rollCos = cos(roll);
		float sideSin = sin(sideTurn), sideCos = cos(sideTurn);
		for (int v = 0; v < count; v++)
		{
			float vx = x[v] - midX, vy = y[v] - midY, vz = z[v] - midZ;
			// Up is negative y.
			float tiltedY = vy * tiltCos - vz * tiltSin;
			float tiltedZ = vy * tiltSin + vz * tiltCos;
			float rolledY = tiltedY * rollCos - vx * rollSin;
			float rolledX = tiltedY * rollSin + vx * rollCos;
			float posedX = midX + rolledX * turnCos + tiltedZ * turnSin + east * fade;
			float posedZ = midZ - rolledX * turnSin + tiltedZ * turnCos + north * fade;
			x[v] = posedX * sideCos + posedZ * sideSin;
			y[v] = rolledY;
			z[v] = -posedX * sideSin + posedZ * sideCos;
		}
		float drop = lowest - highest(y, count) - up * fade;
		for (int v = 0; v < count; v++)
		{
			y[v] += drop;
		}
	}

	private static float middle(float[] values, int count)
	{
		float low = Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			low = Math.min(low, values[i]);
		}
		return (low + highest(values, count)) / 2;
	}

	private static float highest(float[] values, int count)
	{
		float high = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			high = Math.max(high, values[i]);
		}
		return high;
	}

	private static float sin(float degrees)
	{
		return (float) Math.sin(Math.toRadians(degrees));
	}

	private static float cos(float degrees)
	{
		return (float) Math.cos(Math.toRadians(degrees));
	}
}

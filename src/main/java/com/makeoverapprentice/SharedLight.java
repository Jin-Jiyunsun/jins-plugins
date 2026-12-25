package com.makeoverapprentice;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Works out the light where a head meets the player's body. The game lights hair and body as one model, so all faces
 * that meet in a place count, also those of a separately lit head.
 */
final class SharedLight
{
	/** Whose faces they are. */
	enum Part
	{
		BODY, OWN_HEAD, WORN_HEAD
	}

	// The strength of the light, by the game's formula.
	private static final int STRENGTH = (int) Math.sqrt(HeadBuilder.LIGHT_X * HeadBuilder.LIGHT_X
		+ HeadBuilder.LIGHT_Y * HeadBuilder.LIGHT_Y + HeadBuilder.LIGHT_Z * HeadBuilder.LIGHT_Z) * HeadBuilder.CONTRAST >> 8;
	// For each part: the sum of its faces' normals by axis, then the number of faces.
	private static final int COUNT = 3;
	private static final int EACH = 4;

	// The sums of each part, by place, for the places where one of the heads has a point.
	private final Map<Long, int[]> places = new HashMap<>();
	private final Set<Long> neck = new HashSet<>();
	// The highest place that matters (y points down), and the bounds of the heads below it.
	private final float top;
	private final float[] least = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
	private final float[] most = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};

	SharedLight(float top)
	{
		this.top = top;
	}

	/** Adds a face to the places of its corners. Add the body last, as it only counts where a head is. */
	void add(Part part, float[][] at, int a, int b, int c)
	{
		int[] way = null;
		for (int i = 0; i < 3; i++)
		{
			int corner = i == 0 ? a : i == 1 ? b : c;
			if (at[1][corner] < top || part == Part.BODY && !isInReach(at, corner))
			{
				continue;
			}
			int[] place = places.get(place(at, corner));
			if (place == null)
			{
				if (part == Part.BODY)
				{
					continue;
				}
				place = new int[Part.values().length * EACH];
				places.put(place(at, corner), place);
				for (int axis = 0; axis < at.length; axis++)
				{
					least[axis] = Math.min(least[axis], at[axis][corner] - 1);
					most[axis] = Math.max(most[axis], at[axis][corner] + 1);
				}
			}
			way = way == null ? way(at, a, b, c) : way;
			for (int axis = 0; axis < way.length; axis++)
			{
				place[part.ordinal() * EACH + axis] += way[axis];
			}
			place[part.ordinal() * EACH + COUNT]++;
		}
	}

	private boolean isInReach(float[][] at, int point)
	{
		for (int axis = 0; axis < at.length; axis++)
		{
			if (at[axis][point] < least[axis] || at[axis][point] > most[axis])
			{
				return false;
			}
		}
		return true;
	}

	/** Notes where a point of the neck is. */
	void addNeck(float[][] at, int point)
	{
		neck.add(place(at, point));
	}

	/** The same as {@link #facing} for the worn head, but null where neither the neck nor the body is. */
	int[] facingShared(float[][] at, int point)
	{
		int[] place = at[1][point] < top ? null : places.get(place(at, point));
		return place != null && (place[COUNT] > 0 || neck.contains(place(at, point))) ? facing(Part.WORN_HEAD, place) : null;
	}

	/** The summed normal of a point with this head on the body, and its number of faces; null for an unknown place. */
	int[] facing(Part head, float[][] at, int point)
	{
		int[] place = at[1][point] < top ? null : places.get(place(at, point));
		return place == null ? null : facing(head, place);
	}

	private static int[] facing(Part head, int[] place)
	{
		int[] facing = new int[EACH];
		for (int i = 0; i < EACH; i++)
		{
			// The body's sums come first.
			facing[i] = place[i] + place[head.ordinal() * EACH + i];
		}
		return facing[COUNT] == 0 ? null : facing;
	}

	/** The brightness of a point with this normal, in 128ths. */
	static int brightness(int[] facing)
	{
		return HeadBuilder.AMBIENT + (HeadBuilder.LIGHT_X * facing[0] + HeadBuilder.LIGHT_Y * facing[1]
			+ HeadBuilder.LIGHT_Z * facing[2]) / (STRENGTH * facing[COUNT]);
	}

	/** The normal of a face, 256 long, in whole numbers like the game's. */
	private static int[] way(float[][] at, int a, int b, int c)
	{
		int x1 = (int) (at[0][b] - at[0][a]);
		int y1 = (int) (at[1][b] - at[1][a]);
		int z1 = (int) (at[2][b] - at[2][a]);
		int x2 = (int) (at[0][c] - at[0][a]);
		int y2 = (int) (at[1][c] - at[1][a]);
		int z2 = (int) (at[2][c] - at[2][a]);
		int x = y1 * z2 - y2 * z1;
		int y = z1 * x2 - z2 * x1;
		int z = x1 * y2 - x2 * y1;
		int length = Math.max(1, (int) Math.sqrt(x * x + y * y + z * z));
		return new int[]{x * 256 / length, y * 256 / length, z * 256 / length};
	}

	/** A key for a point's position, in whole units like the game's. */
	private static long place(float[][] at, int point)
	{
		return (long) (Math.round(at[0][point]) + 4096) << 32 | (long) (Math.round(at[1][point]) + 4096) << 16
			| Math.round(at[2][point]) + 4096;
	}
}

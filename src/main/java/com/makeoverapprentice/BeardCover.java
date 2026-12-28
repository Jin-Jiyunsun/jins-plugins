package com.makeoverapprentice;

import net.runelite.api.Model;

/**
 * Finds the parts of headgear that a beard comes out through. The game paints those over the beard whatever their depth,
 * but graphics plugins draw our objects by depth, so copies of them have to be brought in front of it.
 */
final class BeardCover
{
	// How much further than the beard the copies go.
	private static final float ROOM = 2;
	// How many steps along each side of a face are looked at.
	private static final int STEPS = 4;

	private final float[][] places;
	private final int[][] corners;
	private final float most;

	private BeardCover(Model model, float most)
	{
		this.most = most;
		places = HeadBuilder.places(model);
		corners = HeadBuilder.corners(model);
	}

	/**
	 * How much nearer to the camera each face of the headgear has to go to cover the beard, or 0 if the beard is behind it.
	 *
	 * @param skin which faces of the headgear are skin, which never covers it. The beard's come after all of these
	 * @param above the draw order that headgear has to be above to cover it
	 * @param most how far a beard can come out of this headgear and still be covered, in world units
	 */
	static float[] find(Model model, boolean[] skin, byte above, float most)
	{
		int start = skin.length;
		float[] nearer = new float[start];
		byte[] order = model.getFaceRenderPriorities();
		BeardCover cover = new BeardCover(model, most);
		for (int face = 0; order != null && face < start; face++)
		{
			if (order[face] > above && !skin[face])
			{
				float out = cover.furthestOut(face, start, model.getFaceCount());
				nearer[face] = out > 0 ? out + ROOM : 0;
			}
		}
		return nearer;
	}

	/** How far the furthest of some other faces is in front of a face, looking straight out from it. */
	private float furthestOut(int face, int from, int to)
	{
		float[][] sides = sides(face);
		float[] way = cross(sides[1], sides[2]);
		float length = (float) Math.sqrt(dot(way, way));
		if (length == 0)
		{
			return 0;
		}
		for (int axis = 0; axis < way.length; axis++)
		{
			way[axis] /= length;
		}
		float furthest = 0;
		for (int other = from; other < to; other++)
		{
			if (isFar(face, other))
			{
				continue;
			}
			float[][] others = sides(other);
			for (int i = 0; i <= STEPS; i++)
			{
				for (int j = 0; j <= STEPS - i; j++)
				{
					// From places on either, as small faces can be between those on the other.
					furthest = Math.max(furthest, distance(spot(sides, i, j), way, others, 1));
					furthest = Math.max(furthest, distance(spot(others, i, j), way, sides, -1));
				}
			}
		}
		return furthest;
	}

	/** Whether no place on one face can be close enough to the other. */
	private boolean isFar(int face, int other)
	{
		for (float[] along : places)
		{
			float a = along[corners[0][face]];
			float b = along[corners[1][face]];
			float c = along[corners[2][face]];
			float d = along[corners[0][other]];
			float e = along[corners[1][other]];
			float f = along[corners[2][other]];
			if (Math.min(a, Math.min(b, c)) - Math.max(d, Math.max(e, f)) > most || Math.min(d, Math.min(e, f)) - Math.max(a, Math.max(b, c)) > most)
			{
				return true;
			}
		}
		return false;
	}

	/** How far it is from a place to a face along a line, or against it for -1. 0 if the line misses it or it's too far. */
	private float distance(float[] place, float[] way, float[][] sides, int side)
	{
		float[] across = cross(way, sides[2]);
		float size = dot(sides[1], across);
		if (Math.abs(size) < 0.001f)
		{
			return 0;
		}
		float[] at = minus(place, sides[0]);
		float[] turned = cross(at, sides[1]);
		float along = dot(at, across) / size;
		float up = dot(way, turned) / size;
		float out = dot(sides[2], turned) / size * side;
		return along >= 0 && up >= 0 && along + up <= 1 && out <= most ? out : 0;
	}

	/** A face's first corner, and the way from there to the other two. */
	private float[][] sides(int face)
	{
		float[] first = place(corners[0][face]);
		return new float[][]{first, minus(place(corners[1][face]), first), minus(place(corners[2][face]), first)};
	}

	private static float[] spot(float[][] sides, int i, int j)
	{
		float[] spot = new float[sides.length];
		for (int axis = 0; axis < spot.length; axis++)
		{
			spot[axis] = sides[0][axis] + (sides[1][axis] * i + sides[2][axis] * j) / STEPS;
		}
		return spot;
	}

	private float[] place(int point)
	{
		return new float[]{places[0][point], places[1][point], places[2][point]};
	}

	private static float[] minus(float[] a, float[] b)
	{
		return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	private static float[] cross(float[] a, float[] b)
	{
		return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static float dot(float[] a, float[] b)
	{
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}
}

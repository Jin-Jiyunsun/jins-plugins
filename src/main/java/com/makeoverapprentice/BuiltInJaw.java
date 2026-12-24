package com.makeoverapprentice;

import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.runelite.api.ModelData;

/**
 * Takes the jaw out of heads that have it built into their hair's model, for one with a beard to go in. It's the players'
 * plain jaw on all of them, but cut up differently or a little off on some, as hair hangs over it.
 */
final class BuiltInJaw
{
	// How far from the plain jaw the corners and the middle of a built-in one's faces are at most.
	private static final double CORNERS = 2;
	private static final double MIDDLE = 1.2;
	// How far a corner can be from the point of the plain jaw it stands for, if the three make one of its faces.
	private static final double SNAP = 5;
	// Fewer faces than this aren't a jaw, only skin next to where one goes.
	private static final int FEWEST = 6;
	// How many places along the side of a face of the plain jaw to measure from.
	private static final int STEPS = 12;

	private BuiltInJaw()
	{
	}

	/**
	 * Which faces of a head are its jaw.
	 *
	 * @param skin which of them can be
	 * @return null if it has none
	 */
	@Nullable
	static boolean[] find(ModelData head, boolean[] skin, ModelData plain)
	{
		float[][] on = placesOn(plain);
		Set<Set<Integer>> faces = new HashSet<>();
		for (int face = 0; face < plain.getFaceCount(); face++)
		{
			faces.add(Set.of(plain.getFaceIndices1()[face], plain.getFaceIndices2()[face], plain.getFaceIndices3()[face]));
		}
		float[][] places = {head.getVerticesX(), head.getVerticesY(), head.getVerticesZ()};
		int[][] corners = {head.getFaceIndices1(), head.getFaceIndices2(), head.getFaceIndices3()};
		float top = Float.MAX_VALUE;
		for (float y : plain.getVerticesY())
		{
			top = Math.min(top, y);
		}
		boolean[] jaw = new boolean[skin.length];
		int count = 0;
		for (int face = 0; face < jaw.length; face++)
		{
			float highest = Math.min(places[1][corners[0][face]],
				Math.min(places[1][corners[1][face]], places[1][corners[2][face]]));
			if (!skin[face] || highest < top - SNAP)
			{
				continue;
			}
			float[] middle = new float[places.length];
			boolean near = true;
			Set<Integer> standsFor = new HashSet<>();
			for (int[] points : corners)
			{
				float[] corner = new float[places.length];
				for (int axis = 0; axis < places.length; axis++)
				{
					corner[axis] = places[axis][points[face]];
					middle[axis] += corner[axis] / corners.length;
				}
				near = near && isNear(corner, on, CORNERS);
				standsFor.add(nearest(plain, corner[0], corner[1], corner[2], SNAP, -1));
			}
			jaw[face] = near && isNear(middle, on, MIDDLE) || faces.contains(standsFor);
			count += jaw[face] ? 1 : 0;
		}
		return count < FEWEST ? null : jaw;
	}

	/** A copy of a head for its jaw to be hidden in, with what's round that moved to where all other jaws join on. */
	static ModelData cut(ModelData head, boolean[] jaw, ModelData plain)
	{
		ModelData copy = head.shallowCopy().cloneVertices();
		float[] x = copy.getVerticesX();
		float[] y = copy.getVerticesY();
		float[] z = copy.getVerticesZ();
		Set<Long> inJaw = new HashSet<>();
		Set<Long> edge = new HashSet<>();
		for (int[] corner : new int[][]{copy.getFaceIndices1(), copy.getFaceIndices2(), copy.getFaceIndices3()})
		{
			for (int face = 0; face < jaw.length; face++)
			{
				(jaw[face] ? inJaw : edge).add(place(x, y, z, corner[face]));
			}
		}
		edge.retainAll(inJaw);
		float[] toX = plain.getVerticesX();
		float[] toY = plain.getVerticesY();
		float[] toZ = plain.getVerticesZ();
		// All of the plain jaw's points are on its edge but the tip of the chin, the only one in the middle.
		int tip = 0;
		for (int point = 0; point < plain.getVerticesCount(); point++)
		{
			tip = toX[point] == 0 ? point : tip;
		}
		for (int point = 0; point < copy.getVerticesCount(); point++)
		{
			if (!edge.contains(place(x, y, z, point)))
			{
				continue;
			}
			int nearest = nearest(plain, x[point], y[point], z[point], Double.MAX_VALUE, tip);
			x[point] = toX[nearest];
			y[point] = toY[nearest];
			z[point] = toZ[nearest];
		}
		return copy;
	}

	/** The point of a model nearest to a place, but for one that doesn't count; -1 if none is within so far. */
	private static int nearest(ModelData model, float x, float y, float z, double within, int not)
	{
		double least = within * within;
		int nearest = -1;
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			double away = distance(x - model.getVerticesX()[point], y - model.getVerticesY()[point], z - model.getVerticesZ()[point]);
			if (point != not && away <= least)
			{
				least = away;
				nearest = point;
			}
		}
		return nearest;
	}

	/** Places all over a model's faces, close together, by axis. */
	private static float[][] placesOn(ModelData model)
	{
		float[][] places = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		int faces = model.getFaceCount();
		float[][] on = new float[places.length][faces * (STEPS + 1) * (STEPS + 2) / 2];
		int count = 0;
		for (int face = 0; face < faces; face++)
		{
			int a = model.getFaceIndices1()[face];
			int b = model.getFaceIndices2()[face];
			int c = model.getFaceIndices3()[face];
			for (int toB = 0; toB <= STEPS; toB++)
			{
				for (int toC = 0; toB + toC <= STEPS; toC++)
				{
					for (int axis = 0; axis < places.length; axis++)
					{
						on[axis][count] = (places[axis][a] * (STEPS - toB - toC) + places[axis][b] * toB + places[axis][c] * toC) / STEPS;
					}
					count++;
				}
			}
		}
		return on;
	}

	private static boolean isNear(float[] place, float[][] others, double within)
	{
		for (int i = 0; i < others[0].length; i++)
		{
			if (distance(place[0] - others[0][i], place[1] - others[1][i], place[2] - others[2][i]) <= within * within)
			{
				return true;
			}
		}
		return false;
	}

	/** The square of a distance. */
	private static double distance(double x, double y, double z)
	{
		return x * x + y * y + z * z;
	}

	/** One number for where a point is. Unmoved models have all of theirs at whole units. */
	private static long place(float[] x, float[] y, float[] z, int point)
	{
		return (long) x[point] << 40 ^ ((long) y[point] & 0xFFFFF) << 20 ^ (long) z[point] & 0xFFFFF;
	}
}

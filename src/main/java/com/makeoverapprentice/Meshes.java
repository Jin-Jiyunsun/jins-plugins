package com.makeoverapprentice;

import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.runelite.api.Mesh;
import net.runelite.api.Model;

/** Reads and changes models, with their points by axis (x, y and z) and their faces by corner. */
final class Meshes
{
	/** The game's mark for a face that isn't drawn, in place of its third colour. */
	static final int HIDDEN = -2;
	// Faces at least this see-through don't count for other plugins.
	private static final int SEE_THROUGH = 254;

	private Meshes()
	{
	}

	static float[][] places(Mesh<?> model)
	{
		return new float[][]{model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
	}

	/** The points at the faces' corners. */
	static int[][] corners(Mesh<?> model)
	{
		return new int[][]{model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
	}

	static int[][] colours(Model model)
	{
		return new int[][]{model.getFaceColors1(), model.getFaceColors2(), model.getFaceColors3()};
	}

	/** The normal of each point, by axis. */
	static int[][] facing(Model model)
	{
		return new int[][]{model.getVertexNormalsX(), model.getVertexNormalsY(), model.getVertexNormalsZ()};
	}

	static double length(int[][] facing, int point)
	{
		return Math.sqrt((double) facing[0][point] * facing[0][point] + (double) facing[1][point] * facing[1][point]
			+ (double) facing[2][point] * facing[2][point]);
	}

	/** The points at the corners of a face. */
	static IntStream points(int[][] corners, int face)
	{
		return IntStream.of(corners[0][face], corners[1][face], corners[2][face]);
	}

	/** The points at the corners of some faces, each once. */
	static int[] points(int[][] corners, IntStream faces)
	{
		return set(faces.flatMap(face -> points(corners, face))).stream().toArray();
	}

	/** The points of a model's shown faces. */
	static BitSet usedPoints(Model model)
	{
		int[] shown = model.getFaceColors3();
		BitSet used = new BitSet();
		for (int[] corner : corners(model))
		{
			for (int face = 0; face < shown.length; face++)
			{
				if (shown[face] != HIDDEN)
				{
					used.set(corner[face]);
				}
			}
		}
		return used;
	}

	/** Whether other plugins should see a face. */
	static boolean isSeen(Model model, int face)
	{
		byte[] transparencies = model.getFaceTransparencies();
		return model.getFaceColors3()[face] != HIDDEN && (transparencies == null || (transparencies[face] & 0xFF) < SEE_THROUGH);
	}

	/** The least of a face's corners along an axis. */
	static float least(float[] along, int[][] corners, int face)
	{
		return Math.min(along[corners[0][face]], Math.min(along[corners[1][face]], along[corners[2][face]]));
	}

	/** The most of a face's corners along an axis. */
	static float most(float[] along, int[][] corners, int face)
	{
		return Math.max(along[corners[0][face]], Math.max(along[corners[1][face]], along[corners[2][face]]));
	}

	static float least(float[] three)
	{
		return Math.min(three[0], Math.min(three[1], three[2]));
	}

	static float most(float[] three)
	{
		return Math.max(three[0], Math.max(three[1], three[2]));
	}

	/** Twice the area of a triangle in view, above 0 if it faces the camera. */
	static float area(float[] x, float[] y)
	{
		return (x[0] - x[1]) * (y[2] - y[1]) - (y[0] - y[1]) * (x[2] - x[1]);
	}

	/** How much a value at a triangle's corners changes along one axis, by their places along the other. */
	static float slope(float[] value, float[] other, float area)
	{
		return area(value, other) / area;
	}

	/** Some numbers as a set. */
	static BitSet set(IntStream numbers)
	{
		return numbers.collect(BitSet::new, BitSet::set, BitSet::or);
	}

	/** A copy of the first so many of each list, as a model's own can be longer than its points. */
	static float[][] copy(float[][] lists, int count)
	{
		return Arrays.stream(lists).map(list -> Arrays.copyOf(list, count)).toArray(float[][]::new);
	}

	static int[][] copy(int[][] lists)
	{
		return Arrays.stream(lists).map(int[]::clone).toArray(int[][]::new);
	}

	/** The places of some points. */
	static float[][] places(float[][] places, int[] points)
	{
		float[][] some = new float[places.length][points.length];
		for (int i = 0; i < points.length; i++)
		{
			put(some, i, places, points[i]);
		}
		return some;
	}

	/** Some entries of each list. */
	static int[][] some(int[][] lists, int[] at)
	{
		return Arrays.stream(lists).map(list -> Arrays.stream(at).map(i -> list[i]).toArray()).toArray(int[][]::new);
	}

	/** Copies the first so many of each list into the same list of another model, from this place on. */
	static void copy(Object[] from, Object[] to, int at, int count)
	{
		for (int i = 0; i < from.length; i++)
		{
			System.arraycopy(from[i], 0, to[i], at, count);
		}
	}

	/** Moves each point of a model that has its own list of them, by changing its x, y and z. */
	static void move(Mesh<?> model, Consumer<float[]> change)
	{
		float[][] places = places(model);
		float[] at = new float[places.length];
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			for (int axis = 0; axis < at.length; axis++)
			{
				at[axis] = places[axis][point];
			}
			change.accept(at);
			put(places, point, at);
		}
	}

	/** Where a point is. */
	static float[] place(float[][] places, int point)
	{
		return new float[]{places[0][point], places[1][point], places[2][point]};
	}

	/** A key for a point's position, in whole units like the game's. */
	static long key(float[][] places, int point)
	{
		return (long) (Math.round(places[0][point]) + 4096) << 32 | (long) (Math.round(places[1][point]) + 4096) << 16
			| Math.round(places[2][point]) + 4096;
	}

	/** Puts a point where one of another model is. */
	static void put(float[][] places, int point, float[][] others, int other)
	{
		put(places, point, others[0][other], others[1][other], others[2][other]);
	}

	static void put(float[][] places, int point, float... at)
	{
		for (int axis = 0; axis < at.length; axis++)
		{
			places[axis][point] = at[axis];
		}
	}

	/** The square of the distance between points of two models. */
	static double away(float[][] places, int point, float[][] others, int other)
	{
		double x = places[0][point] - others[0][other];
		double y = places[1][point] - others[1][other];
		double z = places[2][point] - others[2][other];
		return x * x + y * y + z * z;
	}

	/** The nearest of some points of another model, the first if several are as near, or -1 if none is within reach. */
	static int nearest(float[][] places, int point, float[][] others, int[] from, double within)
	{
		int nearest = -1;
		double least = within * within;
		for (int other : from)
		{
			double away = away(places, point, others, other);
			if (away < least || away == least && nearest == -1)
			{
				least = away;
				nearest = other;
			}
		}
		return nearest;
	}

	/**
	 * Finds where a row of pixels crosses a triangle.
	 *
	 * @param x    the triangle's corners
	 * @param ends gets where it starts and ends, the wrong way round if the row misses it
	 */
	static void cross(float[] x, float[] y, float row, float[] ends)
	{
		ends[0] = Float.POSITIVE_INFINITY;
		ends[1] = Float.NEGATIVE_INFINITY;
		for (int side = 0, last = 2; side < 3; last = side++)
		{
			// Each row crosses two of the sides.
			if (y[side] <= row != y[last] <= row)
			{
				float across = x[side] + (row - y[side]) * (x[last] - x[side]) / (y[last] - y[side]);
				ends[0] = Math.min(ends[0], across);
				ends[1] = Math.max(ends[1], across);
			}
		}
	}

	/** Works out a model's size again after its points have moved. */
	static void measure(Model model)
	{
		// Clears the measured bounds, which are kept otherwise.
		model.translate(0, 0, 0);
		model.calculateBoundsCylinder();
	}
}

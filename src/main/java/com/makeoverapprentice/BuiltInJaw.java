package com.makeoverapprentice;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.runelite.api.ModelData;

/** Finds and cuts out the jaw of heads that have it built into their hair's model, to make room for a beard. */
final class BuiltInJaw
{
	// The most a built-in jaw's corners and face middles can be away from the plain jaw.
	private static final double CORNERS = 2;
	private static final double MIDDLE = 1.2;
	// The most a corner can be away from its point of the plain jaw, if all three make one of its faces.
	private static final double SNAP = 5;
	// The fewest faces that count as a jaw.
	private static final int FEWEST = 6;
	// Steps along the side of a plain jaw's face to measure from.
	private static final int STEPS = 12;

	private BuiltInJaw()
	{
	}

	/**
	 * Finds which faces of a head are its jaw.
	 *
	 * @param skin which faces can be part of it
	 * @return null if there's no jaw
	 */
	@Nullable
	static boolean[] find(ModelData head, boolean[] skin, ModelData plain)
	{
		float[][] on = placesOn(plain);
		Set<Set<Integer>> faces = new HashSet<>();
		for (int face = 0; face < plain.getFaceCount(); face++)
		{
			faces.add(Meshes.points(Meshes.corners(plain), face).boxed().collect(Collectors.toSet()));
		}
		float[][] places = Meshes.places(head);
		int[][] corners = Meshes.corners(head);
		int[] points = IntStream.range(0, plain.getVerticesCount()).toArray();
		float top = Float.MAX_VALUE;
		for (float y : plain.getVerticesY())
		{
			top = Math.min(top, y);
		}
		boolean[] jaw = new boolean[skin.length];
		int count = 0;
		for (int face = 0; face < jaw.length; face++)
		{
			if (!skin[face] || Meshes.least(places[1], corners, face) < top - SNAP)
			{
				continue;
			}
			float[][] middle = new float[places.length][1];
			boolean near = true;
			Set<Integer> standsFor = new HashSet<>();
			for (int[] corner : corners)
			{
				for (int axis = 0; axis < places.length; axis++)
				{
					middle[axis][0] += places[axis][corner[face]] / corners.length;
				}
				near = near && isNear(places, corner[face], on, CORNERS);
				standsFor.add(Meshes.nearest(places, corner[face], Meshes.places(plain), points, SNAP));
			}
			jaw[face] = near && isNear(middle, 0, on, MIDDLE) || faces.contains(standsFor);
			count += jaw[face] ? 1 : 0;
		}
		return count < FEWEST ? null : jaw;
	}

	/** A copy of a head to hide its jaw in, with the points around it moved to where separate jaws join on. */
	static ModelData cut(ModelData head, boolean[] jaw, ModelData plain)
	{
		ModelData copy = head.shallowCopy().cloneVertices();
		float[][] places = Meshes.places(copy);
		Set<Long> inJaw = new HashSet<>();
		Set<Long> edge = new HashSet<>();
		for (int face = 0; face < jaw.length; face++)
		{
			Set<Long> side = jaw[face] ? inJaw : edge;
			Meshes.points(Meshes.corners(copy), face).forEach(point -> side.add(place(places, point)));
		}
		edge.retainAll(inJaw);
		float[][] to = Meshes.places(plain);
		// The tip of the chin is the only point that isn't on the jaw's edge.
		int[] middle = IntStream.range(0, plain.getVerticesCount()).filter(point -> to[0][point] == 0).toArray();
		int[] ends = IntStream.range(0, plain.getVerticesCount()).filter(point -> point != middle[middle.length - 1]).toArray();
		IntStream.range(0, copy.getVerticesCount()).filter(point -> edge.contains(place(places, point)))
			.forEach(point -> Meshes.put(places, point, to, Meshes.nearest(places, point, to, ends, Double.MAX_VALUE)));
		return copy;
	}

	/** Closely spaced places all over a model's faces, by axis. */
	private static float[][] placesOn(ModelData model)
	{
		float[][] places = Meshes.places(model);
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

	private static boolean isNear(float[][] places, int point, float[][] others, double within)
	{
		for (int other = 0; other < others[0].length; other++)
		{
			if (Meshes.away(places, point, others, other) <= within * within)
			{
				return true;
			}
		}
		return false;
	}

	/** A key for a point's position. Unmoved models only have whole units. */
	private static long place(float[][] at, int point)
	{
		return (long) at[0][point] << 40 ^ ((long) at[1][point] & 0xFFFFF) << 20 ^ (long) at[2][point] & 0xFFFFF;
	}
}

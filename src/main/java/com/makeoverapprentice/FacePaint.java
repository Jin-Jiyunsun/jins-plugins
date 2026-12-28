package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;

/**
 * Face paint on a head. The skin faces it's on are split along its edges, so it's part of the skin and moves, sorts and
 * is lit like it.
 */
final class FacePaint
{
	// How far up the spare points are until they're used (y points down), and how to tell them from the head's own.
	private static final int APART = 20000;
	private static final int EACH_APART = 1000;
	// Points and lines closer than this are the same.
	private static final double SAME = 0.001;
	// The least a face has to point forwards to be painted, from 0 to 1.
	private static final double FORWARD = 0.15;
	// A colour's lightness, and its limits in the game.
	private static final int LIGHTNESS = 127;
	private static final int DARKEST = 2;
	private static final int LIGHTEST = 126;

	/** A new point, by how much each corner of a face counts towards its place. */
	@RequiredArgsConstructor
	private static class Point
	{
		private final int face;
		private final double[] weights;
		// Its number in the model, and those of the face's corners.
		private int at;
		private final int[] from = new int[3];
	}

	/** A part of a face. */
	@RequiredArgsConstructor
	private static class Piece
	{
		private final int face;
		// For each corner a new point, or null for one of the face's own, and how much each of the face's corners counts.
		private final Point[] points;
		private final double[][] weights;
		private final boolean painted;
	}

	private final List<Point> points = new ArrayList<>();
	private final List<Piece> pieces = new ArrayList<>();
	private int firstSpare;

	private FacePaint()
	{
	}

	/**
	 * Works out where the paint goes on a head.
	 *
	 * @param shown the head's faces that aren't hidden
	 * @param skin which of those can be painted
	 * @param from the head that comes with the paint
	 * @param paint which of its faces are the paint
	 * @param depth how far in front of or behind the paint the skin can be
	 * @return null if there's nowhere for it
	 */
	@Nullable
	static FacePaint find(ModelData head, boolean[] shown, boolean[] skin, ModelData from, boolean[] paint, double depth)
	{
		List<double[][]> shapes = IntStream.range(0, paint.length).filter(face -> paint[face])
			.mapToObj(face -> corners(from, face)).collect(Collectors.toList());
		FacePaint found = new FacePaint();
		Map<Long, Point> known = new HashMap<>();
		for (int face = 0; face < skin.length; face++)
		{
			if (!skin[face])
			{
				continue;
			}
			double[][] whole = corners(head, face);
			List<double[][]> on = shapes.stream().filter(shape -> overlap(whole, shape)).collect(Collectors.toList());
			if (!on.isEmpty() && isForward(whole))
			{
				found.split(face, whole, on, depth, known);
			}
		}
		if (found.pieces.isEmpty())
		{
			return null;
		}
		found.splitOthers(head, shown, known);
		return found;
	}

	/** Splits a face along the edges of the shapes, if it has any paint on it. */
	private void split(int face, double[][] whole, List<double[][]> shapes, double depth, Map<Long, Point> known)
	{
		List<double[]> places = new ArrayList<>(Arrays.asList(whole));
		List<double[][]> lines = new ArrayList<>();
		for (int i = 0; i < 3; i++)
		{
			lines.add(inOrder(whole[i], whole[(i + 1) % 3]));
		}
		for (double[][] shape : shapes)
		{
			for (int i = 0; i < 3; i++)
			{
				double[][] line = inOrder(shape[i], shape[(i + 1) % 3]);
				lines.add(line);
				if (isInside(shape[i], whole))
				{
					add(places, shape[i]);
				}
				for (double[][] edge : lines.subList(0, 3))
				{
					double[] cross = crossing(edge, line);
					if (cross != null)
					{
						add(places, cross);
					}
				}
			}
		}
		List<int[]> triangles = triangles(places, lines);
		boolean[] painted = new boolean[triangles.size()];
		boolean any = false;
		for (int i = 0; i < painted.length; i++)
		{
			double[] middle = new double[2];
			for (int corner : triangles.get(i))
			{
				middle[0] += places.get(corner)[0] / 3;
				middle[1] += places.get(corner)[1] / 3;
			}
			double back = back(middle, whole);
			painted[i] = shapes.stream().anyMatch(shape -> isInside(middle, shape) && Math.abs(back(middle, shape) - back) <= depth);
			any |= painted[i];
		}
		if (!any)
		{
			return;
		}
		Point[] made = new Point[places.size()];
		double[][] weights = new double[made.length][];
		for (int i = 0; i < made.length; i++)
		{
			weights[i] = weights(places.get(i), whole);
			for (int k = 0; k < 3; k++)
			{
				// Exactly on the edge, to fit the face next to it.
				weights[i][k] = Math.abs(weights[i][k]) < SAME / 10 ? 0 : weights[i][k];
			}
			if (i >= 3)
			{
				double[] own = weights[i];
				made[i] = known.computeIfAbsent(place(at(own, whole)), key ->
				{
					Point point = new Point(face, own);
					points.add(point);
					return point;
				});
			}
		}
		add(face, triangles, made, weights, painted);
	}

	/** Adds a face's parts, the same way round as the face. */
	private void add(int face, List<int[]> triangles, Point[] made, double[][] weights, boolean[] painted)
	{
		for (int i = 0; i < painted.length; i++)
		{
			int[] own = triangles.get(i);
			double[][] at = {weights[own[0]], weights[own[1]], weights[own[2]]};
			// By how much the second and third corner count.
			if ((at[1][1] - at[0][1]) * (at[2][2] - at[0][2]) - (at[2][1] - at[0][1]) * (at[1][2] - at[0][2]) < 0)
			{
				own = new int[]{own[0], own[2], own[1]};
			}
			pieces.add(new Piece(face, new Point[]{made[own[0]], made[own[1]], made[own[2]]},
				new double[][]{weights[own[0]], weights[own[1]], weights[own[2]]}, painted[i]));
		}
	}

	/** Splits the faces next to the split ones at the new points on their edges, so there are no gaps in between. */
	private void splitOthers(ModelData head, boolean[] shown, Map<Long, Point> known)
	{
		Set<Integer> split = pieces.stream().map(piece -> piece.face).collect(Collectors.toSet());
		// The new points on each edge, and how much its first end counts towards them.
		Map<List<Long>, Map<Point, Double>> edges = new HashMap<>();
		Set<Long> ends = new HashSet<>();
		for (Point point : known.values())
		{
			double[][] whole = corners(head, point.face);
			for (int i = 0; i < 3; i++)
			{
				if (point.weights[(i + 2) % 3] == 0)
				{
					long one = place(whole[i]);
					long other = place(whole[(i + 1) % 3]);
					ends.add(one);
					ends.add(other);
					edges.computeIfAbsent(List.of(one, other), key -> new LinkedHashMap<>()).put(point, point.weights[i]);
					edges.computeIfAbsent(List.of(other, one), key -> new LinkedHashMap<>()).put(point, point.weights[(i + 1) % 3]);
				}
			}
		}
		for (int face = 0; face < shown.length; face++)
		{
			if (!shown[face] || split.contains(face))
			{
				continue;
			}
			double[][] whole = corners(head, face);
			long[] at = {place(whole[0]), place(whole[1]), place(whole[2])};
			if (Arrays.stream(at).filter(ends::contains).count() < 2)
			{
				continue;
			}
			// Laid out by how much the second and third corner count, as the face can be seen from its side.
			double[][] flat = {{0, 0}, {1, 0}, {0, 1}};
			List<double[]> places = new ArrayList<>(Arrays.asList(flat));
			List<Point> made = new ArrayList<>(Arrays.asList(null, null, null));
			List<double[]> weights = new ArrayList<>(Arrays.asList(new double[]{1, 0, 0}, new double[]{0, 1, 0}, new double[]{0, 0, 1}));
			List<double[][]> lines = new ArrayList<>();
			for (int i = 0; i < 3; i++)
			{
				int next = (i + 1) % 3;
				lines.add(new double[][]{flat[i], flat[next]});
				for (Map.Entry<Point, Double> on : edges.getOrDefault(List.of(at[i], at[next]), Map.of()).entrySet())
				{
					double[] own = new double[3];
					own[i] = on.getValue();
					own[next] = 1 - on.getValue();
					places.add(new double[]{own[1], own[2]});
					made.add(on.getKey());
					weights.add(own);
				}
			}
			if (made.size() > 3)
			{
				List<int[]> triangles = triangles(places, lines);
				add(face, triangles, made.toArray(new Point[0]), weights.toArray(new double[0][]), new boolean[triangles.size()]);
			}
		}
	}

	/** Divides an area into triangles between the given points, with the lines as edges. */
	private static List<int[]> triangles(List<double[]> places, List<double[][]> lines)
	{
		int count = places.size();
		boolean[][] joined = new boolean[count][count];
		List<int[]> edges = new ArrayList<>();
		for (double[][] line : lines)
		{
			int[] on = IntStream.range(0, count).filter(i -> isOn(places.get(i), line[0], line[1])).boxed()
				.sorted(Comparator.comparingDouble(i -> apart(line[0], places.get(i)))).mapToInt(i -> i).toArray();
			for (int i = 1; i < on.length; i++)
			{
				join(joined, edges, on[i - 1], on[i]);
			}
		}
		List<int[]> others = new ArrayList<>();
		for (int one = 0; one < count; one++)
		{
			for (int other = one + 1; other < count; other++)
			{
				others.add(new int[]{one, other});
			}
		}
		others.sort(Comparator.comparingDouble(pair -> apart(places.get(pair[0]), places.get(pair[1]))));
		for (int[] pair : others)
		{
			double[] from = places.get(pair[0]);
			double[] to = places.get(pair[1]);
			boolean free = !joined[pair[0]][pair[1]];
			for (int i = 0; i < edges.size() && free; i++)
			{
				int[] edge = edges.get(i);
				double[] one = places.get(edge[0]);
				double[] other = places.get(edge[1]);
				free = edge[0] == pair[0] || edge[0] == pair[1] || edge[1] == pair[0] || edge[1] == pair[1]
					|| turn(from, to, one) > 0 == turn(from, to, other) > 0 || turn(one, other, from) > 0 == turn(one, other, to) > 0;
			}
			for (int i = 0; i < count && free; i++)
			{
				free = i == pair[0] || i == pair[1] || !isOn(places.get(i), from, to);
			}
			if (free)
			{
				join(joined, edges, pair[0], pair[1]);
			}
		}
		List<int[]> triangles = new ArrayList<>();
		for (int[] edge : edges)
		{
			for (int last = Math.max(edge[0], edge[1]) + 1; last < count; last++)
			{
				if (!joined[edge[0]][last] || !joined[edge[1]][last])
				{
					continue;
				}
				double[][] triangle = {places.get(edge[0]), places.get(edge[1]), places.get(last)};
				int third = last;
				if (turn(triangle[0], triangle[1], triangle[2]) != 0 && IntStream.range(0, count)
					.noneMatch(i -> i != edge[0] && i != edge[1] && i != third && isInside(places.get(i), triangle)))
				{
					triangles.add(new int[]{edge[0], edge[1], last});
				}
			}
		}
		return triangles;
	}

	private static void join(boolean[][] joined, List<int[]> edges, int one, int other)
	{
		if (!joined[one][other])
		{
			joined[one][other] = true;
			joined[other][one] = true;
			edges.add(new int[]{one, other});
		}
	}

	/** Adds spare points and faces to a head's parts, as copies of this piece, which none of its faces show. */
	ModelData[] spares(ModelData piece, int start)
	{
		firstSpare = start;
		int count = Math.max((points.size() - 1) / piece.getVerticesCount(), (pieces.size() - 1) / piece.getFaceCount()) + 1;
		return IntStream.range(0, count)
			.mapToObj(i -> piece.shallowCopy().cloneVertices().translate(0, -APART - i * EACH_APART, 0)).toArray(ModelData[]::new);
	}

	/** Finds the spare points in the lit head, and moves them to where they don't count towards its size. */
	void gather(Model head)
	{
		float[][] places = HeadBuilder.places(head);
		int[] spare = IntStream.range(0, head.getVerticesCount()).filter(point -> places[1][point] < -APART / 2f).toArray();
		for (int i = 0; i < points.size(); i++)
		{
			points.get(i).at = spare[i];
		}
		int other = head.getFaceIndices1()[pieces.get(0).face];
		for (float[] axis : places)
		{
			for (int point : spare)
			{
				axis[point] = axis[other];
			}
		}
	}

	/**
	 * Puts the paint on the lit head, once the hat is on it.
	 *
	 * @param skin which faces are skin
	 * @param hair which faces are hair
	 * @param unlit the unlit colour of each face
	 * @param colour the paint's colour
	 */
	void putOn(Model head, boolean[] skin, boolean[] hair, short[] unlit, int colour)
	{
		int[][] corners = HeadBuilder.corners(head);
		int[][] colours = HeadBuilder.colours(head);
		int[][] facing = HeadBuilder.facing(head);
		byte[] priorities = head.getFaceRenderPriorities();
		byte[] alpha = head.getFaceTransparencies();
		for (Point point : points)
		{
			for (int corner = 0; corner < corners.length; corner++)
			{
				point.from[corner] = corners[corner][point.face];
			}
			for (int axis = 0; axis < facing.length && facing[0] != null; axis++)
			{
				facing[axis][point.at] = facing(facing, axis, point);
			}
		}
		follow(head);
		for (int i = 0; i < pieces.size(); i++)
		{
			Piece piece = pieces.get(i);
			int face = firstSpare + i;
			if (colours[2][piece.face] == -2)
			{
				continue;
			}
			int base = unlit[piece.face] & LIGHTNESS;
			boolean flat = colours[2][piece.face] == -1;
			for (int corner = 0; corner < corners.length; corner++)
			{
				double[] weights = piece.weights[corner];
				double light = 0;
				for (int k = 0; k < corners.length; k++)
				{
					light += weights[k] * (colours[flat ? 0 : k][piece.face] & LIGHTNESS);
					corners[corner][face] = weights[k] == 1 ? corners[k][piece.face] : corners[corner][face];
				}
				if (piece.points[corner] != null)
				{
					corners[corner][face] = piece.points[corner].at;
				}
				int shade = (int) (piece.painted ? (light + 0.5) * (colour & LIGHTNESS) / Math.max(1, base) : Math.round(light));
				colours[corner][face] = (piece.painted ? colour : colours[0][piece.face]) & ~LIGHTNESS
					| Math.max(DARKEST, Math.min(LIGHTEST, shade));
			}
			if (flat)
			{
				colours[2][face] = -1;
			}
			if (priorities != null)
			{
				priorities[face] = priorities[piece.face];
			}
			skin[face] = skin[piece.face] && !piece.painted;
			hair[face] = hair[piece.face];
			alpha[face] = alpha[piece.face];
			unlit[face] = piece.painted ? (short) colour : unlit[piece.face];
		}
		pieces.forEach(piece -> colours[2][piece.face] = -2);
	}

	/** One axis of a point's normal, from those of the corners at the same length. */
	private static int facing(int[][] facing, int axis, Point point)
	{
		double sum = 0;
		for (int i = 0; i < point.from.length; i++)
		{
			int corner = point.from[i];
			double length = Math.sqrt((double) facing[0][corner] * facing[0][corner] + (double) facing[1][corner] * facing[1][corner]
				+ (double) facing[2][corner] * facing[2][corner]);
			sum += length == 0 ? 0 : point.weights[i] * facing[axis][corner] * 256 / length;
		}
		return (int) Math.round(sum);
	}

	/** Puts the new points where the head's are now. */
	void follow(Model head)
	{
		for (float[] axis : HeadBuilder.places(head))
		{
			for (Point point : points)
			{
				axis[point.at] = (float) (point.weights[0] * axis[point.from[0]] + point.weights[1] * axis[point.from[1]]
					+ point.weights[2] * axis[point.from[2]]);
			}
		}
	}

	/** The place that's made up of a face's corners by these weights. */
	private static double[] at(double[] weights, double[][] face)
	{
		return IntStream.range(0, 3).mapToDouble(axis ->
			weights[0] * face[0][axis] + weights[1] * face[1][axis] + weights[2] * face[2][axis]).toArray();
	}

	/** A key for a place. */
	private static long place(double[] at)
	{
		long key = 0;
		for (double along : at)
		{
			key = key << 21 | Math.round(along / SAME) & 0x1FFFFF;
		}
		return key;
	}

	private static double[][] corners(ModelData model, int face)
	{
		int[] points = {model.getFaceIndices1()[face], model.getFaceIndices2()[face], model.getFaceIndices3()[face]};
		return Arrays.stream(points).mapToObj(point ->
			new double[]{model.getVerticesX()[point], model.getVerticesY()[point], model.getVerticesZ()[point]}).toArray(double[][]::new);
	}

	/** Whether a face points forwards enough. */
	private static boolean isForward(double[][] face)
	{
		double x1 = face[1][0] - face[0][0];
		double y1 = face[1][1] - face[0][1];
		double z1 = face[1][2] - face[0][2];
		double x2 = face[2][0] - face[0][0];
		double y2 = face[2][1] - face[0][1];
		double z2 = face[2][2] - face[0][2];
		double x = y1 * z2 - y2 * z1;
		double y = z1 * x2 - z2 * x1;
		double z = x1 * y2 - x2 * y1;
		return -z > FORWARD * Math.sqrt(x * x + y * y + z * z);
	}

	/** Whether the areas around two faces overlap, as seen from the front. */
	private static boolean overlap(double[][] one, double[][] other)
	{
		for (int axis = 0; axis < 2; axis++)
		{
			if (Math.max(one[0][axis], Math.max(one[1][axis], one[2][axis])) <= Math.min(other[0][axis], Math.min(other[1][axis], other[2][axis]))
				|| Math.max(other[0][axis], Math.max(other[1][axis], other[2][axis])) <= Math.min(one[0][axis], Math.min(one[1][axis], one[2][axis])))
			{
				return false;
			}
		}
		return true;
	}

	/** An edge the same way round for both faces that have it, so they get exactly the same points. */
	private static double[][] inOrder(double[] one, double[] other)
	{
		boolean first = one[0] != other[0] ? one[0] < other[0] : one[1] < other[1];
		return first ? new double[][]{one, other} : new double[][]{other, one};
	}

	private static void add(List<double[]> places, double[] place)
	{
		if (places.stream().noneMatch(other -> apart(place, other) < SAME))
		{
			places.add(place);
		}
	}

	/** Where two lines cross, as seen from the front, or null. */
	@Nullable
	private static double[] crossing(double[][] edge, double[][] line)
	{
		double from = turn(line[0], line[1], edge[0]);
		double to = turn(line[0], line[1], edge[1]);
		double one = turn(edge[0], edge[1], line[0]);
		double other = turn(edge[0], edge[1], line[1]);
		if (from == to || from * to > 0 || one * other > 0)
		{
			return null;
		}
		double along = from / (from - to);
		return new double[]{edge[0][0] + (edge[1][0] - edge[0][0]) * along, edge[0][1] + (edge[1][1] - edge[0][1]) * along};
	}

	/** Twice the area of a triangle as seen from the front, with its sign for the way round. */
	private static double turn(double[] a, double[] b, double[] c)
	{
		return (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
	}

	private static double apart(double[] one, double[] other)
	{
		double x = one[0] - other[0];
		double y = one[1] - other[1];
		return Math.sqrt(x * x + y * y);
	}

	private static boolean isOn(double[] place, double[] from, double[] to)
	{
		return apart(from, place) + apart(place, to) - apart(from, to) < SAME * SAME
			|| apart(from, place) < SAME || apart(to, place) < SAME;
	}

	/** How much each corner of a triangle counts towards a place in it. */
	private static double[] weights(double[] place, double[][] triangle)
	{
		double whole = turn(triangle[0], triangle[1], triangle[2]);
		double second = turn(triangle[0], place, triangle[2]) / whole;
		double third = turn(triangle[0], triangle[1], place) / whole;
		return new double[]{1 - second - third, second, third};
	}

	private static boolean isInside(double[] place, double[][] triangle)
	{
		double whole = turn(triangle[0], triangle[1], triangle[2]);
		double least = -SAME / 10 * Math.abs(whole);
		double way = Math.signum(whole);
		return whole != 0 && turn(triangle[0], triangle[1], place) * way > least
			&& turn(triangle[1], triangle[2], place) * way > least && turn(triangle[2], triangle[0], place) * way > least;
	}

	/** How far back a face is at a place. */
	private static double back(double[] place, double[][] face)
	{
		double[] weights = weights(place, face);
		return weights[0] * face[0][2] + weights[1] * face[1][2] + weights[2] * face[2][2];
	}
}

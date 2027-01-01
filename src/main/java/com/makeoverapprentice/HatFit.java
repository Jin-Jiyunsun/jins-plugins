package com.makeoverapprentice;

import java.util.Arrays;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.runelite.api.Mesh;
import net.runelite.api.Model;
import net.runelite.api.ModelData;

/** Fits a hat to a head whose hair it wasn't made for. */
final class HatFit
{
	// How far down a hat is while it's joined to the head, to keep their points apart.
	static final int APART = 1000;

	// The height of the middle of a head, in world units.
	private static final float MIDDLE_Y = -181;
	private static final float MIDDLE_Z = -3;
	// How far inside the hat hair stays, relative to the hat's distance from the middle.
	private static final double GAP = 0.05;
	// Parts of a hat this near the middle are inside the head.
	private static final double INSIDE = 0.2;
	// Hair hangs over a hat that's less than this part as far out: everywhere on hats that are open at the top, else
	// only below the middle.
	private static final double HANGS_OVER = 0.7;
	// Hair that sticks out from under a hat by less than this height goes under it, in world units.
	private static final double SHORT = 15;
	private static final double STICKS_OUT = 3;
	// It stays if what it hangs from moved in by less than this.
	private static final double PULLED_IN = 1;
	// What hair hangs from has to move at least this far for the hair to go along as a whole.
	private static final double MOVED = 2;
	// A tail goes in less far if more than one in this many of its points would sink into the head.
	private static final int SUNK = 5;
	// Parts that are nowhere further back than this belong to the face, in world units from the middle.
	private static final double FACE = -5;
	// The face and the hair beside it stay as they are up to this far above the middle, in world units.
	private static final double BROW = 12;
	// Hair above the eyes that's further forward than this does go under closed hats, and how far in front of the skin it
	// stays at least. Further back that leaves gaps beside the ears.
	private static final double FRONT = -8;
	private static final double OFF_SKIN = 1;
	// How much further forward than the face sticks out a hat goes, as it's mostly seen at a slant.
	private static final double SLANTED = 1.5;
	// The heights of the eyes and mouth from the middle, in world units.
	private static final double EYES = -4;
	private static final double MOUTH = 8;
	// How many times values are passed on from point to point, enough for a tail's length.
	private static final int ROUNDS = 60;
	// Cat ears: how much further out than its lowest point an ear's root goes, how deep the root should be in the
	// hair, and the most an ear goes in for that.
	private static final double ROOT = 2.5;
	private static final double ROOT_DEPTH = 0.5;
	private static final double MOST_IN = 6;

	/** Faces that can be measured from the middle of the head. */
	private static final class Faces
	{
		private final int count;
		// Their corners by axis, and the highest and lowest of each face.
		private final double[][] a;
		private final double[][] b;
		private final double[][] c;
		private final double[] top;
		private final double[] bottom;

		private Faces(double[][] places, int[][] corners, int[] faces, int count)
		{
			this.count = count;
			a = at(places, corners[0], faces);
			b = at(places, corners[1], faces);
			c = at(places, corners[2], faces);
			top = new double[count];
			bottom = new double[count];
			for (int face = 0; face < count; face++)
			{
				top[face] = Math.min(a[1][face], Math.min(b[1][face], c[1][face]));
				bottom[face] = Math.max(a[1][face], Math.max(b[1][face], c[1][face]));
			}
		}

		private double[][] at(double[][] places, int[] corner, int[] faces)
		{
			double[][] at = new double[places.length][count];
			for (int axis = 0; axis < at.length; axis++)
			{
				for (int face = 0; face < count; face++)
				{
					at[axis][face] = places[axis][corner[faces[face]]];
				}
			}
			return at;
		}

		/**
		 * The distance to the nearest face in a place's direction, relative to the place's own, or Double.MAX_VALUE for
		 * none.
		 *
		 * @param level the height to measure from
		 */
		private double nearest(double x, double y, double z, double level)
		{
			return first(x, y, z, level, 1);
		}

		/** The same to the furthest face from the middle of the head, or a negative one for none. */
		private double furthest(double x, double y, double z)
		{
			return -first(x, y, z, 0, -1);
		}

		/** The least distance times the sign. */
		private double first(double x, double y, double z, double level, int sign)
		{
			double way = y - level;
			double least = Double.MAX_VALUE;
			for (int face = 0; face < count; face++)
			{
				if (way == 0 && (top[face] > level || bottom[face] < level))
				{
					// This face is above or below the line.
					continue;
				}
				double ax = a[0][face];
				double ay = a[1][face] - level;
				double az = a[2][face];
				double bx = b[0][face];
				double by = b[1][face] - level;
				double bz = b[2][face];
				double cx = c[0][face];
				double cy = c[1][face] - level;
				double cz = c[2][face];
				// The line goes through the face if these all have the same sign.
				double besideX = cy * bz - cz * by;
				double besideY = cz * bx - cx * bz;
				double besideZ = cx * by - cy * bx;
				double ofA = x * besideX + way * besideY + z * besideZ;
				double ofB = x * (ay * cz - az * cy) + way * (az * cx - ax * cz) + z * (ax * cy - ay * cx);
				if (ofA > 0 && ofB < 0 || ofA < 0 && ofB > 0)
				{
					continue;
				}
				double ofC = x * (by * az - bz * ay) + way * (bz * ax - bx * az) + z * (bx * ay - by * ax);
				double all = ofA + ofB + ofC;
				if (all != 0 && (ofA >= 0 && ofB >= 0 && ofC >= 0 || ofA <= 0 && ofB <= 0 && ofC <= 0))
				{
					double out = (ax * besideX + ay * besideY + az * besideZ) / all;
					if (out > INSIDE)
					{
						least = Math.min(least, sign * out);
					}
				}
			}
			return least;
		}

		/** The same from the middle of the head, or from the place's own height if that's lower. */
		private double nearest(double x, double y, double z)
		{
			return nearest(x, y, z, Math.max(0, y));
		}

		/** Whether there's no face straight up from the middle. */
		private boolean isOpen()
		{
			for (int face = 0; face < count; face++)
			{
				double besideY = c[2][face] * b[0][face] - c[0][face] * b[2][face];
				double ofA = -besideY;
				double ofB = -(a[2][face] * c[0][face] - a[0][face] * c[2][face]);
				double ofC = -(b[2][face] * a[0][face] - b[0][face] * a[2][face]);
				double all = ofA + ofB + ofC;
				double out = a[0][face] * (c[1][face] * b[2][face] - c[2][face] * b[1][face]) + a[1][face] * besideY
					+ a[2][face] * (c[0][face] * b[1][face] - c[1][face] * b[0][face]);
				if (all != 0 && (ofA >= 0 && ofB >= 0 && ofC >= 0 || ofA <= 0 && ofB <= 0 && ofC <= 0) && out / all > 0)
				{
					return false;
				}
			}
			return true;
		}

		/** Whether a place is inside these faces, seen from its own height. */
		private boolean encloses(double x, double y, double z)
		{
			double out = nearest(x, y, z, y);
			return out > 1 && out < Double.MAX_VALUE;
		}
	}

	// The size relative to the world's.
	private final int size;
	// The points at the three corners of the head's faces, and all of those points.
	private final int[][] corners;
	private final int[] points;
	private final Faces hat;
	// Each point's position from the middle of the head, by axis, and its original one.
	private final double[][] places;
	private double[][] before;
	// Points under the hat.
	private final boolean[] under;
	// Points that stay in place although the hat reaches there.
	private final boolean[] kept;
	// Points of the face, and how far the points that stay in place stick out of the hat.
	private final boolean[] face;
	// The head's skin, which hair stays in front of under closed hats, or null for other hats.
	@Nullable
	private Faces skin;
	private double sticksOut;
	// Whether the hat covers the whole face.
	private final boolean masked;

	private HatFit(double[][] places, int[][] corners, int[] points, Faces hat, int size)
	{
		this.places = places;
		this.corners = corners;
		this.points = points;
		this.hat = hat;
		this.size = size;
		under = new boolean[places[0].length];
		kept = new boolean[places[0].length];
		face = new boolean[places[0].length];
		masked = isAhead(EYES * size) && isAhead(MOUTH * size);
	}

	/**
	 * Whether a hat covers at least a third of the points of a band round the head, in the world.
	 *
	 * @param band which of the head's faces are the band
	 * @param down how far down the hat goes
	 */
	static boolean covers(ModelData head, boolean[] band, ModelData[] hat, int down)
	{
		double[][] places = places(head, 0, false);
		int covered = 0;
		int[] points = Meshes.points(Meshes.corners(head), IntStream.range(0, band.length).filter(face -> band[face]));
		Faces[] parts = faces(hat, down);
		for (int point : points)
		{
			covered += Arrays.stream(parts)
				.anyMatch(part -> part.nearest(places[0][point], places[1][point], places[2][point]) < Double.MAX_VALUE) ? 1 : 0;
		}
		return points.length > 0 && covered * 3 >= points.length;
	}

	/**
	 * Whether headgear covers cat ears: if it's closed at the top and over at least half of their roots, or over all of
	 * them, like other ears in the same place.
	 *
	 * @param ears the world model of the ears
	 * @param earsDown how far down they go
	 * @param hat the headgear's world models
	 * @param down how far down it goes
	 */
	static boolean coversEars(ModelData ears, int earsDown, ModelData[] hat, int down)
	{
		Faces[] parts = faces(hat, down);
		double[][] places = places(ears, earsDown, false);
		int[] all = IntStream.range(0, places[0].length).toArray();
		IntPredicate covered = point -> Arrays.stream(parts)
			.anyMatch(part -> part.furthest(places[0][point], places[1][point], places[2][point]) >= 1);
		if (Arrays.stream(all).allMatch(covered))
		{
			return true;
		}
		int[] roots = IntStream.of(-1, 1).flatMap(side -> Arrays.stream(root(places, all, side, 1))).toArray();
		return !Arrays.stream(parts).allMatch(Faces::isOpen) && Arrays.stream(roots).filter(covered).count() * 2 >= roots.length;
	}

	/** The faces of each part of a hat in the world. */
	private static Faces[] faces(ModelData[] hat, int down)
	{
		return Arrays.stream(hat).map(part -> new Faces(places(part, down, false), Meshes.corners(part),
			IntStream.range(0, part.getFaceCount()).toArray(), part.getFaceCount())).toArray(Faces[]::new);
	}

	/** The points at the root of the cat ear on one side. */
	private static int[] root(double[][] places, int[] points, int side, int size)
	{
		int[] ear = Arrays.stream(points).filter(point -> places[0][point] * side > 0).toArray();
		double lowest = Arrays.stream(ear).mapToDouble(point -> out(places, point)).min().orElse(0);
		return Arrays.stream(ear).filter(point -> out(places, point) < lowest + ROOT * size).toArray();
	}

	/** Moves each cat ear that floats over the head towards its middle, until the root is just in the hair or skin. */
	private static void rootEars(double[][] places, int[] points, Faces head, int size)
	{
		for (int side : new int[]{-1, 1})
		{
			int[] ear = Arrays.stream(points).filter(point -> places[0][point] * side > 0).toArray();
			int[] root = root(places, points, side, size);
			double gap = 0;
			for (int point : root)
			{
				double surface = head.furthest(places[0][point], places[1][point], places[2][point]);
				gap = surface < 0 ? gap : Math.max(gap, out(places, point) * (1 - surface));
			}
			double in = gap == 0 ? 0 : Math.min(MOST_IN, gap / size + ROOT_DEPTH) * size;
			double[] way = Arrays.stream(places).mapToDouble(axis -> Arrays.stream(root).mapToDouble(point -> axis[point]).average().orElse(0)).toArray();
			double length = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
			for (int axis = 0; axis < way.length && length > 0; axis++)
			{
				for (int point : ear)
				{
					places[axis][point] -= way[axis] / length * in;
				}
			}
		}
	}

	/** How far a point is from the middle of the head. */
	private static double out(double[][] places, int point)
	{
		return Math.sqrt(places[0][point] * places[0][point] + places[1][point] * places[1][point] + places[2][point] * places[2][point]);
	}

	/** Each point's position from the middle of the head, by axis. */
	private static double[][] places(Mesh<?> mesh, int down, boolean chathead)
	{
		double[][] places = new double[3][mesh.getVerticesCount()];
		for (int point = 0; point < places[0].length; point++)
		{
			places[0][point] = mesh.getVerticesX()[point];
			places[1][point] = mesh.getVerticesY()[point] + down - middleY(chathead);
			places[2][point] = mesh.getVerticesZ()[point] - middleZ(chathead);
		}
		return places;
	}

	static float middleY(boolean chathead)
	{
		return chathead ? MIDDLE_Y * HeadBuilder.CHATHEAD_SIZE + HeadBuilder.CHATHEAD_DOWN : MIDDLE_Y;
	}

	static float middleZ(boolean chathead)
	{
		return chathead ? MIDDLE_Z * HeadBuilder.CHATHEAD_SIZE + HeadBuilder.CHATHEAD_BACK : MIDDLE_Z;
	}

	/** Whether the hat is straight ahead of the middle at this height. */
	private boolean isAhead(double height)
	{
		return hat.nearest(0, height, -1, height) < Double.MAX_VALUE;
	}

	/**
	 * Brings a hat back up onto its head and moves the parts of the head outside it to just inside, except elf ears,
	 * the face and the hair beside it.
	 *
	 * @param model the head's faces, then those of elf ears, then the hat's
	 * @param ears the first ear face, or the first hat face if there are none
	 * @param start the first hat face
	 * @param end the face after the hat's last
	 * @param chathead whether it's for dialogue
	 * @param skin which of the head's faces are skin
	 * @param hair which of them are hair
	 * @param endsStay whether short ends of hair always stay out from under the hat
	 * @param catEars whether the hat is a pair of cat ears
	 * @return the hat's parts that are drawn over a head, or null for cat ears in dialogue, which hair can be in front of
	 */
	@Nullable
	static HatInFront putOn(Model model, int ears, int start, int end, boolean chathead, boolean[] skin, boolean[] hair,
		boolean endsStay, boolean catEars)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int count = model.getVerticesCount();
		float middleY = middleY(chathead);
		float middleZ = middleZ(chathead);
		int size = chathead ? HeadBuilder.CHATHEAD_SIZE : 1;
		for (int point = 0; point < count; point++)
		{
			y[point] -= y[point] > APART / 2f ? APART : 0;
		}
		double[][] places = places(model, 0, chathead);

		int[][] all = Meshes.corners(model);
		int[] shown = model.getFaceColors3();
		byte[] priorities = model.getFaceRenderPriorities();
		byte headPriority = chathead ? HeadBuilder.CHATHEAD_PRIORITY : HeadBuilder.HEAD_PRIORITY;
		// The rest is drawn behind the head, such as a lining.
		int[] over = new int[end - start];
		int overs = 0;
		for (int face = start; face < end; face++)
		{
			if (shown[face] != Meshes.HIDDEN && (priorities == null || priorities[face] >= headPriority))
			{
				over[overs++] = face;
			}
		}
		if (catEars)
		{
			int[] head = IntStream.range(0, ears).filter(face -> shown[face] != Meshes.HIDDEN).toArray();
			rootEars(places, points(all, over, overs, count), new Faces(places, all, head, head.length), size);
		}
		int[] headPoints = points(all, ears, count);
		int[][] corners = {Arrays.copyOf(all[0], ears), Arrays.copyOf(all[1], ears), Arrays.copyOf(all[2], ears)};
		HatFit fit = new HatFit(places, corners, headPoints, new Faces(places, all, over, overs), size);
		boolean[] trimmings = new boolean[ears];
		for (int face = 0; face < ears; face++)
		{
			trimmings[face] = shown[face] != Meshes.HIDDEN && !skin[face] && !hair[face];
			for (int[] corner : corners)
			{
				fit.face[corner[face]] |= shown[face] != Meshes.HIDDEN && skin[face];
			}
		}
		if (!fit.hat.isOpen())
		{
			int[] bare = IntStream.range(0, ears).filter(face -> shown[face] != Meshes.HIDDEN && skin[face]).toArray();
			fit.skin = new Faces(places, all, bare, bare.length);
		}
		fit.tuckIn(trimmings, endsStay);
		if (priorities != null)
		{
			// In dialogue and without a graphics plugin the order decides, so the hat comes after what's under it.
			int first = Byte.MAX_VALUE;
			for (int i = 0; i < overs; i++)
			{
				priorities[over[i]] = (byte) Math.max(headPriority + 1, priorities[over[i]]);
				first = Math.min(first, priorities[over[i]]);
			}
			for (int face = 0; face < start; face++)
			{
				// Headgear on the player's own head stays over cat ears.
				if ((!catEars || hair[face]) && (fit.isUnder(all[0][face]) || fit.isUnder(all[1][face]) || fit.isUnder(all[2][face])))
				{
					priorities[face] = (byte) Math.min(first - 1, priorities[face]);
				}
			}
		}
		int[] ear = new int[start - ears];
		int earFaces = 0;
		for (int face = ears; face < start; face++)
		{
			if (shown[face] != Meshes.HIDDEN)
			{
				ear[earFaces++] = face;
			}
		}
		int[] earPoints = points(all, ear, earFaces, count);
		fit.lowerEars(earPoints);
		for (int[] moved : new int[][]{headPoints, earPoints, catEars ? points(all, over, overs, count) : new int[0]})
		{
			for (int point : moved)
			{
				x[point] = (float) places[0][point];
				y[point] = (float) (middleY + places[1][point]);
				z[point] = (float) (middleZ + places[2][point]);
			}
		}
		// Clears the measured bounds.
		model.translate(0, 0, 0);
		return catEars && chathead ? null : new HatInFront(points(all, over, overs, count), Viewpoint.HAT_NEARER + SLANTED * fit.sticksOut / size);
	}

	/** Whether the hat is drawn over a point. */
	private boolean isUnder(int point)
	{
		return under[point] || kept[point];
	}

	/** The corner points of the first so many faces, each once. */
	private static int[] points(int[][] corners, int faces, int count)
	{
		int[] first = new int[faces];
		for (int face = 0; face < faces; face++)
		{
			first[face] = face;
		}
		return points(corners, first, faces, count);
	}

	/** The corner points of the first so many of the given faces, each once. */
	private static int[] points(int[][] corners, int[] faces, int howMany, int count)
	{
		boolean[] had = new boolean[count];
		int[] points = new int[count];
		int next = 0;
		for (int i = 0; i < howMany; i++)
		{
			for (int[] corner : corners)
			{
				int point = corner[faces[i]];
				if (!had[point])
				{
					had[point] = true;
					points[next++] = point;
				}
			}
		}
		return Arrays.copyOf(points, next);
	}

	/**
	 * Moves the parts of the head outside the hat to just inside.
	 *
	 * @param trimmings which faces are neither skin nor hair
	 * @param endsStay whether short ends of hair always stay out from under it
	 */
	private void tuckIn(boolean[] trimmings, boolean endsStay)
	{
		int count = under.length;
		// Whether the hat is open at the top.
		boolean open = hat.isOpen();
		double[] outs = new double[count];
		for (int point : points)
		{
			double out = hat.nearest(places[0][point], places[1][point], places[2][point]);
			outs[point] = out;
			under[point] = out < Double.MAX_VALUE && (out > HANGS_OVER || !open && places[1][point] <= 0);
		}
		keep(trimmings, outs);
		int[] group = groups(corners, under);
		boolean[] loose = new boolean[count];
		for (int point : points)
		{
			loose[group[point]] |= outs[point] == Double.MAX_VALUE;
		}
		before = new double[][]{places[0].clone(), places[1].clone(), places[2].clone()};
		// How far each point of overhanging hair has moved.
		double[][] moved = new double[places.length][count];
		boolean any = false;
		for (int point : points)
		{
			// Hair hangs over the hat only if some of it ends past the hat.
			under[point] |= !loose[group[point]];
			if (under[point] && outs[point] < 1 + GAP)
			{
				moveIn(point, outs[point] * (1 - GAP));
				for (int axis = 0; axis < moved.length && outs[point] < HANGS_OVER; axis++)
				{
					moved[axis][point] = places[axis][point] - before[axis][point];
					any |= moved[axis][point] != 0;
				}
			}
		}
		if (!open)
		{
			follow(moved, any, endsStay);
		}
		// Faces can still stick out between tucked corners where the hat bends inwards.
		for (int face = 0; face < corners[0].length; face++)
		{
			for (int i = 0; i < corners.length && under[corners[0][face]] && under[corners[1][face]] && under[corners[2][face]]; i++)
			{
				int from = corners[i][face];
				int to = corners[(i + 1) % corners.length][face];
				double out = hat.nearest((places[0][from] + places[0][to]) / 2, (places[1][from] + places[1][to]) / 2,
					(places[2][from] + places[2][to]) / 2);
				if (out < 1)
				{
					moveIn(from, out * (1 - GAP));
					moveIn(to, out * (1 - GAP));
				}
			}
		}
	}

	/**
	 * Leaves trimmings, such as hair ties and feathers, in place if more of their points are past the hat than stick
	 * out through it, along with the hair that only hangs from them.
	 *
	 * @param trimmings which faces are neither skin nor hair
	 * @param outs the hat's distance relative to each point's
	 */
	private void keep(boolean[] trimmings, double[] outs)
	{
		int count = under.length;
		// The corners of only the trimmings.
		int[][] own = new int[corners.length][trimmings.length];
		boolean[] trims = new boolean[count];
		for (int face = 0; face < trimmings.length; face++)
		{
			for (int i = 0; i < corners.length && trimmings[face]; i++)
			{
				own[i][face] = corners[i][face];
				trims[corners[i][face]] = true;
			}
		}
		int[] trimming = groups(own, new boolean[count]);
		int[] past = new int[count];
		boolean[] back = new boolean[count];
		for (int point : points)
		{
			if (trims[point])
			{
				// Ribbons that hang down past the hat don't count.
				past[trimming[point]] += outs[point] == Double.MAX_VALUE && places[1][point] > 0 ? 0 : past(outs[point]);
				back[trimming[point]] |= places[2][point] > FACE * size;
			}
		}
		for (int point : points)
		{
			kept[point] = trims[point] && past[trimming[point]] > 0 && back[trimming[point]];
			face[point] |= trims[point] && !back[trimming[point]];
		}

		int[] rest = groups(corners, kept);
		boolean[] hangs = new boolean[count];
		for (int face = 0; face < corners[0].length; face++)
		{
			for (int[] corner : corners)
			{
				hangs[rest[corner[face]]] |= kept[corners[0][face]] || kept[corners[1][face]] || kept[corners[2][face]];
			}
		}
		Arrays.fill(past, 0);
		for (int point : points)
		{
			past[rest[point]] += past(outs[point]);
			// The rest of the head has some points inside the hat.
			hangs[rest[point]] &= outs[point] < 1 || outs[point] == Double.MAX_VALUE;
		}
		for (int point : points)
		{
			kept[point] |= hangs[rest[point]] && past[rest[point]] > 0;
			under[point] &= !kept[point];
			outs[point] = kept[point] ? Double.MAX_VALUE : outs[point];
		}
	}

	/** Whether a point is past the hat, inside it or sticking out through it: 1, 0 or -1. */
	private static int past(double out)
	{
		return out == Double.MAX_VALUE ? 1 : out < 1 ? -1 : 0;
	}

	/**
	 * Moves hair that comes out from under the hat along with what it hangs from, and short ends under the hat.
	 *
	 * @param moved how far the points of overhanging hair have moved
	 * @param any whether there are any
	 * @param endsStay whether short ends stay where they are
	 */
	private void follow(double[][] moved, boolean any, boolean endsStay)
	{
		int count = under.length;
		int[] group = groups(corners, under);
		// Points out from under the hat, each paired with a neighbour under it: at most two per face.
		int[] hanging = new int[2 * corners[0].length];
		int[] tops = new int[hanging.length];
		int pairs = 0;
		for (int face = 0; face < corners[0].length; face++)
		{
			for (int[] corner : corners)
			{
				for (int i = 0; i < corners.length && !under[corner[face]]; i++)
				{
					if (under[corners[i][face]])
					{
						hanging[pairs] = corner[face];
						tops[pairs++] = corners[i][face];
					}
				}
			}
		}
		// By group: how much further out it is than what it hangs from, and how far that moved in.
		double[] out = new double[count];
		double[] pulled = new double[count];
		int[] tied = new int[count];
		for (int pair = 0; pair < pairs; pair++)
		{
			int part = group[hanging[pair]];
			double top = Math.hypot(places[0][tops[pair]], places[2][tops[pair]]);
			pulled[part] += Math.hypot(before[0][tops[pair]], before[2][tops[pair]]) - top;
			out[part] += Math.hypot(before[0][hanging[pair]], before[2][hanging[pair]]) - top;
			tied[part]++;
		}
		double[] highest = new double[count];
		double[] lowest = new double[count];
		Arrays.fill(highest, Double.MAX_VALUE);
		Arrays.fill(lowest, -Double.MAX_VALUE);
		for (int point : points)
		{
			highest[group[point]] = Math.min(highest[group[point]], places[1][point]);
			lowest[group[point]] = Math.max(lowest[group[point]], places[1][point]);
		}
		boolean[] keeps = new boolean[count];
		for (int point : points)
		{
			keeps[group[point]] |= kept[point];
		}
		boolean[] stays = new boolean[count];
		boolean all = true;
		for (int point : points)
		{
			int part = group[point];
			stays[point] = endsStay || under[point] || isStill(point) || keeps[part] || pulled[part] < PULLED_IN * size * tied[part]
				|| out[part] <= STICKS_OUT * size * tied[part] || lowest[part] - highest[part] > SHORT * size;
			all &= stays[point];
		}
		boolean[] gone = moveTails(group, hanging, tops, pairs, stays, keeps);
		if (any)
		{
			spread(moved, under);
		}
		for (int point : points)
		{
			for (int axis = 0; axis < places.length && !isUnder(point) && !isStill(point) && !gone[point]; axis++)
			{
				places[axis][point] += moved[axis][point];
			}
		}
		if (!all)
		{
			spread(places, stays);
		}
	}

	/**
	 * Moves hair that only hangs from tucked-in hair, such as a high ponytail, straight in as a whole, without sinking
	 * into the head.
	 *
	 * @param group which points hang together, as given by groups
	 * @param hanging points out from under the hat
	 * @param tops the neighbour under the hat for each of those
	 * @param pairs how many pairs of the two there are
	 * @param stays which points don't go under the hat
	 * @param keeps by group, whether some of it has to stay
	 * @return which points have moved along
	 */
	private boolean[] moveTails(int[] group, int[] hanging, int[] tops, int pairs, boolean[] stays, boolean[] keeps)
	{
		int count = under.length;
		// By group: the average distance in, and whether some of what it hangs from stayed.
		double[] inX = new double[count];
		double[] inZ = new double[count];
		int[] tied = new int[count];
		boolean[] held = keeps.clone();
		for (int pair = 0; pair < pairs; pair++)
		{
			int tail = group[hanging[pair]];
			double x = before[0][tops[pair]];
			double y = before[1][tops[pair]];
			double z = before[2][tops[pair]];
			double wayX = places[0][tops[pair]] - x;
			double wayY = places[1][tops[pair]] - y;
			double wayZ = places[2][tops[pair]] - z;
			held[tail] |= wayX * wayX + wayY * wayY + wayZ * wayZ < MOVED * MOVED * size * size;
			double out = held[tail] ? 1 : hat.nearest(x, y, z, y);
			if (out == Double.MAX_VALUE)
			{
				// Nothing of a slanted hat can be level with it, so it goes in as far as what it hangs from did.
				out = Math.hypot(places[0][tops[pair]], places[2][tops[pair]]) / Math.max(1, Math.hypot(x, z));
			}
			double part = Math.max(0, 1 - out);
			inX[tail] -= x * part;
			inZ[tail] -= z * part;
			tied[tail]++;
		}
		boolean[] goes = new boolean[count];
		boolean any = false;
		for (int tail = 0; tail < count; tail++)
		{
			if (stays[tail] && !held[tail] && tied[tail] > 0)
			{
				double down = 0;
				for (int pair = 0; pair < pairs; pair++)
				{
					down += group[hanging[pair]] == tail ? places[1][tops[pair]] - before[1][tops[pair]] : 0;
				}
				moveTail(group, tail, inX[tail] / tied[tail], down / tied[tail], inZ[tail] / tied[tail], goes);
				any = true;
			}
		}
		if (any)
		{
			widen(hanging, tops, pairs, goes);
		}
		return goes;
	}

	/**
	 * Moves one tail.
	 *
	 * @param x how far to move it sideways
	 * @param down how far what it hangs from moved down
	 * @param z how far to move it back
	 * @param goes gets the points it's made of
	 */
	private void moveTail(int[] group, int tail, double x, double down, double z, boolean[] goes)
	{
		int[] rest = new int[corners[0].length];
		int rests = 0;
		for (int face = 0; face < rest.length; face++)
		{
			if (group[corners[0][face]] != tail && group[corners[1][face]] != tail && group[corners[2][face]] != tail)
			{
				rest[rests++] = face;
			}
		}
		Faces head = new Faces(places, corners, rest, rests);
		int[] own = new int[points.length];
		// Points that aren't inside the head yet come first.
		int outside = 0;
		int owns = 0;
		for (int point : points)
		{
			if (group[point] == tail)
			{
				own[owns++] = point;
				if (!head.encloses(before[0][point], before[1][point], before[2][point]))
				{
					own[owns - 1] = own[outside];
					own[outside++] = point;
				}
			}
		}
		double y = 0;
		if (sunk(head, own, outside, x, z, 1) * SUNK > owns)
		{
			// Stops where it touches the head, and goes down with what it hangs from.
			double part = 0;
			for (double step = 0.5; step > 0.01; step /= 2)
			{
				part += sunk(head, own, outside, x, z, part + step) == 0 ? step : 0;
			}
			x *= part;
			y = down;
			z *= part;
		}
		for (int i = 0; i < owns; i++)
		{
			int point = own[i];
			goes[point] = true;
			places[0][point] = before[0][point] + x;
			places[1][point] = before[1][point] + y;
			places[2][point] = before[2][point] + z;
		}
	}

	/** How many of these points end up inside the rest of the head after this part of the way. */
	private int sunk(Faces head, int[] own, int outside, double x, double z, double part)
	{
		int sunk = 0;
		for (int i = 0; i < outside; i++)
		{
			int point = own[i];
			sunk += head.encloses(before[0][point] + x * part, before[1][point], before[2][point] + z * part) ? 1 : 0;
		}
		return sunk;
	}

	/** Makes hair that's moved along widen right where it comes out from under the hat, not only at its next points. */
	private void widen(int[] hanging, int[] tops, int pairs, boolean[] goes)
	{
		double[] rim = new double[under.length];
		double[][] widened = new double[under.length][];
		for (int pair = 0; pair < pairs; pair++)
		{
			int point = hanging[pair];
			if (!goes[point])
			{
				continue;
			}
			double[] top = new double[places.length];
			double[] way = new double[places.length];
			for (int axis = 0; axis < top.length; axis++)
			{
				top[axis] = before[axis][tops[pair]] + (places[axis][point] - before[axis][point]);
				way[axis] = places[axis][point] - top[axis];
			}
			double part = 0;
			for (double step = 0.5; step > 0.01; step /= 2)
			{
				double far = part + step;
				part += hat.nearest(top[0] + way[0] * far, top[1] + way[1] * far, top[2] + way[2] * far) < Double.MAX_VALUE ? step : 0;
			}
			if (widened[point] == null || part > rim[point])
			{
				rim[point] = part;
				widened[point] = new double[]{top[0] + way[0] * part, top[1] + way[1] * part, top[2] + way[2] * part};
			}
		}
		for (int point : points)
		{
			for (int axis = 0; axis < places.length && widened[point] != null; axis++)
			{
				places[axis][point] = widened[point][axis];
			}
		}
	}

	/** Averages each point with its neighbours, over and over, except for points that stay. */
	private void spread(double[][] values, boolean[] stays)
	{
		// The neighbours of each moving point, in one list.
		int[] starts = new int[under.length + 1];
		for (int[] corner : corners)
		{
			for (int point : corner)
			{
				starts[point + 1] += stays[point] ? 0 : corners.length - 1;
			}
		}
		int[] free = new int[points.length];
		int frees = 0;
		for (int point = 0; point < under.length; point++)
		{
			if (starts[point + 1] > 0)
			{
				free[frees++] = point;
			}
			starts[point + 1] += starts[point];
		}
		int[] next = new int[starts[under.length]];
		int[] filled = starts.clone();
		for (int face = 0; face < corners[0].length; face++)
		{
			for (int i = 0; i < corners.length; i++)
			{
				int point = corners[i][face];
				for (int other = 1; other < corners.length && !stays[point]; other++)
				{
					next[filled[point]++] = corners[(i + other) % corners.length][face];
				}
			}
		}
		double[] averages = new double[frees];
		for (double[] axis : values)
		{
			for (int round = 0; round < ROUNDS; round++)
			{
				for (int i = 0; i < frees; i++)
				{
					int from = starts[free[i]];
					int to = starts[free[i] + 1];
					double sum = 0;
					for (int j = from; j < to; j++)
					{
						sum += axis[next[j]];
					}
					averages[i] = sum / (to - from);
				}
				for (int i = 0; i < frees; i++)
				{
					axis[free[i]] = averages[i];
				}
			}
		}
	}

	/**
	 * Groups of connected points, leaving out those under a hat: each point gets the number of one of its group's
	 * points.
	 */
	static int[] groups(int[][] corners, boolean[] under)
	{
		int[] group = new int[under.length];
		for (int point = 0; point < group.length; point++)
		{
			group[point] = point;
		}
		for (int face = 0; face < corners[0].length; face++)
		{
			for (int i = 0; i < corners.length; i++)
			{
				int a = corners[i][face];
				int b = corners[(i + 1) % corners.length][face];
				if (!under[a] && !under[b])
				{
					a = first(group, a);
					b = first(group, b);
					group[Math.max(a, b)] = Math.min(a, b);
				}
			}
		}
		for (int point = 0; point < group.length; point++)
		{
			group[point] = first(group, point);
		}
		return group;
	}

	/** The current first point of a point's group. */
	private static int first(int[] group, int point)
	{
		while (group[point] != point)
		{
			group[point] = group[group[point]];
			point = group[point];
		}
		return point;
	}

	/** Moves a point to this many times its distance from the middle, unless it stays in place. */
	private void moveIn(int point, double times)
	{
		if (isStill(point))
		{
			double stays = inFrontOfSkin(point, times);
			keepOut(point, stays - times);
			for (int axis = 0; axis < places.length && stays < 1; axis++)
			{
				places[axis][point] *= stays;
			}
			return;
		}
		double level = Math.max(0, places[1][point]);
		places[0][point] *= times;
		places[1][point] = level + (places[1][point] - level) * times;
		places[2][point] *= times;
	}

	/** How many times as far from the middle a point beside the face goes: this many, but more to stay in front of the skin. */
	private double inFrontOfSkin(int point, double times)
	{
		if (skin == null || face[point] || before[1][point] > EYES * size || before[2][point] > FRONT * size)
		{
			return 1;
		}
		double surface = skin.furthest(places[0][point], places[1][point], places[2][point]);
		return surface < 0 ? 1 : Math.min(1, Math.max(times, surface + OFF_SKIN * size / out(places, point)));
	}

	/** Brings the hat forward for a point that stays this much of its distance further out than it should. */
	private void keepOut(int point, double part)
	{
		double up = Math.min(0, places[1][point]);
		double away = Math.sqrt(places[0][point] * places[0][point] + up * up + places[2][point] * places[2][point]);
		sticksOut = Math.max(sticksOut, away * part);
	}

	/** Whether a point is part of the face or the hair beside it, which stay as they are unless a mask covers it. */
	private boolean isStill(int point)
	{
		return !masked && before[1][point] > -BROW * size && (face[point] || before[2][point] < 0);
	}

	/** Lowers elf ears to go under a brim. */
	private void lowerEars(int[] ears)
	{
		// The lowest point of each ear.
		double[] bottom = new double[2];
		for (int point : ears)
		{
			int side = places[0][point] < 0 ? 0 : 1;
			bottom[side] = Math.max(bottom[side], places[1][point]);
		}
		for (int face = 0; face < hat.count && ears.length > 0; face++)
		{
			double[] a = {hat.a[0][face], hat.a[1][face], hat.a[2][face]};
			double[] up = Viewpoint.cross(new double[]{hat.b[0][face] - a[0], hat.b[1][face] - a[1], hat.b[2][face] - a[2]},
				new double[]{hat.c[0][face] - a[0], hat.c[1][face] - a[1], hat.c[2][face] - a[2]});
			if (2 * up[1] * up[1] < Viewpoint.dot(up, up))
			{
				// Too steep to be a brim.
				continue;
			}
			for (int point : ears)
			{
				double brim = a[1] - (up[0] * (places[0][point] - a[0]) + up[2] * (places[2][point] - a[2])) / up[1];
				if (brim > places[1][point] && brim < bottom[places[0][point] < 0 ? 0 : 1] && isAbove(face, places[0][point], places[2][point]))
				{
					places[1][point] = brim + size;
				}
			}
		}
	}

	/** Whether a place is straight above or below one of the hat's faces, edges included. */
	private boolean isAbove(int face, double x, double z)
	{
		double[][] around = {{hat.a[0][face], hat.a[2][face]}, {hat.b[0][face], hat.b[2][face]}, {hat.c[0][face], hat.c[2][face]}};
		double most = 0;
		double least = 0;
		for (int i = 0; i < around.length; i++)
		{
			double[] from = around[i];
			double[] to = around[(i + 1) % around.length];
			double left = (to[0] - from[0]) * (z - from[1]) - (to[1] - from[1]) * (x - from[0]);
			most = Math.max(most, left);
			least = Math.min(least, left);
		}
		return most == 0 || least == 0;
	}
}

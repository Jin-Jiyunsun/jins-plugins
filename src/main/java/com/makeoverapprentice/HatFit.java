package com.makeoverapprentice;

import java.util.Arrays;
import net.runelite.api.Model;

/** Puts a hat on a head whose hair it wasn't made for. */
final class HatFit
{
	// How far down a hat goes before it's joined to the head, as points in the same place become one.
	static final int APART = 1000;

	// The middle of a head, in the world's units.
	private static final float MIDDLE_Y = -181;
	private static final float MIDDLE_Z = -3;
	// How far inside a hat the hair stays, as a part of how far out the hat is.
	private static final double GAP = 0.05;
	// Parts of a hat this near the middle are inside the head, so nothing goes under them.
	private static final double INSIDE = 0.2;
	// Where a hat is less than this part as far out as the hair, that hangs over it: all round if the hat is open at the
	// top, such as a headband, and otherwise only below the middle, such as over a mask.
	private static final double HANGS_OVER = 0.7;
	// Hair of less than this height that sticks out more than this from under a hat goes under it, in the world's units.
	private static final double SHORT = 15;
	private static final double STICKS_OUT = 3;
	// It stays if what it hangs from is moved in by less than this.
	private static final double PULLED_IN = 1;
	// What hair hangs from has to be moved at least this far for it to go along as a whole.
	private static final double MOVED = 2;
	// A tail goes in less far if more than one in this many of its points would end up inside the head.
	private static final int SUNK = 5;
	// What's nowhere further back than this is part of the face, such as the eyes, in the world's units from the middle.
	private static final double FACE = -5;
	// How many times to pass things on from point to point, enough for the length of a tail.
	private static final int ROUNDS = 60;

	/** Faces that can be asked how far out they are in some direction from the middle of the head. */
	private static final class Faces
	{
		private final int count;
		// Where their corners are, and how high the highest and lowest of those.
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
		 * How many times as far out as a place the nearest of these is there, as seen from its own height, or from the
		 * middle if that's what it's compared with. The most there is if there's none in that direction.
		 */
		private double nearest(double x, double y, double z, double level)
		{
			double way = y - level;
			double least = Double.MAX_VALUE;
			for (int face = 0; face < count; face++)
			{
				if (way == 0 && (top[face] > level || bottom[face] < level))
				{
					// Straight out at that height goes under or over it.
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
				// All to the same side if the way out goes through the face.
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
						least = Math.min(least, out);
					}
				}
			}
			return least;
		}

		/** The same as seen from the middle of the head, or for places below that from their own height, as the neck goes down. */
		private double nearest(double x, double y, double z)
		{
			return nearest(x, y, z, Math.max(0, y));
		}

		/** Whether none of these is straight up from the middle. */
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

		/** Whether a place is inside what these enclose, as seen from its own height. */
		private boolean encloses(double x, double y, double z)
		{
			double out = nearest(x, y, z, y);
			return out > 1 && out < Double.MAX_VALUE;
		}
	}

	// How many times larger it all is than in the world.
	private final int size;
	// The points at each of the three corners of the head's faces, and all of those points.
	private final int[][] corners;
	private final int[] points;
	private final Faces hat;
	// Where each point is from the middle of the head, by axis, and where it was before any were moved.
	private final double[][] places;
	private double[][] before;
	// Which points are under the hat.
	private final boolean[] under;
	// Which points stay as they are although the hat reaches there.
	private final boolean[] kept;

	private HatFit(double[][] places, int[][] corners, int[] points, Faces hat, int size)
	{
		this.places = places;
		this.corners = corners;
		this.points = points;
		this.hat = hat;
		this.size = size;
		under = new boolean[places[0].length];
		kept = new boolean[places[0].length];
	}

	/**
	 * Brings a hat back up onto its head, and moves what of the head is outside it to just inside. Only elf ears stay as
	 * they are, so they stick out through it.
	 *
	 * @param model the head's faces, then those of elf ears, then the hat's
	 * @param ears the first of the ears' faces, or of the hat's if there are none
	 * @param start the first of the hat's faces
	 * @param end the first face after them
	 * @param chathead whether it's for dialogue rather than the world
	 * @param skin which of the head's faces are skin
	 * @param hair which of them are hair
	 * @return the points of those parts of the hat that the game draws over a head
	 */
	static int[] putOn(Model model, int ears, int start, int end, boolean chathead, boolean[] skin, boolean[] hair)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int count = model.getVerticesCount();
		float middleY = chathead ? MIDDLE_Y * HeadBuilder.CHATHEAD_SIZE + HeadBuilder.CHATHEAD_DOWN : MIDDLE_Y;
		float middleZ = chathead ? MIDDLE_Z * HeadBuilder.CHATHEAD_SIZE + HeadBuilder.CHATHEAD_BACK : MIDDLE_Z;
		int size = chathead ? HeadBuilder.CHATHEAD_SIZE : 1;
		double[][] places = new double[3][count];
		for (int point = 0; point < count; point++)
		{
			y[point] -= y[point] > APART / 2f ? APART : 0;
			places[0][point] = x[point];
			places[1][point] = y[point] - middleY;
			places[2][point] = z[point] - middleZ;
		}

		int[][] all = {model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
		int[] shown = model.getFaceColors3();
		byte[] priorities = model.getFaceRenderPriorities();
		byte headPriority = chathead ? HeadBuilder.CHATHEAD_PRIORITY : HeadBuilder.HEAD_PRIORITY;
		// The rest is drawn before the head, such as a lining, so it's behind the hair.
		int[] over = new int[end - start];
		int overs = 0;
		for (int face = start; face < end; face++)
		{
			if (shown[face] != -2 && (priorities == null || priorities[face] >= headPriority))
			{
				over[overs++] = face;
			}
		}
		int[] headPoints = points(all, ears, count);
		int[][] corners = {Arrays.copyOf(all[0], ears), Arrays.copyOf(all[1], ears), Arrays.copyOf(all[2], ears)};
		HatFit fit = new HatFit(places, corners, headPoints, new Faces(places, all, over, overs), size);
		boolean[] trimmings = new boolean[ears];
		for (int face = 0; face < ears; face++)
		{
			trimmings[face] = shown[face] != -2 && !skin[face] && !hair[face];
		}
		fit.tuckIn(trimmings);
		if (priorities != null)
		{
			// In dialogue and without a graphics plugin only the order counts, so the hat comes after what's under it.
			int first = Byte.MAX_VALUE;
			for (int i = 0; i < overs; i++)
			{
				priorities[over[i]] = (byte) Math.max(headPriority + 1, priorities[over[i]]);
				first = Math.min(first, priorities[over[i]]);
			}
			for (int face = 0; face < start; face++)
			{
				if (fit.isUnder(all[0][face]) || fit.isUnder(all[1][face]) || fit.isUnder(all[2][face]))
				{
					priorities[face] = (byte) Math.min(first - 1, priorities[face]);
				}
			}
		}
		int[] ear = new int[start - ears];
		int earFaces = 0;
		for (int face = ears; face < start; face++)
		{
			if (shown[face] != -2)
			{
				ear[earFaces++] = face;
			}
		}
		int[] earPoints = points(all, ear, earFaces, count);
		fit.lowerEars(earPoints);
		for (int[] moved : new int[][]{headPoints, earPoints})
		{
			for (int point : moved)
			{
				x[point] = (float) places[0][point];
				y[point] = (float) (middleY + places[1][point]);
				z[point] = (float) (middleZ + places[2][point]);
			}
		}
		// Forgets how large it was before.
		model.translate(0, 0, 0);
		return points(all, over, overs, count);
	}

	/** Whether the hat is drawn over a point. */
	private boolean isUnder(int point)
	{
		return under[point] || kept[point];
	}

	/** The points at the corners of the first so many faces, each once. */
	private static int[] points(int[][] corners, int faces, int count)
	{
		int[] first = new int[faces];
		for (int face = 0; face < faces; face++)
		{
			first[face] = face;
		}
		return points(corners, first, faces, count);
	}

	/** The points at the corners of the first so many of the given faces, each once. */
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
	 * Moves what of the head is outside the hat to just inside.
	 *
	 * @param trimmings which faces are neither skin nor hair
	 */
	private void tuckIn(boolean[] trimmings)
	{
		int count = under.length;
		// Whether there's nothing of it straight up from the middle.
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
		// How far the hair is moved that hung far out.
		double[][] moved = new double[places.length][count];
		boolean any = false;
		for (int point : points)
		{
			// Hair that hangs over it has an end somewhere past the hat, or it's in the middle of what's under it.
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
			follow(moved, any);
		}
		// Where the hat bends inwards, faces can still stick out between corners that are under it.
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
	 * Has trimmings, such as a hair tie or a feather, stay as they are if they're more out past the hat than they stick out
	 * through it, and so does the hair that only hangs from them. The hat then counts as not reaching there.
	 *
	 * @param trimmings which faces are neither skin nor hair
	 * @param outs how many times as far out as each point the hat is
	 */
	private void keep(boolean[] trimmings, double[] outs)
	{
		int count = under.length;
		// The corners of only the trimmings, as the other faces have just one point here.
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
				// Ribbons that hang down past every hat don't count.
				past[trimming[point]] += outs[point] == Double.MAX_VALUE && places[1][point] > 0 ? 0 : past(outs[point]);
				back[trimming[point]] |= places[2][point] > FACE * size;
			}
		}
		for (int point : points)
		{
			kept[point] = trims[point] && past[trimming[point]] > 0 && back[trimming[point]];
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
			// The rest of the head has some of it inside the hat.
			hangs[rest[point]] &= outs[point] < 1 || outs[point] == Double.MAX_VALUE;
		}
		for (int point : points)
		{
			kept[point] |= hangs[rest[point]] && past[rest[point]] > 0;
			under[point] &= !kept[point];
			outs[point] = kept[point] ? Double.MAX_VALUE : outs[point];
		}
	}

	/** Counts a point as past the hat, inside it or sticking out through it: 1, 0 or -1. */
	private static int past(double out)
	{
		return out == Double.MAX_VALUE ? 1 : out < 1 ? -1 : 0;
	}

	/**
	 * Has hair that comes out from under the hat go along with what it hangs from. If there's only a little that sticks
	 * out, it goes under the hat as well.
	 *
	 * @param moved how far the points have been moved that hung far out
	 * @param any whether there are any
	 */
	private void follow(double[][] moved, boolean any)
	{
		int count = under.length;
		int[] group = groups(corners, under);
		// Points that are out from under the hat, and for each one next to it that's under it: two for a face at most.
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
		// By group: how much further out it is than what it hangs from, and how far that has been moved in.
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
			stays[point] = under[point] || keeps[part] || pulled[part] < PULLED_IN * size * tied[part]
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
			for (int axis = 0; axis < places.length && !isUnder(point) && !gone[point]; axis++)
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
	 * Has hair that only hangs from what's been moved in, such as a high ponytail, go straight in as a whole, so it comes
	 * out from under the hat as thick as it is. It doesn't go so far that it sinks into the head.
	 *
	 * @param group which points hang together, as given by groups
	 * @param hanging points that are out from under the hat
	 * @param tops for each of those one next to it that's under it
	 * @param pairs how many there are of both
	 * @param stays which points don't go under the hat
	 * @param keeps by group, whether some of it isn't to be moved
	 * @return which points have gone along
	 */
	private boolean[] moveTails(int[] group, int[] hanging, int[] tops, int pairs, boolean[] stays, boolean[] keeps)
	{
		int count = under.length;
		// By group: how far in what it hangs from has to go on average, and whether some of that has stayed.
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
			double part = held[tail] ? 0 : Math.max(0, 1 - hat.nearest(x, y, z, y));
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
	 * Moves one such tail.
	 *
	 * @param x how far it's to go across
	 * @param down how far what it hangs from has gone down
	 * @param z how far it's to go back
	 * @param goes gets which points it's made of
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
		// Those that aren't inside the head yet come first.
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
			// Only until it touches the head, and down with what it hangs from.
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

	/** How many of these points come to be inside the rest of the head by going this part of the way. */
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

	/** Has the hair that's gone along widen right where it's out from under the hat, not only at its next points. */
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

	/** Gives each point the average of those next to it, over and over, but for those that stay as they are. */
	private void spread(double[][] values, boolean[] stays)
	{
		// The points next to each of those that don't, one after the other.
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

	/** Which points hang together, but for those under a hat: for each the number of its group, which is one of its points. */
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

	/** The first point of the group a point is in so far. */
	private static int first(int[] group, int point)
	{
		while (group[point] != point)
		{
			group[point] = group[group[point]];
			point = group[point];
		}
		return point;
	}

	/** Brings a point to so many times as far out. */
	private void moveIn(int point, double times)
	{
		double level = Math.max(0, places[1][point]);
		places[0][point] *= times;
		places[1][point] = level + (places[1][point] - level) * times;
		places[2][point] *= times;
	}

	/** Has elf ears go under a brim instead of up through it. */
	private void lowerEars(int[] ears)
	{
		// How far down each of the two reaches.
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

	/** Whether a place is right above or below one of the hat's faces, its edges included. */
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

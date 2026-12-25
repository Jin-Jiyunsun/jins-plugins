package com.makeoverapprentice;

import java.util.Arrays;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import net.runelite.api.Model;

/** Finds the best place inside the worn head for a small triangle that mustn't be seen, between points of the player's own. */
class InsideHead
{
	// Sides to look from: all around at three heights, and from above. The camera is never much below a head.
	private static final int[] TILTS = {-10, 20, 50};
	private static final int TURNS = 8;
	// Of each, the way to it, and the ways to the right and up as seen from there.
	private static final double[][][] SIDES = new double[TILTS.length * TURNS + 1][][];
	// From how many of those a corner can be seen at most, and if that leaves too few of them.
	private static final int MOST_SEEN = 2;
	private static final int MOST_SEEN_AT_ALL = 12;
	private static final int ENOUGH = 8;
	// What being seen from a side counts for, as units of size.
	private static final int CORNER_SEEN = 6;
	private static final int MIDDLE_SEEN = 12;
	// What a unit away from the middle of the head counts for.
	private static final double AWAY = 0.2;
	private static final int MIDDLE_HEIGHT = 181;
	// Closer than this in front of a point doesn't count as covering it.
	private static final double NEAR = 0.3;
	// How large the triangle is at least: the square of twice its size.
	private static final double LEAST_SIZE = 1;
	// How many of the best triangles have their middle checked as well.
	private static final int TRIES = 8;

	static
	{
		for (int i = 0; i < SIDES.length; i++)
		{
			double tilt = Math.toRadians(i / TURNS < TILTS.length ? TILTS[i / TURNS] : 90);
			double turn = 2 * Math.PI * (i % TURNS + (i / TURNS % 2) / 2.0) / TURNS;
			SIDES[i] = new double[][]{
				{Math.cos(tilt) * Math.sin(turn), -Math.sin(tilt), Math.cos(tilt) * Math.cos(turn)},
				{Math.cos(turn), 0, -Math.sin(turn)},
				{Math.sin(tilt) * Math.sin(turn), Math.cos(tilt), Math.sin(tilt) * Math.cos(turn)}};
		}
	}

	private final int[] faces;
	private final int[][] corners;
	private final float[] x;
	private final float[] y;
	private final float[] z;
	// The points as seen from a side: how far right, how far up and how near.
	private final float[] seenAt;
	// The same of the corners of the faces that face it: a, b and c after each other.
	private final float[] flat;

	/** Takes the faces of the worn head that show, and where its points are at rest. */
	InsideHead(Model head, IntPredicate shows, float[] x, float[] y, float[] z)
	{
		corners = HeadBuilder.corners(head);
		faces = IntStream.range(0, head.getFaceCount()).filter(shows).toArray();
		flat = new float[faces.length * 9];
		seenAt = new float[x.length * 3];
		this.x = x;
		this.y = y;
		this.z = z;
	}

	/** The three of these points that a triangle between is seen least of, or null if all can be seen. */
	int[] find(int[] points, float[] pointX, float[] pointY, float[] pointZ)
	{
		double[][] places = new double[points.length][];
		for (int i = 0; i < points.length; i++)
		{
			places[i] = new double[]{pointX[points[i]], pointY[points[i]], pointZ[points[i]]};
		}
		int most = MOST_SEEN;
		int[] seen = seen(places, most);
		if (Arrays.stream(seen).filter(from -> from <= MOST_SEEN).count() < ENOUGH)
		{
			most = MOST_SEEN_AT_ALL;
			seen = seen(places, most);
		}
		double[] scores = new double[TRIES];
		Arrays.fill(scores, Double.MAX_VALUE);
		int[][] best = new int[TRIES][];
		for (int a = 0; a < places.length; a++)
		{
			for (int b = a + 1; b < places.length && seen[a] <= most; b++)
			{
				double one = seen[b] <= most ? apart(places[a], places[b]) : Double.MAX_VALUE;
				for (int c = b + 1; c < places.length && one < scores[TRIES - 1]; c++)
				{
					if (seen[c] > most)
					{
						continue;
					}
					double other = apart(places[a], places[c]);
					double third = apart(places[b], places[c]);
					double score = one + other + third + (seen[a] + seen[b] + seen[c]) * CORNER_SEEN;
					double along = (one * one + other * other - third * third) / 2;
					if (score >= scores[TRIES - 1] || one * one * other * other - along * along < LEAST_SIZE)
					{
						continue;
					}
					double[] middle = middle(places[a], places[b], places[c]);
					score += AWAY * Math.sqrt(middle[0] * middle[0] + (middle[1] + MIDDLE_HEIGHT) * (middle[1] + MIDDLE_HEIGHT)
						+ middle[2] * middle[2]);
					int at = TRIES;
					for (; at > 0 && score < scores[at - 1]; at--)
					{
						if (at < TRIES)
						{
							scores[at] = scores[at - 1];
							best[at] = best[at - 1];
						}
					}
					if (at < TRIES)
					{
						scores[at] = score;
						best[at] = new int[]{a, b, c};
					}
				}
			}
		}
		int count = (int) Arrays.stream(best).filter(tried -> tried != null).count();
		double[][] middles = new double[count][];
		for (int i = 0; i < count; i++)
		{
			middles[i] = middle(places[best[i][0]], places[best[i][1]], places[best[i][2]]);
		}
		int[] middleSeen = seen(middles, SIDES.length);
		int least = 0;
		for (int i = 0; i < count; i++)
		{
			scores[i] += middleSeen[i] * MIDDLE_SEEN;
			least = scores[i] < scores[least] ? i : least;
		}
		return count == 0 ? null : Arrays.stream(best[least]).map(i -> points[i]).toArray();
	}

	/** From how many sides each of these places can be seen; those over the most that's wanted aren't looked at any further. */
	private int[] seen(double[][] places, int most)
	{
		int[] seen = new int[places.length];
		for (double[][] side : SIDES)
		{
			int count = flatten(side);
			for (int i = 0; i < places.length; i++)
			{
				if (seen[i] <= most && !isCovered(along(places[i], side[1]), along(places[i], side[2]), along(places[i], side[0]), count))
				{
					seen[i]++;
				}
			}
		}
		return seen;
	}

	/** Lays out the faces as they look from a side. Returns how many face it, as the game doesn't draw others. */
	private int flatten(double[][] side)
	{
		double[] near = side[0];
		double[] right = side[1];
		double[] up = side[2];
		for (int i = 0; i < x.length; i++)
		{
			seenAt[i * 3] = (float) (x[i] * right[0] + y[i] * right[1] + z[i] * right[2]);
			seenAt[i * 3 + 1] = (float) (x[i] * up[0] + y[i] * up[1] + z[i] * up[2]);
			seenAt[i * 3 + 2] = (float) (x[i] * near[0] + y[i] * near[1] + z[i] * near[2]);
		}
		int count = 0;
		for (int face : faces)
		{
			int a = corners[0][face] * 3;
			int b = corners[1][face] * 3;
			int c = corners[2][face] * 3;
			if ((seenAt[b] - seenAt[a]) * (seenAt[c + 1] - seenAt[a + 1]) - (seenAt[c] - seenAt[a]) * (seenAt[b + 1] - seenAt[a + 1]) > 0)
			{
				int at = count++ * 9;
				for (int i = 0; i < 3; i++)
				{
					flat[at + i] = seenAt[a + i];
					flat[at + 3 + i] = seenAt[b + i];
					flat[at + 6 + i] = seenAt[c + i];
				}
			}
		}
		return count;
	}

	private boolean isCovered(double right, double up, double near, int count)
	{
		for (int at = 0; at < count * 9; at += 9)
		{
			double ax = flat[at] - right;
			double bx = flat[at + 3] - right;
			double cx = flat[at + 6] - right;
			if (ax > 0 && bx > 0 && cx > 0 || ax < 0 && bx < 0 && cx < 0)
			{
				continue;
			}
			double ay = flat[at + 1] - up;
			double by = flat[at + 4] - up;
			double cy = flat[at + 7] - up;
			// How much of the face is across from each corner.
			double a = bx * cy - cx * by;
			double b = cx * ay - ax * cy;
			double c = ax * by - bx * ay;
			if (a >= 0 && b >= 0 && c >= 0
				&& a * flat[at + 2] + b * flat[at + 5] + c * flat[at + 8] > (near + NEAR) * (a + b + c))
			{
				return true;
			}
		}
		return false;
	}

	private static double along(double[] place, double[] way)
	{
		return place[0] * way[0] + place[1] * way[1] + place[2] * way[2];
	}

	private static double[] middle(double[] a, double[] b, double[] c)
	{
		return new double[]{(a[0] + b[0] + c[0]) / 3, (a[1] + b[1] + c[1]) / 3, (a[2] + b[2] + c[2]) / 3};
	}

	private static double apart(double[] a, double[] b)
	{
		double dx = a[0] - b[0];
		double dy = a[1] - b[1];
		double dz = a[2] - b[2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}

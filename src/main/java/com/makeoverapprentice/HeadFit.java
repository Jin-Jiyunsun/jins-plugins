package com.makeoverapprentice;

import java.util.Arrays;

/**
 * Follows the player's own head: fits an affine transform (least squares) from its vertices in the standing pose to
 * this frame's, to move another head the same way.
 */
final class HeadFit
{
	private final int[] vertices;
	// The rest points p = (x, y, z, 1), and the inverse of the sum of p p^T over them.
	private final double[][] rest;
	private final double[][] inverse;

	// This frame's transform: rows x, y, z, each (a, b, c, d) for a*x + b*y + c*z + d.
	private final double[][] transform = new double[3][4];

	private HeadFit(int[] vertices, double[][] rest, double[][] inverse)
	{
		this.vertices = vertices;
		this.rest = rest;
		this.inverse = inverse;
	}

	/** Takes the rest positions of the given vertices. Returns null if they don't span 3D. */
	static HeadFit of(int[] vertices, float[][] places)
	{
		double[][] rest = new double[vertices.length][];
		double[][] sum = new double[4][4];
		for (int i = 0; i < rest.length; i++)
		{
			int v = vertices[i];
			rest[i] = new double[]{places[0][v], places[1][v], places[2][v], 1};
			for (int r = 0; r < 4; r++)
			{
				for (int c = 0; c < 4; c++)
				{
					sum[r][c] += rest[i][r] * rest[i][c];
				}
			}
		}
		double[][] inverse = invert(sum);
		return inverse == null ? null : new HeadFit(vertices, rest, inverse);
	}

	/** Fits this frame's transform from the player's animated vertex positions. Runs on every frame. */
	void fit(float[][] places)
	{
		for (int axis = 0; axis < transform.length; axis++)
		{
			float[] along = places[axis];
			// The sum of p q for this axis.
			double x = 0;
			double y = 0;
			double z = 0;
			double one = 0;
			for (int i = 0; i < vertices.length; i++)
			{
				double to = along[vertices[i]];
				x += rest[i][0] * to;
				y += rest[i][1] * to;
				z += rest[i][2] * to;
				one += to;
			}
			for (int r = 0; r < 4; r++)
			{
				transform[axis][r] = inverse[r][0] * x + inverse[r][1] * y + inverse[r][2] * z + inverse[r][3] * one;
			}
		}
	}

	/** The most any of the given points is away from where this frame's transform puts it. */
	double furthestOff(float[][] places)
	{
		double most = 0;
		for (int i = 0; i < vertices.length; i++)
		{
			double off = 0;
			for (int axis = 0; axis < transform.length; axis++)
			{
				double away = at(transform[axis], rest[i][0], rest[i][1], rest[i][2]) - places[axis][vertices[i]];
				off += away * away;
			}
			most = Math.max(most, off);
		}
		return Math.sqrt(most);
	}

	/** Moves rest positions by this frame's transform into the output. */
	void apply(float[][] from, float[][] to)
	{
		for (int axis = 0; axis < transform.length; axis++)
		{
			for (int i = 0; i < from[axis].length; i++)
			{
				to[axis][i] = (float) at(transform[axis], from[0][i], from[1][i], from[2][i]);
			}
		}
	}

	/** Where a transform puts a place, on one axis. */
	private static double at(double[] row, double x, double y, double z)
	{
		return row[0] * x + row[1] * y + row[2] * z + row[3];
	}

	private static double[][] invert(double[][] m)
	{
		int n = m.length;
		double[][] a = new double[n][2 * n];
		for (int r = 0; r < n; r++)
		{
			System.arraycopy(m[r], 0, a[r], 0, n);
			a[r][n + r] = 1;
		}
		for (int c = 0; c < n; c++)
		{
			int pivot = c;
			for (int r = c + 1; r < n; r++)
			{
				if (Math.abs(a[r][c]) > Math.abs(a[pivot][c]))
				{
					pivot = r;
				}
			}
			if (Math.abs(a[pivot][c]) < 1e-9)
			{
				return null;
			}
			double[] t = a[c];
			a[c] = a[pivot];
			a[pivot] = t;
			double d = a[c][c];
			for (int k = 0; k < 2 * n; k++)
			{
				a[c][k] /= d;
			}
			for (int r = 0; r < n; r++)
			{
				if (r != c && a[r][c] != 0)
				{
					double f = a[r][c];
					for (int k = 0; k < 2 * n; k++)
					{
						a[r][k] -= f * a[c][k];
					}
				}
			}
		}
		return Arrays.stream(a).map(row -> Arrays.copyOfRange(row, n, 2 * n)).toArray(double[][]::new);
	}
}

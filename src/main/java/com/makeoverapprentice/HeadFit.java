package com.makeoverapprentice;

/**
 * Follows the player's own head: fits an affine transform (least squares) from its vertices in the standing pose to
 * this frame's, to move another head the same way.
 */
final class HeadFit
{
	private final int[] vertices;
	private final float[] restX;
	private final float[] restY;
	private final float[] restZ;
	// Inverse of the sum of p p^T over the rest points p = (x, y, z, 1).
	private final double[][] inverse;

	// This frame's transform: rows x, y, z, each (a, b, c, d) for a*x + b*y + c*z + d.
	private final double[][] transform = new double[3][4];

	private HeadFit(int[] vertices, float[] restX, float[] restY, float[] restZ, double[][] inverse)
	{
		this.vertices = vertices;
		this.restX = restX;
		this.restY = restY;
		this.restZ = restZ;
		this.inverse = inverse;
	}

	/** Takes the rest positions of the given vertices. Returns null if they don't span 3D. */
	static HeadFit of(int[] vertices, float[] x, float[] y, float[] z)
	{
		int n = vertices.length;
		float[] rx = new float[n];
		float[] ry = new float[n];
		float[] rz = new float[n];
		double[][] sum = new double[4][4];
		for (int i = 0; i < n; i++)
		{
			int v = vertices[i];
			rx[i] = x[v];
			ry[i] = y[v];
			rz[i] = z[v];
			double[] p = {rx[i], ry[i], rz[i], 1};
			for (int r = 0; r < 4; r++)
			{
				for (int c = 0; c < 4; c++)
				{
					sum[r][c] += p[r] * p[c];
				}
			}
		}
		double[][] inverse = invert(sum);
		return inverse == null ? null : new HeadFit(vertices, rx, ry, rz, inverse);
	}

	/** Fits this frame's transform from the player's animated vertex positions. */
	void fit(float[] x, float[] y, float[] z)
	{
		// sum of p q^T, 4 x 3
		double[][] b = new double[4][3];
		for (int i = 0; i < vertices.length; i++)
		{
			int v = vertices[i];
			add(b[0], restX[i], x[v], y[v], z[v]);
			add(b[1], restY[i], x[v], y[v], z[v]);
			add(b[2], restZ[i], x[v], y[v], z[v]);
			add(b[3], 1, x[v], y[v], z[v]);
		}
		for (int axis = 0; axis < 3; axis++)
		{
			for (int r = 0; r < 4; r++)
			{
				double s = 0;
				for (int k = 0; k < 4; k++)
				{
					s += inverse[r][k] * b[k][axis];
				}
				transform[axis][r] = s;
			}
		}
	}

	/** The most any of the given points is away from where this frame's transform puts it. */
	double furthestOff(float[] x, float[] y, float[] z)
	{
		double most = 0;
		for (int i = 0; i < vertices.length; i++)
		{
			int v = vertices[i];
			double dx = at(0, i) - x[v];
			double dy = at(1, i) - y[v];
			double dz = at(2, i) - z[v];
			most = Math.max(most, dx * dx + dy * dy + dz * dz);
		}
		return Math.sqrt(most);
	}

	/** Where this frame's transform puts a rest point, on one axis. */
	private double at(int axis, int i)
	{
		double[] t = transform[axis];
		return t[0] * restX[i] + t[1] * restY[i] + t[2] * restZ[i] + t[3];
	}

	/** Adds a weighted point to a sum. Runs for every point on every frame, so it allocates nothing. */
	private static void add(double[] sum, double times, double x, double y, double z)
	{
		sum[0] += times * x;
		sum[1] += times * y;
		sum[2] += times * z;
	}

	/** Moves rest positions by this frame's transform into the output arrays. */
	void apply(float[] fromX, float[] fromY, float[] fromZ, float[] toX, float[] toY, float[] toZ, int count)
	{
		double[] tx = transform[0];
		double[] ty = transform[1];
		double[] tz = transform[2];
		for (int i = 0; i < count; i++)
		{
			double px = fromX[i];
			double py = fromY[i];
			double pz = fromZ[i];
			toX[i] = (float) (tx[0] * px + tx[1] * py + tx[2] * pz + tx[3]);
			toY[i] = (float) (ty[0] * px + ty[1] * py + ty[2] * pz + ty[3]);
			toZ[i] = (float) (tz[0] * px + tz[1] * py + tz[2] * pz + tz[3]);
		}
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
		double[][] out = new double[n][n];
		for (int r = 0; r < n; r++)
		{
			System.arraycopy(a[r], n, out[r], 0, n);
		}
		return out;
	}
}

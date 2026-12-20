package com.capephysics;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Model;

/**
 * Keeps a bending cape's textures in place. A textured face's texture is placed by three
 * anchor vertices (its texture triangle), shared by many faces and often not on any face, so
 * moving vertices independently tears and slides the texture. Instead each textured face gets
 * a texture triangle and three spare vertices of its own as anchors, put back in its own plane
 * every frame where they give its corners the texture coordinates they had at rest.
 */
final class CapeTexture
{
	// Highest texture triangle a face can point at, as faces store it in a signed byte.
	private static final int MAX_TRIANGLES = 127;

	private final int[] faces;
	// Per face: its own texture triangle, its spare anchor vertices, and each anchor's share of the face's two edges.
	private final int[] triangles;
	private final int[] anchors;
	private final float[] shares;
	private final int ownFaces;

	// Why the last setup failed, for the log.
	static String problem;

	private CapeTexture(int[] faces, int[] triangles, int[] anchors, float[] shares, int ownFaces)
	{
		this.faces = faces;
		this.triangles = triangles;
		this.anchors = anchors;
		this.shares = shares;
		this.ownFaces = ownFaces;
	}

	/**
	 * Measures the textured faces of a model at rest. The model's first {@code ownFaces} faces are
	 * the cape; {@code spare} lists vertices that no shown face uses. Returns null if it can't.
	 */
	static CapeTexture of(Model rest, int ownFaces, int[] spare)
	{
		short[] textures = rest.getFaceTextures();
		byte[] faceTriangles = rest.getTextureFaces();
		int[] t1 = rest.getTexIndices1();
		int[] t2 = rest.getTexIndices2();
		int[] t3 = rest.getTexIndices3();
		if (textures == null || faceTriangles == null || t1 == null || t2 == null || t3 == null)
		{
			problem = "texture arrays missing: textures " + (textures != null) + " face triangles " + (faceTriangles != null)
				+ " anchors " + (t1 != null);
			return null;
		}
		float[] x = rest.getVerticesX();
		float[] y = rest.getVerticesY();
		float[] z = rest.getVerticesZ();
		int[] fa = rest.getFaceIndices1();
		int[] fb = rest.getFaceIndices2();
		int[] fc = rest.getFaceIndices3();

		List<Integer> list = new ArrayList<>();
		List<float[]> shareList = new ArrayList<>();
		for (int f = 0; f < ownFaces; f++)
		{
			int t = faceTriangles[f] & 0xFF;
			if (textures[f] == -1 || faceTriangles[f] == -1 || t >= t1.length)
			{
				continue;
			}
			int[] corners = {fa[f], fb[f], fc[f]};
			float[][] uv = new float[3][];
			for (int k = 0; k < 3; k++)
			{
				uv[k] = uv(x, y, z, corners[k], t1[t], t2[t], t3[t]);
			}
			// Texture coordinates to the face's two edges: solve [du_b du_c; dv_b dv_c] * share = target - uv_a.
			float ub = uv[1][0] - uv[0][0];
			float vb = uv[1][1] - uv[0][1];
			float uc = uv[2][0] - uv[0][0];
			float vc = uv[2][1] - uv[0][1];
			float det = ub * vc - uc * vb;
			if (Float.isNaN(det) || Math.abs(det) < 1e-6f)
			{
				continue;
			}
			float[] targets = {0, 0, 1, 0, 0, 1};
			float[] s = new float[6];
			for (int k = 0; k < 3; k++)
			{
				float du = targets[k * 2] - uv[0][0];
				float dv = targets[k * 2 + 1] - uv[0][1];
				s[k * 2] = (du * vc - uc * dv) / det;
				s[k * 2 + 1] = (ub * dv - du * vb) / det;
			}
			list.add(f);
			shareList.add(s);
		}
		int slots = Math.min(t1.length, MAX_TRIANGLES + 1);
		if (list.isEmpty() || spare.length < list.size() * 3 || slots < list.size())
		{
			problem = list.size() + " faces to anchor, " + spare.length + " spare vertices, " + t1.length + " texture triangles";
			return null;
		}

		int[] faces = new int[list.size()];
		int[] triangles = new int[faces.length];
		int[] anchors = new int[faces.length * 3];
		float[] shares = new float[faces.length * 6];
		for (int i = 0; i < faces.length; i++)
		{
			faces[i] = list.get(i);
			triangles[i] = i;
			System.arraycopy(shareList.get(i), 0, shares, i * 6, 6);
			for (int k = 0; k < 3; k++)
			{
				anchors[i * 3 + k] = spare[i * 3 + k];
			}
		}
		return new CapeTexture(faces, triangles, anchors, shares, ownFaces);
	}

	int faces()
	{
		return faces.length;
	}

	/**
	 * A vertex's texture coordinates from its texture triangle p, m, n: the vertex as p plus u of
	 * (m - p) plus v of (n - p), seen along the triangle's normal.
	 */
	private static float[] uv(float[] x, float[] y, float[] z, int vertex, int p, int m, int n)
	{
		float ax = x[m] - x[p], ay = y[m] - y[p], az = z[m] - z[p];
		float bx = x[n] - x[p], by = y[n] - y[p], bz = z[n] - z[p];
		float dx = x[vertex] - x[p], dy = y[vertex] - y[p], dz = z[vertex] - z[p];
		float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
		float ux = by * nz - bz * ny, uy = bz * nx - bx * nz, uz = bx * ny - by * nx;
		float vx = ny * az - nz * ay, vy = nz * ax - nx * az, vz = nx * ay - ny * ax;
		float u = (dx * ux + dy * uy + dz * uz) / (ax * ux + ay * uy + az * uz);
		float v = (dx * vx + dy * vy + dz * vz) / (bx * vx + by * vy + bz * vz);
		return new float[]{u, v};
	}

	/** Gives each textured face its own triangle and anchors, and hides every face after the cape's own. */
	void apply(Model model)
	{
		byte[] faceTriangles = model.getTextureFaces();
		int[] t1 = model.getTexIndices1();
		int[] t2 = model.getTexIndices2();
		int[] t3 = model.getTexIndices3();
		for (int i = 0; i < faces.length; i++)
		{
			int t = triangles[i];
			faceTriangles[faces[i]] = (byte) t;
			t1[t] = anchors[i * 3];
			t2[t] = anchors[i * 3 + 1];
			t3[t] = anchors[i * 3 + 2];
		}
		int[] colours = model.getFaceColors3();
		for (int f = ownFaces; f < model.getFaceCount(); f++)
		{
			// The game's mark for a face that isn't drawn.
			colours[f] = -2;
		}
	}

	/** Puts each face's anchors in its plane for where its corners are now. */
	void place(float[] x, float[] y, float[] z, int[] fa, int[] fb, int[] fc)
	{
		for (int i = 0; i < faces.length; i++)
		{
			int f = faces[i];
			int a = fa[f];
			int b = fb[f];
			int c = fc[f];
			float ex = x[b] - x[a], ey = y[b] - y[a], ez = z[b] - z[a];
			float gx = x[c] - x[a], gy = y[c] - y[a], gz = z[c] - z[a];
			for (int k = 0; k < 3; k++)
			{
				int v = anchors[i * 3 + k];
				float s = shares[i * 6 + k * 2];
				float t = shares[i * 6 + k * 2 + 1];
				x[v] = x[a] + ex * s + gx * t;
				y[v] = y[a] + ey * s + gy * t;
				z[v] = z[a] + ez * s + gz * t;
			}
		}
	}
}

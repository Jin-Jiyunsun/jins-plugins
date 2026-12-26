package com.dynamicweather;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.ModelData;

// Draws thousands of small shapes in one colour as a handful of scene objects. Renderers do a fixed amount of work
// for every object, however small, so an object for each rain drop or snowflake is slow.
@RequiredArgsConstructor
class Batches
{
	// A 3-vertex, 1-face model.
	private static final int TRIANGLE_MODEL = 787;
	private static final short TRIANGLE_COLOUR = 6689;
	// Triangles in each object.
	private static final int SIZE = 512;
	// How far out and up a model's triangles may go, for the renderers to know whether it's in view.
	private static final int REACH = 5000;
	private static final int REACH_UP = 7000;
	// Full brightness, with so much contrast that the light's direction makes no difference:
	// every side shows exactly the chosen colour.
	private static final int AMBIENT = 128;
	private static final int CONTRAST = 1_000_000;
	// The corners of a circle with each number of sides, as cosine and sine pairs starting at 0 degrees.
	private static final float[][] CIRCLES = new float[17][];

	static
	{
		for (int sides = 3; sides < CIRCLES.length; sides++)
		{
			CIRCLES[sides] = new float[sides * 2];
			for (int i = 0; i < sides; i++)
			{
				double angle = 2 * Math.PI * i / sides;
				CIRCLES[sides][i * 2] = (float) Math.cos(angle);
				CIRCLES[sides][i * 2 + 1] = (float) Math.sin(angle);
			}
		}
	}

	private final Client client;
	// Packed, for each corner of a triangle.
	private final short[] colours;

	private final List<Batch> batches = new ArrayList<>();
	// How many of them are in use this frame.
	private int active;
	// The one being filled.
	private Batch filling;
	// What every object is copied from.
	private ModelData base;
	private View view;

	// Whether the model everything is built from has loaded; nothing can be drawn until it has.
	static boolean ready(Client client)
	{
		ModelData md = client.loadModelData(TRIANGLE_MODEL);
		return md != null && md.getVerticesCount() == 3;
	}

	static float[] circle(int sides)
	{
		return CIRCLES[sides];
	}

	boolean isFor(short[] colours)
	{
		return Arrays.equals(this.colours, colours);
	}

	void begin(View view)
	{
		this.view = view;
		active = 0;
		filling = null;
	}

	void end()
	{
		for (int i = 0; i < batches.size(); i++)
		{
			Batch batch = batches.get(i);
			if (i < active)
			{
				batch.finish();
			}
			if (batch.registered != i < active)
			{
				batch.registered = i < active;
				if (batch.registered)
				{
					client.registerRuneLiteObject(batch);
				}
				else
				{
					client.removeRuneLiteObject(batch);
				}
			}
		}
	}

	// Takes every object out of the scene. They're kept, and put back as they're needed again.
	void clear()
	{
		active = 0;
		end();
		filling = null;
	}

	// Draws a thin upright shape between two places, always turned to show its full width to the camera.
	// It's a strip of two triangles, or with a point at its top just one. That one can lean back, with its point up to this
	// many times its length further away: it looks the same, but faces the sky more for renderers which light it.
	void addLine(float east, float down, float north, float topEast, float topDown, float topNorth, float width, boolean pointed)
	{
		float ux = topEast - east;
		float uy = topDown - down;
		float uz = topNorth - north;
		float vx = view.cameraEast - east;
		float vy = view.cameraDown - down;
		float vz = view.cameraNorth - north;
		// Across both the line and the way to the camera.
		float sideEast = uy * vz - uz * vy;
		float sideDown = uz * vx - ux * vz;
		float sideNorth = ux * vy - uy * vx;
		float length = (float) Math.sqrt(sideEast * sideEast + sideDown * sideDown + sideNorth * sideNorth);
		if (length == 0)
		{
			return;
		}
		float scale = width / 2 / length;
		sideEast *= scale;
		sideDown *= scale;
		sideNorth *= scale;
		if (pointed)
		{
			triangle(topEast, topDown, topNorth,
				east - sideEast, down - sideDown, north - sideNorth,
				east + sideEast, down + sideDown, north + sideNorth);
			return;
		}
		triangle(topEast + sideEast, topDown + sideDown, topNorth + sideNorth,
			topEast - sideEast, topDown - sideDown, topNorth - sideNorth,
			east - sideEast, down - sideDown, north - sideNorth);
		triangle(topEast + sideEast, topDown + sideDown, topNorth + sideNorth,
			east - sideEast, down - sideDown, north - sideNorth,
			east + sideEast, down + sideDown, north + sideNorth);
	}

	// Draws a ball. In a single colour that's just a disc turned to the camera, with two triangles fewer than its sides.
	void addBall(float east, float down, float north, float radius, int sides)
	{
		float toEast = view.cameraEast - east;
		float toDown = view.cameraDown - down;
		float toNorth = view.cameraNorth - north;
		float flat = (float) Math.sqrt(toEast * toEast + toNorth * toNorth);
		float length = (float) Math.sqrt(flat * flat + toDown * toDown);
		if (flat == 0)
		{
			return;
		}
		// Across the view, and up it.
		float acrossEast = toNorth / flat;
		float acrossNorth = -toEast / flat;
		float upEast = -toDown * toEast / (flat * length);
		float upDown = flat / length;
		float upNorth = -toDown * toNorth / (flat * length);
		float firstEast = east + acrossEast * radius;
		float firstNorth = north + acrossNorth * radius;
		float lastEast = 0;
		float lastDown = 0;
		float lastNorth = 0;
		float[] circle = circle(sides);
		for (int i = 1; i < sides; i++)
		{
			float across = circle[i * 2] * radius;
			float up = circle[i * 2 + 1] * radius;
			float nextEast = east + acrossEast * across + upEast * up;
			float nextDown = down + upDown * up;
			float nextNorth = north + acrossNorth * across + upNorth * up;
			if (i > 1)
			{
				triangle(firstEast, down, firstNorth, lastEast, lastDown, lastNorth, nextEast, nextDown, nextNorth);
			}
			lastEast = nextEast;
			lastDown = nextDown;
			lastNorth = nextNorth;
		}
	}

	// Draws a flat shape: 6 numbers for each triangle, its corners as two distances in the shape's plane.
	// The first distance goes along u and the second along w. Every triangle's corners must go round from u to w.
	void addFlat(float[] shape, float east, float down, float north, float uEast, float uDown, float uNorth, float wEast, float wDown, float wNorth)
	{
		float facing = (uDown * wNorth - uNorth * wDown) * (view.cameraEast - east)
			+ (uNorth * wEast - uEast * wNorth) * (view.cameraDown - down)
			+ (uEast * wDown - uDown * wEast) * (view.cameraNorth - north);
		// Seen from behind, each triangle's second and third corners swap places.
		int second = facing > 0 ? 2 : 4;
		int third = 6 - second;
		for (int i = 0; i < shape.length; i += 6)
		{
			float u1 = shape[i];
			float w1 = shape[i + 1];
			float u2 = shape[i + second];
			float w2 = shape[i + second + 1];
			float u3 = shape[i + third];
			float w3 = shape[i + third + 1];
			triangle(
				east + u1 * uEast + w1 * wEast, down + u1 * uDown + w1 * wDown, north + u1 * uNorth + w1 * wNorth,
				east + u2 * uEast + w2 * wEast, down + u2 * uDown + w2 * wDown, north + u2 * uNorth + w2 * wNorth,
				east + u3 * uEast + w3 * wEast, down + u3 * uDown + w3 * wDown, north + u3 * uNorth + w3 * wNorth);
		}
	}

	// Triangles only show from one side, so the corners must be in the order that faces the camera.
	private void triangle(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz)
	{
		if (filling == null || filling.isFull())
		{
			filling = next();
		}
		filling.add(ax, ay, az, bx, by, bz, cx, cy, cz);
	}

	private Batch next()
	{
		if (active == batches.size())
		{
			batches.add(build());
		}
		Batch batch = batches.get(active++);
		batch.setLocation(view.anchor, view.anchorPlane);
		batch.setZ(view.ground);
		batch.start();
		return batch;
	}

	private Batch build()
	{
		if (base == null)
		{
			base = buildBase(SIZE);
		}
		Model model = base.shallowCopy().cloneVertices()
			.light(AMBIENT, CONTRAST, ModelData.DEFAULT_X, ModelData.DEFAULT_Y, ModelData.DEFAULT_Z);
		if (colours[0] != colours[1])
		{
			Arrays.fill(model.getFaceColors1(), colours[0] & 0xffff);
		}
		// Measured now, while the triangles reach all the way out; the renderers keep this from here on.
		model.calculateBoundsCylinder();
		return new Batch(model);
	}

	// Puts a triangle's corners where no other's are, as merging joins corners which share a place. It has to face up:
	// 117 HD lights every triangle by the way it faced when the model was made, however it's drawn later.
	static void spread(int i, float[] x, float[] y, float[] z)
	{
		for (int v = 0; v < 3; v++)
		{
			x[v] = (i % 2 == 0 ? REACH : -REACH) + v;
			y[v] = (i % 4 < 2 ? -REACH_UP : REACH) + i;
			z[v] = (v == 1 ? -REACH : REACH) + i;
		}
	}

	private ModelData buildBase(int size)
	{
		ModelData[] triangles = new ModelData[size];
		for (int i = 0; i < size; i++)
		{
			// Loaded for each one, as cloneVertices copies the arrays in place and returns the same model.
			ModelData md = client.loadModelData(TRIANGLE_MODEL).cloneVertices();
			spread(i, md.getVerticesX(), md.getVerticesY(), md.getVerticesZ());
			triangles[i] = md;
		}
		return client.mergeModels(triangles).cloneColors()
			.recolor(TRIANGLE_COLOUR, colours[1]);
	}

	// For the debug plugin.
	int objects()
	{
		return active;
	}

	int faces()
	{
		int faces = 0;
		for (int i = 0; i < active; i++)
		{
			faces += batches.get(i).used();
		}
		return faces;
	}
}

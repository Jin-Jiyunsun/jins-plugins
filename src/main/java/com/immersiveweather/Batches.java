package com.immersiveweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;
import net.runelite.api.coords.LocalPoint;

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
	// Without a GPU renderer, objects hide each other by distance only. Each then covers just a few tiles,
	// so that buildings can stand in front of the weather.
	private static final int SOFTWARE_SIZE = 64;
	private static final int SOFTWARE_AREA = 4 * Perspective.LOCAL_TILE_SIZE;
	// How far out and up a model's triangles may go, for the renderers to know whether it's in view.
	private static final int REACH = 5000;
	private static final int REACH_UP = 7000;
	// Full brightness, with so much contrast that the light's direction makes no difference:
	// every side shows exactly the chosen colour.
	private static final int AMBIENT = 128;
	private static final int CONTRAST = 1_000_000;

	private final Client client;
	private final Color colour;
	// Told about each new model.
	private final Consumer<Model[]> onBuild;

	private final List<Batch> batches = new ArrayList<>();
	// How many of them are in use this frame.
	private int active;
	// The one being filled for each area; there's only one area with a GPU renderer.
	private final Map<Integer, Batch> filling = new HashMap<>();
	private ModelData base;
	private View view;

	// Whether the model everything is built from has loaded; nothing can be drawn until it has.
	static boolean ready(Client client)
	{
		ModelData md = client.loadModelData(TRIANGLE_MODEL);
		return md != null && md.getVerticesCount() == 3;
	}

	void begin(View view)
	{
		this.view = view;
		active = 0;
		filling.clear();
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

	void clear()
	{
		active = 0;
		end();
		batches.clear();
		filling.clear();
		base = null;
	}

	// Draws a thin upright shape between two places, always turned to show its full width to the camera.
	// It's a strip of two triangles, or with a point at its top just one.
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
		int area = area(east, north);
		if (pointed)
		{
			triangle(area, topEast, topDown, topNorth,
				east - sideEast, down - sideDown, north - sideNorth,
				east + sideEast, down + sideDown, north + sideNorth);
			return;
		}
		triangle(area, topEast + sideEast, topDown + sideDown, topNorth + sideNorth,
			topEast - sideEast, topDown - sideDown, topNorth - sideNorth,
			east - sideEast, down - sideDown, north - sideNorth);
		triangle(area, topEast + sideEast, topDown + sideDown, topNorth + sideNorth,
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
		int area = area(east, north);
		float firstEast = east + acrossEast * radius;
		float firstNorth = north + acrossNorth * radius;
		float lastEast = 0;
		float lastDown = 0;
		float lastNorth = 0;
		for (int i = 1; i < sides; i++)
		{
			double angle = 2 * Math.PI * i / sides;
			float across = (float) Math.cos(angle) * radius;
			float up = (float) Math.sin(angle) * radius;
			float nextEast = east + acrossEast * across + upEast * up;
			float nextDown = down + upDown * up;
			float nextNorth = north + acrossNorth * across + upNorth * up;
			if (i > 1)
			{
				triangle(area, firstEast, down, firstNorth, lastEast, lastDown, lastNorth, nextEast, nextDown, nextNorth);
			}
			lastEast = nextEast;
			lastDown = nextDown;
			lastNorth = nextNorth;
		}
	}

	// Draws a flat shape: 6 numbers for each triangle, its corners as two distances in the shape's plane.
	// The first distance goes along u and the second along w.
	void addFlat(float[] shape, float east, float down, float north, float uEast, float uDown, float uNorth, float wEast, float wDown, float wNorth)
	{
		int area = area(east, north);
		for (int i = 0; i < shape.length; i += 6)
		{
			float u1 = shape[i];
			float w1 = shape[i + 1];
			float u2 = shape[i + 2];
			float w2 = shape[i + 3];
			float u3 = shape[i + 4];
			float w3 = shape[i + 5];
			triangle(area,
				east + u1 * uEast + w1 * wEast, down + u1 * uDown + w1 * wDown, north + u1 * uNorth + w1 * wNorth,
				east + u2 * uEast + w2 * wEast, down + u2 * uDown + w2 * wDown, north + u2 * uNorth + w2 * wNorth,
				east + u3 * uEast + w3 * wEast, down + u3 * uDown + w3 * wDown, north + u3 * uNorth + w3 * wNorth);
		}
	}

	// Triangles only show from one side, so each is turned to face the camera.
	private void triangle(int area, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz)
	{
		float ux = bx - ax;
		float uy = by - ay;
		float uz = bz - az;
		float vx = cx - ax;
		float vy = cy - ay;
		float vz = cz - az;
		float facing = (uy * vz - uz * vy) * (view.cameraEast - ax)
			+ (uz * vx - ux * vz) * (view.cameraDown - ay)
			+ (ux * vy - uy * vx) * (view.cameraNorth - az);
		Batch batch = filling.get(area);
		if (batch == null || batch.isFull())
		{
			batch = next(area);
		}
		if (facing > 0)
		{
			batch.add(ax, ay, az, bx, by, bz, cx, cy, cz);
		}
		else
		{
			batch.add(ax, ay, az, cx, cy, cz, bx, by, bz);
		}
	}

	private int area(float east, float north)
	{
		return client.isGpu() ? 0 : (int) Math.floor(east / SOFTWARE_AREA) << 16 | (int) Math.floor(north / SOFTWARE_AREA) & 0xFFFF;
	}

	private Batch next(int area)
	{
		if (active == batches.size())
		{
			batches.add(build());
		}
		Batch batch = batches.get(active++);
		LocalPoint place = client.isGpu() ? view.anchor : new LocalPoint(
			(area >> 16) * SOFTWARE_AREA + SOFTWARE_AREA / 2,
			(short) area * SOFTWARE_AREA + SOFTWARE_AREA / 2,
			view.wv);
		batch.setLocation(place, client.isGpu() ? view.anchorPlane : view.wv.getPlane());
		batch.setZ(view.ground);
		batch.start();
		filling.put(area, batch);
		return batch;
	}

	private Batch build()
	{
		if (base == null)
		{
			base = buildBase(client.isGpu() ? SIZE : SOFTWARE_SIZE);
		}
		Model model = base.shallowCopy().cloneVertices()
			.light(AMBIENT, CONTRAST, ModelData.DEFAULT_X, ModelData.DEFAULT_Y, ModelData.DEFAULT_Z);
		// Measured now, while the triangles reach all the way out; the renderers keep this from here on.
		model.calculateBoundsCylinder();
		onBuild.accept(new Model[]{model});
		return new Batch(model);
	}

	private ModelData buildBase(int size)
	{
		ModelData[] triangles = new ModelData[size];
		for (int i = 0; i < size; i++)
		{
			ModelData md = client.loadModelData(TRIANGLE_MODEL).cloneVertices();
			// Every corner gets a place of its own, as merging joins corners which share one.
			for (int v = 0; v < 3; v++)
			{
				md.getVerticesX()[v] = (i % 2 == 0 ? REACH : -REACH) + v;
				md.getVerticesY()[v] = (i % 4 < 2 ? -REACH_UP : REACH) + i;
				md.getVerticesZ()[v] = (v == 1 ? REACH : -REACH) + i;
			}
			triangles[i] = md;
		}
		return client.mergeModels(triangles).cloneColors()
			.recolor(TRIANGLE_COLOUR, JagexColor.rgbToHSL(colour.getRGB(), 1.0));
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

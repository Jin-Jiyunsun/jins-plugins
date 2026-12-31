package com.makeoverapprentice;

import java.awt.Rectangle;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Rasterizer;
import net.runelite.api.widgets.Widget;

/** Draws models over a widget the way the game draws the widget's own, and remembers what was under the last one. */
class WidgetPainter
{
	// The furthest a head reaches to either side of the widget's middle, in pixels.
	private static final int REACH = 176;
	// How large the game draws models in widgets: pixels for a slope of 1.
	private static final int SCALE = 512;
	// How much nearer another model has to be to go in front, as models touch where they join.
	private static final float MARGIN = 1;
	// How far off the game's own edges of a face can be, as it steps along them in small whole parts of a pixel.
	private static final float ROUNDING = 0.02f;
	// How far off a whole unit a point can be from calculating with it.
	private static final float SNAP = 0.02f;

	private final Client client;

	// The pixels under the drawn model, row by row.
	private int[] covered = new int[0];
	// For the same pixels, how far the model is, and how much of what's under it shows.
	private float[] distances = new float[0];
	private float[] shares = new float[0];

	@Inject
	WidgetPainter(Client client)
	{
		this.client = client;
	}

	/** Frees the memory for the pixels. */
	void forget()
	{
		if (covered.length > 0)
		{
			covered = new int[0];
			distances = new float[0];
			shares = new float[0];
		}
	}

	/**
	 * Draws a model with the widget's angle and zoom, inside the given edges.
	 *
	 * @return the area it was drawn in, or null if there was no room
	 */
	@Nullable
	Rectangle draw(Model model, Widget widget, Rectangle edges)
	{
		Rectangle box = widget.getBounds();
		int x = box.x + box.width / 2;
		int y = box.y + box.height / 2;
		// Models are drawn around the middle of the region, which should be the widget's middle. So the region reaches
		// past the nearer edges, and what's covered there is put back.
		Rasterizer rasterizer = client.getRasterizer();
		int across = Math.min(REACH, Math.min(x, rasterizer.getWidth() - x));
		int up = Math.max(y - edges.y, edges.y + edges.height - y);
		up = Math.min(up, y);
		int down = Math.min(up, rasterizer.getHeight() - y);
		if (across <= 0 || down <= 0)
		{
			return null;
		}
		int turn = widget.getRotationZ();
		int tilt = widget.getRotationX();
		int zoom = widget.getModelZoom();
		int cameraY = zoom * Perspective.SINE[tilt] >> 16;
		int cameraZ = zoom * Perspective.COSINE[tilt] >> 16;
		boolean tall = down < up && height(model, widget) > down;
		up = tall ? up : down;
		int half = (up + down) / 2;
		Rectangle region = new Rectangle(x - across, y - up, 2 * across, 2 * half);
		int[] pixels = rasterizer.getPixels();
		int width = rasterizer.getWidth();
		if (covered.length < region.width * region.height)
		{
			covered = new int[region.width * region.height];
		}
		for (int row = 0; row < region.height; row++)
		{
			System.arraycopy(pixels, (region.y + row) * width + region.x, covered, row * region.width, region.width);
		}

		rasterizer.setDrawRegion(region.x, region.y, region.x + region.width, region.y + region.height);
		rasterizer.resetRasterClipping();
		float[][] places = tall ? Meshes.copy(Meshes.places(model), model.getVerticesCount()) : null;
		if (tall)
		{
			// The region ends at the bottom of the canvas, so its middle is higher.
			lower(model, up - half, turn, tilt, cameraY, cameraZ);
		}
		model.calculateBoundsCylinder();
		model.drawFrustum(0, turn, widget.getRotationY(), tilt, 0, cameraY, cameraZ);
		if (tall)
		{
			Meshes.copy(places, Meshes.places(model), 0, places[0].length);
			Meshes.measure(model);
		}

		// The width of each row left of the edges, and where the part right of them starts.
		int left = Math.max(0, Math.min(region.width, edges.x - region.x));
		int right = Math.max(left, Math.min(region.width, edges.x + edges.width - region.x));
		for (int row = 0; row < region.height; row++)
		{
			int from = row * region.width;
			int to = (region.y + row) * width + region.x;
			boolean inside = region.y + row >= edges.y && region.y + row < edges.y + edges.height;
			System.arraycopy(covered, from, pixels, to, inside ? left : region.width);
			if (inside)
			{
				System.arraycopy(covered, from + right, pixels, to + right, region.width - right);
			}
		}
		return region;
	}

	/**
	 * Puts back what was under the last drawn model wherever one of the others, drawn there before, is nearer.
	 *
	 * @param region where the last one was drawn
	 */
	void putInFront(List<Model> others, Model drawn, Widget widget, Rectangle region)
	{
		int size = region.width * region.height;
		if (distances.length < size)
		{
			distances = new float[size];
			shares = new float[size];
		}
		// Where the drawn model isn't, nothing is nearer than 0.
		Arrays.fill(distances, 0, size, 0);
		Arrays.fill(shares, 0, size, 0);
		eachPixel(drawn, widget, region, ROUNDING, (at, away, face) ->
			distances[at] = distances[at] == 0 ? away : Math.min(distances[at], away));
		for (Model other : others)
		{
			byte[] transparencies = other.getFaceTransparencies();
			eachPixel(other, widget, region, 0, (at, away, face) ->
			{
				if (away + MARGIN < distances[at])
				{
					float through = transparencies == null ? 0 : (transparencies[face] & 0xFF) / 255f;
					shares[at] = 1 - (1 - shares[at]) * through;
				}
			});
		}

		Rasterizer rasterizer = client.getRasterizer();
		int[] pixels = rasterizer.getPixels();
		int width = rasterizer.getWidth();
		for (int at = 0; at < size; at++)
		{
			if (shares[at] > 0)
			{
				int to = (region.y + at / region.width) * width + region.x + at % region.width;
				pixels[to] = mix(pixels[to], covered[at], shares[at]);
			}
		}
	}

	/** Where a widget's camera is, from the model it shows. */
	static double[] camera(Widget widget)
	{
		int zoom = widget.getModelZoom();
		int tilt = widget.getRotationX();
		int turn = widget.getRotationZ();
		double back = (double) zoom * Perspective.COSINEF[tilt];
		return new double[]{back * Perspective.SINEF[turn], -zoom * Perspective.SINEF[tilt], -back * Perspective.COSINEF[turn]};
	}

	/** Two colours in one, with this share of the second. */
	private static int mix(int first, int second, float share)
	{
		int mixed = second & 0xFF000000;
		for (int shift = 0; shift < 24; shift += 8)
		{
			int from = first >> shift & 0xFF;
			int to = second >> shift & 0xFF;
			mixed |= Math.round(from + (to - from) * share) << shift;
		}
		return mixed;
	}

	/**
	 * Goes through the pixels of each face that's drawn, the same ones that the game fills.
	 *
	 * @param wider how much further each row reaches to both sides
	 */
	private static void eachPixel(Model model, Widget widget, Rectangle region, float wider, FacePixel action)
	{
		float[][] seen = project(model, widget);
		int[][] corners = Meshes.corners(model);
		// The widget's middle in the region.
		Rectangle box = widget.getBounds();
		int middleX = box.x + box.width / 2 - region.x;
		int middleY = box.y + box.height / 2 - region.y;
		float[] x = new float[3];
		float[] y = new float[3];
		float[] near = new float[3];
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			if (!Meshes.isSeen(model, face))
			{
				continue;
			}
			for (int corner = 0; corner < 3; corner++)
			{
				int point = corners[corner][face];
				x[corner] = seen[0][point] + middleX;
				y[corner] = seen[1][point] + middleY;
				near[corner] = 1 / seen[2][point];
			}
			float size = (x[0] - x[1]) * (y[2] - y[1]) - (y[0] - y[1]) * (x[2] - x[1]);
			if (size <= 0)
			{
				// It faces away.
				continue;
			}
			// One divided by the distance changes evenly over the screen.
			float perX = ((near[0] - near[1]) * (y[2] - y[1]) - (near[2] - near[1]) * (y[0] - y[1])) / size;
			float perY = ((near[2] - near[1]) * (x[0] - x[1]) - (near[0] - near[1]) * (x[2] - x[1])) / size;
			float least = Math.min(near[0], Math.min(near[1], near[2]));
			float most = Math.max(near[0], Math.max(near[1], near[2]));
			int first = (int) Math.max(0, Math.min(y[0], Math.min(y[1], y[2])));
			int end = (int) Math.min(region.height, Math.max(y[0], Math.max(y[1], y[2])));
			for (int row = first; row < end; row++)
			{
				float from = region.width;
				float to = 0;
				for (int side = 0, last = 2; side < 3; last = side++)
				{
					// Each row crosses two of the sides.
					if (y[side] <= row != y[last] <= row)
					{
						float across = x[side] + (row - y[side]) * (x[last] - x[side]) / (y[last] - y[side]);
						from = Math.min(from, across);
						to = Math.max(to, across);
					}
				}
				for (int column = (int) Math.max(0, from - wider); column < (int) Math.min(region.width, to + wider); column++)
				{
					float here = near[1] + (column - x[1]) * perX + (row - y[1]) * perY;
					action.at(row * region.width + column, 1 / Math.max(least, Math.min(most, here)), face);
				}
			}
		}
	}

	/**
	 * Where the points of a model are in a widget: how many pixels right of and below its middle, rounded like the game
	 * does, and how far from the camera.
	 */
	private static float[][] project(Model model, Widget widget)
	{
		int turnSin = Perspective.SINE[widget.getRotationZ()];
		int turnCos = Perspective.COSINE[widget.getRotationZ()];
		int tiltSin = Perspective.SINE[widget.getRotationX()];
		int tiltCos = Perspective.COSINE[widget.getRotationX()];
		int cameraY = widget.getModelZoom() * tiltSin >> 16;
		int cameraZ = widget.getModelZoom() * tiltCos >> 16;
		float[][] places = Meshes.places(model);
		float[][] seen = new float[places.length][model.getVerticesCount()];
		for (int point = 0; point < seen[0].length; point++)
		{
			int x = (int) places[0][point];
			int z = (int) places[2][point];
			int side = z * turnSin + x * turnCos >> 16;
			int low = (int) places[1][point] + cameraY;
			int back = (z * turnCos - x * turnSin >> 16) + cameraZ;
			float away = Math.max(1, (low * (float) tiltSin + back * (float) tiltCos) / 65536);
			int whole = Math.max(1, low * tiltSin + back * tiltCos >> 16);
			Meshes.put(seen, point, side * SCALE / whole, (low * tiltCos - back * tiltSin >> 16) * SCALE / whole, away);
		}
		return seen;
	}

	/** How far above the widget's middle a model reaches, in pixels. */
	private static float height(Model model, Widget widget)
	{
		float height = 0;
		for (float below : project(model, widget)[1])
		{
			height = Math.max(height, -below);
		}
		return height;
	}

	/**
	 * Puts points that are all but at a whole unit right there. The game cuts them off in widgets, so one just below would
	 * end up a unit away.
	 */
	static void snap(Model model)
	{
		Meshes.move(model, at ->
		{
			for (int axis = 0; axis < at.length; axis++)
			{
				int whole = Math.round(at[axis]);
				at[axis] = Math.abs(at[axis] - whole) < SNAP ? whole : at[axis];
			}
		});
		Meshes.measure(model);
	}

	/** Moves the points of a model so it's drawn this many pixels lower and looks the same otherwise. */
	private static void lower(Model model, int pixels, int turn, int tilt, int cameraY, int cameraZ)
	{
		float turnSin = Perspective.SINEF[turn];
		float turnCos = Perspective.COSINEF[turn];
		float tiltSin = Perspective.SINEF[tilt];
		float tiltCos = Perspective.COSINEF[tilt];
		Meshes.move(model, at ->
		{
			// Further points have to move further, straight down as seen from the camera.
			float away = (at[1] + cameraY) * tiltSin + (at[2] * turnCos - at[0] * turnSin + cameraZ) * tiltCos;
			float down = away * pixels / SCALE;
			at[0] += down * tiltSin * turnSin;
			at[1] += down * tiltCos;
			at[2] -= down * tiltSin * turnCos;
		});
		Meshes.measure(model);
	}

	/**
	 * Puts words back on top of the model: every covered pixel in their colour.
	 *
	 * @param region where the model was drawn
	 */
	void uncover(Rectangle area, int colour, Rectangle region)
	{
		Rasterizer rasterizer = client.getRasterizer();
		int[] pixels = rasterizer.getPixels();
		int width = rasterizer.getWidth();
		for (int y = area.y; y < area.y + area.height; y++)
		{
			for (int x = area.x; x < area.x + area.width; x++)
			{
				int before = covered[(y - region.y) * region.width + x - region.x];
				if ((before & 0xFFFFFF) == colour)
				{
					pixels[y * width + x] = before;
				}
			}
		}
	}

	private interface FacePixel
	{
		/** @param at the pixel's place in the region, row by row */
		void at(int at, float away, int face);
	}
}

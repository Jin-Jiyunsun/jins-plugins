package com.makeoverapprentice;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.stream.IntStream;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Projection;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Keeps what the player's own head wears from showing through it while the GPU plugin is off. The game then paints
 * models whole, one over the other and the nearest last, whichever parts of them are in front. While it's on, keeps
 * hair from showing through a hat.
 */
final class Occlusion
{
	// How much nearer than the player it goes: too little to put it on other tiles.
	private static final int NEARER = 2;
	// How long the sides of the faces it hides may be, in model units.
	private static final int PART = 2;
	// How far outside a face in the picture something surely isn't behind it.
	private static final double EDGE = 1e-6;
	// Into how many columns that part of the picture is divided, so not everything has to be compared.
	private static final int COLUMNS = 64;
	// How much nearer than it is a hat is drawn.
	private static final double HAT_NEARER = 3;

	private final Client client;

	// How far the player is turned.
	private double sin;
	private double cos;
	// How far away the camera is along the ground, and where it is among the points of the player's model.
	private double east;
	private double north;
	private double[] camera;

	// Lists for hide, kept from one frame to the next as they're large: by axis, places as seen from the camera and in the
	// picture, of what's worn and of the player.
	private double[][] wornPlaces = new double[3][0];
	private double[][] wornPicture = new double[3][0];
	private double[][] middles = new double[3][0];
	private double[][] ownPlaces = new double[3][0];
	private double[][] ownPicture = new double[3][0];
	private int[] parts = new int[0];
	private int[] sorted = new int[0];
	private final int[] starts = new int[COLUMNS + 1];
	private final int[] next = new int[COLUMNS + 1];

	Occlusion(Client client)
	{
		this.client = client;
	}

	/**
	 * Looks at the player from where the camera is on this frame.
	 *
	 * @param object stands where the player does and is turned as they are
	 */
	void look(WorldView view, RuneLiteObject object)
	{
		sin = Perspective.SINEF[object.getOrientation()];
		cos = Perspective.COSINEF[object.getOrientation()];
		int x = object.getX();
		int y = object.getY();
		int z = object.getZ();
		double[] way = {client.getCameraX() - x, client.getCameraZ() - z, client.getCameraY() - y};
		Projection boat = view.isTopLevel() ? null : view.getCanvasProjection();
		if (boat != null)
		{
			// The camera isn't in a boat's own world, but the way things there go into its picture tells where it would be.
			int step = Perspective.LOCAL_TILE_SIZE;
			float[] here = boat.project(x, z, y);
			float[][] steps = {boat.project(x + step, z, y), boat.project(x, z + step, y), boat.project(x, z, y + step)};
			for (int axis = 0; axis < 3; axis++)
			{
				way[axis] = 0;
				for (int i = 0; i < 3; i++)
				{
					way[axis] -= (steps[axis][i] - here[i]) / step * here[i];
				}
			}
		}
		east = way[0];
		north = way[2];
		camera = new double[]{turnedX(east, north), way[1], turnedZ(east, north)};
	}

	/**
	 * Cuts the drawn faces of what's worn into small ones, or a whole ear would be hidden for its middle being behind
	 * hair. They take the place of faces and points that aren't drawn, as far as there are any.
	 */
	static void split(Model worn)
	{
		int[][] corners = {worn.getFaceIndices1(), worn.getFaceIndices2(), worn.getFaceIndices3()};
		int[][] colours = {worn.getFaceColors1(), worn.getFaceColors2(), worn.getFaceColors3()};
		float[][] points = {worn.getVerticesX(), worn.getVerticesY(), worn.getVerticesZ()};
		byte[] alpha = worn.getFaceTransparencies();
		byte[] priorities = worn.getFaceRenderPriorities();
		short[] textures = worn.getFaceTextures();
		PriorityQueue<Integer> shown = new PriorityQueue<>(Comparator.comparingDouble(face -> -longestSide(points, corners, face)));
		Deque<Integer> freeFaces = new ArrayDeque<>();
		Set<Integer> used = new HashSet<>();
		for (int face = 0; face < worn.getFaceCount(); face++)
		{
			if (colours[2][face] == -2)
			{
				freeFaces.add(face);
				continue;
			}
			shown.add(face);
			for (int[] corner : corners)
			{
				used.add(corner[face]);
			}
		}
		for (int point = 0; point < worn.getVerticesCount() && !shown.isEmpty(); point++)
		{
			if (used.contains(point))
			{
				continue;
			}
			int face = shown.peek();
			double longest = longestSide(points, corners, face);
			if (longest <= PART || freeFaces.isEmpty())
			{
				// Left over, but it still counts towards how large the model is.
				for (float[] axis : points)
				{
					axis[point] = axis[corners[0][face]];
				}
				continue;
			}
			shown.remove();
			int from = 0;
			while (side(points, corners, face, from) < longest)
			{
				from++;
			}
			int to = (from + 1) % corners.length;
			// Halved at the middle of its longest side, so the pieces don't get ever thinner.
			for (float[] axis : points)
			{
				axis[point] = (axis[corners[from][face]] + axis[corners[to][face]]) / 2;
			}
			int half = freeFaces.remove();
			for (int i = 0; i < corners.length; i++)
			{
				corners[i][half] = corners[i][face];
				colours[i][half] = colours[i][face];
			}
			corners[to][face] = point;
			corners[from][half] = point;
			// A face in a single flat colour only has the first.
			if (colours[2][face] >= 0)
			{
				int colour = (colours[from][face] + colours[to][face]) / 2;
				colours[to][face] = colour;
				colours[from][half] = colour;
			}
			if (alpha != null)
			{
				alpha[half] = alpha[face];
			}
			if (priorities != null)
			{
				priorities[half] = priorities[face];
			}
			if (textures != null)
			{
				textures[half] = textures[face];
			}
			shown.add(face);
			shown.add(half);
		}
	}

	private static double longestSide(float[][] points, int[][] corners, int face)
	{
		return IntStream.range(0, corners.length).mapToDouble(from -> side(points, corners, face, from)).max().orElse(0);
	}

	/** How long the side of a face is that runs from one corner to the next. */
	private static double side(float[][] points, int[][] corners, int face, int from)
	{
		int a = corners[from][face];
		int b = corners[(from + 1) % corners.length][face];
		return Math.sqrt(Arrays.stream(points).mapToDouble(axis -> Math.pow(axis[a] - axis[b], 2)).sum());
	}

	/** Marks the faces of what's worn whose middle is behind one of the player's as not drawn. */
	void hide(Model worn, Model player)
	{
		int[] shown = worn.getFaceColors3();
		int[][] corners = {worn.getFaceIndices1(), worn.getFaceIndices2(), worn.getFaceIndices3()};
		double[][] points = wornPlaces = fromCamera(worn, wornPlaces);
		middles = grown(middles, shown.length);
		if (parts.length < shown.length)
		{
			parts = new int[shown.length];
			sorted = new int[shown.length];
		}
		int count = 0;
		double[] ahead = new double[3];
		for (int face = 0; face < shown.length; face++)
		{
			if (shown[face] == -2 || size(points, corners, face) <= 0)
			{
				continue;
			}
			for (int axis = 0; axis < 3; axis++)
			{
				middles[axis][count] = 0;
				for (int[] corner : corners)
				{
					middles[axis][count] += points[axis][corner[face]] / 3;
				}
				ahead[axis] += middles[axis][count];
			}
			parts[count++] = face;
		}
		// Where all of it is in the picture, as most of the player is nowhere near it.
		double[] aside = cross(ahead, new double[]{0, 1, 0});
		double[] above = cross(aside, ahead);
		double[][] picture = wornPicture = inPicture(middles, count, ahead, aside, above, wornPicture);
		double[] least = {Double.MAX_VALUE, Double.MAX_VALUE};
		double[] most = {-Double.MAX_VALUE, -Double.MAX_VALUE};
		for (int axis = 0; axis < 2; axis++)
		{
			for (int part = 0; part < count; part++)
			{
				least[axis] = Math.min(least[axis], picture[axis][part]);
				most[axis] = Math.max(most[axis], picture[axis][part]);
			}
		}

		// What's in each column, one after the other.
		double width = Math.max((most[0] - least[0]) / COLUMNS, EDGE);
		Arrays.fill(starts, 0);
		for (int part = 0; part < count; part++)
		{
			starts[column(picture[0][part] - least[0], width) + 1]++;
		}
		for (int column = 0; column < COLUMNS; column++)
		{
			starts[column + 1] += starts[column];
		}
		System.arraycopy(starts, 0, next, 0, starts.length);
		for (int part = 0; part < count; part++)
		{
			sorted[next[column(picture[0][part] - least[0], width)]++] = part;
		}

		int[] drawn = player.getFaceColors3();
		int[] ownA = player.getFaceIndices1();
		int[] ownB = player.getFaceIndices2();
		int[] ownC = player.getFaceIndices3();
		double[][] own = ownPlaces = fromCamera(player, ownPlaces);
		ownPicture = inPicture(own, player.getVerticesCount(), ahead, aside, above, ownPicture);
		for (int face = 0; face < player.getFaceCount(); face++)
		{
			int a = ownA[face];
			int b = ownB[face];
			int c = ownC[face];
			double left = Math.min(ownPicture[0][a], Math.min(ownPicture[0][b], ownPicture[0][c]));
			double right = Math.max(ownPicture[0][a], Math.max(ownPicture[0][b], ownPicture[0][c]));
			if (drawn[face] == -2 || right < least[0] || left > most[0])
			{
				continue;
			}
			double low = Math.min(ownPicture[1][a], Math.min(ownPicture[1][b], ownPicture[1][c]));
			double high = Math.max(ownPicture[1][a], Math.max(ownPicture[1][b], ownPicture[1][c]));
			if (high < least[1] || low > most[1])
			{
				continue;
			}
			double[] besideA = cross(own, c, b);
			// Not positive for a face that's turned away from the camera, which isn't drawn.
			double size = own[0][a] * besideA[0] + own[1][a] * besideA[1] + own[2][a] * besideA[2];
			if (size <= 0)
			{
				continue;
			}
			double[] besideB = cross(own, a, c);
			double[] besideC = cross(own, b, a);
			boolean inFront = ownPicture[2][a] > 0 && ownPicture[2][b] > 0 && ownPicture[2][c] > 0;
			int from = inFront ? starts[column(left - EDGE - least[0], width)] : 0;
			int to = inFront ? starts[column(right + EDGE - least[0], width) + 1] : count;
			for (int i = from; i < to; i++)
			{
				int part = sorted[i];
				if (inFront && (picture[0][part] < left - EDGE || picture[0][part] > right + EDGE
					|| picture[1][part] < low - EDGE || picture[1][part] > high + EDGE))
				{
					continue;
				}
				// How much of each corner there is where the way to the middle goes through the face, if it does.
				double x = middles[0][part];
				double y = middles[1][part];
				double z = middles[2][part];
				double ofA = x * besideA[0] + y * besideA[1] + z * besideA[2];
				double ofB = ofA < 0 ? -1 : x * besideB[0] + y * besideB[1] + z * besideB[2];
				double ofC = ofB < 0 ? -1 : x * besideC[0] + y * besideC[1] + z * besideC[2];
				if (ofC >= 0 && ofA + ofB + ofC > size)
				{
					shown[parts[part]] = -2;
				}
			}
		}
	}

	private static int column(double across, double width)
	{
		return Math.max(0, Math.min(COLUMNS - 1, (int) Math.floor(across / width)));
	}

	/** The given lists, or longer ones if they're too short. */
	private static double[][] grown(double[][] lists, int length)
	{
		return lists[0].length < length ? new double[lists.length][length] : lists;
	}

	/** Where the first so many places are in the picture, across and up, and how far away they are, in the given lists. */
	private static double[][] inPicture(double[][] places, int count, double[] ahead, double[] aside, double[] above, double[][] lists)
	{
		double[][] picture = grown(lists, count);
		for (int i = 0; i < count; i++)
		{
			double x = places[0][i];
			double y = places[1][i];
			double z = places[2][i];
			double depth = x * ahead[0] + y * ahead[1] + z * ahead[2];
			picture[0][i] = (x * aside[0] + y * aside[1] + z * aside[2]) / depth;
			picture[1][i] = (x * above[0] + y * above[1] + z * above[2]) / depth;
			picture[2][i] = depth;
		}
		return picture;
	}

	/** How large a face looks from the camera; not positive if it's turned away. */
	private static double size(double[][] points, int[][] corners, int face)
	{
		double[] beside = cross(points, corners[2][face], corners[1][face]);
		int a = corners[0][face];
		return points[0][a] * beside[0] + points[1][a] * beside[1] + points[2][a] * beside[2];
	}

	/**
	 * Has a model painted after the player, by letting it stand a little nearer to the camera. Its points go back by as
	 * much, so it's still seen where it was.
	 *
	 * @return how far east and north of the player it's to stand
	 */
	int[] bringNearer(Model worn)
	{
		double distance = Math.hypot(east, north);
		int toEast = (int) Math.round(NEARER * east / distance);
		int toNorth = (int) Math.round(NEARER * north / distance);
		float[] x = worn.getVerticesX();
		float[] z = worn.getVerticesZ();
		for (int point = 0; point < worn.getVerticesCount(); point++)
		{
			x[point] -= turnedX(toEast, toNorth);
			z[point] -= turnedZ(toEast, toNorth);
		}
		return new int[]{toEast, toNorth};
	}

	/** Brings the points of a hat nearer to the camera along the lines they're seen by, so it looks the same. */
	void bringForward(Model head, int[] hat)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		for (int point : hat)
		{
			double[] way = {camera[0] - x[point], camera[1] - y[point], camera[2] - z[point]};
			// Not past a camera that's right next to it.
			double part = HAT_NEARER / Math.max(2 * HAT_NEARER, Math.sqrt(dot(way, way)));
			x[point] += way[0] * part;
			y[point] += way[1] * part;
			z[point] += way[2] * part;
		}
	}

	// A way along the ground, turned to how the player's model is before the game turns it with the player.
	private double turnedX(double east, double north)
	{
		return east * cos - north * sin;
	}

	private double turnedZ(double east, double north)
	{
		return north * cos + east * sin;
	}

	/** A model's points as seen from the camera, by axis, in the given lists. */
	private double[][] fromCamera(Model model, double[][] lists)
	{
		float[][] axes = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		int count = model.getVerticesCount();
		double[][] places = grown(lists, count);
		for (int axis = 0; axis < axes.length; axis++)
		{
			for (int point = 0; point < count; point++)
			{
				places[axis][point] = axes[axis][point] - camera[axis];
			}
		}
		return places;
	}

	/** The same as below for two of a list of places. */
	private static double[] cross(double[][] places, int a, int b)
	{
		return new double[]{places[1][a] * places[2][b] - places[2][a] * places[1][b],
			places[2][a] * places[0][b] - places[0][a] * places[2][b], places[0][a] * places[1][b] - places[1][a] * places[0][b]};
	}

	static double[] cross(double[] a, double[] b)
	{
		return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	static double dot(double[] a, double[] b)
	{
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}
}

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
 * models whole, one over the other and the nearest last, whichever parts of them are in front.
 */
final class Occlusion
{
	// How much nearer than the player it goes: too little to put it on other tiles.
	private static final int NEARER = 2;
	// How long the sides of the faces it hides may be, in model units.
	private static final int PART = 2;

	// How far the player is turned.
	private final double sin;
	private final double cos;
	// How far away the camera is along the ground, and where it is among the points of the player's model.
	private final double east;
	private final double north;
	private final double[] camera;

	/** @param object stands where the player does and is turned as they are */
	Occlusion(Client client, WorldView view, RuneLiteObject object)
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
		double[][] points = fromCamera(worn);
		int[] parts = IntStream.range(0, shown.length)
			.filter(face -> shown[face] != -2 && size(points, corners, face) > 0).toArray();
		double[][] middles = new double[parts.length][3];
		double[] ahead = new double[3];
		for (int part = 0; part < parts.length; part++)
		{
			for (int axis = 0; axis < 3; axis++)
			{
				for (int[] corner : corners)
				{
					middles[part][axis] += points[corner[parts[part]]][axis] / 3;
				}
				ahead[axis] += middles[part][axis];
			}
		}
		// Where all of it is in the picture, as most of the player is nowhere near it.
		double[] aside = cross(ahead, new double[]{0, 1, 0});
		double[] above = cross(aside, ahead);
		double[][] picture = Arrays.stream(middles).map(middle -> inPicture(middle, ahead, aside, above)).toArray(double[][]::new);
		double[] least = {Double.MAX_VALUE, Double.MAX_VALUE};
		double[] most = {-Double.MAX_VALUE, -Double.MAX_VALUE};
		for (double[] middle : picture)
		{
			for (int axis = 0; axis < 2; axis++)
			{
				least[axis] = Math.min(least[axis], middle[axis]);
				most[axis] = Math.max(most[axis], middle[axis]);
			}
		}

		int[] drawn = player.getFaceColors3();
		int[][] ownCorners = {player.getFaceIndices1(), player.getFaceIndices2(), player.getFaceIndices3()};
		double[][] own = fromCamera(player);
		double[][] ownPicture = Arrays.stream(own).map(point -> inPicture(point, ahead, aside, above)).toArray(double[][]::new);
		for (int face = 0; face < player.getFaceCount(); face++)
		{
			if (drawn[face] == -2 || beside(ownPicture, ownCorners, face, least, most))
			{
				continue;
			}
			// Not positive for a face that's turned away from the camera, which isn't drawn.
			double size = size(own, ownCorners, face);
			if (size <= 0)
			{
				continue;
			}
			double[] a = own[ownCorners[0][face]];
			double[] b = own[ownCorners[1][face]];
			double[] c = own[ownCorners[2][face]];
			double[] besideA = cross(c, b);
			double[] besideB = cross(a, c);
			double[] besideC = cross(b, a);
			for (int part = 0; part < parts.length; part++)
			{
				// How much of each corner there is where the way to the middle goes through the face, if it does.
				double ofA = dot(middles[part], besideA);
				double ofB = ofA < 0 ? -1 : dot(middles[part], besideB);
				double ofC = ofB < 0 ? -1 : dot(middles[part], besideC);
				if (ofC >= 0 && ofA + ofB + ofC > size)
				{
					shown[parts[part]] = -2;
				}
			}
		}
	}

	/** Whether a face is wholly to one side of a part of the picture. */
	private static boolean beside(double[][] picture, int[][] corners, int face, double[] least, double[] most)
	{
		for (int axis = 0; axis < 2; axis++)
		{
			double a = picture[corners[0][face]][axis];
			double b = picture[corners[1][face]][axis];
			double c = picture[corners[2][face]][axis];
			if (Math.max(a, Math.max(b, c)) < least[axis] || Math.min(a, Math.min(b, c)) > most[axis])
			{
				return true;
			}
		}
		return false;
	}

	private static double[] inPicture(double[] point, double[] ahead, double[] aside, double[] above)
	{
		double depth = dot(point, ahead);
		return new double[]{dot(point, aside) / depth, dot(point, above) / depth};
	}

	/** How large a face looks from the camera; not positive if it's turned away. */
	private static double size(double[][] points, int[][] corners, int face)
	{
		return dot(points[corners[0][face]], cross(points[corners[2][face]], points[corners[1][face]]));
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

	// A way along the ground, turned to how the player's model is before the game turns it with the player.
	private double turnedX(double east, double north)
	{
		return east * cos - north * sin;
	}

	private double turnedZ(double east, double north)
	{
		return north * cos + east * sin;
	}

	private double[][] fromCamera(Model model)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		return IntStream.range(0, model.getVerticesCount())
			.mapToObj(point -> new double[]{x[point] - camera[0], y[point] - camera[1], z[point] - camera[2]}).toArray(double[][]::new);
	}

	private static double[] cross(double[] a, double[] b)
	{
		return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double dot(double[] a, double[] b)
	{
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}
}

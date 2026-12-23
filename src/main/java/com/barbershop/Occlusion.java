package com.barbershop;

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

	/** Marks the faces of what's worn whose middle is behind one of the player's as not drawn. */
	void hide(Model worn, Model player)
	{
		int[] shown = worn.getFaceColors3();
		int[] parts = IntStream.range(0, shown.length).filter(face -> shown[face] != -2).toArray();
		double[][] middles = new double[shown.length][3];
		for (int part : parts)
		{
			for (int[] corner : new int[][]{worn.getFaceIndices1(), worn.getFaceIndices2(), worn.getFaceIndices3()})
			{
				double[] point = fromCamera(worn, corner[part]);
				for (int axis = 0; axis < 3; axis++)
				{
					middles[part][axis] += point[axis] / 3;
				}
			}
		}
		int[] drawn = player.getFaceColors3();
		for (int face = 0; face < player.getFaceCount(); face++)
		{
			double[] a = fromCamera(player, player.getFaceIndices1()[face]);
			double[] b = fromCamera(player, player.getFaceIndices2()[face]);
			double[] c = fromCamera(player, player.getFaceIndices3()[face]);
			double[] besideA = cross(c, b);
			// Negative for a face that's turned away from the camera, which isn't drawn.
			double size = dot(a, besideA);
			if (size <= 0 || drawn[face] == -2)
			{
				continue;
			}
			double[] besideB = cross(a, c);
			double[] besideC = cross(b, a);
			for (int part : parts)
			{
				// How much of each corner there is where the way to the middle goes through the face, if it does.
				double ofA = dot(middles[part], besideA);
				double ofB = dot(middles[part], besideB);
				double ofC = dot(middles[part], besideC);
				if (ofA >= 0 && ofB >= 0 && ofC >= 0 && ofA + ofB + ofC > size)
				{
					shown[part] = -2;
				}
			}
		}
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

	private double[] fromCamera(Model model, int point)
	{
		return new double[]{
			model.getVerticesX()[point] - camera[0], model.getVerticesY()[point] - camera[1], model.getVerticesZ()[point] - camera[2]
		};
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

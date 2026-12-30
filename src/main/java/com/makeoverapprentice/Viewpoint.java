package com.makeoverapprentice;

import java.util.Arrays;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Projection;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Where the camera is relative to the worn head, and moving points towards it, to put hats in front of hair for
 * graphics plugins that draw by depth.
 */
final class Viewpoint
{
	/** How much nearer to the camera hats are drawn at least. */
	static final double HAT_NEARER = 3;

	private Viewpoint()
	{
	}

	/**
	 * The camera's position in an object's model space.
	 *
	 * @param view the world the object is in
	 */
	static double[] camera(Client client, WorldView view, RuneLiteObject object)
	{
		double sin = Perspective.SINEF[object.getOrientation()];
		double cos = Perspective.COSINEF[object.getOrientation()];
		int x = object.getX();
		int y = object.getY();
		int z = object.getZ();
		double[] way = {client.getCameraFpX() - x, client.getCameraFpZ() - z, client.getCameraFpY() - y};
		Projection boat = view.isTopLevel() ? null : view.getCanvasProjection();
		if (boat != null)
		{
			// Works out the camera's position in a boat's own world from how points there are projected.
			int step = Perspective.LOCAL_TILE_SIZE;
			// Each needs an array of its own, as the client returns the same one every time otherwise.
			float[] here = boat.project(x, z, y, new float[3]);
			float[][] steps = {
				boat.project(x + step, z, y, new float[3]),
				boat.project(x, z + step, y, new float[3]),
				boat.project(x, z, y + step, new float[3])
			};
			for (int axis = 0; axis < 3; axis++)
			{
				way[axis] = 0;
				for (int i = 0; i < 3; i++)
				{
					way[axis] -= (steps[axis][i] - here[i]) / step * here[i];
				}
			}
		}
		// Turned back by the object's orientation.
		return new double[]{way[0] * cos - way[2] * sin, way[1], way[2] * cos + way[0] * sin};
	}

	/** Moves points towards the camera along the lines of sight, or away from it for negative distances. */
	static void bringForward(Model head, int[] points, double[] camera, double nearer)
	{
		double[] each = new double[points.length];
		Arrays.fill(each, nearer);
		bringForward(head, points, camera, each);
	}

	/** The same, each point by its own distance. */
	static void bringForward(Model head, int[] points, double[] camera, double[] nearer)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		for (int i = 0; i < points.length; i++)
		{
			int point = points[i];
			double[] way = {camera[0] - x[point], camera[1] - y[point], camera[2] - z[point]};
			// Keeps points from passing a camera that's right next to them.
			double part = nearer[i] / Math.max(2 * Math.abs(nearer[i]), Math.sqrt(dot(way, way)));
			x[point] += way[0] * part;
			y[point] += way[1] * part;
			z[point] += way[2] * part;
		}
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

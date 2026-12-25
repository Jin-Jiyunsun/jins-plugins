package com.makeoverapprentice;

import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Projection;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Where the player's head is seen from on this frame. Brings hats nearer to it while a graphics plugin is on, which goes
 * by how far away things are, so hair doesn't show through them.
 */
final class Viewpoint
{
	/** How much nearer than it is a hat is drawn. */
	static final double HAT_NEARER = 3;

	private Viewpoint()
	{
	}

	/**
	 * Where the camera is on this frame, among the points of an object's model.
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
		// Turned to how the model is before the game turns it with the player.
		return new double[]{way[0] * cos - way[2] * sin, way[1], way[2] * cos + way[0] * sin};
	}

	/** Brings points nearer to the camera, or further away for less than 0, along the lines they're seen by, so it looks the same. */
	static void bringForward(Model head, int[] points, double[] camera, double nearer)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		for (int point : points)
		{
			double[] way = {camera[0] - x[point], camera[1] - y[point], camera[2] - z[point]};
			// Not past a camera that's right next to it.
			double part = nearer / Math.max(2 * Math.abs(nearer), Math.sqrt(dot(way, way)));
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

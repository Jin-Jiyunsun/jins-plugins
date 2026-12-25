package com.makeoverapprentice;

import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;

/**
 * Orders a hat on the player's own hair as the game does with face priorities. Graphics plugins go by depth, so each
 * priority is a layer that's moved in front of or behind the rest along the lines of sight.
 */
@RequiredArgsConstructor
class HatLayers
{
	/** How far down each copy of the hat is while it's joined to the head. */
	static final int APART = 3000;
	// Priorities from here on are ordered by distance.
	static final int BY_DISTANCE = 10;
	// The space between layers, and the least thickness of one.
	private static final double GAP = 1;
	private static final double THICKNESS = 4;

	/**
	 * The points of each layer: those over the head from the lowest priority up, and those behind it from the highest
	 * down.
	 */
	private final int[][] over;
	private final int[][] under;
	/** The points of everything else that shows. */
	private final int[] rest;

	/** How many layers a hat has, which is how many copies it takes. */
	static int count(ModelData hat)
	{
		byte[] orders = hat.shallowCopy().light().getFaceRenderPriorities();
		return orders == null ? 1 : (int) IntStream.range(0, orders.length).map(face -> orders[face]).distinct().count();
	}

	/**
	 * Brings the copies of a hat back up onto a lit head, each with only the faces of one layer.
	 *
	 * @param start the first face of the first copy
	 * @param end the face after the last copy
	 * @param faces how many faces a copy has
	 */
	static HatLayers find(Model model, int start, int end, int faces)
	{
		float[] y = model.getVerticesY();
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			while (y[point] > HatFit.APART / 2f)
			{
				y[point] -= y[point] > APART ? APART : HatFit.APART;
			}
		}
		// Clears the measured bounds.
		model.translate(0, 0, 0);
		int[] shown = model.getFaceColors3();
		byte[] orders = model.getFaceRenderPriorities();
		int[][] layers = new int[BY_DISTANCE][];
		boolean[] layered = new boolean[model.getFaceCount()];
		int[] different = orders == null ? new int[]{HeadBuilder.HEAD_PRIORITY}
			: IntStream.range(start, start + faces).map(face -> orders[face]).distinct().toArray();
		for (int i = 0; start + i * faces < end; i++)
		{
			int order = different[i];
			int[] own = IntStream.range(start + i * faces, start + (i + 1) * faces)
				.filter(face -> orders == null || orders[face] == order).toArray();
			IntStream.range(start + i * faces, start + (i + 1) * faces)
				.filter(face -> orders != null && orders[face] != order).forEach(face -> shown[face] = -2);
			if (order != HeadBuilder.HEAD_PRIORITY && order < BY_DISTANCE)
			{
				layers[order] = points(model, IntStream.of(own).filter(face -> shown[face] != -2));
				IntStream.of(own).forEach(face -> layered[face] = true);
			}
		}
		int[] rest = points(model, IntStream.range(0, model.getFaceCount()).filter(face -> shown[face] != -2 && !layered[face]));
		return new HatLayers(
			IntStream.range(HeadBuilder.HEAD_PRIORITY + 1, BY_DISTANCE).filter(order -> layers[order] != null)
				.mapToObj(order -> layers[order]).toArray(int[][]::new),
			IntStream.range(0, HeadBuilder.HEAD_PRIORITY).map(order -> HeadBuilder.HEAD_PRIORITY - 1 - order)
				.filter(order -> layers[order] != null).mapToObj(order -> layers[order]).toArray(int[][]::new),
			rest);
	}

	private static int[] points(Model model, IntStream faces)
	{
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		return faces.flatMap(face -> IntStream.of(a[face], b[face], c[face])).distinct().toArray();
	}

	/** Moves the layers into place for this camera position. */
	void place(Model head, double[] camera)
	{
		float[][] places = {head.getVerticesX(), head.getVerticesY(), head.getVerticesZ()};
		double[] ahead = new double[places.length];
		for (int axis = 0; axis < places.length; axis++)
		{
			for (int point : rest)
			{
				ahead[axis] += (places[axis][point] - camera[axis]) / rest.length;
			}
		}
		double length = Math.sqrt(Viewpoint.dot(ahead, ahead));
		for (int axis = 0; axis < places.length; axis++)
		{
			ahead[axis] /= length;
		}
		double[] all = reach(places, rest, camera, ahead);
		if (all[0] < (GAP + THICKNESS) * (over.length + 1))
		{
			// The camera is right next to it.
			return;
		}
		double front = all[0];
		for (int[] layer : over)
		{
			double[] from = reach(places, layer, camera, ahead);
			double far = Math.min(from[1], front - GAP);
			front = Math.min(from[0], far - THICKNESS);
			move(places, layer, camera, ahead, from, front, far);
		}
		double back = all[1];
		for (int[] layer : under)
		{
			double[] from = reach(places, layer, camera, ahead);
			double near = Math.max(from[0], back + GAP);
			back = Math.max(from[1], near + THICKNESS);
			move(places, layer, camera, ahead, from, near, back);
		}
	}

	/** The distances to the nearest and furthest of these points. */
	private static double[] reach(float[][] places, int[] points, double[] camera, double[] ahead)
	{
		double near = Double.MAX_VALUE;
		double far = 0;
		for (int point : points)
		{
			double away = away(places, point, camera, ahead);
			near = Math.min(near, away);
			far = Math.max(far, away);
		}
		return new double[]{near, far};
	}

	private static double away(float[][] places, int point, double[] camera, double[] ahead)
	{
		double away = 0;
		for (int axis = 0; axis < places.length; axis++)
		{
			away += (places[axis][point] - camera[axis]) * ahead[axis];
		}
		return away;
	}

	/**
	 * Moves points along the lines of sight, from one range of distances to another. It's even in one over the
	 * distance, which keeps flat faces flat.
	 */
	private static void move(float[][] places, int[] points, double[] camera, double[] ahead, double[] from, double near, double far)
	{
		double size = Math.min(1 / from[1] - 1 / from[0], -1e-9);
		for (int point : points)
		{
			double away = away(places, point, camera, ahead);
			double part = 1 / ((1 / near + (1 / away - 1 / from[0]) * (1 / far - 1 / near) / size) * away);
			for (int axis = 0; axis < places.length; axis++)
			{
				places[axis][point] = (float) (camera[axis] + (places[axis][point] - camera[axis]) * part);
			}
		}
	}
}

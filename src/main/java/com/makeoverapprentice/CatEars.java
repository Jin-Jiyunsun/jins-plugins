package com.makeoverapprentice;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.stream.IntStream;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;

/** Makes a head look right with cat ears: without the human ones sticking out, and with the roots shaded like the hair. */
final class CatEars
{
	// How far out the side of a head is for body type A and B in the world, and in dialogue.
	private static final int SIDE_A = 10;
	private static final int SIDE_B = 8;
	private static final int CHATHEAD_SIDE = 40;
	// The same in dialogue where hair goes over it, which closes cracks at its edge.
	private static final int CHATHEAD_HAIR_SIDE = 42;
	// The heights that human ears stick out at, in the world and in dialogue.
	private static final float[] HEIGHTS = {-184.5f, -173.5f};
	private static final float[] CHATHEAD_HEIGHTS = {-25, -12};
	// How far forward they start for body type A and B, and in dialogue. Wide faces can stick out as far in front of this.
	private static final int FRONT_A = -9;
	private static final int FRONT_B = -5;
	private static final int CHATHEAD_FRONT = -10;

	// Places around a human ear, back and down, and how many of them have to be hair to fill its place.
	private static final double[][] AROUND = {{-5, 0}, {-5, -3}, {-3, -5}, {0, -6}, {3, -5}, {5, -3}, {6, 0}};
	private static final int ENOUGH = 5;
	// How much lower and further forward than the ear the skin beside it that's filled as well can reach.
	private static final int LOWER = 4;
	private static final int FURTHER_FORWARD = 2;
	// How much larger cat ears are made in dialogue, where the item's are small.
	private static final float CHATHEAD_LARGER = 1.5f;
	// The angle that the player's head is seen from in dialogue.
	private static final int TILT = 40;
	private static final double SIN_TURN = Math.sin(HeadPreview.TURN * Perspective.UNIT);
	private static final double COS_TURN = Math.cos(HeadPreview.TURN * Perspective.UNIT);
	private static final double SIN_TILT = Math.sin(TILT * Perspective.UNIT);
	private static final double COS_TILT = Math.cos(TILT * Perspective.UNIT);

	private CatEars()
	{
	}

	/**
	 * Moves the points of the human ears in to the side of the head. Any further opens gaps beside the hair.
	 *
	 * @param skin the head's shown skin faces
	 */
	static ModelData withoutHumanEars(ModelData head, boolean[] skin, boolean bodyB, boolean chathead)
	{
		int side = chathead ? CHATHEAD_SIDE : bodyB ? SIDE_B : SIDE_A;
		int front = chathead ? CHATHEAD_FRONT : bodyB ? FRONT_B : FRONT_A;
		float[] heights = chathead ? CHATHEAD_HEIGHTS : HEIGHTS;
		ModelData flat = head.shallowCopy().cloneVertices();
		float[] before = head.getVerticesX();
		float[] x = flat.getVerticesX();
		float[] y = flat.getVerticesY();
		float[] z = flat.getVerticesZ();
		int[][] corners = Meshes.corners(flat);
		int[] faces = IntStream.range(0, skin.length).filter(face -> skin[face]).toArray();
		for (int point : Meshes.points(corners, Arrays.stream(faces)))
		{
			if (Math.abs(before[point]) > side && y[point] > heights[0] && y[point] < heights[1] && z[point] > front)
			{
				x[point] = Math.signum(before[point]) * side;
			}
		}
		return flat;
	}

	/**
	 * Gives the skin where the human ears were the hair's main colour, on each side that has enough hair around it.
	 *
	 * @param head the head with its own ears
	 * @param flat the copy without them, which is changed
	 * @param skin the head's shown skin faces
	 * @param hidden the faces that aren't shown
	 * @param hair the unlit main colour of hair
	 * @param hairShade its second shade, which highlights replace
	 * @return the faces that got it
	 */
	static BitSet fill(ModelData head, ModelData flat, boolean[] skin, boolean[] hidden, boolean chathead, short hair, short hairShade)
	{
		float[] before = head.getVerticesX();
		float[][] places = Meshes.places(flat);
		int[][] corners = Meshes.corners(flat);
		int size = chathead ? HeadBuilder.CHATHEAD_SIZE : 1;
		short[] colours = flat.getFaceColors();
		BitSet filled = new BitSet();
		for (int side : new int[]{-1, 1})
		{
			BitSet moved = new BitSet();
			BitSet patch = new BitSet();
			Arrays.stream(Meshes.points(corners, IntStream.range(0, skin.length).filter(face -> skin[face])))
				.filter(point -> before[point] * side > 0 && before[point] != places[0][point]).forEach(moved::set);
			for (int face = 0; face < skin.length; face++)
			{
				if (skin[face] && Meshes.points(corners, face).anyMatch(moved::get))
				{
					Meshes.points(corners, face).forEach(patch::set);
				}
			}
			if (moved.isEmpty())
			{
				continue;
			}
			double y = moved.stream().mapToDouble(point -> places[1][point]).average().orElse(0);
			double z = moved.stream().mapToDouble(point -> places[2][point]).average().orElse(0);
			float[] depth = new float[before.length];
			for (int point = 0; point < depth.length; point++)
			{
				depth[point] = -places[0][point] * side;
			}
			float[][] seen = {places[2], places[1], depth};
			int[] faces = IntStream.range(0, hidden.length).filter(face -> !hidden[face]).toArray();
			int found = 0;
			for (double[] way : AROUND)
			{
				int face = nearest(seen, corners, faces, z + way[0] * size, y + way[1] * size);
				found += face != -1 && (colours[face] == hair || colours[face] == hairShade) ? 1 : 0;
			}
			if (found < ENOUGH)
			{
				continue;
			}
			if (chathead)
			{
				moved.stream().forEach(point -> places[0][point] = side * CHATHEAD_HAIR_SIDE);
			}
			double bottom = patch.stream().mapToDouble(point -> places[1][point]).max().orElse(0) + LOWER * size;
			double front = patch.stream().mapToDouble(point -> places[2][point]).min().orElse(0) - FURTHER_FORWARD * size;
			for (int face = 0; face < skin.length; face++)
			{
				boolean behind = Meshes.points(corners, face).allMatch(point -> patch.get(point) || places[2][point] >= z);
				if (skin[face] && Meshes.points(corners, face).filter(patch::get).count() > (behind ? 0 : 1)
					&& Meshes.points(corners, face).allMatch(point -> places[1][point] < bottom && places[2][point] >= front))
				{
					colours[face] = hair;
					filled.set(face);
				}
			}
			// Skin left in a corner between that and the hair. Below the ear it would stick out on the cheek.
			BitSet edge = new BitSet();
			Arrays.stream(Meshes.points(corners, filled.stream())).filter(point -> places[0][point] * side > 0).forEach(edge::set);
			for (int face = 0; face < skin.length; face++)
			{
				int[] open = Meshes.points(corners, face).filter(point -> !edge.get(point)).toArray();
				int over = !skin[face] || filled.get(face) || open.length != 1 || places[1][open[0]] > y
					|| places[2][open[0]] < front - FURTHER_FORWARD * size ? -1 : nearest(seen, corners, faces, places[2][open[0]], places[1][open[0]]);
				if (over != -1 && !skin[over] && (colours[over] == hair || colours[over] == hairShade))
				{
					colours[face] = hair;
					filled.set(face);
				}
			}
		}
		return filled;
	}

	/** Makes cat ears larger in dialogue: no further out, and with their inner corners as high as they were, on the hair. */
	static void enlarge(Model model, int start, int end)
	{
		float[][] places = Meshes.places(model);
		int[] points = Meshes.points(Meshes.corners(model), IntStream.range(start, end));
		for (int side : new int[]{-1, 1})
		{
			Integer[] ear = Arrays.stream(points).filter(point -> places[0][point] * side > 0).boxed()
				.sorted(Comparator.comparingDouble(point -> Math.abs(places[0][point]))).toArray(Integer[]::new);
			for (int axis = 0; axis < places.length && ear.length > 0; axis++)
			{
				float from = places[axis][ear[axis == 0 ? ear.length - 1 : 0]];
				for (int point : ear)
				{
					places[axis][point] = from + (places[axis][point] - from) * CHATHEAD_LARGER;
				}
			}
		}
	}

	/**
	 * Puts cat ears in the draw order of the head in dialogue, where the hair or headgear is in front of them from the
	 * angle it's seen from. The rest stays over it.
	 *
	 * @param hatStart the first face of the headgear
	 * @param hatEnd the face after the last
	 */
	static void behindHair(Model model, int start, int end, int hatStart, int hatEnd)
	{
		byte[] orders = model.getFaceRenderPriorities();
		if (orders == null)
		{
			return;
		}
		float[][] places = Meshes.places(model);
		int[][] corners = Meshes.corners(model);
		int[] shown = model.getFaceColors3();
		float[][] seen = new float[3][places[0].length];
		for (int point = 0; point < places[0].length; point++)
		{
			double x = places[0][point] * COS_TURN + places[2][point] * SIN_TURN;
			double z = places[2][point] * COS_TURN - places[0][point] * SIN_TURN;
			seen[0][point] = (float) x;
			seen[1][point] = (float) (places[1][point] * COS_TILT - z * SIN_TILT);
			seen[2][point] = (float) (places[1][point] * SIN_TILT + z * COS_TILT);
		}
		int[] head = IntStream.range(0, model.getFaceCount()).filter(face -> (face < start || face >= end) && shown[face] != Meshes.HIDDEN).toArray();
		int[] hat = Arrays.stream(head).filter(face -> face >= hatStart && face < hatEnd).toArray();
		for (int face = start; face < end; face++)
		{
			int covered = 0;
			boolean behindHat = false;
			for (int corner = 0; corner < 3; corner++)
			{
				// Halfway between the corner and the middle of the face.
				double[] at = new double[3];
				for (int i = 0; i < 3; i++)
				{
					for (int axis = 0; axis < at.length; axis++)
					{
						at[axis] += seen[axis][corners[i][face]] * (i == corner ? 4 : 1) / 6.0;
					}
				}
				int nearest = nearest(seen, corners, head, at[0], at[1]);
				covered += nearest != -1 && depth(seen, corners, nearest, at[0], at[1]) < at[2] ? 1 : 0;
				int over = nearest(seen, corners, hat, at[0], at[1]);
				behindHat |= over != -1 && depth(seen, corners, over, at[0], at[1]) < at[2];
			}
			orders[face] = (byte) (HeadBuilder.CHATHEAD_PRIORITY + (covered > 1 || behindHat ? 0 : 1));
		}
	}

	/** The nearest of the given faces at a place in view, or -1. */
	private static int nearest(float[][] seen, int[][] corners, int[] faces, double across, double down)
	{
		int nearest = -1;
		double least = Double.MAX_VALUE;
		for (int face : faces)
		{
			double depth = depth(seen, corners, face, across, down);
			if (depth < least)
			{
				least = depth;
				nearest = face;
			}
		}
		return nearest;
	}

	/** How far away a face is at a place in view, or the most if it isn't there. */
	private static double depth(float[][] seen, int[][] corners, int face, double across, double down)
	{
		int a = corners[0][face];
		int b = corners[1][face];
		int c = corners[2][face];
		double area = cross(seen, a, b, seen[0][c], seen[1][c]);
		double partC = cross(seen, a, b, across, down) / area;
		double partA = cross(seen, b, c, across, down) / area;
		double partB = 1 - partA - partC;
		return area != 0 && partA >= 0 && partB >= 0 && partC >= 0 ? partA * seen[2][a] + partB * seen[2][b] + partC * seen[2][c] : Double.MAX_VALUE;
	}

	private static double cross(float[][] seen, int a, int b, double across, double down)
	{
		return (seen[0][b] - seen[0][a]) * (down - seen[1][a]) - (seen[1][b] - seen[1][a]) * (across - seen[0][a]);
	}

	/**
	 * Gives the roots of cat ears the shade and normals of the hair around them, less and less towards the tips, and the
	 * hair in place of the human ones all of it.
	 *
	 * @param start the first ear face
	 * @param end the face after the last
	 * @param filled the faces that fill gave the hair's colour
	 * @param hair which faces are hair
	 * @param unlit the faces' colours before lighting
	 * @param fur the hair's main colour
	 */
	static void blend(Model model, int start, int end, BitSet filled, boolean[] hair, short[] unlit, short fur, boolean chathead)
	{
		int[][] corners = Meshes.corners(model);
		int[][] colours = Meshes.colours(model);
		float[][] places = Meshes.places(model);
		int[] shades = new int[model.getVerticesCount()];
		int[] around = IntStream.range(0, hair.length)
			.filter(face -> hair[face] && (face < start || face >= end) && !filled.get(face) && unlit[face] == fur && colours[2][face] >= 0).toArray();
		for (int face : around)
		{
			for (int i = 0; i < corners.length; i++)
			{
				shades[corners[i][face]] = colours[i][face] & 127;
			}
		}
		int[] others = Meshes.points(corners, Arrays.stream(around));
		if (others.length == 0)
		{
			return;
		}
		int[] ears = IntStream.range(start, end).filter(face -> colours[2][face] >= 0).toArray();
		float middleY = HatFit.middleY(chathead);
		float middleZ = HatFit.middleZ(chathead);
		float[] part = new float[shades.length];
		for (int side : new int[]{-1, 1})
		{
			int[] ear = Arrays.stream(Meshes.points(corners, Arrays.stream(ears))).filter(point -> places[0][point] * side > 0).toArray();
			double[] outs = Arrays.stream(ear).mapToDouble(point ->
				Math.hypot(places[0][point], Math.hypot(places[1][point] - middleY, places[2][point] - middleZ))).toArray();
			double root = Arrays.stream(outs).min().orElse(0);
			double tip = Arrays.stream(outs).max().orElse(0);
			for (int i = 0; i < ear.length && tip > root; i++)
			{
				part[ear[i]] = (float) ((tip - outs[i]) / (tip - root));
			}
		}
		int[] patch = filled.stream().filter(face -> colours[2][face] >= 0).toArray();
		for (int point : Meshes.points(corners, Arrays.stream(patch)))
		{
			part[point] = 1;
		}
		// The patch shares points with the hair and skin beside it, which keep their normals.
		BitSet shared = new BitSet();
		Arrays.stream(Meshes.points(corners, IntStream.range(0, hair.length)
			.filter(face -> (face < start || face >= end) && !filled.get(face) && colours[2][face] != Meshes.HIDDEN))).forEach(shared::set);
		int[] mixed = new int[shades.length];
		for (int point = 0; point < part.length; point++)
		{
			if (part[point] > 0)
			{
				mixed[point] = likeHair(model, point, others, shades, shared.get(point) ? 0 : part[point]);
			}
		}
		for (int face : IntStream.concat(Arrays.stream(ears), Arrays.stream(patch)).toArray())
		{
			for (int i = 0; i < corners.length && unlit[face] == fur; i++)
			{
				int point = corners[i][face];
				int shade = colours[i][face] & 127;
				colours[i][face] += Math.round((mixed[point] - shade) * part[point]);
			}
		}
	}

	/** The shade of the hair around a point, which gets this much of its normals too. */
	private static int likeHair(Model model, int point, int[] hair, int[] shades, float part)
	{
		int[][] facing = Meshes.facing(model);
		float[][] places = Meshes.places(model);
		double all = 0;
		double shade = 0;
		double[] normal = new double[places.length];
		for (int other : hair)
		{
			double near = 1 / Math.pow(1 + Meshes.away(places, point, places, other), 2);
			double length = facing[0] == null ? 0 : length(facing, other);
			all += near;
			shade += near * shades[other];
			for (int axis = 0; axis < normal.length && length > 0; axis++)
			{
				normal[axis] += near * facing[axis][other] / length;
			}
		}
		double length = facing[0] == null ? 0 : length(facing, point);
		for (int axis = 0; axis < normal.length && length > 0; axis++)
		{
			facing[axis][point] = (int) Math.round(facing[axis][point] * (1 - part) + normal[axis] / all * length * part);
		}
		return (int) Math.round(shade / all);
	}

	private static double length(int[][] facing, int point)
	{
		return Math.sqrt((double) facing[0][point] * facing[0][point] + (double) facing[1][point] * facing[1][point]
			+ (double) facing[2][point] * facing[2][point]);
	}
}

package com.makeoverapprentice;

import java.util.Arrays;
import java.util.BitSet;
import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.api.ModelData;

/** Whether headgear leaves room on the face in it for glasses and a pipe, as seen from the front. */
@Value
class FaceRoom
{
	// The areas that have to be bare for each body type, around the eyes for glasses and on its side of the mouth for a
	// pipe: from and to how far to the side, and from and to how far down.
	private static final float[] GLASSES_A = {-6, 6, -185, -181};
	private static final float[] GLASSES_B = {-4, 4, -182, -178};
	private static final float[] PIPE_A = {-4, 0, -175, -172};
	private static final float[] PIPE_B = {-4, 0, -172, -169};
	private static final float STEP = 0.5f;
	// Keeps places off the edges between faces, which are at whole units.
	private static final float OFF_EDGE = 0.01f;
	// How much of an area has to be bare.
	private static final float MOST = 0.6f;
	// How many steps along each side of a face of the arms are looked at.
	private static final int ARM_STEPS = 6;
	// How much of the arms can go over headgear: this part of them, or of what's on bare places.
	private static final float ARMS_OVER = 0.05f;
	private static final float ARMS_OVER_BARE = 0.5f;

	private final boolean glasses;
	private final boolean pipe;

	/**
	 * @param parts the models of the headgear and jaw
	 * @param bare which of their faces are bare skin or eyes
	 * @param down how much further down the face is than in those models
	 */
	static FaceRoom find(ModelData[] parts, boolean[][] bare, float down, boolean bodyB)
	{
		return new FaceRoom(isBare(parts, bare, down, bodyB ? GLASSES_B : GLASSES_A), isBare(parts, bare, down, bodyB ? PIPE_B : PIPE_A));
	}

	/** Whether most of an area is bare. */
	private static boolean isBare(ModelData[] parts, boolean[][] bare, float down, float[] area)
	{
		int spots = 0;
		int free = 0;
		for (float x = area[0]; x <= area[1]; x += STEP)
		{
			for (float y = area[2]; y <= area[3]; y += STEP)
			{
				spots++;
				double[] foremost = outermost(parts, bare, 0, 2, -1, x + OFF_EDGE, y - down + OFF_EDGE);
				free += foremost != null && foremost[1] == 1 ? 1 : 0;
			}
		}
		return free >= spots * MOST;
	}

	/**
	 * Whether the arms of glasses would go over the outside of headgear, as seen from the sides. Skin and hair don't count.
	 *
	 * @param from the first face of the glasses in their model
	 * @param to where their faces end
	 * @param front the points of their front, which is brought nearer to the camera
	 */
	static boolean armsGoOver(ModelData glasses, int from, int to, BitSet front, double nearer, ModelData[] headgear, boolean[][] bare)
	{
		float[][] places = {glasses.getVerticesX(), glasses.getVerticesY(), glasses.getVerticesZ()};
		int spots = 0;
		int onBare = 0;
		int over = 0;
		for (int face = from; face < to; face++)
		{
			int[] corners = {glasses.getFaceIndices1()[face], glasses.getFaceIndices2()[face], glasses.getFaceIndices3()[face]};
			if (Arrays.stream(corners).allMatch(front::get))
			{
				continue;
			}
			for (int i = 0; i <= ARM_STEPS; i++)
			{
				for (int j = 0; j <= ARM_STEPS - i; j++)
				{
					int[] parts = {i, j, ARM_STEPS - i - j};
					double[] at = new double[places.length];
					double out = 0;
					for (int corner = 0; corner < corners.length; corner++)
					{
						double part = (double) parts[corner] / ARM_STEPS;
						for (int axis = 0; axis < at.length; axis++)
						{
							at[axis] += places[axis][corners[corner]] * part;
						}
						out += front.get(corners[corner]) ? nearer * part : 0;
					}
					double side = Math.signum(at[0]);
					double[] outermost = outermost(headgear, bare, 2, 0, side, at[2] + OFF_EDGE, at[1] + OFF_EDGE);
					spots++;
					if (outermost != null && outermost[1] == 1)
					{
						onBare++;
					}
					else if (outermost != null && at[0] * side + out > outermost[0])
					{
						over++;
					}
				}
			}
		}
		return over > spots * ARMS_OVER && over > onBare * ARMS_OVER_BARE;
	}

	/**
	 * The outermost face at one place, seen along an axis.
	 *
	 * @param across the axis to the side: 0 for x, 2 for z
	 * @param along the axis to look along
	 * @param side which way is out on that axis: 1 or -1
	 * @return how far out it is, and 1 if it's bare or 0, or null if there's none
	 */
	@Nullable
	private static double[] outermost(ModelData[] parts, boolean[][] bare, int across, int along, double side, double x, double y)
	{
		double[] found = null;
		for (int i = 0; i < parts.length; i++)
		{
			float[][] places = {parts[i].getVerticesX(), parts[i].getVerticesY(), parts[i].getVerticesZ()};
			float[] px = places[across];
			float[] py = places[1];
			float[] pz = places[along];
			for (int face = 0; face < parts[i].getFaceCount(); face++)
			{
				int a = parts[i].getFaceIndices1()[face];
				int b = parts[i].getFaceIndices2()[face];
				int c = parts[i].getFaceIndices3()[face];
				// The part of the face across from each corner.
				double first = (py[b] - y) * (px[c] - x) - (py[c] - y) * (px[b] - x);
				double second = (py[c] - y) * (px[a] - x) - (py[a] - y) * (px[c] - x);
				double third = (py[a] - y) * (px[b] - x) - (py[b] - y) * (px[a] - x);
				double all = first + second + third;
				if (all == 0 || first / all < 0 || second / all < 0 || third / all < 0)
				{
					continue;
				}
				double out = side * (pz[a] * first + pz[b] * second + pz[c] * third) / all;
				if (out > (found == null ? 0 : found[0]))
				{
					found = new double[]{out, bare[i][face] ? 1 : 0};
				}
			}
		}
		return found;
	}
}

package com.makeoverapprentice;

import lombok.Builder;
import lombok.Value;
import net.runelite.api.Model;

/** What's added to the player's own face in headgear that hides the hair, and how to follow the face. */
@Value
@Builder
class FaceExtras
{
	/** All in one model, where the face is in the headgear's models, or null if there's nothing to add. */
	Model model;
	/** The points that are brought nearer to the camera, and how much each. */
	@Builder.Default
	int[] front = new int[0];
	double[] nearer;
	/** Corners of the face in the player's model: three times the face plus which corner, negative from the end. */
	int[] corners;
	/** Where those are in the headgear's models. */
	float[][] places;
	/** Points that stay on the player's own, and the corners they stay on. */
	@Builder.Default
	int[] pinned = new int[0];
	int[] pinnedTo;
	/** The corners that the underside of the nose takes its light from: left, tip and right. They're pinned first. */
	@Builder.Default
	int[] nose = new int[0];
	/**
	 * Where the two halves of the underside meet at a moustache, from the middle between left and right: how much of the
	 * way to the tip, and of the direction square to the nose. Null if it's one flat face.
	 */
	float[] noseFold;
	@Builder.Default
	int foldPoint = -1;
	/** Where the player's own jaw that this replaces starts, from the end of the model, and how many faces it has. */
	int jawStart;
	int jawFaces;
	/** Copies of headgear faces that go over the beard. They have the same numbers in the player's model. */
	@Builder.Default
	int[] covers = new int[0];
	/**
	 * Faces of headgear that are hair, eyes or bare ears, with the same numbers in the player's model, and their new colours
	 * by corner. Ears are hidden, as the model has an elf's.
	 */
	@Builder.Default
	int[] hair = new int[0];
	int[][] hairShades;

	/** The noseFold for a point next to a nose with these corners. */
	static float[] foldFrom(float[][] nose, float[] point)
	{
		float[][] ways = foldWays(nose);
		float[] fold = new float[2];
		for (int i = 0; i < fold.length; i++)
		{
			float length = 0;
			for (int axis = 0; axis < point.length; axis++)
			{
				fold[i] += (point[axis] - ways[2][axis]) * ways[i][axis];
				length += ways[i][axis] * ways[i][axis];
			}
			fold[i] /= length;
		}
		return fold;
	}

	/** Where the noseFold is on a nose with these corners. */
	float[] foldPlace(float[][] nose)
	{
		float[][] ways = foldWays(nose);
		float[] place = new float[3];
		for (int axis = 0; axis < place.length; axis++)
		{
			place[axis] = ways[2][axis] + noseFold[0] * ways[0][axis] + noseFold[1] * ways[1][axis];
		}
		return place;
	}

	/** The way from the middle of a nose's back edge to its tip, the one square to the nose, and that middle. */
	private static float[][] foldWays(float[][] nose)
	{
		float[][] ways = new float[3][3];
		float[] side = new float[3];
		for (int axis = 0; axis < side.length; axis++)
		{
			ways[2][axis] = (nose[0][axis] + nose[2][axis]) / 2;
			ways[0][axis] = nose[1][axis] - ways[2][axis];
			side[axis] = nose[2][axis] - nose[0][axis];
		}
		for (int axis = 0; axis < side.length; axis++)
		{
			int next = (axis + 1) % 3;
			int last = (axis + 2) % 3;
			ways[1][axis] = side[next] * ways[0][last] - side[last] * ways[0][next];
		}
		return ways;
	}
}

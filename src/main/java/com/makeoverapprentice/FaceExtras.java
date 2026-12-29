package com.makeoverapprentice;

import lombok.Value;
import net.runelite.api.Model;

/** Glasses and a pipe, or a beard, for the player's own face, and how to follow it. */
@Value
class FaceExtras
{
	/** All in one model, where the face is in the headgear's models, or null if there's nothing to add. */
	Model model;
	/** The points that are brought nearer to the camera, and how much each. */
	int[] front;
	double[] nearer;
	/** Corners of the face in the player's model: three times the face plus which corner, negative if counted from the end. */
	int[] corners;
	/** Where those are in the headgear's models. */
	float[][] places;
	/** Points that stay on the player's own, and the corners they stay on. */
	int[] pinned;
	int[] pinnedTo;
	/** The faces of the player's own jaw that this replaces: how far from the end of the model they start, and how many. */
	int jawStart;
	int jawFaces;
	/** Copies of headgear faces that go over the beard. They have the same numbers in the player's model. */
	int[] covers;
	/**
	 * Faces of headgear that are hair or bare ears, with the same numbers in the player's model, and their new colours by
	 * corner. Ears are hidden, as the model has an elf's in their place.
	 */
	int[] hair;
	int[][] hairShades;
}

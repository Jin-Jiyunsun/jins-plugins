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
	/** The corners that the first face takes its light from if it's the underside of the nose. */
	@Builder.Default
	int[] nose = new int[0];
	/** Where the player's own jaw that this replaces starts, from the end of the model, and how many faces it has. */
	int jawStart;
	int jawFaces;
	/** Copies of headgear faces that go over the beard. They have the same numbers in the player's model. */
	@Builder.Default
	int[] covers = new int[0];
	/**
	 * Faces of headgear that are hair or bare ears, with the same numbers in the player's model, and their new colours
	 * by corner. Ears are hidden, as the model has an elf's.
	 */
	@Builder.Default
	int[] hair = new int[0];
	int[][] hairShades;
}

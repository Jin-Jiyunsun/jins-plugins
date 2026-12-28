package com.makeoverapprentice;

import lombok.Value;
import net.runelite.api.Model;

/** Glasses and a pipe for the player's own face, and how to follow it. */
@Value
class FaceExtras
{
	/** Both in one model, where the face is in the headgear's models, or null if none go with the headgear. */
	Model model;
	/** The points of the front of the glasses. */
	int[] front;
	/** Corners of the face in the player's model: three times the face plus which corner. */
	int[] corners;
	/** Where those are in the headgear's models. */
	float[][] places;
}

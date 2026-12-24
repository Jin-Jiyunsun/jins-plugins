package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;

/** A head and everything the settings and the player's own look change about it. */
@Value
class Look
{
	Head head;
	/** The player's skin colour, or -1 to keep the NPC's own. */
	int skin;
	/** The hair colours, main colour and shade packed into one int, or -1 to keep the NPC's own. */
	int hair;
	/** Whose beard the head has, and the player's own by its equipment id if it's that one. */
	Beard beard;
	int ownBeard;
	Glasses glasses;
	/** The colour of the glasses' frame. */
	int glassesColour;
	Earring earring;
	EarringSide side;
	/** The earring's colour. */
	int earringColour;
	Pipe pipe;
	/** The pipe's colour. */
	int pipeColour;
	/** The colour of the eyes, which only shows in dialogue. */
	int eyeColour;
	boolean elfEars;
	/** The player's own hat on a chosen head, or null. */
	@Nullable
	Hat hat;
}

package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;
import lombok.With;

/** A head and everything the settings and the player's look change about it. */
@Value
class Look
{
	Head head;
	/** The player's skin colour, or -1 to keep the NPC's own. */
	int skin;
	/** The hair's main colour and shade packed into one int, or -1 to keep the NPC's own. */
	@With
	int hair;
	/** The beard, and the player's own by equipment id if it's that one. */
	Beard beard;
	int ownBeard;
	Glasses glasses;
	/** The colour of the glasses' frame. */
	int glassesColour;
	Earring earring;
	EarringSide side;
	int earringColour;
	Pipe pipe;
	int pipeColour;
	/** The colours of the right and left eye in dialogue, packed into one int. */
	int eyeColour;
	/** The same in the world. */
	int worldEyes;
	boolean elfEars;
	/** The face paint's colour, or -1 for none. */
	int facePaint;
	/** The scarf's colour, or -1 for none. */
	int scarf;
	/** The colours of the hair's bands, decorations and dyed parts, or -1 for the NPC's. */
	int bands;
	int decorations;
	int dyed;
	/** The player's own hat, or null. */
	@Nullable
	Hat hat;
	/** Cat ears in the hair's colours, or null. */
	@Nullable
	Hat catEars;

	boolean hasCatEars()
	{
		return catEars != null;
	}
}

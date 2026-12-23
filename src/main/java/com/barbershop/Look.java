package com.barbershop;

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
	Glasses glasses;
	/** The custom colour of the glasses' frame, or -1 for its own. */
	int glassesColour;
	Earring earring;
	EarringSide side;
	/** The earring's custom colour, or -1 for its own. */
	int earringColour;
	boolean elfEars;
}

package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.api.Model;

/** A head as worn in the world. */
@Value
class WornHead
{
	Model model;
	/** Which of its faces are skin. */
	boolean[] skin;
	/** The unlit colour of each face. */
	short[] colours;
	/** The first face of the additions: elf ears, then glasses and earrings. */
	int extras;
	/** The hat's points on a chosen head, without the parts drawn behind the head. */
	int[] hat;
	/** The hat's layers on the player's own hair, or null. */
	@Nullable
	HatLayers layers;
}

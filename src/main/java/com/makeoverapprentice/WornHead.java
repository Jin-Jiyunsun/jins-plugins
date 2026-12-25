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
	/** What colour each has without light. */
	short[] colours;
	/** The first face that's been added to the head itself: elf ears, then glasses and earrings. */
	int extras;
	/** The points of the hat on a chosen head, but for what's drawn before the head. */
	int[] hat;
	/** The layers of the hat on the player's own hair, or null. */
	@Nullable
	HatLayers layers;
}

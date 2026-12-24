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
	/** The first face that's been added to the head itself: elf ears, then glasses and earrings. */
	int extras;
	/**
	 * For the player's own head with elf ears, which faces of their hair and then their beard are in this model instead,
	 * else null.
	 */
	@Nullable
	boolean[] replaced;
	/** The points of the hat on it, but for what's drawn before the head. */
	int[] hat;
}

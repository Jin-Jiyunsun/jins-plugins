package com.barbershop;

import lombok.Value;
import net.runelite.api.Model;

/** A head as worn in the world. */
@Value
class WornHead
{
	Model model;
	/** Which of its faces are skin. */
	boolean[] skin;
}

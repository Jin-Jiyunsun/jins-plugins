package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.api.Model;

/** A head as shown in dialogue. */
@Value
class Chathead
{
	/** Null if it would look the same as the game's own. */
	@Nullable
	Model model;
	/** How the mouth moves, or null if unknown. */
	@Nullable
	Mouth mouth;
	/** The face paint, or null if there's none. */
	@Nullable
	FacePaint paint;
	/** The hat, or null if there's none. */
	@Nullable
	HatInFront hat;
}

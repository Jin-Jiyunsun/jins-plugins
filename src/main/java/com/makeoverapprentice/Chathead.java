package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.api.Model;

/** A head as shown in dialogue. */
@Value
class Chathead
{
	/** Null if the game's own looks the same. */
	@Nullable
	Model model;
	/** How its mouth moves, or null if that isn't known. */
	@Nullable
	Mouth mouth;
}

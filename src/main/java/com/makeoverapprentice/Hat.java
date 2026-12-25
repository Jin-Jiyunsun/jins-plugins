package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;

/** The player's own headgear, worn over the head's hair. */
@Value
class Hat
{
	int equipmentId;
	/** Colours in place of the item's own, or null. */
	@Nullable
	short[] colours;
}

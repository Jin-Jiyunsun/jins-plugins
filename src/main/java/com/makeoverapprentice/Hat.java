package com.makeoverapprentice;

import javax.annotation.Nullable;
import lombok.Value;

/** The player's own headgear on top of a chosen head's hair. */
@Value
class Hat
{
	int equipmentId;
	/** The colours it has instead of its usual ones, or null. */
	@Nullable
	short[] colours;
}

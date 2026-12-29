package com.makeoverapprentice;

import java.util.Arrays;
import java.util.Set;
import lombok.Value;

/** The models of a worn item, a hairstyle or a beard, for one body type. */
@Value
class ItemModels
{
	int[] chathead;
	int[] world;
	/** How far down the world models go. */
	int worldDown;

	/** Whether any of the world models is one of these. */
	boolean isAny(Set<Integer> models)
	{
		return Arrays.stream(world).anyMatch(models::contains);
	}
}

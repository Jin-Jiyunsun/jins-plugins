package com.makeoverapprentice;

import lombok.Value;

/** The models an item has when it's worn, for one body type. */
@Value
class ItemModels
{
	int[] chathead;
	int[] world;
	/** How far down those for the world go. */
	int worldDown;
}

package com.makeoverapprentice;

import lombok.Value;

/** The models of a worn item, for one body type. */
@Value
class ItemModels
{
	int[] chathead;
	int[] world;
	/** How far down the world models go. */
	int worldDown;
}

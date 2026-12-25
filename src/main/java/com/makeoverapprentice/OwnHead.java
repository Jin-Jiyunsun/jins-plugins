package com.makeoverapprentice;

import lombok.Value;

/** The player's own head, to make a copy of. */
@Value
class OwnHead implements Head
{
	boolean bodyTypeB;
	/** The equipment ids of the headgear, hair and beard. */
	int[] worn;
	/** For each of those, colours in place of the item's own, or null. */
	short[][] colours;

	@Override
	public int getNpcId()
	{
		return -1;
	}

	@Override
	public int[] getPieces()
	{
		return new int[0];
	}
}

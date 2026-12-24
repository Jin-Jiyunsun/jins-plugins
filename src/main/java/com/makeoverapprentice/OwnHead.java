package com.makeoverapprentice;

import lombok.Value;

/** The player's own head, which stays as it is and only gets glasses, an earring and elf ears put on. */
@Value
class OwnHead implements Head
{
	boolean bodyTypeB;
	/** The equipment ids of the headgear, hair and beard. */
	int[] worn;
	/** For each of those, the colours an item has instead of its usual ones, or null. */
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

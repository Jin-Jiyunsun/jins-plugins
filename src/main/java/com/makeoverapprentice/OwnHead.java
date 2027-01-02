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
	/** The colours of the hair, as in Look. */
	int hair;

	/** The same without the beard. */
	OwnHead shaven()
	{
		return new OwnHead(bodyTypeB, new int[]{worn[0], worn[1], 0}, colours, hair);
	}

	/** The same without headgear. */
	OwnHead bare()
	{
		return new OwnHead(bodyTypeB, new int[]{0, worn[1], worn[2]}, colours, hair);
	}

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

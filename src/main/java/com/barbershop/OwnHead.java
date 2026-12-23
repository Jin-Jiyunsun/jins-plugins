package com.barbershop;

import lombok.Value;

/** The player's own head, which stays as it is and only gets glasses and an earring put on. */
@Value
class OwnHead implements Head
{
	boolean bodyTypeB;

	@Override
	public String getName()
	{
		return "Your own";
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

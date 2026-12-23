package com.barbershop;

/** A head that can be worn: an NPC and which of its model pieces make up its head and hair. */
interface Head
{
	String getName();

	int getNpcId();

	int[] getPieces();

	/** Which body type it's for, as those heads differ in size and in where the eyes and ears are. */
	default boolean isBodyTypeB()
	{
		return false;
	}

	/** Whether this is the "None" choice, wearing the player's own head. */
	default boolean isNone()
	{
		return getNpcId() == -1;
	}
}

package com.makeoverapprentice;

/** A head to wear: an NPC and the model pieces of its head and hair. */
interface Head
{
	int getNpcId();

	int[] getPieces();

	/** Which body type it's for. They differ in size and in where the eyes and ears are. */
	default boolean isBodyTypeB()
	{
		return false;
	}

	/** Whether this is the "Your own" choice. */
	default boolean isNone()
	{
		return getNpcId() == -1;
	}
}

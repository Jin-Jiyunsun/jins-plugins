package com.makeoverapprentice;

/** A head to wear: an NPC and the model pieces of its head and hair. */
interface Head
{
	/** Instead of an NPC, for the hairstyles that the game has for players. */
	int VANILLA = -2;

	int getNpcId();

	int[] getPieces();

	/** Which body type it's for. They differ in size and in where the eyes and ears are. */
	default boolean isBodyTypeB()
	{
		return false;
	}

	/** The game's number for a vanilla hairstyle, and for the version of it that goes under hats. */
	default int getKit()
	{
		return -1;
	}

	default int getKitUnderHats()
	{
		return -1;
	}

	default boolean isVanilla()
	{
		return getNpcId() == VANILLA;
	}

	/** Whether this is the "Your own" choice. */
	default boolean isNone()
	{
		return getNpcId() == -1;
	}
}

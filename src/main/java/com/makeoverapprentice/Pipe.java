package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Pipes for any head: the NPC with them, their model piece and chathead model, their colours without the black inside,
 * and how far to move them down and back on each body type, in model units.
 */
@Getter
@RequiredArgsConstructor
public enum Pipe implements Accessory
{
	NONE("None", -1, -1, -1, new short[0], 0, 0, 0, 0),
	// Captain Campbell's, made for body type A
	CURVED("Curved", NpcID.PORT_ROBERTS_CAMPBELL, 3, 2, new short[]{5652}, 0, 0, 3, 5),
	// Holgart's, made for body type A
	STRAIGHT("Straight", NpcID.HOLGARTNOLEGS, 2, 3, new short[]{5904, 6024}, 0, 0, 3, 5);

	private final String name;
	private final int npcId;
	private final int piece;
	private final int chatPiece;
	private final short[] colours;
	private final int downA;
	private final int backA;
	private final int downB;
	private final int backB;

	int getDown(boolean bodyB)
	{
		return bodyB ? downB : downA;
	}

	int getBack(boolean bodyB)
	{
		return bodyB ? backB : backA;
	}

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("pipe", this, name);
	}
}

package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Pipes that can be added to any head: the NPC who smokes them, which of its model pieces and chathead models they are,
 * the colours they're modelled in but for the black inside, and how far to move them down and back (model units) on
 * each body type's heads in the world.
 */
@Getter
@RequiredArgsConstructor
public enum Pipe
{
	NONE("None", -1, -1, -1, new short[0], 0, 0, 0, 0),
	// Captain Campbell's, made for a body type A face like the other; on type B they hung in front of the mouth.
	CURVED("Curved", NpcID.PORT_ROBERTS_CAMPBELL, 3, 2, new short[]{5652}, 0, 0, 3, 5),
	// Holgart's.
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

	/** How it's shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("pipe", this, name);
	}
}

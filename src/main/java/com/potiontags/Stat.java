package com.potiontags;

import net.runelite.api.Skill;

/** Watched stats as bits. Lower bits win when a pot has more than one low stat. */
final class Stat
{
	static final int ATTACK = 1;
	static final int STRENGTH = 1 << 1;
	static final int DEFENCE = 1 << 2;
	static final int RANGED = 1 << 3;
	static final int MAGIC = 1 << 4;
	static final int PRAYER = 1 << 5;

	static final int COUNT = 6;
	static final int PRAYER_INDEX = 5;

	private Stat()
	{
	}

	/** Bit index of a watched skill, or -1. */
	static int indexOf(Skill skill)
	{
		switch (skill)
		{
			case ATTACK:
				return 0;
			case STRENGTH:
				return 1;
			case DEFENCE:
				return 2;
			case RANGED:
				return 3;
			case MAGIC:
				return 4;
			case PRAYER:
				return PRAYER_INDEX;
			default:
				return -1;
		}
	}

	/** Skill at a bit index. */
	static Skill skillAt(int index)
	{
		switch (index)
		{
			case 0:
				return Skill.ATTACK;
			case 1:
				return Skill.STRENGTH;
			case 2:
				return Skill.DEFENCE;
			case 3:
				return Skill.RANGED;
			case 4:
				return Skill.MAGIC;
			default:
				return Skill.PRAYER;
		}
	}
}

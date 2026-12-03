package com.potiontags;

import java.awt.Color;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.runelite.api.Skill;

/** Watched stats, with their threshold and colour settings. */
enum Stat
{
	ATTACK(Skill.ATTACK, PotionTagsConfig::attackThreshold, PotionTagsConfig::attackColor),
	STRENGTH(Skill.STRENGTH, PotionTagsConfig::strengthThreshold, PotionTagsConfig::strengthColor),
	DEFENCE(Skill.DEFENCE, PotionTagsConfig::defenceThreshold, PotionTagsConfig::defenceColor),
	RANGED(Skill.RANGED, PotionTagsConfig::rangedThreshold, PotionTagsConfig::rangedColor),
	MAGIC(Skill.MAGIC, PotionTagsConfig::magicThreshold, PotionTagsConfig::magicColor),
	PRAYER(Skill.PRAYER, PotionTagsConfig::prayerThreshold, PotionTagsConfig::prayerColor);

	final Skill skill;
	final int bit = 1 << ordinal();
	final ToIntFunction<PotionTagsConfig> threshold;
	final Function<PotionTagsConfig, Color> color;

	Stat(Skill skill, ToIntFunction<PotionTagsConfig> threshold, Function<PotionTagsConfig, Color> color)
	{
		this.skill = skill;
		this.threshold = threshold;
		this.color = color;
	}

	/** The stat for a skill, or null when it isn't watched. */
	static Stat of(Skill skill)
	{
		for (Stat stat : values())
		{
			if (stat.skill == skill)
			{
				return stat;
			}
		}
		return null;
	}
}

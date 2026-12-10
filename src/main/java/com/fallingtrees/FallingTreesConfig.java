package com.fallingtrees;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup("fallingtrees")
public interface FallingTreesConfig extends Config
{
	@ConfigItem(
		keyName = "whoseTrees",
		name = "Whose trees",
		description = "Only trees you cut, or also<br>those other players cut",
		position = 0
	)
	default Whose whoseTrees()
	{
		return Whose.MINE;
	}

	@ConfigItem(
		keyName = "treesFall",
		name = "Trees fall over",
		description = "Cut down trees tip over,<br>lie a moment, then sink into the ground",
		position = 1
	)
	default boolean treesFall()
	{
		return true;
	}

	@Range(max = 10)
	@ConfigItem(
		keyName = "leavesPerChop",
		name = "Leaves per chop",
		description = "Leaves knocked loose<br>by each axe hit",
		position = 2
	)
	default int leavesPerChop()
	{
		return 3;
	}

	@Range(max = 60)
	@ConfigItem(
		keyName = "leavesWhenFelled",
		name = "Leaves when felled",
		description = "Leaves thrown out when<br>a felled tree hits the ground",
		position = 3
	)
	default int leavesWhenFelled()
	{
		return 25;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = "twigChancePerChop",
		name = "Twig chance per chop",
		description = "Chance that an axe hit<br>knocks a twig loose",
		position = 4
	)
	default int twigChancePerChop()
	{
		return 33;
	}

	@Range(max = 20)
	@ConfigItem(
		keyName = "twigsWhenFelled",
		name = "Twigs when felled",
		description = "Twigs snapped off when<br>a felled tree hits the ground",
		position = 5
	)
	default int twigsWhenFelled()
	{
		return 6;
	}
}

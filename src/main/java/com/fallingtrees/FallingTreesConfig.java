package com.fallingtrees;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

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
}

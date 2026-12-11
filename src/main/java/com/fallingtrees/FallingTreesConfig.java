package com.fallingtrees;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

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

	@ConfigItem(
		keyName = "leaves",
		name = "Leaves",
		description = "Leaves knocked loose by axe hits<br>and thrown out when a tree lands",
		position = 2
	)
	default boolean leaves()
	{
		return true;
	}

	@ConfigItem(
		keyName = "twigs",
		name = "Twigs",
		description = "Twigs knocked loose by axe hits<br>and snapped off when a tree lands",
		position = 3
	)
	default boolean twigs()
	{
		return true;
	}

	@ConfigItem(
		keyName = "impactBark",
		name = "Impact bark",
		description = "Chips of bark kicked out<br>of the trunk by each axe hit",
		position = 4
	)
	default boolean impactBark()
	{
		return false;
	}
}

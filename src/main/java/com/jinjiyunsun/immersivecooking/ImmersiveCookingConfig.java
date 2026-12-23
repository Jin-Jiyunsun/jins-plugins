package com.jinjiyunsun.immersivecooking;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(ImmersiveCookingConfig.GROUP)
public interface ImmersiveCookingConfig extends Config
{
	String GROUP = "immersive-cooking";

	@ConfigItem(
		keyName = "hideWithoutOven",
		name = "Only bake in ovens",
		description = "Don't show pies, bread, cake, pizza and potatoes<br>on ranges without an open oven.",
		position = 0
	)
	default boolean hideWithoutOven()
	{
		return false;
	}
}

package com.makeoverapprentice;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

@ConfigGroup("makeover-apprentice-debug")
public interface MakeoverApprenticeDebugConfig extends Config
{
	@ConfigSection(
		name = "Debug: head faces",
		description = "Checks for finding the player's own head in their model",
		position = 0
	)
	String headFacesSection = "headFaces";

	@ConfigItem(
		keyName = "showColours",
		name = "Show colours",
		description = "Writes your colour settings and the skin colour picked<br>into the chat whenever they change.",
		section = headFacesSection,
		position = 1
	)
	default boolean showColours()
	{
		return false;
	}

	@ConfigItem(
		keyName = "paintHeadFaces",
		name = "Paint head faces",
		description = "Paints the faces found as your hair and jaw magenta.<br>Set Makeover Apprentice's head to None first.",
		section = headFacesSection,
		position = 0
	)
	default boolean paintHeadFaces()
	{
		return false;
	}
}

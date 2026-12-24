package com.makeoverapprentice;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

@ConfigGroup(MakeoverApprenticeConfig.GROUP)
public interface MakeoverApprenticeConfig extends Config
{
	String GROUP = "makeover-apprentice";

	@ConfigSection(
		name = "Head and hair",
		description = "The head and hair to wear, its colour and elf ears.",
		position = 0
	)
	String headSection = "headSection";

	@ConfigSection(
		name = "Glasses",
		description = "Glasses for the head you've chosen, or your own.",
		position = 1
	)
	String glassesSection = "glassesSection";

	@ConfigSection(
		name = "Earrings",
		description = "Earrings for the head you've chosen, or your own.",
		position = 2
	)
	String earringsSection = "earringsSection";

	@ConfigSection(
		name = "Pipe",
		description = "A pipe for the head you've chosen, or your own.",
		position = 3
	)
	String pipeSection = "pipeSection";

	@ConfigItem(
		keyName = "headBodyTypeA",
		name = "Head (A)",
		description = "The head and hair to wear while your character<br>has body type A. Only you can see it. Your own<br>hats go over it, and headgear that hides your<br>hair hides it.",
		position = 0,
		section = headSection
	)
	default BodyTypeAHead headBodyTypeA()
	{
		return BodyTypeAHead.NONE;
	}

	@ConfigItem(
		keyName = "headBodyTypeB",
		name = "Head (B)",
		description = "The head and hair to wear while your character<br>has body type B. Only you can see it. Your own<br>hats go over it, and headgear that hides your<br>hair hides it.",
		position = 1,
		section = headSection
	)
	default BodyTypeBHead headBodyTypeB()
	{
		return BodyTypeBHead.NONE;
	}

	@ConfigItem(
		keyName = "hairColour",
		name = "Hair colour",
		description = "The colour of the head's hair and beard:<br>your own, or the custom colour below.",
		position = 2,
		section = headSection
	)
	default HairColour hairColour()
	{
		return HairColour.OWN;
	}

	@ConfigItem(
		keyName = "customHairColour",
		name = "Custom hair colour",
		description = "The hair colour used when Hair colour is Custom.",
		position = 3,
		section = headSection
	)
	default Color customHairColour()
	{
		return new Color(45, 28, 10);
	}

	@ConfigItem(
		keyName = "elfEars",
		name = "Elf ears",
		description = "Gives you pointed ears, on a chosen head or your own.<br>Headgear that hides your hair covers them.",
		position = 4,
		section = headSection
	)
	default boolean elfEars()
	{
		return false;
	}

	@ConfigItem(
		keyName = "glasses",
		name = "Glasses",
		description = "Adds glasses to the head you've chosen, or to your own.<br>Headgear that hides your hair hides them.",
		position = 0,
		section = glassesSection
	)
	default Glasses glasses()
	{
		return Glasses.NONE;
	}

	@ConfigItem(
		keyName = "glassesColour",
		name = "Glasses colour",
		description = "The colour of the glasses' frame.",
		position = 1,
		section = glassesSection
	)
	default Color glassesColour()
	{
		return new Color(68, 53, 43);
	}

	@ConfigItem(
		keyName = "earring",
		name = "Earring",
		description = "Adds an earring to the head you've chosen, or to your own.<br>Headgear that hides your hair hides it.",
		position = 0,
		section = earringsSection
	)
	default Earring earring()
	{
		return Earring.NONE;
	}

	@ConfigItem(
		keyName = "earringSide",
		name = "Earring side",
		description = "Which ear the earring goes on.",
		position = 1,
		section = earringsSection
	)
	default EarringSide earringSide()
	{
		return EarringSide.RIGHT;
	}

	@ConfigItem(
		keyName = "earringColour",
		name = "Earring colour",
		description = "The colour of the earring, which keeps its own<br>light and dark shades.",
		position = 2,
		section = earringsSection
	)
	default Color earringColour()
	{
		return new Color(160, 160, 160);
	}

	@ConfigItem(
		keyName = "pipe",
		name = "Pipe",
		description = "Adds a pipe to the head you've chosen, or to your own.<br>Headgear that hides your hair hides it.",
		position = 0,
		section = pipeSection
	)
	default Pipe pipe()
	{
		return Pipe.NONE;
	}

	@ConfigItem(
		keyName = "pipeColour",
		name = "Pipe colour",
		description = "The colour of the pipe.",
		position = 1,
		section = pipeSection
	)
	default Color pipeColour()
	{
		return new Color(97, 60, 27);
	}
}

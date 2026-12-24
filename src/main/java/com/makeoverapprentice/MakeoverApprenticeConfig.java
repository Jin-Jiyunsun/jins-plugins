package com.makeoverapprentice;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(MakeoverApprenticeConfig.GROUP)
public interface MakeoverApprenticeConfig extends Config
{
	String GROUP = "makeover-apprentice";

	@ConfigItem(
		keyName = "headBodyTypeA",
		name = "Head (A)",
		description = "The head and hair to wear while your character<br>has body type A. Only you can see it.",
		position = 0
	)
	default BodyTypeAHead headBodyTypeA()
	{
		return BodyTypeAHead.NONE;
	}

	@ConfigItem(
		keyName = "headBodyTypeB",
		name = "Head (B)",
		description = "The head and hair to wear while your character<br>has body type B. Only you can see it.",
		position = 1
	)
	default BodyTypeBHead headBodyTypeB()
	{
		return BodyTypeBHead.NONE;
	}

	@ConfigItem(
		keyName = "hairColour",
		name = "Hair colour",
		description = "The colour of the head's hair and beard:<br>your own, or the custom colour below.",
		position = 2
	)
	default HairColour hairColour()
	{
		return HairColour.OWN;
	}

	@ConfigItem(
		keyName = "customHairColour",
		name = "Custom hair colour",
		description = "The hair colour used when Hair colour is Custom.",
		position = 3
	)
	default Color customHairColour()
	{
		return new Color(45, 28, 10);
	}

	@ConfigItem(
		keyName = "elfEars",
		name = "Elf ears",
		description = "Gives you pointed ears, on a chosen head or your own.<br>The Hood covers them, and so does headgear that hides<br>your hair.",
		position = 4
	)
	default boolean elfEars()
	{
		return false;
	}

	@ConfigItem(
		keyName = "glasses",
		name = "Glasses",
		description = "Adds glasses to the head you've chosen, or to your own.<br>On your own, headgear that hides your hair hides them.",
		position = 5
	)
	default Glasses glasses()
	{
		return Glasses.NONE;
	}

	@ConfigItem(
		keyName = "glassesColour",
		name = "Glasses colour",
		description = "The colour of the glasses' frame.",
		position = 6
	)
	default Color glassesColour()
	{
		return new Color(68, 53, 43);
	}

	@ConfigItem(
		keyName = "earring",
		name = "Earring",
		description = "Adds an earring to the head you've chosen, or to your own.<br>On your own, headgear that hides your hair hides it.",
		position = 7
	)
	default Earring earring()
	{
		return Earring.NONE;
	}

	@ConfigItem(
		keyName = "earringSide",
		name = "Earring side",
		description = "Which ear the earring goes on.",
		position = 8
	)
	default EarringSide earringSide()
	{
		return EarringSide.RIGHT;
	}

	@ConfigItem(
		keyName = "earringColour",
		name = "Earring colour",
		description = "The colour of the earring, which keeps its own<br>light and dark shades.",
		position = 9
	)
	default Color earringColour()
	{
		return new Color(160, 160, 160);
	}

	@ConfigItem(
		keyName = "pipe",
		name = "Pipe",
		description = "Adds a pipe to the head you've chosen, or to your own.<br>On your own, headgear that hides your hair hides it.",
		position = 10
	)
	default Pipe pipe()
	{
		return Pipe.NONE;
	}

	@ConfigItem(
		keyName = "pipeColour",
		name = "Pipe colour",
		description = "The colour of the pipe.",
		position = 11
	)
	default Color pipeColour()
	{
		return new Color(97, 60, 27);
	}

	@ConfigItem(
		keyName = "keepHats",
		name = "Keep hats",
		description = "Leaves your own hat or headband on, over the<br>hair you've chosen. Heads that come with a<br>hat of their own keep that one instead.",
		position = 12
	)
	default boolean keepHats()
	{
		return false;
	}

	@ConfigItem(
		keyName = "keepHelmets",
		name = "Keep helmets",
		description = "Leaves headgear that hides your hair on,<br>such as full helmets and hoods,<br>and shows your own head while it's worn.<br>For hats and headbands, see Keep hats.",
		position = 13
	)
	default boolean keepHelmets()
	{
		return false;
	}
}

package com.makeoverapprentice;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(MakeoverApprenticeConfig.GROUP)
public interface MakeoverApprenticeConfig extends Config
{
	String GROUP = "makeover-apprentice";

	@ConfigSection(
		name = "Hair and beard",
		description = "Your hairstyle, beard, eyes, ears and face paint.",
		position = 0
	)
	String headSection = "headSection";

	@ConfigSection(
		name = "Glasses",
		description = "Glasses to wear with any hairstyle, or your own.",
		position = 1
	)
	String glassesSection = "glassesSection";

	@ConfigSection(
		name = "Earrings",
		description = "Earrings to wear with any hairstyle, or your own.",
		position = 2
	)
	String earringsSection = "earringsSection";

	@ConfigSection(
		name = "Pipe",
		description = "A pipe to smoke with any hairstyle, or your own.",
		position = 3
	)
	String pipeSection = "pipeSection";

	@ConfigSection(
		name = "Scarf",
		description = "A scarf to wear with any hairstyle, or your own.",
		position = 4
	)
	String scarfSection = "scarfSection";

	@ConfigSection(
		name = "Outline",
		description = "An outline around your character.",
		position = 5
	)
	String outlineSection = "outlineSection";

	@ConfigItem(
		keyName = "headBodyTypeA",
		name = "Hair A",
		description = "Your hairstyle while your character has<br>body type A. Only you can see it. Your own<br>hats go over it, and headgear that hides<br>your hair hides it.",
		position = 0,
		section = headSection
	)
	default BodyTypeAHead headBodyTypeA()
	{
		return BodyTypeAHead.NONE;
	}

	@ConfigItem(
		keyName = "beardBodyTypeA",
		name = "Beard A",
		description = "Your beard while your character has body type A,<br>with a chosen hairstyle or your own hair: your own,<br>none, or another one. Under headgear that hides<br>your hair it needs a graphics plugin, and stays<br>your own in some helmets.",
		position = 1,
		section = headSection
	)
	default Beard beardBodyTypeA()
	{
		return Beard.OWN;
	}

	@ConfigItem(
		keyName = "headBodyTypeB",
		name = "Hair B",
		description = "Your hairstyle while your character has<br>body type B. Only you can see it. Your own<br>hats go over it, and headgear that hides<br>your hair hides it.",
		position = 2,
		section = headSection
	)
	default BodyTypeBHead headBodyTypeB()
	{
		return BodyTypeBHead.NONE;
	}

	@ConfigItem(
		keyName = "hairColour",
		name = "Hair colour",
		description = "The colour of your hair and beard, chosen or your<br>own: the one your character has, or the custom<br>colour below.",
		position = 3,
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
		position = 4,
		section = headSection
	)
	default Color customHairColour()
	{
		return new Color(47, 32, 9);
	}

	@ConfigItem(
		keyName = "eyeColour",
		name = "Eye colour",
		description = "The colour of your eyes in dialogue, with a chosen<br>hairstyle or your own. It doesn't show anywhere else,<br>as eyes are only black shapes there.",
		position = 5,
		section = headSection
	)
	default Color eyeColour()
	{
		return new Color(53, 54, 102);
	}

	@ConfigItem(
		keyName = "ears",
		name = "Ears",
		description = "Round ears or an elf's pointed ones, with any hairstyle.<br>Headgear that hides your hair covers them, except<br>Crystal and Corrupted helms on body type B.",
		position = 6,
		section = headSection
	)
	default Ears ears()
	{
		return Ears.HUMAN;
	}

	@ConfigItem(
		keyName = "facePaint",
		name = "Face paint",
		description = "Paints your face like a Slayer master's, with a<br>chosen hairstyle or your own: Duradel's paint on<br>body type A and Kuradal's on body type B.",
		position = 7,
		section = headSection
	)
	default boolean facePaint()
	{
		return false;
	}

	@ConfigItem(
		keyName = "facePaintColour",
		name = "Face paint colour",
		description = "The colour of the face paint.",
		position = 8,
		section = headSection
	)
	default Color facePaintColour()
	{
		return new Color(119, 0, 0);
	}

	@ConfigItem(
		keyName = "glasses",
		name = "Glasses",
		description = "Adds glasses, with a chosen hairstyle or your own.<br>Masks, other eyewear and headgear without room for<br>them hide them. A right eye patch shows the monocle.",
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
		return new Color(73, 56, 38);
	}

	@ConfigItem(
		keyName = "earring",
		name = "Earring",
		description = "Adds an earring, with a chosen hairstyle or your own.<br>Headgear that hides your hair hides it.",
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
		description = "Adds a pipe, with a chosen hairstyle or your own.<br>Headgear without room for it hides it.",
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
		return new Color(96, 69, 27);
	}

	@ConfigItem(
		keyName = "scarf",
		name = "Scarf",
		description = "Wraps a scarf around your neck, with a chosen<br>hairstyle or your own. Headgear that hides your<br>hair hides it.",
		position = 0,
		section = scarfSection
	)
	default boolean scarf()
	{
		return false;
	}

	@ConfigItem(
		keyName = "scarfColour",
		name = "Scarf colour",
		description = "The colour of the scarf.",
		position = 1,
		section = scarfSection
	)
	default Color scarfColour()
	{
		return new Color(60, 39, 28);
	}

	@ConfigItem(
		keyName = "outline",
		name = "Outline",
		description = "Draws an outline around your character and the<br>hairstyle you've chosen. Turn off the Player<br>Outline plugin if you use this.",
		position = 0,
		section = outlineSection
	)
	default boolean outline()
	{
		return false;
	}

	@Alpha
	@ConfigItem(
		keyName = "outlineColour",
		name = "Outline colour",
		description = "The colour of the outline.",
		position = 1,
		section = outlineSection
	)
	default Color outlineColour()
	{
		return new Color(0, 0, 0, 150);
	}

	@Range(min = 1, max = 50)
	@Units(Units.PIXELS)
	@ConfigItem(
		keyName = "outlineWidth",
		name = "Outline width",
		description = "How wide the outline is.",
		position = 2,
		section = outlineSection
	)
	default int outlineWidth()
	{
		return 4;
	}

	@Range(max = 4)
	@ConfigItem(
		keyName = "outlineFeather",
		name = "Outline feather",
		description = "How much the outline fades towards its edge,<br>from 0 to 4.",
		position = 3,
		section = outlineSection
	)
	default int outlineFeather()
	{
		return 4;
	}
}

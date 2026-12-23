package com.barbershop;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(BarberShopConfig.GROUP)
public interface BarberShopConfig extends Config
{
	String GROUP = "barber-shop";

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
		description = "The colour of the head's hair and beard:<br>your own, the NPC's, or the custom colour below.",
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
		return new Color(110, 60, 30);
	}

	@ConfigItem(
		keyName = "elfEars",
		name = "Elf ears",
		description = "Gives the head you've chosen pointed ears. The elven<br>heads always have them, and the Hood covers them.",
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
		keyName = "customGlassesColour",
		name = "Custom glasses colour",
		description = "Gives the frame of the glasses the colour below,<br>also on Flower curls, which has its own pair.",
		position = 6
	)
	default boolean customGlassesColour()
	{
		return false;
	}

	@ConfigItem(
		keyName = "glassesColour",
		name = "Glasses colour",
		description = "The frame's colour when Custom glasses colour is on.",
		position = 7
	)
	default Color glassesColour()
	{
		return new Color(210, 170, 60);
	}

	@ConfigItem(
		keyName = "earring",
		name = "Earring",
		description = "Adds an earring to the head you've chosen, or to your own.<br>On your own, headgear that hides your hair hides it.",
		position = 8
	)
	default Earring earring()
	{
		return Earring.NONE;
	}

	@ConfigItem(
		keyName = "earringSide",
		name = "Earring side",
		description = "Which ear the earring goes on.",
		position = 9
	)
	default EarringSide earringSide()
	{
		return EarringSide.RIGHT;
	}

	@ConfigItem(
		keyName = "customEarringColour",
		name = "Custom earring colour",
		description = "Recolours the earring with the colour below,<br>keeping its own light and dark shades.",
		position = 10
	)
	default boolean customEarringColour()
	{
		return false;
	}

	@ConfigItem(
		keyName = "earringColour",
		name = "Earring colour",
		description = "The earring's colour when Custom earring colour is on.",
		position = 11
	)
	default Color earringColour()
	{
		return new Color(210, 170, 60);
	}

	@ConfigItem(
		keyName = "dialogueHead",
		name = "Dialogue head",
		description = "Shows the head in place of your own when you<br>speak in dialogue, with all the settings above.",
		position = 12
	)
	default boolean dialogueHead()
	{
		return true;
	}

	@ConfigItem(
		keyName = "keepHelmets",
		name = "Keep helmets",
		description = "Leaves headgear that hides your hair on,<br>such as full helmets and hoods,<br>and shows your own head while it's worn.<br>Hats and headbands still come off.",
		position = 13
	)
	default boolean keepHelmets()
	{
		return false;
	}
}

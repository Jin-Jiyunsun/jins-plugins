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

	/** Only text: an item without a value gets no control, and one with its own colour doesn't light up under the mouse. */
	@ConfigItem(
		keyName = "sidebarPanelText",
		name = "<html><font color=white>Try the new sidebar panel! It has<br>these settings with a preview of<br>"
			+ "your head. Click the hairstyle<br>icon on the right to open it.</font></html>",
		description = "",
		position = 0
	)
	default void sidebarPanelText()
	{
	}

	@ConfigItem(
		keyName = "sidebarPanel",
		name = "Sidebar panel",
		description = "Adds a sidebar button for picking hairstyles and<br>colours with a preview. It changes these settings.",
		position = 1
	)
	default boolean sidebarPanel()
	{
		return true;
	}

	@ConfigSection(
		name = "Hair and beard",
		description = "Your hairstyle, beard, ears and face paint",
		position = 2
	)
	String headSection = "headSection";

	@ConfigSection(
		name = "Eyes in dialogue",
		description = "The colours of your eyes in dialogue",
		position = 3,
		closedByDefault = true
	)
	String eyesSection = "eyesSection";

	@ConfigSection(
		name = "Eyes in game",
		description = "The colours of your eyes in game",
		position = 4,
		closedByDefault = true
	)
	String worldEyesSection = "worldEyesSection";

	@ConfigSection(
		name = "Hair accessories",
		description = "Colours for the bands and decorations on chosen<br>hairstyles",
		position = 5,
		closedByDefault = true
	)
	String accessoriesSection = "accessoriesSection";

	@ConfigSection(
		name = "Glasses",
		description = "The style and colour of your glasses",
		position = 6,
		closedByDefault = true
	)
	String glassesSection = "glassesSection";

	@ConfigSection(
		name = "Earrings",
		description = "The style, side and colour of your earrings",
		position = 7,
		closedByDefault = true
	)
	String earringsSection = "earringsSection";

	@ConfigSection(
		name = "Pipe",
		description = "The style and colour of your pipe",
		position = 8,
		closedByDefault = true
	)
	String pipeSection = "pipeSection";

	@ConfigSection(
		name = "Scarf",
		description = "A scarf around your neck, and its colour",
		position = 9,
		closedByDefault = true
	)
	String scarfSection = "scarfSection";

	@ConfigSection(
		name = "Outline",
		description = "An outline around your character",
		position = 10,
		closedByDefault = true
	)
	String outlineSection = "outlineSection";

	@ConfigItem(
		keyName = "headBodyTypeA",
		name = "Hair A",
		description = "Your hairstyle on body type A",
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
		description = "Your beard on body type A",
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
		description = "Your hairstyle on body type B",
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
		description = "The colour of your hair and beard: your own, or<br>the custom colour below",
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
		description = "The colour of your hair and beard when Hair colour<br>is set to Custom",
		position = 4,
		section = headSection
	)
	default Color customHairColour()
	{
		return new Color(47, 32, 9);
	}

	@ConfigItem(
		keyName = "highlights",
		name = "Highlights",
		description = "A separate colour for the second shade of hair and<br>beards that have one, and for dyed hair. When off,<br>the second shade follows your hair colour.",
		position = 5,
		section = headSection
	)
	default boolean highlights()
	{
		return false;
	}

	@ConfigItem(
		keyName = "highlightColour",
		name = "Highlight colour",
		description = "The colour of the second shade and dyed hair when<br>Highlights is on",
		position = 6,
		section = headSection
	)
	default Color highlightColour()
	{
		return new Color(150, 110, 50);
	}

	@ConfigItem(
		keyName = "recolourEyes",
		name = "Recolour eyes",
		description = "Gives your eyes the colours below. When off, they<br>have the game's.",
		position = 0,
		section = eyesSection
	)
	default boolean recolourEyes()
	{
		return true;
	}

	@ConfigItem(
		keyName = "eyeColour",
		name = "Eye colour",
		description = "The colour of your eyes when Recolour eyes is on. The<br>one it starts at leaves them as the game has them.",
		position = 1,
		section = eyesSection
	)
	default Color eyeColour()
	{
		return new Color(53, 54, 102);
	}

	@ConfigItem(
		keyName = "separateLeftEye",
		name = "Heterochromia",
		description = "A different colour for each eye: the one above for<br>your right eye, and the one below for your left",
		position = 2,
		section = eyesSection
	)
	default boolean separateLeftEye()
	{
		return false;
	}

	@ConfigItem(
		keyName = "leftEyeColour",
		name = "Left eye colour",
		description = "The colour of your left eye when Heterochromia is on",
		position = 3,
		section = eyesSection
	)
	default Color leftEyeColour()
	{
		return new Color(53, 54, 102);
	}

	@ConfigItem(
		keyName = "matchEyes",
		name = "Same as dialogue",
		description = "Gives your eyes in game the same colours as in<br>dialogue. When off, they have the ones below.",
		position = 0,
		section = worldEyesSection
	)
	default boolean matchEyes()
	{
		return false;
	}

	@ConfigItem(
		keyName = "inGameEyeColour",
		name = "Eye colour",
		description = "The colour of your eyes in game when Same as dialogue<br>is off. They're black in the game.",
		position = 1,
		section = worldEyesSection
	)
	default Color inGameEyeColour()
	{
		return Color.BLACK;
	}

	@ConfigItem(
		keyName = "separateInGameLeftEye",
		name = "Heterochromia",
		description = "A different colour for each eye in game: the one above<br>for your right eye, and the one below for your left",
		position = 2,
		section = worldEyesSection
	)
	default boolean separateInGameLeftEye()
	{
		return false;
	}

	@ConfigItem(
		keyName = "inGameLeftEyeColour",
		name = "Left eye colour",
		description = "The colour of your left eye in game when Heterochromia<br>is on and Same as dialogue is off",
		position = 3,
		section = worldEyesSection
	)
	default Color inGameLeftEyeColour()
	{
		return Color.BLACK;
	}

	@ConfigItem(
		keyName = "ears",
		name = "Ears",
		description = "Gives you human or elven ears, or a cat's in your hair<br>colour. Cat ears hide under hats that cover them",
		position = 7,
		section = headSection
	)
	default Ears ears()
	{
		return Ears.HUMAN;
	}

	@ConfigItem(
		keyName = "facePaint",
		name = "Face paint",
		description = "Paints your face like the Slayer master Duradel's<br>on body type A, and Kuradal's on body type B",
		position = 8,
		section = headSection
	)
	default boolean facePaint()
	{
		return false;
	}

	@ConfigItem(
		keyName = "facePaintColour",
		name = "Face paint colour",
		description = "The colour of the face paint",
		position = 9,
		section = headSection
	)
	default Color facePaintColour()
	{
		return new Color(119, 0, 0);
	}

	@ConfigItem(
		keyName = "recolourBands",
		name = "Recolour bands",
		description = "Changes the colour of headbands, hair ties and<br>clasps on chosen hairstyles",
		position = 0,
		section = accessoriesSection
	)
	default boolean recolourBands()
	{
		return false;
	}

	@ConfigItem(
		keyName = "bandColour",
		name = "Band colour",
		description = "The colour of headbands, hair ties and clasps when<br>Recolour bands is on",
		position = 1,
		section = accessoriesSection
	)
	default Color bandColour()
	{
		return new Color(120, 24, 24);
	}

	@ConfigItem(
		keyName = "recolourDecorations",
		name = "Recolour decorations",
		description = "Changes the colour of feathers, leaves, flowers,<br>beads and gems on chosen hairstyles",
		position = 2,
		section = accessoriesSection
	)
	default boolean recolourDecorations()
	{
		return false;
	}

	@ConfigItem(
		keyName = "decorationColour",
		name = "Decoration colour",
		description = "The colour of feathers, leaves, flowers, beads and<br>gems when Recolour decorations is on",
		position = 3,
		section = accessoriesSection
	)
	default Color decorationColour()
	{
		return new Color(40, 110, 130);
	}

	@ConfigItem(
		keyName = "glasses",
		name = "Glasses",
		description = "Adds glasses. Some headgear hides them.",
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
		description = "The colour of the glasses' frame",
		position = 1,
		section = glassesSection
	)
	default Color glassesColour()
	{
		return new Color(73, 56, 38);
	}

	@ConfigItem(
		keyName = "glassesWithHelms",
		name = "Keep glasses with helms",
		description = "Shows your glasses with headgear that hides your<br>hair, such as med helms, where they fit",
		position = 2,
		section = glassesSection
	)
	default boolean glassesWithHelms()
	{
		return true;
	}

	@ConfigItem(
		keyName = "earring",
		name = "Earring",
		description = "Adds an earring. Some headgear hides it.",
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
		description = "Which ear the earring goes on",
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
		description = "The colour of the earring",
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
		description = "Adds a pipe. Some headgear hides it.",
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
		description = "The colour of the pipe",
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
		description = "Adds a scarf. Some headgear hides it.",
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
		description = "The colour of the scarf",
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
		description = "Draws an outline around your character and the<br>chosen hairstyle. Turn off the Player Outline<br>plugin if you use this.",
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
		description = "The colour of the outline",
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
		description = "How wide the outline is",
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
		description = "How much the outline fades towards its edge, from<br>0 to 4",
		position = 3,
		section = outlineSection
	)
	default int outlineFeather()
	{
		return 4;
	}
}

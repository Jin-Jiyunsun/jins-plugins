package com.makeoverapprentice;

import java.awt.Color;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** The game colours in the settings, with the setting that turns each on. Saved looks go by their names. */
@Getter
@AllArgsConstructor
enum ColourSetting
{
	HAIR("Hair", "customHairColour", MakeoverApprenticeConfig::customHairColour,
		"hairColour", config -> config.hairColour() == HairColour.CUSTOM),
	HIGHLIGHTS("Highlights", "highlightColour", MakeoverApprenticeConfig::highlightColour,
		"highlights", MakeoverApprenticeConfig::highlights),
	BANDS("Bands", "bandColour", MakeoverApprenticeConfig::bandColour,
		"recolourBands", MakeoverApprenticeConfig::recolourBands),
	DECORATIONS("Decorations", "decorationColour", MakeoverApprenticeConfig::decorationColour,
		"recolourDecorations", MakeoverApprenticeConfig::recolourDecorations),
	GLASSES("Glasses", "glassesColour", MakeoverApprenticeConfig::glassesColour,
		"glasses", config -> config.glasses() != Glasses.NONE),
	EARRING("Earring", "earringColour", MakeoverApprenticeConfig::earringColour,
		"earring", config -> config.earring() != Earring.NONE),
	PIPE("Pipe", "pipeColour", MakeoverApprenticeConfig::pipeColour,
		"pipe", config -> config.pipe() != Pipe.NONE),
	SCARF("Scarf", "scarfColour", MakeoverApprenticeConfig::scarfColour,
		"scarf", MakeoverApprenticeConfig::scarf),
	FACE_PAINT("Face paint", "facePaintColour", MakeoverApprenticeConfig::facePaintColour,
		"facePaint", MakeoverApprenticeConfig::facePaint),
	EYES("Eyes", "eyeColour", MakeoverApprenticeConfig::eyeColour,
		"recolourEyes", MakeoverApprenticeConfig::recolourEyes),
	LEFT_EYE("Left eye", "leftEyeColour", MakeoverApprenticeConfig::leftEyeColour,
		"separateLeftEye", MakeoverApprenticeConfig::separateLeftEye),
	WORLD_EYES("Eyes", "inGameEyeColour", MakeoverApprenticeConfig::inGameEyeColour,
		"matchEyes", config -> !config.matchEyes()),
	WORLD_LEFT_EYE("Left eye", "inGameLeftEyeColour", MakeoverApprenticeConfig::inGameLeftEyeColour,
		"separateInGameLeftEye", MakeoverApprenticeConfig::separateInGameLeftEye);

	private final String name;
	private final String key;
	private final Function<MakeoverApprenticeConfig, Color> colour;
	private final String switchKey;
	private final Predicate<MakeoverApprenticeConfig> on;

	boolean isOn(MakeoverApprenticeConfig config)
	{
		return on.test(config);
	}

	/** The left eye's colour for the one of both eyes, or null. */
	@Nullable
	ColourSetting getLeftEye()
	{
		return this == EYES ? LEFT_EYE : this == WORLD_EYES ? WORLD_LEFT_EYE : null;
	}

	/** The value that turns it on or off. What has styles gets the first one after none. */
	Object switched(boolean to)
	{
		int style = to ? 1 : 0;
		switch (this)
		{
			case HAIR:
				return to ? HairColour.CUSTOM : HairColour.OWN;
			case GLASSES:
				return Glasses.values()[style];
			case EARRING:
				return Earring.values()[style];
			case PIPE:
				return Pipe.values()[style];
			case WORLD_EYES:
				return !to;
			default:
				return to;
		}
	}
}

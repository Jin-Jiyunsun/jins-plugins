package com.makeoverapprentice;

import java.awt.Color;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** The game colours in the settings, with the setting that turns each on, if it has one. */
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
	GLASSES("Glasses", "glassesColour", MakeoverApprenticeConfig::glassesColour, null, null),
	EARRING("Earring", "earringColour", MakeoverApprenticeConfig::earringColour, null, null),
	PIPE("Pipe", "pipeColour", MakeoverApprenticeConfig::pipeColour, null, null),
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
	@Nullable
	private final String switchKey;
	@Nullable
	private final Predicate<MakeoverApprenticeConfig> on;

	boolean isOn(MakeoverApprenticeConfig config)
	{
		return on == null || on.test(config);
	}

	/** The value that turns it on or off. */
	Object switched(boolean to)
	{
		if (this == HAIR)
		{
			return to ? HairColour.CUSTOM : HairColour.OWN;
		}
		return this == WORLD_EYES ? !to : to;
	}
}

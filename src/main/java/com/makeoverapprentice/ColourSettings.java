package com.makeoverapprentice;

import java.awt.Color;
import java.util.Arrays;
import java.util.Map;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.JagexColor;
import net.runelite.client.config.ConfigManager;

/**
 * Reads and saves colours in the game's own steps. The settings are RGB, which can't hold all of those, so the exact
 * colour is saved next to it with the RGB it belongs to, and only counts while the setting is still that.
 */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class ColourSettings
{
	private static final String EXACT = "Exact";
	private static final String SEPARATOR = ":";
	// The light at which picked colours match, see gameColour.
	private static final float HALF_SHADE = 0.75f;
	private static final MakeoverApprenticeConfig DEFAULTS = new MakeoverApprenticeConfig()
	{
	};

	private final MakeoverApprenticeConfig config;
	private final ConfigManager configManager;

	// For each setting, the exact colour and its RGB, or null.
	private volatile int[][] exact = new int[ColourSetting.values().length][];
	// The colours in a saved look, or null for those in the settings.
	@Nullable
	private Map<ColourSetting, Integer> saved;

	/** The colours of a saved look, only to be read. */
	static ColourSettings of(SavedLook look)
	{
		ColourSettings colours = new ColourSettings(look, null);
		colours.saved = look.colours();
		return colours;
	}

	/** Reads the exact colours again. */
	void load()
	{
		exact = Arrays.stream(ColourSetting.values())
			.map(setting -> parse(configManager.getConfiguration(MakeoverApprenticeConfig.GROUP, setting.getKey() + EXACT)))
			.toArray(int[][]::new);
	}

	@Nullable
	private static int[] parse(@Nullable String saved)
	{
		if (saved == null || !saved.matches("\\d{1,5}" + SEPARATOR + "-?\\d{1,9}"))
		{
			return null;
		}
		return Arrays.stream(saved.split(SEPARATOR)).mapToInt(Integer::parseInt).toArray();
	}

	/** A setting's colour as the game's. */
	int get(ColourSetting setting)
	{
		if (!setting.isOn(config) && setting.compareTo(ColourSetting.EYES) > 0)
		{
			return setting == ColourSetting.WORLD_LEFT_EYE ? get(ColourSetting.WORLD_EYES) : getEyes();
		}
		if (saved != null)
		{
			return saved.getOrDefault(setting, 0);
		}
		Color colour = setting.getColour().apply(config);
		int[] pair = exact[setting.ordinal()];
		return pair != null && pair[1] == colour.getRGB() ? pair[0] : gameColour(colour);
	}

	/** The colour of the eyes in dialogue: the picked one, or the game's. */
	int getEyes()
	{
		return config.recolourEyes() ? get(ColourSetting.EYES) : HeadBuilder.BASE_EYES & 0xFFFF;
	}

	/** The colours of both eyes, as in Look. */
	int getBothEyes(boolean inWorld)
	{
		if (inWorld && !config.matchEyes())
		{
			return get(ColourSetting.WORLD_EYES) << 16 | get(ColourSetting.WORLD_LEFT_EYE);
		}
		return getEyes() << 16 | (config.recolourEyes() ? get(ColourSetting.LEFT_EYE) : getEyes());
	}

	/** Gives a left eye that's about to get its own colour the one it had, unless one was picked before. */
	void startLeftEye(ColourSetting setting)
	{
		if (setting.getColour().apply(config).equals(setting.getColour().apply(DEFAULTS)))
		{
			set(setting, get(setting));
		}
	}

	static int getDefault(ColourSetting setting)
	{
		return gameColour(setting.getColour().apply(DEFAULTS));
	}

	void set(ColourSetting setting, int colour)
	{
		Color rgb = toRgb(colour);
		save(setting, rgb, gameColour(rgb) == colour ? null : colour + SEPARATOR + rgb.getRGB());
	}

	void reset(ColourSetting setting)
	{
		save(setting, setting.getColour().apply(DEFAULTS), null);
	}

	private void save(ColourSetting setting, Color rgb, @Nullable String pair)
	{
		configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, setting.getKey(), rgb);
		if (pair == null)
		{
			configManager.unsetConfiguration(MakeoverApprenticeConfig.GROUP, setting.getKey() + EXACT);
		}
		else
		{
			configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, setting.getKey() + EXACT, pair);
		}
	}

	/**
	 * The game colour closest to a picked one, with hue and saturation rounded to the middle of the game's steps. The
	 * game shades by lightness alone, so the saturation is the one at HALF_SHADE.
	 */
	static int gameColour(Color colour)
	{
		float[] hsb = Color.RGBtoHSB(colour.getRed(), colour.getGreen(), colour.getBlue(), null);
		float lightness = hsb[2] * (1 - hsb[1] / 2);
		float shaded = lightness * HALF_SHADE;
		float saturation = shaded == 0 ? 0 : (hsb[2] * HALF_SHADE - shaded) / Math.min(shaded, 1 - shaded);
		return JagexColor.packHSL(Math.min(JagexColor.HUE_MAX, (int) (hsb[0] * (JagexColor.HUE_MAX + 1))),
			Math.min(JagexColor.SATURATION_MAX, (int) (saturation * (JagexColor.SATURATION_MAX + 1))),
			Math.min(JagexColor.LUMINANCE_MAX, Math.round(lightness * (JagexColor.LUMINANCE_MAX + 1)))) & 0xFFFF;
	}

	/** The RGB that gameColour turns into this colour, or into one close to it. */
	private static Color toRgb(int colour)
	{
		return rgb(colour, HALF_SHADE);
	}

	/** A colour as the game draws it in full light. */
	static Color shown(int colour)
	{
		return rgb(colour, 1);
	}

	/** @param light the light at which the saturation counts */
	private static Color rgb(int colour, float light)
	{
		short packed = (short) colour;
		float lightness = JagexColor.unpackLuminance(packed) / (JagexColor.LUMINANCE_MAX + 1f);
		float saturation = (JagexColor.unpackSaturation(packed) + 0.5f) / (JagexColor.SATURATION_MAX + 1);
		float shaded = lightness * light;
		float half = Math.min(saturation * Math.min(shaded, 1 - shaded) / light, Math.min(lightness, 1 - lightness));
		float most = lightness + half;
		return Color.getHSBColor((JagexColor.unpackHue(packed) + 0.5f) / (JagexColor.HUE_MAX + 1), most == 0 ? 0 : 2 * half / most, most);
	}
}

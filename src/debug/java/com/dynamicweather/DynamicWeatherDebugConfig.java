package com.dynamicweather;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup("dynamic-weather-debug")
public interface DynamicWeatherDebugConfig extends Config
{
	// In the order of RainShapes.SPLASHES, after Random.
	enum SplashShape
	{
		RANDOM, CROWN, SIDEWAYS, PLIP;

		@Override
		public String toString()
		{
			return name().charAt(0) + name().substring(1).toLowerCase();
		}
	}

	// In the order of SnowShapes.PARTS, after Random.
	enum FlakeShape
	{
		RANDOM, BRANCHED, TIPPED, CENTRED, FEATHERED;

		@Override
		public String toString()
		{
			return name().charAt(0) + name().substring(1).toLowerCase();
		}
	}

	@ConfigSection(
		name = "Debug: clock",
		description = "Controls for the weather clock, used by the Natural type",
		position = 0
	)
	String clockSection = "clock";

	@ConfigItem(
		keyName = "skipAhead",
		name = "Skip ahead",
		description = "Switch either way to jump to just before<br>the next spell of weather here starts,<br>or the one going on ends.",
		section = clockSection,
		position = 0
	)
	default boolean skipAhead()
	{
		return false;
	}

	@Range(min = 1, max = 1000)
	@ConfigItem(
		keyName = "clockSpeed",
		name = "Clock speed",
		description = "How many times faster than real time<br>the weather clock runs.",
		section = clockSection,
		position = 1
	)
	default int clockSpeed()
	{
		return 1;
	}

	@ConfigItem(
		keyName = "skipToStormyDay",
		name = "Skip to a stormy day",
		description = "Switch either way to jump to just before<br>the next stormy day here starts.",
		section = clockSection,
		position = 2
	)
	default boolean skipToStormyDay()
	{
		return false;
	}

	@ConfigSection(
		name = "Debug: splashes",
		description = "Checks for the splash shapes",
		position = 1
	)
	String splashSection = "splashes";

	@ConfigItem(
		keyName = "splashShape",
		name = "Splash shape",
		description = "The shape every splash uses.<br>Random mixes them, as in the real plugin.",
		section = splashSection
	)
	default SplashShape splashShape()
	{
		return SplashShape.RANDOM;
	}

	@ConfigSection(
		name = "Debug: camera",
		description = "Controls for hiding drops near the camera",
		position = 2
	)
	String cameraSection = "camera";

	@Range(max = 3000)
	@ConfigItem(
		keyName = "nearCamera",
		name = "Camera culling",
		description = "Drops are hidden while they're closer<br>to the camera than this. 128 is one tile, 0 turns it off.",
		section = cameraSection
	)
	default int nearCamera()
	{
		return DynamicWeatherPlugin.NEAR_CAMERA;
	}

	@ConfigSection(
		name = "Debug: snow",
		description = "Controls for how snowflakes look and move",
		position = 3
	)
	String snowSection = "snow";

	@Range(min = 10, max = 500)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "flakeSize",
		name = "Flake size",
		description = "The size of every flake, from its usual size.",
		section = snowSection
	)
	default int flakeSize()
	{
		return Snow.SIZE;
	}

	@ConfigItem(
		keyName = "flakeShape",
		name = "Flake shape",
		description = "The shape of every new flake.<br>Random mixes them, as in the real plugin.",
		section = snowSection
	)
	default FlakeShape flakeShape()
	{
		return FlakeShape.RANDOM;
	}

	@Range(max = 60000)
	@Units(Units.MILLISECONDS)
	@ConfigItem(
		keyName = "restMillis",
		name = "Rest time",
		description = "How long flakes lie on the ground<br>before shrinking away in half a second.<br>0 makes them vanish as they land.",
		section = snowSection
	)
	default int restMillis()
	{
		return Snow.REST_MILLIS;
	}

	@Range(max = 1000)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "flakeDetail",
		name = "Detail distance",
		description = "How far from the camera flakes keep their<br>full shape, from the usual distance.<br>0 draws them all as triangles.",
		section = snowSection
	)
	default int flakeDetail()
	{
		return Snow.DETAIL;
	}

	@ConfigSection(
		name = "Debug: 117 HD",
		description = "Compares 117 HD with and without its API",
		position = 4
	)
	String hdSection = "hd";

	@ConfigItem(
		keyName = "hdApi",
		name = "Use the API",
		description = "Off shows the weather as in a 117 HD without<br>our API: no fog, no clouds over its sky,<br>and the sun at full strength.",
		section = hdSection
	)
	default boolean hdApi()
	{
		return true;
	}
}

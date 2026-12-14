package com.immersiveweather;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup("immersive-weather-debug")
public interface ImmersiveWeatherDebugConfig extends Config
{
	// In the order of RainModels.SPLASHES, after Random.
	enum SplashShape
	{
		RANDOM, CROWN, SIDEWAYS, PLIP;

		@Override
		public String toString()
		{
			return name().charAt(0) + name().substring(1).toLowerCase();
		}
	}

	@ConfigSection(
		name = "Debug: shower",
		description = "Controls for the shower cycle",
		position = 0
	)
	String showerSection = "shower";

	@ConfigItem(
		keyName = "holdPeak",
		name = "Hold at peak",
		description = "Ignores the shower cycle and keeps<br>the rain at its peak.",
		section = showerSection
	)
	default boolean holdPeak()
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
		return ImmersiveWeatherPlugin.NEAR_CAMERA;
	}
}

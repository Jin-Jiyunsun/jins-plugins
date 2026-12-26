package com.dynamicweather;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(DynamicWeatherConfig.GROUP)
public interface DynamicWeatherConfig extends Config
{
	String GROUP = "dynamic-weather";

	@ConfigItem(
		keyName = "weatherType",
		name = "Weather type",
		description = "Natural gives each part of the world its own weather,<br>which comes and goes and is the same for every player.<br>The others stay on all the time.<br>Custom uses the settings in the section below.",
		position = 0
	)
	default WeatherType weatherType()
	{
		return WeatherType.NATURAL;
	}

	@ConfigItem(
		keyName = "skyTint",
		name = "Tint the sky",
		description = "Colours the sky and distant fog in bad weather,<br>with the GPU plugin. For 117 HD, set its<br>Default sky to RuneLite Skybox.<br>Tints the Skybox plugin's colours if it's on.",
		position = 1
	)
	default boolean skyTint()
	{
		return true;
	}

	@ConfigItem(
		keyName = "rainSkyColour",
		name = "Rain sky colour",
		description = "The colour the sky turns in rain,<br>with Tint the sky on.",
		position = 2
	)
	default Color rainSkyColour()
	{
		return new Color(0x5A5D60);
	}

	@ConfigItem(
		keyName = "snowSkyColour",
		name = "Snow sky colour",
		description = "The colour the sky turns in snow,<br>with Tint the sky on.",
		position = 3
	)
	default Color snowSkyColour()
	{
		return new Color(0xE4E8ED);
	}

	@ConfigItem(
		keyName = "sandSkyColour",
		name = "Sand sky colour",
		description = "The colour the sky turns in a sandstorm,<br>with Tint the sky on.",
		position = 4
	)
	default Color sandSkyColour()
	{
		return new Color(0xCDAF7A);
	}

	@ConfigItem(
		keyName = "ashSkyColour",
		name = "Ash sky colour",
		description = "The colour the sky turns in falling ash,<br>with Tint the sky on.",
		position = 5
	)
	default Color ashSkyColour()
	{
		return new Color(0x4B4540);
	}

	@ConfigSection(
		name = "Custom weather",
		description = "Used when Weather type is set to Custom.",
		position = 6
	)
	String customSection = "custom";

	@Range(min = 0, max = 4000)
	@ConfigItem(
		keyName = "rainDrops",
		name = "Rain drops",
		description = "How many rain drops fall around you.",
		section = customSection,
		position = 0
	)
	default int rainDrops()
	{
		return 1000;
	}

	@Range(min = 0, max = 60)
	@Units("°")
	@ConfigItem(
		keyName = "rainAngle",
		name = "Rain angle",
		description = "How far the rain leans from straight down.",
		section = customSection,
		position = 1
	)
	default int rainAngle()
	{
		return 17;
	}

	@Range(min = 2, max = 40)
	@Units(" tiles/s")
	@ConfigItem(
		keyName = "fallSpeed",
		name = "Rain speed",
		description = "How fast the rain falls.",
		section = customSection,
		position = 2
	)
	default int fallSpeed()
	{
		return 20;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "splashChance",
		name = "Splashes",
		description = "How many landing drops make a splash,<br>or a ripple on water.",
		section = customSection,
		position = 3
	)
	default int splashChance()
	{
		return 100;
	}

	@Range(min = 0, max = 4000)
	@ConfigItem(
		keyName = "snowflakes",
		name = "Snowflakes",
		description = "How many snowflakes fall around you.",
		section = customSection,
		position = 4
	)
	default int snowflakes()
	{
		return 0;
	}

	@Range(min = 0, max = 60)
	@Units("°")
	@ConfigItem(
		keyName = "snowAngle",
		name = "Snow angle",
		description = "How far the snow blows from straight down.",
		section = customSection,
		position = 5
	)
	default int snowAngle()
	{
		return 15;
	}

	@Units(" tiles/s")
	@ConfigItem(
		keyName = "snowSpeed",
		name = "Snow speed",
		description = "How fast the snow falls.",
		section = customSection,
		position = 6
	)
	default double snowSpeed()
	{
		return 2;
	}

	@Range(min = 0, max = 300)
	@ConfigItem(
		keyName = "snowSway",
		name = "Snow sway",
		description = "How far snowflakes swing to each side<br>as they fall. 128 is one tile.",
		section = customSection,
		position = 7
	)
	default int snowSway()
	{
		return 30;
	}

	@Range(min = 0, max = 6000)
	@ConfigItem(
		keyName = "sand",
		name = "Sand",
		description = "How much sand blows around you.",
		section = customSection,
		position = 8
	)
	default int sand()
	{
		return 0;
	}

	@Range(min = 1, max = 40)
	@Units(" tiles/s")
	@ConfigItem(
		keyName = "sandSpeed",
		name = "Sand speed",
		description = "How fast the sand blows.",
		section = customSection,
		position = 9
	)
	default int sandSpeed()
	{
		return 9;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "skyTintStrength",
		name = "Sky tint strength",
		description = "How much the weather colours the sky,<br>with Tint the sky on.",
		section = customSection,
		position = 10
	)
	default int skyTintStrength()
	{
		return 65;
	}
}

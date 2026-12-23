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
		keyName = "rainColour",
		name = "Rain colour",
		description = "The colour of the rain drops.",
		position = 1
	)
	default Color rainColour()
	{
		return new Color(0x7A818D);
	}

	@ConfigItem(
		keyName = "snowColour",
		name = "Snow colour",
		description = "The colour of the snowflakes.",
		position = 2
	)
	default Color snowColour()
	{
		return new Color(0xE8ECF2);
	}

	@ConfigItem(
		keyName = "fogColour",
		name = "Rain fog colour",
		description = "The colour of the fog in rain, with 117 HD only.<br>With its day-night cycle it tints the horizon;<br>without it, the whole sky.",
		position = 3
	)
	default Color fogColour()
	{
		return new Color(0x8A9099);
	}

	@ConfigItem(
		keyName = "snowFog",
		name = "Snow fog colour",
		description = "The colour of the fog in snow, with 117 HD only.<br>With its day-night cycle it tints the horizon;<br>without it, the whole sky.",
		position = 4
	)
	default Color snowFog()
	{
		return new Color(0xB8C5DB);
	}

	@ConfigItem(
		keyName = "sandTint",
		name = "Sand colour",
		description = "The colour of the blowing sand.",
		position = 5
	)
	default Color sandTint()
	{
		return new Color(0xE0B679);
	}

	@ConfigItem(
		keyName = "sandFogColour",
		name = "Sand fog colour",
		description = "The colour of the fog in a sandstorm, with 117 HD only.<br>With its day-night cycle it tints the horizon;<br>without it, the whole sky.",
		position = 6
	)
	default Color sandFogColour()
	{
		return new Color(0xCDAF7A);
	}

	@ConfigItem(
		keyName = "skyTint",
		name = "Tint the sky",
		description = "Turns the sky and distant fog grey in rain,<br>white in snow and sandy in sandstorms,<br>with the GPU plugin.<br>Tints the Skybox plugin's colours if it's on.<br>117 HD gets its fog colour its own way.",
		position = 7
	)
	default boolean skyTint()
	{
		return true;
	}

	@ConfigSection(
		name = "Custom weather",
		description = "Used when Weather type is set to Custom.",
		position = 8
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
	@ConfigItem(
		keyName = "fogDepth",
		name = "Fog depth",
		description = "With 117 HD only: how thick the fog is,<br>on 117 HD's own fog depth scale.<br>Areas with thicker fog keep their own.<br>0 turns it off.",
		section = customSection,
		position = 10
	)
	default int fogDepth()
	{
		return 20;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "groundFog",
		name = "Ground fog",
		description = "With 117 HD only: how thick the low fog<br>over the ground is.<br>Needs 117 HD's Ground fog setting on.",
		section = customSection,
		position = 11
	)
	default int groundFog()
	{
		return 5;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "sunlight",
		name = "Sunlight",
		description = "With 117 HD only: how strong the sun and<br>moon's light is, from their usual strength.",
		section = customSection,
		position = 12
	)
	default int sunlight()
	{
		return 21;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "ambientLight",
		name = "Ambient light",
		description = "With 117 HD only: how strong the light from<br>all around is, from its usual strength.",
		section = customSection,
		position = 13
	)
	default int ambientLight()
	{
		return 80;
	}
}

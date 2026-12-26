package com.dynamicweather;

import lombok.AllArgsConstructor;
import net.runelite.api.Perspective;

// How one type of weather looks.
@AllArgsConstructor
class WeatherSettings
{
	// Percent of the sky the thickest weather covers. 117 HD's moon is so bright that it still glows faintly through.
	static final float MOST_CLOUDS = 99;

	final Fall rain;
	// Percent of landing rain drops.
	final float splashes;
	final Fall snow;
	// How far snowflakes swing to each side, in local units.
	final float sway;
	// The same for ash.
	final Fall ash;
	final float ashSway;
	// How much sand blows around the player, and how fast in tiles per second.
	final float sand;
	final float sandSpeed;
	// How much faster the strongest gusts blow sand, in tiles per second.
	final float sandGust;
	// The rest is for 117 HD: its own fog depth scale, then percentages.
	final float fogDepth;
	final float groundFog;
	final float clouds;
	// How bright the fog and clouds are at night, compared to their colour by day.
	final float night;
	// How much of the night sky's blue they take on.
	final float nightBlue;
	final float sunlight;
	final float ambientLight;

	// How much rain, snow or ash there is, and how it falls.
	@AllArgsConstructor
	static class Fall
	{
		static final Fall NONE = new Fall(0, 0, 0, 0);

		final float drops;
		// Degrees from straight down.
		final float angle;
		// Tiles per second.
		final float speed;
		// How much faster the strongest gusts push it sideways, in tiles per second.
		final float gust;

		// With no drops it falls like the lightest kind, or like the other if that's calmer still.
		private Fall orCalm(Fall other, Fall lightest)
		{
			return drops == 0 ? new Fall(0, Math.min(other.angle, lightest.angle), Math.min(other.speed, lightest.speed),
				Math.min(other.gust, lightest.gust)) : this;
		}

		private static Fall mix(Fall from, Fall to, float t)
		{
			return new Fall(
				WeatherSettings.mix(from.drops, to.drops, t),
				WeatherSettings.mix(from.angle, to.angle, t),
				WeatherSettings.mix(from.speed, to.speed, t),
				WeatherSettings.mix(from.gust, to.gust, t));
		}
	}

	// Nothing falls or blows.
	boolean isClear()
	{
		return rain.drops == 0 && snow.drops == 0 && ash.drops == 0 && sand == 0;
	}

	// Gusts grow with how hard it's blown sideways.
	private static Fall custom(int drops, int angle, float speed)
	{
		return new Fall(drops, angle, speed, speed * (float) Math.tan(Math.toRadians(Math.min(60, angle))) * 0.6f);
	}

	// A mix of three values, by how much rain, snow and sand the player's own settings have.
	private static float customMix(DynamicWeatherConfig config, float rain, float snow, float sand)
	{
		float total = config.rainDrops() + config.snowflakes() + config.sand();
		return total == 0 ? rain : (config.rainDrops() * rain + config.snowflakes() * snow + config.sand() * sand) / total;
	}

	// The player's own settings, for the Custom type.
	static WeatherSettings custom(DynamicWeatherConfig config)
	{
		WeatherSettings rain = WeatherType.RAIN.settings;
		WeatherSettings snow = WeatherType.SNOW.settings;
		WeatherSettings sand = WeatherType.SANDSTORM.settings;
		float fogDepth = config.skyTintStrength() / 100f * customMix(config, SkyTint.FULL_DEPTH, SkyTint.FULL_DEPTH, SkyTint.SAND_FULL_DEPTH);
		return new WeatherSettings(
			custom(config.rainDrops(), config.rainAngle(), config.fallSpeed()), config.splashChance(),
			custom(config.snowflakes(), config.snowAngle(), (float) config.snowSpeed()), config.snowSway(), Fall.NONE, 0,
			config.sand(), config.sandSpeed(), config.sandSpeed(),
			fogDepth, customMix(config, rain.groundFog, snow.groundFog, sand.groundFog), Math.min(MOST_CLOUDS, fogDepth * 5),
			customMix(config, rain.night, snow.night, sand.night), customMix(config, rain.nightBlue, snow.nightBlue, sand.nightBlue),
			customMix(config, rain.sunlight, snow.sunlight, sand.sunlight), customMix(config, rain.ambientLight, snow.ambientLight, sand.ambientLight));
	}

	// These settings, with any rain, snow, ash or sand they lack set to move like its lightest type. Blending with the
	// other then calms the weather down as it thins out, and builds it up as it starts.
	WeatherSettings calmBeside(WeatherSettings other)
	{
		WeatherSettings lightSnow = WeatherType.LIGHT_SNOW.settings;
		WeatherSettings lightAsh = WeatherType.LIGHT_ASH.settings;
		return new WeatherSettings(
			rain.orCalm(other.rain, WeatherType.DRIZZLE.settings.rain), splashes,
			snow.orCalm(other.snow, lightSnow.snow), snow.drops == 0 ? Math.min(other.sway, lightSnow.sway) : sway,
			ash.orCalm(other.ash, lightAsh.ash), ash.drops == 0 ? Math.min(other.ashSway, lightAsh.ashSway) : ashSway,
			sand, sand == 0 ? Math.min(other.sandSpeed, WeatherType.DUSTY_WIND.settings.sandSpeed) : sandSpeed,
			sand == 0 ? Math.min(other.sandGust, WeatherType.DUSTY_WIND.settings.sandGust) : sandGust,
			fogDepth, groundFog, clouds, isClear() ? other.night : night, isClear() ? other.nightBlue : nightBlue,
			sunlight, ambientLight);
	}

	// How long the first or last drops take to come down while one changes into the other, in seconds.
	static float fallSeconds(WeatherSettings from, WeatherSettings to)
	{
		return Math.max(Math.max(from.snow.drops + to.snow.drops == 0 ? 0 : fallSeconds(Snow.START_HEIGHT, from.snow.speed + to.snow.speed),
			from.ash.drops + to.ash.drops == 0 ? 0 : fallSeconds(Ash.START_HEIGHT, from.ash.speed + to.ash.speed)),
			from.rain.drops + to.rain.drops == 0 ? 0 : fallSeconds(Rain.START_HEIGHT, from.rain.speed + to.rain.speed));
	}

	private static float fallSeconds(int height, float twiceSpeed)
	{
		return twiceSpeed == 0 ? 0 : height * 2f / (twiceSpeed * Perspective.LOCAL_TILE_SIZE);
	}

	static WeatherSettings mix(WeatherSettings from, WeatherSettings to, float t)
	{
		return new WeatherSettings(
			Fall.mix(from.rain, to.rain, t),
			mix(from.splashes, to.splashes, t),
			Fall.mix(from.snow, to.snow, t),
			mix(from.sway, to.sway, t),
			Fall.mix(from.ash, to.ash, t),
			mix(from.ashSway, to.ashSway, t),
			mix(from.sand, to.sand, t),
			mix(from.sandSpeed, to.sandSpeed, t),
			mix(from.sandGust, to.sandGust, t),
			mix(from.fogDepth, to.fogDepth, t),
			mix(from.groundFog, to.groundFog, t),
			mix(from.clouds, to.clouds, t),
			mix(from.night, to.night, t),
			mix(from.nightBlue, to.nightBlue, t),
			mix(from.sunlight, to.sunlight, t),
			mix(from.ambientLight, to.ambientLight, t));
	}

	private static float mix(float from, float to, float t)
	{
		return from + (to - from) * t;
	}
}

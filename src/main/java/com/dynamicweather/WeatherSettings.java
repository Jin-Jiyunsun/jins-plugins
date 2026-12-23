package com.dynamicweather;

import lombok.AllArgsConstructor;

// How one type of weather looks.
@AllArgsConstructor
class WeatherSettings
{
	final Fall rain;
	// Percent of landing rain drops.
	final float splashes;
	final Fall snow;
	// How far snowflakes swing to each side, in local units.
	final float sway;
	// How much sand blows around the player, and how fast in tiles per second.
	final float sand;
	final float sandSpeed;
	// The rest is for 117 HD: its own fog depth scale, then percentages.
	final float fogDepth;
	final float groundFog;
	final float sunlight;
	final float ambientLight;

	// How much rain or snow there is, and how it falls.
	@AllArgsConstructor
	static class Fall
	{
		static final Fall NONE = new Fall(0, 0, 0);

		final float drops;
		// Degrees from straight down.
		final float angle;
		// Tiles per second.
		final float speed;

		// With no drops it falls like the lightest kind, or like the other if that's calmer still.
		private Fall orCalm(Fall other, Fall lightest)
		{
			return drops == 0 ? new Fall(0, Math.min(other.angle, lightest.angle), Math.min(other.speed, lightest.speed)) : this;
		}

		private static Fall mix(Fall from, Fall to, float t)
		{
			return new Fall(
				WeatherSettings.mix(from.drops, to.drops, t),
				WeatherSettings.mix(from.angle, to.angle, t),
				WeatherSettings.mix(from.speed, to.speed, t));
		}
	}

	// Nothing falls or blows.
	boolean isClear()
	{
		return rain.drops == 0 && snow.drops == 0 && sand == 0;
	}

	// The player's own settings, for the Custom type.
	static WeatherSettings custom(DynamicWeatherConfig config)
	{
		return new WeatherSettings(
			new Fall(config.rainDrops(), config.rainAngle(), config.fallSpeed()), config.splashChance(),
			new Fall(config.snowflakes(), config.snowAngle(), (float) config.snowSpeed()), config.snowSway(),
			config.sand(), config.sandSpeed(),
			config.fogDepth(), config.groundFog(), config.sunlight(), config.ambientLight());
	}

	// These settings, with any rain, snow or sand they lack set to move like its lightest type. Blending with the
	// other then calms the weather down as it thins out, and builds it up as it starts.
	WeatherSettings calmBeside(WeatherSettings other)
	{
		WeatherSettings lightSnow = WeatherType.LIGHT_SNOW.settings;
		return new WeatherSettings(
			rain.orCalm(other.rain, WeatherType.DRIZZLE.settings.rain), splashes,
			snow.orCalm(other.snow, lightSnow.snow), snow.drops == 0 ? Math.min(other.sway, lightSnow.sway) : sway,
			sand, sand == 0 ? Math.min(other.sandSpeed, WeatherType.DUSTY_WIND.settings.sandSpeed) : sandSpeed,
			fogDepth, groundFog, sunlight, ambientLight);
	}

	static WeatherSettings mix(WeatherSettings from, WeatherSettings to, float t)
	{
		return new WeatherSettings(
			Fall.mix(from.rain, to.rain, t),
			mix(from.splashes, to.splashes, t),
			Fall.mix(from.snow, to.snow, t),
			mix(from.sway, to.sway, t),
			mix(from.sand, to.sand, t),
			mix(from.sandSpeed, to.sandSpeed, t),
			mix(from.fogDepth, to.fogDepth, t),
			mix(from.groundFog, to.groundFog, t),
			mix(from.sunlight, to.sunlight, t),
			mix(from.ambientLight, to.ambientLight, t));
	}

	private static float mix(float from, float to, float t)
	{
		return from + (to - from) * t;
	}
}

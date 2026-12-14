package com.immersiveweather;

import lombok.AllArgsConstructor;

// How a shower looks at its peak.
@AllArgsConstructor
class WeatherSettings
{
	final Fall rain;
	// Percent of landing rain drops.
	final float splashes;
	final Fall snow;
	// How far snowflakes swing to each side, in local units.
	final float sway;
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

		// With no drops it takes on the other's angle and speed, so blending between them only changes how many fall.
		private Fall orLike(Fall other)
		{
			return drops == 0 ? new Fall(0, other.angle, other.speed) : this;
		}

		private static Fall mix(Fall from, Fall to, float t)
		{
			return new Fall(
				WeatherSettings.mix(from.drops, to.drops, t),
				WeatherSettings.mix(from.angle, to.angle, t),
				WeatherSettings.mix(from.speed, to.speed, t));
		}
	}

	static WeatherSettings of(ImmersiveWeatherConfig config)
	{
		WeatherSettings preset = config.weatherType().settings;
		return preset != null ? preset : new WeatherSettings(
			new Fall(config.rainDrops(), config.rainAngle(), config.fallSpeed()), config.splashChance(),
			new Fall(config.snowflakes(), config.snowAngle(), (float) config.snowSpeed()), config.snowSway(),
			config.fogDepth(), config.groundFog(), config.sunlight(), config.ambientLight());
	}

	// These settings, with any rain or snow they lack set to fall like the other's.
	WeatherSettings fallingLike(WeatherSettings other)
	{
		return new WeatherSettings(rain.orLike(other.rain), splashes, snow.orLike(other.snow), snow.drops == 0 ? other.sway : sway,
			fogDepth, groundFog, sunlight, ambientLight);
	}

	static WeatherSettings mix(WeatherSettings from, WeatherSettings to, float t)
	{
		return new WeatherSettings(
			Fall.mix(from.rain, to.rain, t),
			mix(from.splashes, to.splashes, t),
			Fall.mix(from.snow, to.snow, t),
			mix(from.sway, to.sway, t),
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

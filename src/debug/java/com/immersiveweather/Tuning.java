package com.immersiveweather;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Reads numbers from a file in the project folder and applies them while the client runs, so the weather can be tuned
// without a restart. A number left out of the file keeps its usual value.
class Tuning
{
	private static final Logger log = LoggerFactory.getLogger(Tuning.class);
	private static final Path FILE = Paths.get("tuning.local.properties");

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

	private ScheduledFuture<?> watcher;
	private FileTime read;
	private ImmersiveWeatherPlugin weather;
	private Properties values = new Properties();
	// Names in the file which haven't been used; whatever is left is a mistake.
	private final Set<String> unused = new TreeSet<>();

	void start(ImmersiveWeatherPlugin weather)
	{
		this.weather = weather;
		read = null;
		watcher = executor.scheduleWithFixedDelay(this::check, 0, 500, TimeUnit.MILLISECONDS);
	}

	void stop()
	{
		if (watcher == null)
		{
			return;
		}
		watcher.cancel(false);
		watcher = null;
		clientThread.invoke(() -> apply(new Properties()));
	}

	private void check()
	{
		try
		{
			FileTime changed = Files.exists(FILE) ? Files.getLastModifiedTime(FILE) : FileTime.fromMillis(0);
			if (changed.equals(read))
			{
				return;
			}
			Properties properties = new Properties();
			if (Files.exists(FILE))
			{
				try (Reader reader = Files.newBufferedReader(FILE))
				{
					properties.load(reader);
				}
			}
			read = changed;
			clientThread.invoke(() -> apply(properties));
		}
		catch (Exception e)
		{
			log.warn("Could not read the tuning file", e);
		}
	}

	private void apply(Properties properties)
	{
		values = properties;
		unused.clear();
		unused.addAll(properties.stringPropertyNames());

		Rain rain = weather.rain;
		rain.length = number("rain.length", Rain.LENGTH);
		rain.width = number("rain.width", Rain.WIDTH);
		rain.lengthVariation = number("rain.lengthVariation", Rain.LENGTH_VARIATION);
		rain.speedVariation = number("rain.speedVariation", Rain.SPEED_VARIATION);
		rain.splashSize = number("rain.splashSize", 100);
		rain.splashMillis = number("rain.splashMillis", Rain.SPLASH_MILLIS);
		rain.dropletWidth = number("rain.dropletWidth", Rain.DROPLET_WIDTH);
		rain.startHeight = (int) number("rain.startHeight", Rain.START_HEIGHT);
		rain.radius = number("rain.radius", Falling.RADIUS);
		weather.snow.startHeight = (int) number("snow.startHeight", Snow.START_HEIGHT);
		weather.snow.radius = number("snow.radius", Falling.RADIUS);
		Falling.windDegrees = number("wind.degrees", Falling.WIND_DEGREES);
		weather.rampMillis = (long) (1000 * number("shower.ramp", ImmersiveWeatherPlugin.RAMP_MILLIS / 1000f));
		weather.peakMillis = (long) (1000 * number("shower.peak", ImmersiveWeatherPlugin.PEAK_MILLIS / 1000f));
		weather.dryMillis = (long) (1000 * number("shower.dry", ImmersiveWeatherPlugin.DRY_MILLIS / 1000f));
		for (WeatherType type : WeatherType.values())
		{
			if (type.settings != null)
			{
				tune(type, type.settings);
			}
		}
		weather.tuner = this::tune;
		weather.blend(number("blend.seconds", 1));
		log.info("Tuning applied to {}: {}", type(), values);
		if (!unused.isEmpty())
		{
			log.warn("Tuning has unknown names: {}", unused);
		}
	}

	private WeatherType type()
	{
		return configManager.getConfig(ImmersiveWeatherConfig.class).weatherType();
	}

	private WeatherSettings tune(WeatherSettings settings)
	{
		return type().settings == null ? settings : tune(type(), settings);
	}

	private WeatherSettings tune(WeatherType type, WeatherSettings s)
	{
		String t = type.name() + ".";
		return new WeatherSettings(
			new WeatherSettings.Fall(number(t + "drops", s.rain.drops), number(t + "angle", s.rain.angle), number(t + "speed", s.rain.speed)),
			number(t + "splashes", s.splashes),
			new WeatherSettings.Fall(number(t + "flakes", s.snow.drops), number(t + "snowAngle", s.snow.angle), number(t + "snowSpeed", s.snow.speed)),
			number(t + "sway", s.sway),
			number(t + "fog", s.fogDepth), number(t + "groundFog", s.groundFog),
			number(t + "sun", s.sunlight), number(t + "ambient", s.ambientLight));
	}

	private float number(String name, float usual)
	{
		String value = values.getProperty(name);
		unused.remove(name);
		if (value == null)
		{
			return usual;
		}
		try
		{
			return Float.parseFloat(value.trim());
		}
		catch (NumberFormatException e)
		{
			log.warn("Tuning has a bad number for {}: {}", name, value);
			return usual;
		}
	}
}

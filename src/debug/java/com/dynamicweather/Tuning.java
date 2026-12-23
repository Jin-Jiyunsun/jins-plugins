package com.dynamicweather;

import java.awt.Color;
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
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.client.callback.ClientThread;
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

	private ScheduledFuture<?> watcher;
	private FileTime read;
	private DynamicWeatherPlugin weather;
	private Properties values = new Properties();
	// Names in the file which haven't been used; whatever is left is a mistake.
	private final Set<String> unused = new TreeSet<>();

	void start(DynamicWeatherPlugin weather)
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
		rain.widestPixels = number("rain.widestPixels", Rain.WIDEST_PIXELS);
		rain.faces = Math.round(number("rain.faces", Rain.FACES));
		rain.lengthVariation = number("rain.lengthVariation", Rain.LENGTH_VARIATION);
		rain.speedVariation = number("rain.speedVariation", Rain.SPEED_VARIATION);
		rain.splashSize = number("rain.splashSize", 100);
		rain.splashMillis = number("rain.splashMillis", Rain.SPLASH_MILLIS);
		rain.rippleSize = number("rain.rippleSize", Rain.RIPPLE_SIZE);
		rain.rippleMillis = number("rain.rippleMillis", Rain.RIPPLE_MILLIS);
		rain.rippleWidth = number("rain.rippleWidth", Rain.RIPPLE_WIDTH);
		rain.ripplePixels = number("rain.ripplePixels", Rain.RIPPLE_PIXELS);
		weather.snow.fullPixels = number("snow.fullPixels", Snow.FULL_PIXELS);
		weather.snow.farPixels = number("snow.farPixels", Snow.FAR_PIXELS);
		rain.dropletWidth = number("rain.dropletWidth", Rain.DROPLET_WIDTH);
		rain.startHeight = (int) number("rain.startHeight", Rain.START_HEIGHT);
		rain.radius = number("rain.radius", Falling.RADIUS);
		weather.snow.startHeight = (int) number("snow.startHeight", Snow.START_HEIGHT);
		weather.snow.radius = number("snow.radius", Snow.RADIUS);
		Sand sand = weather.sand;
		sand.windDegrees = number("sand.windDegrees", Sand.WIND_DEGREES);
		sand.radius = number("sand.radius", Sand.RADIUS);
		sand.height = number("sand.height", Sand.HEIGHT);
		sand.size = number("sand.size", Sand.SIZE);
		sand.lowShare = number("sand.lowShare", Sand.LOW_SHARE);
		sand.lowHeight = number("sand.lowHeight", Sand.LOW_HEIGHT);
		sand.bob = number("sand.bob", Sand.BOB);
		sand.weave = number("sand.weave", Sand.WEAVE);
		sand.speedVariation = number("sand.speedVariation", Sand.SPEED_VARIATION);
		sand.climb = number("sand.climb", Sand.CLIMB);
		Falling.windDegrees = number("wind.degrees", Falling.WIND_DEGREES);
		Falling.fade = new Fade(number("fade.start", Falling.FADE_START), number("fade.power", Falling.FADE_POWER));
		Falling.landedTiles = number("landed.tiles", Falling.LANDED_TILES);
		Falling.landedFadeStart = number("landed.fadeStart", Falling.LANDED_FADE_START);
		SkyTint sky = weather.skyTint;
		sky.rain = colour("gpu.rainColour", SkyTint.RAIN);
		sky.snow = colour("gpu.snowColour", SkyTint.SNOW);
		sky.most = number("gpu.most", SkyTint.MOST);
		sky.fullDepth = number("gpu.fullDepth", SkyTint.FULL_DEPTH);
		sky.sandFullDepth = number("gpu.sandFullDepth", SkyTint.SAND_FULL_DEPTH);
		weather.viewMargin = number("view.margin", DynamicWeatherPlugin.VIEW_MARGIN);
		for (WeatherType type : WeatherType.values())
		{
			if (type.settings != null)
			{
				tune(type, type.settings);
			}
		}
		weather.looks = type -> tune(type, type.settings);
		weather.refresh();
		log.info("Tuning applied, weather is {}: {}", weather.skies().stream().map(Sky::type).collect(Collectors.toList()), values);
		if (!unused.isEmpty())
		{
			log.warn("Tuning has unknown names: {}", unused);
		}
	}

	private WeatherSettings tune(WeatherType type, WeatherSettings s)
	{
		String t = type.name() + ".";
		return new WeatherSettings(
			new WeatherSettings.Fall(number(t + "drops", s.rain.drops), number(t + "angle", s.rain.angle), number(t + "speed", s.rain.speed)),
			number(t + "splashes", s.splashes),
			new WeatherSettings.Fall(number(t + "flakes", s.snow.drops), number(t + "snowAngle", s.snow.angle), number(t + "snowSpeed", s.snow.speed)),
			number(t + "sway", s.sway),
			number(t + "sand", s.sand), number(t + "sandSpeed", s.sandSpeed),
			number(t + "fog", s.fogDepth), number(t + "groundFog", s.groundFog),
			number(t + "sun", s.sunlight), number(t + "ambient", s.ambientLight));
	}

	private Color colour(String name, Color usual)
	{
		String value = values.getProperty(name);
		unused.remove(name);
		try
		{
			return value == null ? usual : Color.decode(value.trim());
		}
		catch (NumberFormatException e)
		{
			log.warn("Tuning has a bad colour for {}: {}", name, value);
			return usual;
		}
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

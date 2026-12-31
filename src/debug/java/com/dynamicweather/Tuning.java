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
		rain.rippleSmallest = number("rain.rippleSmallest", Rain.RIPPLE_SMALLEST);
		rain.rippleLargest = number("rain.rippleLargest", Rain.RIPPLE_LARGEST);
		rain.rippleMillis = number("rain.rippleMillis", Rain.RIPPLE_MILLIS);
		rain.rippleMillisVariation = number("rain.rippleMillisVariation", Rain.RIPPLE_MILLIS_VARIATION);
		rain.rippleWidth = number("rain.rippleWidth", Rain.RIPPLE_WIDTH);
		rain.rippleThinning = number("rain.rippleThinning", Rain.RIPPLE_THINNING);
		rain.rippleKeep = number("rain.rippleKeep", Rain.RIPPLE_KEEP);
		rain.rippleEnd = number("rain.rippleEnd", Rain.RIPPLE_END);
		rain.rippleFrames = Math.round(number("rain.rippleFrames", Rain.RIPPLE_FRAMES));
		rain.rippleEase = number("rain.rippleEase", Rain.RIPPLE_EASE);
		rain.tries = Math.round(number("rain.tries", Rain.TRIES));
		rain.rippleTiles = number("rain.rippleTiles", Rain.RIPPLE_TILES);
		rain.rippleBrightness = number("rain.rippleBrightness", Rain.RIPPLE_BRIGHTNESS);
		rain.rippleNightBrightness = number("rain.rippleNightBrightness", Rain.RIPPLE_NIGHT_BRIGHTNESS);
		rain.rippleGlow = number("rain.rippleGlow", Rain.RIPPLE_GLOW);
		rain.rippleFixedBrightness = number("rain.rippleFixedBrightness", Rain.RIPPLE_FIXED_BRIGHTNESS);
		rain.rippleFixedGlow = number("rain.rippleFixedGlow", Rain.RIPPLE_FIXED_GLOW);
		rain.rippleLowSunBrightness = number("rain.rippleLowSunBrightness", Rain.RIPPLE_LOW_SUN_BRIGHTNESS);
		rain.rippleLowSunGlow = number("rain.rippleLowSunGlow", Rain.RIPPLE_LOW_SUN_GLOW);
		rain.rippleNightGlow = number("rain.rippleNightGlow", Rain.RIPPLE_NIGHT_GLOW);
		rain.ripplePixels = number("rain.ripplePixels", Rain.RIPPLE_PIXELS);
		weather.snow.hdBrightness = number("snow.hdBrightness", Snow.HD_BRIGHTNESS);
		weather.snow.hdNightBrightness = number("snow.hdNightBrightness", Snow.HD_NIGHT_BRIGHTNESS);
		weather.snow.hdTint = corners(number("snow.hdTint", Snow.HD_TINT));
		weather.snow.hdNightTint = corners(number("snow.hdNightTint", Snow.HD_NIGHT_TINT));
		weather.snow.hdSunBrightness = number("snow.hdSunBrightness", Snow.HD_SUN_BRIGHTNESS);
		weather.snow.hdSunTint = corners(number("snow.hdSunTint", Snow.HD_SUN_TINT));
		weather.snow.hdWarmth = Math.round(number("snow.hdWarmth", Snow.HD_WARMTH));
		weather.snow.fullPixels = number("snow.fullPixels", Snow.FULL_PIXELS);
		weather.snow.farPixels = number("snow.farPixels", Snow.FAR_PIXELS);
		rain.wallMillis = number("rain.wallMillis", Rain.WALL_MILLIS);
		rain.wallSize = number("rain.wallSize", Rain.WALL_SIZE);
		rain.eaveShare = number("rain.eaveShare", Rain.EAVE_SHARE);
		rain.leafShare = number("rain.leafShare", Rain.LEAF_SHARE);
		rain.leafInset = number("rain.leafInset", Rain.LEAF_INSET);
		rain.leafHits = number("rain.leafHits", Rain.LEAF_HITS);
		rain.eaveSeconds = number("rain.eaveSeconds", Rain.EAVE_SECONDS);
		rain.eaveWidth = number("rain.eaveWidth", Rain.EAVE_WIDTH);
		rain.eaveLength = number("rain.eaveLength", Rain.EAVE_LENGTH);
		rain.eaveBead = number("rain.eaveBead", Rain.EAVE_BEAD);
		rain.eaveBeadWidth = number("rain.eaveBeadWidth", Rain.EAVE_BEAD_WIDTH);
		rain.eavePixels = number("rain.eavePixels", Rain.EAVE_PIXELS);
		rain.eaveFormSeconds = number("rain.eaveFormSeconds", Rain.EAVE_FORM_SECONDS);
		rain.eavePullSeconds = number("rain.eavePullSeconds", Rain.EAVE_PULL_SECONDS);
		rain.eavePull = number("rain.eavePull", Rain.EAVE_PULL);
		rain.eaveSnap = number("rain.eaveSnap", Rain.EAVE_SNAP);
		rain.eaveWind = number("rain.eaveWind", Rain.EAVE_WIND);
		rain.eaveGravity = number("rain.eaveGravity", Rain.EAVE_GRAVITY);
		rain.eaveStretch = number("rain.eaveStretch", Rain.EAVE_STRETCH);
		rain.eaveLongest = number("rain.eaveLongest", Rain.EAVE_LONGEST);
		rain.eaveSplash = number("rain.eaveSplash", Rain.EAVE_SPLASH);
		rain.eaveTiles = number("rain.eaveTiles", Rain.EAVE_TILES);
		rain.dropletWidth = number("rain.dropletWidth", Rain.DROPLET_WIDTH);
		rain.dropletLength = number("rain.dropletLength", Rain.DROPLET_LENGTH);
		rain.hdBrightness = number("rain.hdBrightness", Rain.HD_BRIGHTNESS);
		rain.hdNightBrightness = number("rain.hdNightBrightness", Rain.HD_NIGHT_BRIGHTNESS);
		rain.hdTint = corners(number("rain.hdTint", Rain.HD_TINT));
		rain.hdNightTint = corners(number("rain.hdNightTint", Rain.HD_NIGHT_TINT));
		rain.hdSunBrightness = number("rain.hdSunBrightness", Rain.HD_SUN_BRIGHTNESS);
		rain.hdSunTint = corners(number("rain.hdSunTint", Rain.HD_SUN_TINT));
		rain.hdWarmth = Math.round(number("rain.hdWarmth", HdColour.WARMTH));
		weather.sand.hdSaturation = number("sand.hdSaturation", Sand.HD_SATURATION);
		weather.sand.hdSunLightness = number("sand.hdSunLightness", Sand.HD_SUN_LIGHTNESS);
		weather.sand.hdLightness = number("sand.hdLightness", Sand.HD_LIGHTNESS);
		rain.colour = colour("rain.colour", Rain.COLOUR);
		weather.snow.colour = colour("snow.colour", Snow.COLOUR);
		weather.sand.colour = colour("sand.colour", Sand.COLOUR);
		Ash ash = weather.ash;
		ash.colour = colour("ash.colour", Ash.COLOUR);
		ash.hdBrightness = number("ash.hdBrightness", Ash.HD_BRIGHTNESS);
		ash.hdTint = corners(number("ash.hdTint", Ash.HD_TINT));
		ash.hdSunBrightness = number("ash.hdSunBrightness", Ash.HD_SUN_BRIGHTNESS);
		ash.hdSunTint = corners(number("ash.hdSunTint", Ash.HD_SUN_TINT));
		ash.hdNightBrightness = number("ash.hdNightBrightness", Ash.HD_NIGHT_BRIGHTNESS);
		ash.hdNightTint = corners(number("ash.hdNightTint", Ash.HD_NIGHT_TINT));
		ash.hdWarmth = Math.round(number("ash.hdWarmth", Ash.HD_WARMTH));
		ash.size = Math.round(number("ash.size", Ash.SIZE));
		ash.restMillis = Math.round(number("ash.restMillis", Ash.REST_MILLIS));
		ash.fullPixels = number("ash.fullPixels", Snow.FULL_PIXELS);
		ash.farPixels = number("ash.farPixels", Snow.FAR_PIXELS);
		ash.startHeight = (int) number("ash.startHeight", Ash.START_HEIGHT);
		ash.radius = number("ash.radius", Ash.RADIUS);
		Embers embers = weather.embers;
		embers.colour = colour("ember.colour", Embers.COLOUR);
		embers.hotColour = colour("ember.hotColour", Embers.HOT_COLOUR);
		embers.radius = number("ember.radius", Embers.RADIUS);
		embers.perTile = number("ember.perTile", Embers.PER_TILE);
		embers.most = Math.round(number("ember.most", Embers.MOST));
		embers.seconds = Math.max(0.1f, number("ember.seconds", Embers.SECONDS));
		embers.rise = number("ember.rise", Embers.RISE);
		embers.wind = number("ember.wind", Embers.WIND);
		embers.gust = number("ember.gust", Embers.GUST);
		embers.sway = number("ember.sway", Embers.SWAY);
		embers.size = number("ember.size", Embers.SIZE);
		embers.flickers = number("ember.flickers", Embers.FLICKERS);
		embers.shrink = Math.max(0, number("ember.shrink", Embers.SHRINK));
		embers.flicker = number("ember.flicker", Embers.FLICKER);
		weather.rebuild();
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
		sand.waveThickness = Math.max(0.01f, number("sand.waveThickness", Sand.WAVE_THICKNESS));
		sand.waveLength = Math.max(0.1f, number("sand.waveLength", Sand.WAVE_LENGTH));
		sand.waveSqueeze = Math.max(0, Math.min(1.5f, number("sand.waveSqueeze", Sand.WAVE_SQUEEZE)));
		sand.shelter.length = Math.max(0, number("sand.shelter", Shelter.LENGTH));
		sand.waterSeconds = Math.max(0, number("sand.waterSeconds", Sand.WATER_SECONDS));
		sand.waveHeight = number("sand.waveHeight", Sand.WAVE_HEIGHT);
		sand.waveSpeed = number("sand.waveSpeed", Sand.WAVE_SPEED);
		sand.waveStrays = Math.max(0, Math.min(1, number("sand.waveStrays", Sand.WAVE_STRAYS)));
		SandWaves front = sand.front;
		front.spread = Math.max(0, Math.min(1, number("sand.waveSpread", SandWaves.SPREAD)));
		front.curve = Math.max(0, Math.min(1, number("sand.waveCurve", SandWaves.CURVE)));
		front.bend = Math.max(0, Math.min(0.95f, number("sand.waveBend", SandWaves.BEND)));
		front.bendLength = Math.max(0.1f, number("sand.waveBendLength", SandWaves.BEND_LENGTH));
		front.stretch = Math.max(0.5f, number("sand.waveStretch", SandWaves.STRETCH));
		front.missing = Math.max(0, Math.min(1, number("sand.waveBreak", SandWaves.BREAK)));
		Whirlwinds whirlwinds = weather.sand.whirlwinds;
		whirlwinds.share = number("sand.whirlShare", Whirlwinds.SHARE);
		whirlwinds.seconds = Math.max(1, number("sand.whirlSeconds", Whirlwinds.SECONDS));
		whirlwinds.loop = number("sand.whirlLoop", Whirlwinds.LOOP);
		whirlwinds.core = Math.max(0, Math.min(0.9f, number("sand.whirlCore", Whirlwinds.CORE)));
		whirlwinds.lift = number("sand.whirlLift", Whirlwinds.LIFT);
		whirlwinds.size = Math.max(0.1f, number("sand.whirlSize", 1));
		DustDevils devils = weather.sand.dustDevils;
		devils.share = number("sand.devilShare", DustDevils.SHARE);
		devils.seconds = Math.max(1, number("sand.devilSeconds", DustDevils.SECONDS));
		devils.life = number("sand.devilLife", DustDevils.LIFE);
		devils.form = Math.max(0.1f, number("sand.devilForm", DustDevils.FORM));
		devils.scatter = Math.max(0.1f, number("sand.devilScatter", DustDevils.SCATTER));
		devils.spread = number("sand.devilSpread", DustDevils.SPREAD);
		devils.specks = Math.round(number("sand.devilSpecks", DustDevils.SPECKS));
		devils.width = number("sand.devilWidth", DustDevils.WIDTH);
		devils.height = number("sand.devilHeight", DustDevils.HEIGHT);
		devils.spin = number("sand.devilSpin", DustDevils.SPIN);
		devils.rise = Math.max(0.1f, number("sand.devilRise", DustDevils.RISE));
		devils.wander = number("sand.devilWander", DustDevils.WANDER);
		devils.wanderSeconds = Math.max(1, number("sand.devilWanderSeconds", DustDevils.WANDER_SECONDS));
		Gusts gusts = weather.gusts;
		gusts.strength = number("gust.strength", 1);
		gusts.sweep = Math.max(1, number("gust.sweep", Gusts.SWEEP));
		gusts.swing = number("gust.swing", Gusts.SWING);
		float shortest = Math.max(0.5f, number("gust.shortest", Gusts.SHORTEST));
		gusts.build(shortest, Math.max(shortest, number("gust.longest", Gusts.LONGEST)),
			Math.max(0, number("gust.calm", Gusts.CALM)), number("gust.bursts", Gusts.BURSTS));
		Falling.windDegrees = number("wind.degrees", Falling.WIND_DEGREES);
		Falling.fade = new Fade(number("fade.start", Falling.FADE_START), number("fade.power", Falling.FADE_POWER));
		Falling.landedTiles = number("landed.tiles", Falling.LANDED_TILES);
		Falling.landedFadeStart = number("landed.fadeStart", Falling.LANDED_FADE_START);
		SkyTint sky = weather.skyTint;
		DynamicWeatherPlugin.fixedSkyGroundFog = Math.max(0, number("fog.fixedSkyGround", DynamicWeatherPlugin.FIXED_SKY_GROUND_FOG));
		Sky.skyWait = Math.max(0, number("sky.wait", Sky.SKY_WAIT));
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
			new WeatherSettings.Fall(number(t + "drops", s.rain.drops), number(t + "angle", s.rain.angle), number(t + "speed", s.rain.speed),
				number(t + "gust", s.rain.gust)),
			number(t + "splashes", s.splashes),
			new WeatherSettings.Fall(number(t + "flakes", s.snow.drops), number(t + "snowAngle", s.snow.angle), number(t + "snowSpeed", s.snow.speed),
				number(t + "snowGust", s.snow.gust)),
			number(t + "sway", s.sway),
			new WeatherSettings.Fall(number(t + "ash", s.ash.drops), number(t + "ashAngle", s.ash.angle), number(t + "ashSpeed", s.ash.speed),
				number(t + "ashGust", s.ash.gust)),
			number(t + "ashSway", s.ashSway),
			number(t + "sand", s.sand), number(t + "sandSpeed", s.sandSpeed), number(t + "sandGust", s.sandGust),
			number(t + "fog", s.fogDepth), number(t + "groundFog", s.groundFog), number(t + "clouds", s.clouds),
			number(t + "night", s.night), number(t + "nightBlue", s.nightBlue),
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

	private static int corners(float value)
	{
		return Math.max(-3, Math.min(3, Math.round(value)));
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

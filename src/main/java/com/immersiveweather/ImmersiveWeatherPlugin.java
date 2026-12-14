package com.immersiveweather;

import com.google.inject.Provides;
import java.awt.Color;
import java.util.function.UnaryOperator;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.ColorUtil;

@Slf4j
@PluginDescriptor(
	name = "Immersive Weather",
	description = "Regional weather that comes and goes, drawn in the game world",
	tags = {"weather", "rain", "snow", "immersion"}
)
public class ImmersiveWeatherPlugin extends Plugin
{
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	static final int NEAR_CAMERA = 200;
	// Surface world map rows end below this y; higher rows are caves and dungeons.
	private static final int SURFACE_MAX_Y = 4160;
	// Temporary shower cycle on the real-time clock: ramp up, peak, ramp down, then dry.
	static final long RAMP_MILLIS = 30_000;
	static final long PEAK_MILLIS = 10_000;
	static final long DRY_MILLIS = 10_000;
	// The share of the peak's drops in the opening drizzle, and the part of the ramp it sets in over.
	private static final float DRIZZLE = 0.18f;
	private static final float DRIZZLE_RAMP = 0.17f;
	// How long one weather type takes to blend into another.
	private static final float TYPE_BLEND_SECONDS = 10;
	private static final float QUICK_FADE_SECONDS = 1;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ImmersiveWeatherConfig config;

	@Inject
	private HdWeather hdWeather;

	@Inject
	Rain rain;

	@Inject
	Snow snow;

	// Stops the cycle at the shower's peak; only the debug plugin changes it.
	boolean holdPeak;
	// Only the debug plugin changes it.
	int nearCamera = NEAR_CAMERA;
	// The shower cycle, and a change to the settings before they're used. Only the debug plugin changes these.
	long rampMillis = RAMP_MILLIS;
	long peakMillis = PEAK_MILLIS;
	long dryMillis = DRY_MILLIS;
	UnaryOperator<WeatherSettings> tuner = UnaryOperator.identity();
	private boolean built;
	private boolean active;
	private boolean indoors;
	// The weather now, on its way from one set of settings to another.
	private WeatherSettings weather;
	private WeatherSettings blendFrom;
	private WeatherSettings blendTo;
	private long blendStart;
	private float blendSeconds;
	private long lastFrame;

	@Override
	protected void startUp()
	{
		lastFrame = System.nanoTime();
		weather = blendFrom = blendTo = tuner.apply(WeatherSettings.of(config));
		blendSeconds = 0;
		hdWeather.start();
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(this::reset);
		hdWeather.stop();
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		boolean wasIndoors = indoors;
		indoors = isIndoors();
		if (indoors && !wasIndoors)
		{
			rain.leaveRoofs();
			snow.leaveRoofs();
		}

		boolean outdoors = isOutdoors();
		if (outdoors && !active)
		{
			startWeather();
		}
		else if (!outdoors && active)
		{
			stopWeather();
		}

		// 117 HD's fog and dimmed light fade over what's left of the shower's ramp up or down.
		// Outside the ramps, such as after a settings change, they fade quickly.
		long t = cycleMillis();
		boolean building = t < rampMillis + peakMillis;
		float fade = Math.max(Math.max(QUICK_FADE_SECONDS, blendLeft()), ((building ? rampMillis : showerMillis()) - t) / 1000f);
		if (!outdoors)
		{
			hdWeather.clearFog(QUICK_FADE_SECONDS);
			hdWeather.clearLight(QUICK_FADE_SECONDS);
		}
		else if (building)
		{
			hdWeather.setFog(Math.round(blendTo.fogDepth), fogColour(), Math.round(blendTo.groundFog), fade);
			hdWeather.setLight(Math.round(blendTo.sunlight), Math.round(blendTo.ambientLight), fade);
		}
		else
		{
			hdWeather.clearFog(fade);
			hdWeather.clearLight(fade);
		}
	}

	// The rain's or the snow's fog colour, or a mix when both fall.
	private Color fogColour()
	{
		float total = blendTo.rain.drops + blendTo.snow.drops;
		float snowShare = total == 0 ? 0 : blendTo.snow.drops / total;
		return ColorUtil.colorLerp(config.fogColour(), config.snowFog(), snowShare);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// A scene load (loading lines, renderer switches) stops drawing our models; rebuild on the next tick.
		if (event.getGameState() == GameState.LOADING)
		{
			reset();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!ImmersiveWeatherConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		clientThread.invoke(() ->
		{
			if (event.getKey().equals("rainColour") || event.getKey().equals("snowColour"))
			{
				// Rebuilt in the new colour on the next tick.
				reset();
			}
			else
			{
				blend(event.getKey().equals("weatherType") ? TYPE_BLEND_SECONDS : QUICK_FADE_SECONDS);
			}
		});
	}

	// Starts moving from the weather as it is now to the settings.
	void blend(float seconds)
	{
		blendSeconds = Math.max(seconds, blendLeft());
		WeatherSettings to = tuner.apply(WeatherSettings.of(config));
		blendTo = to.fallingLike(weather);
		blendFrom = weather.fallingLike(to);
		blendStart = System.nanoTime();
	}

	private float blendLeft()
	{
		return Math.max(0, blendSeconds - (System.nanoTime() - blendStart) / 1e9f);
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		long now = System.nanoTime();
		float dt = Math.min((now - lastFrame) / 1e9f, 0.1f);
		lastFrame = now;
		float left = blendLeft();
		weather = left > 0 ? WeatherSettings.mix(blendFrom, blendTo, 1 - left / blendSeconds) : blendTo;
		if (!active)
		{
			return;
		}

		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint centre = LocalPoint.fromWorld(wv, player.getWorldLocation());
		if (centre == null)
		{
			return;
		}

		View view = new View(client, wv, centre, indoors, nearCamera, dt);
		float strength = showerStrength();
		rain.splashes = weather.splashes;
		rain.update(view, Math.round(weather.rain.drops * strength), weather.rain.speed, angle(weather.rain));
		snow.sway = weather.sway;
		snow.update(view, Math.round(weather.snow.drops * strength), weather.snow.speed, angle(weather.snow));
	}

	private long showerMillis()
	{
		return rampMillis + peakMillis + rampMillis;
	}

	// How far into the shower cycle it is.
	long cycleMillis()
	{
		return holdPeak ? rampMillis : System.currentTimeMillis() % (showerMillis() + dryMillis);
	}

	// 0 to 1: the share of the peak's drops falling at this moment of the cycle.
	// A drizzle sets in, holds for a while, then builds ever faster to the peak.
	float showerStrength()
	{
		float ramp = showerRamp();
		float start = Math.min(1, ramp / DRIZZLE_RAMP);
		// Eased at both ends, so the first drops don't arrive all at once.
		float drizzle = start * start * (3 - 2 * start);
		return (float) (DRIZZLE * drizzle + (1 - DRIZZLE) * Math.pow(ramp, 2.2));
	}

	// 0 to 1: how far the shower has built up, rising and falling evenly on the ramps.
	private float showerRamp()
	{
		long t = cycleMillis();
		if (t >= showerMillis())
		{
			return 0;
		}
		return Math.min(1, Math.min(t, showerMillis() - t) / (float) rampMillis);
	}

	// Degrees from vertical for drops starting now: straight down as a shower starts, the full angle at its peak.
	private float angle(WeatherSettings.Fall fall)
	{
		return Math.min(Rain.MAX_ANGLE, fall.angle * showerRamp());
	}

	// For the debug plugin.
	float currentAngle()
	{
		return angle(weather.snow.drops > weather.rain.drops ? weather.snow : weather.rain);
	}

	private boolean isIndoors()
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return false;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = LocalPoint.fromWorld(wv, player.getWorldLocation());
		return lp != null && Falling.roofHeight(wv, lp, wv.getPlane(), Perspective.getTileHeight(client, lp, wv.getPlane())) > 0;
	}

	private boolean isOutdoors()
	{
		if (client.getGameState() != GameState.LOGGED_IN || client.getTopLevelWorldView().isInstance())
		{
			return false;
		}
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return false;
		}
		WorldPoint wp = player.getWorldLocation();
		return wp.getY() < SURFACE_MAX_Y;
	}

	private void startWeather()
	{
		if (!built)
		{
			if (!Batches.ready(client))
			{
				log.debug("The weather's base model did not load");
				return;
			}
			rain.build(config.rainColour(), hdWeather::setUnlit);
			snow.build(config.snowColour(), hdWeather::setUnlit);
			built = true;
		}
		active = true;
	}

	private void stopWeather()
	{
		rain.clear();
		snow.clear();
		active = false;
	}

	// Stops the weather and lets go of the models. While the plugin runs, both come back on the next tick.
	private void reset()
	{
		stopWeather();
		built = false;
		hdWeather.forgetModels();
	}

	@Provides
	ImmersiveWeatherConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveWeatherConfig.class);
	}
}

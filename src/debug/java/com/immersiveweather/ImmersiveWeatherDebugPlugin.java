package com.immersiveweather;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
	name = "Immersive Weather Debug",
	description = "Developer panel for Immersive Weather",
	developerPlugin = true
)
public class ImmersiveWeatherDebugPlugin extends Plugin
{
	// How long before the weather changes a skip ends up, in milliseconds.
	private static final long SKIP_EARLY = 5000;

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private WeatherOverlay overlay;

	@Inject
	private ImmersiveWeatherDebugConfig config;

	@Inject
	private Tuning tuning;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		tuning.stop();
		if (overlay.weather != null)
		{
			overlay.weather.rain.splashShape = -1;
			overlay.weather.clock.reset();
			overlay.weather.nearCamera = ImmersiveWeatherPlugin.NEAR_CAMERA;
			tuneSnow(overlay.weather, Snow.SIZE, -1, Snow.REST_MILLIS, Snow.DETAIL);
		}
		overlay.weather = null;
	}

	// The plugins can start in either order, so the main one is found once it's running.
	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (overlay.weather == null)
		{
			overlay.weather = pluginManager.getPlugins().stream()
				.filter(ImmersiveWeatherPlugin.class::isInstance)
				.map(ImmersiveWeatherPlugin.class::cast)
				.findFirst()
				.orElse(null);
			if (overlay.weather != null)
			{
				tuning.start(overlay.weather);
			}
		}
		if (overlay.weather != null)
		{
			overlay.weather.rain.splashShape = config.splashShape().ordinal() - 1;
			if (overlay.weather.clock.speed() != config.clockSpeed())
			{
				overlay.weather.clock.setSpeed(config.clockSpeed());
			}
			overlay.weather.nearCamera = config.nearCamera();
			tuneSnow(overlay.weather, config.flakeSize(), config.flakeShape().ordinal() - 1, config.restMillis(), config.flakeDetail());
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (event.getGroup().equals("immersive-weather-debug") && event.getKey().equals("skipAhead") && overlay.weather != null)
		{
			clientThread.invoke(this::skipAhead);
		}
	}

	// Moves the clock to just before the next spell where the player is, or the end of the one going on.
	private void skipAhead()
	{
		ImmersiveWeatherPlugin weather = overlay.weather;
		if (weather == null || weather.place() == null)
		{
			return;
		}
		WeatherClock.Spell spell = WeatherClock.spell(weather.place().region, weather.clock.now());
		weather.clock.move((weather.clock.now() < spell.start - SKIP_EARLY ? spell.start : spell.end) - SKIP_EARLY);
	}

	private void tuneSnow(ImmersiveWeatherPlugin weather, int size, int shape, int restMillis, int detail)
	{
		Snow snow = weather.snow;
		snow.shape = shape;
		snow.restMillis = restMillis;
		snow.detail = detail;
		snow.size = size;
	}

	@Provides
	ImmersiveWeatherDebugConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveWeatherDebugConfig.class);
	}
}

package com.dynamicweather;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.client.eventbus.EventBus;
import net.runelite.api.events.BeforeRender;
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
	name = "Dynamic Weather Debug",
	description = "Developer panel for Dynamic Weather",
	developerPlugin = true
)
public class DynamicWeatherDebugPlugin extends Plugin
{
	// How long before the weather changes a skip ends up, in milliseconds.
	private static final long SKIP_EARLY = 5000;

	@Inject
	private ClientThread clientThread;

	@Inject
	private EventBus eventBus;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private WeatherOverlay overlay;

	@Inject
	private DynamicWeatherDebugConfig config;

	@Inject
	private Tuning tuning;

	private EventBus.Subscriber before;
	private EventBus.Subscriber after;
	private long frameStart;

	@Override
	protected void startUp()
	{
		// Around the main plugin's own, which runs at -1.
		before = eventBus.register(BeforeRender.class, e -> frameStart = System.nanoTime(), -0.9f);
		after = eventBus.register(BeforeRender.class, e -> overlay.frameTook(System.nanoTime() - frameStart), -1.1f);
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		eventBus.unregister(before);
		eventBus.unregister(after);
		overlayManager.remove(overlay);
		tuning.stop();
		if (overlay.weather != null)
		{
			overlay.weather.rain.splashShape = -1;
			overlay.weather.clock.reset();
			overlay.weather.nearCamera = DynamicWeatherPlugin.NEAR_CAMERA;
			overlay.weather.hdWeather.setSending(true);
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
				.filter(DynamicWeatherPlugin.class::isInstance)
				.map(DynamicWeatherPlugin.class::cast)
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
			overlay.weather.hdWeather.setSending(config.hdApi());
			tuneSnow(overlay.weather, config.flakeSize(), config.flakeShape().ordinal() - 1, config.restMillis(), config.flakeDetail());
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!event.getGroup().equals("dynamic-weather-debug") || overlay.weather == null)
		{
			return;
		}
		if (event.getKey().equals("skipAhead"))
		{
			clientThread.invoke(this::skipAhead);
		}
		else if (event.getKey().equals("skipToStormyDay"))
		{
			clientThread.invoke(this::skipToStormyDay);
		}
	}

	// Islands have none, as they have weather of their own.
	private void skipToStormyDay()
	{
		DynamicWeatherPlugin weather = overlay.weather;
		if (weather == null || weather.place() == null || weather.place().island != null)
		{
			return;
		}
		WeatherClock.Spell spell = WeatherClock.spell(weather.place(), weather.clock.now());
		do
		{
			spell = WeatherClock.spell(weather.place(), spell.end);
		}
		while (spell.strength != WeatherClock.STORMY_DAY);
		weather.clock.move(spell.start - SKIP_EARLY);
	}

	// Moves the clock to just before the next spell where the player is, or the end of the one going on.
	private void skipAhead()
	{
		DynamicWeatherPlugin weather = overlay.weather;
		if (weather == null || weather.place() == null)
		{
			return;
		}
		WeatherClock.Spell spell = WeatherClock.spell(weather.place(), weather.clock.now());
		weather.clock.move((weather.clock.now() < spell.start - SKIP_EARLY ? spell.start : spell.end) - SKIP_EARLY);
	}

	private void tuneSnow(DynamicWeatherPlugin weather, int size, int shape, int restMillis, int detail)
	{
		Snow snow = weather.snow;
		snow.shape = shape;
		snow.restMillis = restMillis;
		snow.detail = detail;
		snow.size = size;
	}

	@Provides
	DynamicWeatherDebugConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(DynamicWeatherDebugConfig.class);
	}
}

package com.immersiveweather;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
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
			overlay.weather.holdPeak = false;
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
			overlay.weather.holdPeak = config.holdPeak();
			overlay.weather.nearCamera = config.nearCamera();
			tuneSnow(overlay.weather, config.flakeSize(), config.flakeShape().ordinal() - 1, config.restMillis(), config.flakeDetail());
		}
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

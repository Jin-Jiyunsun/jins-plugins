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
	private RainOverlay overlay;

	@Inject
	private ImmersiveWeatherDebugConfig config;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		if (overlay.weather != null)
		{
			overlay.weather.splashShape = -1;
			overlay.weather.holdPeak = false;
			overlay.weather.nearCamera = ImmersiveWeatherPlugin.NEAR_CAMERA;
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
		}
		if (overlay.weather != null)
		{
			overlay.weather.splashShape = config.splashShape().ordinal() - 1;
			overlay.weather.holdPeak = config.holdPeak();
			overlay.weather.nearCamera = config.nearCamera();
		}
	}

	@Provides
	ImmersiveWeatherDebugConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveWeatherDebugConfig.class);
	}
}

package com.jinjiyunsun.immersivecooking;

import com.google.inject.Provides;
import java.util.function.IntUnaryOperator;
import javax.inject.Inject;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;

// Dev client only: draws a chosen food in place of the food being cooked, and tunes how foods lie.
@PluginDescriptor(
	name = "Animated Cooking Debug",
	description = "Shows any food in place of the food you are cooking.",
	developerPlugin = true
)
public class ImmersiveCookingDebugPlugin extends Plugin
{
	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private ImmersiveCookingDebugConfig config;

	@Inject
	private Tuning tuning;

	private ImmersiveCookingPlugin cooking;

	@Provides
	ImmersiveCookingDebugConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveCookingDebugConfig.class);
	}

	@Override
	protected void shutDown()
	{
		ImmersiveCookingPlugin attached = cooking;
		cooking = null;
		tuning.stop();
		if (attached != null)
		{
			clientThread.invoke(() ->
			{
				attached.shownItem = IntUnaryOperator.identity();
				attached.poses = FoodPose.POSES;
				attached.refreshFood();
			});
		}
	}

	// The two plugins can start in either order, so this attaches once both are there.
	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (cooking != null)
		{
			return;
		}
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (plugin instanceof ImmersiveCookingPlugin)
			{
				cooking = (ImmersiveCookingPlugin) plugin;
				cooking.shownItem = itemId -> shownItem(itemId, config.food(), config.stage());
				cooking.refreshFood();
				tuning.start(cooking);
				return;
			}
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (event.getGroup().equals(ImmersiveCookingDebugConfig.GROUP) && cooking != null)
		{
			ImmersiveCookingPlugin attached = cooking;
			clientThread.invoke(attached::refreshFood);
		}
	}

	static int shownItem(int itemId, ImmersiveCookingDebugConfig.Food food, ImmersiveCookingDebugConfig.Stage stage)
	{
		if (food == ImmersiveCookingDebugConfig.Food.OFF)
		{
			return itemId;
		}
		int cooked = ImmersiveCookingPlugin.COOKED_BY_RAW.get(food.rawItemId);
		int burnt = ImmersiveCookingPlugin.BURNT_BY_RAW.getOrDefault(food.rawItemId, cooked);
		switch (stage)
		{
			case RAW:
				return food.rawItemId;
			case COOKED:
				return cooked;
			case BURNT:
				return burnt;
			default:
				return ImmersiveCookingPlugin.COOKED_BY_RAW.containsKey(itemId) ? food.rawItemId
					: ImmersiveCookingPlugin.BURNT_BY_RAW.containsValue(itemId) ? burnt : cooked;
		}
	}
}

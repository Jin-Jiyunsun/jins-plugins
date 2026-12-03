package com.potiontags;

import com.google.inject.Provides;
import java.awt.Color;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.StatChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.inventorytags.InventoryTagsConfig;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
	name = "Potion Tags",
	description = "Outlines potions in your inventory when the stat they boost is low",
	tags = {"potion", "boost", "repot", "inventory", "prayer"}
)
public class PotionTagsPlugin extends Plugin
{
	private static final PotionFamily[] FAMILIES = PotionFamily.values();
	private static final Stat[] STATS = Stat.values();

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private PotionTagsOverlay overlay;

	@Inject
	private PotionTagsConfig config;

	/** Tag colour per family ordinal, null when it isn't tagged. Read every frame, so cached. */
	private final Color[] familyColors = new Color[FAMILIES.length];
	private boolean inCombatOnly;

	/** Bits of the watched stats that are currently low. */
	private int lowStats;
	private int combatTicksLeft;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		clientThread.invoke(this::reload);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		lowStats = 0;
		combatTicksLeft = 0;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		// Inventory Tags' style settings change how tags are drawn too
		if (PotionTagsConfig.GROUP.equals(event.getGroup()) || InventoryTagsConfig.GROUP.equals(event.getGroup()))
		{
			clientThread.invoke(this::reload);
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		Stat stat = Stat.of(event.getSkill());
		if (stat != null)
		{
			setLow(stat, event.getLevel(), event.getBoostedLevel());
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		// Mine on the local player means being hit; on anyone else, my own hit
		if (event.getHitsplat().isMine() && (event.getActor() != client.getLocalPlayer() || config.hitsCountAsCombat()))
		{
			// Seconds to game ticks (0.6 s), rounded up
			combatTicksLeft = (config.combatTimeout() * 5 + 2) / 3;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (combatTicksLeft > 0)
		{
			combatTicksLeft--;
		}
	}

	boolean isShowing()
	{
		return lowStats != 0 && (!inCombatOnly || combatTicksLeft > 0);
	}

	/** Tag colour for an item, or null. */
	Color tagColor(int itemId)
	{
		PotionFamily family = PotionFamily.forItem(itemId);
		return family != null && (family.stats & lowStats) != 0 ? familyColors[family.ordinal()] : null;
	}

	private void reload()
	{
		inCombatOnly = config.showTags() == PotionTagsConfig.ShowTags.IN_COMBAT;
		overlay.clearFills();

		for (PotionFamily family : FAMILIES)
		{
			Color color = family.colorOverride.apply(config);
			// Single-stat pots fall back to their stat's colour; multi-stat pots need their own
			if (color == null && Integer.bitCount(family.stats) == 1)
			{
				color = STATS[Integer.numberOfTrailingZeros(family.stats)].color.apply(config);
			}
			familyColors[family.ordinal()] = color;
		}

		lowStats = 0;
		// Stats stay valid while loading, hopping or reconnecting
		if (client.getGameState().getState() >= GameState.LOADING.getState())
		{
			for (Stat stat : STATS)
			{
				setLow(stat, client.getRealSkillLevel(stat.skill), client.getBoostedSkillLevel(stat.skill));
			}
		}
	}

	private void setLow(Stat stat, int level, int boosted)
	{
		int threshold = stat.threshold.applyAsInt(config);
		boolean low = threshold > 0 && (stat == Stat.PRAYER ? level - boosted >= threshold : boosted - level <= threshold);
		lowStats = low ? lowStats | stat.bit : lowStats & ~stat.bit;
	}

	@Provides
	PotionTagsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PotionTagsConfig.class);
	}
}

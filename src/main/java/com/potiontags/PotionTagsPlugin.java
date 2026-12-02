package com.potiontags;

import com.google.inject.Provides;
import java.awt.Color;
import javax.inject.Inject;
import net.runelite.api.Actor;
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
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
	name = "Potion Tags",
	description = "Outlines potions in your inventory when the stat they boost is low",
	tags = {"potion", "boost", "repot", "inventory", "prayer"}
)
public class PotionTagsPlugin extends Plugin
{
	private static final PotionFamily[] FAMILIES = PotionFamily.values();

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

	// Cached config, read on start and on change
	private final int[] thresholds = new int[Stat.COUNT];
	private final Color[] statColors = new Color[Stat.COUNT];
	private final Color[] familyColors = new Color[FAMILIES.length];
	private boolean inCombatOnly;
	private boolean hitsCountAsCombat;
	private int combatTimeoutTicks;

	/** Bits of the watched stats that are currently low. */
	private int lowStats;
	private int combatTicksLeft;

	/** Tag colour per family ordinal, null when untagged. Read by the overlay. */
	private Color[] tagColors = new Color[FAMILIES.length];
	/** True when at least one family is tagged and tags may show. */
	private boolean showing;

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
		showing = false;
		tagColors = new Color[FAMILIES.length];
		lowStats = 0;
		combatTicksLeft = 0;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (PotionTagsConfig.GROUP.equals(event.getGroup()))
		{
			clientThread.invoke(this::reload);
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		int index = Stat.indexOf(event.getSkill());
		if (index < 0)
		{
			return;
		}

		int bit = 1 << index;
		int low = isLow(index, event.getLevel(), event.getBoostedLevel()) ? bit : 0;
		if ((lowStats & bit) != low)
		{
			lowStats ^= bit;
			rebuildTags();
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		if (!inCombatOnly || !event.getHitsplat().isMine())
		{
			return;
		}

		Actor target = event.getActor();
		if (target == client.getLocalPlayer() && !hitsCountAsCombat)
		{
			return;
		}

		boolean wasInCombat = combatTicksLeft > 0;
		combatTicksLeft = combatTimeoutTicks;
		if (!wasInCombat)
		{
			updateShowing();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (combatTicksLeft > 0 && --combatTicksLeft == 0)
		{
			updateShowing();
		}
	}

	boolean isShowing()
	{
		return showing;
	}

	/** Tag colour for an item, or null. */
	Color tagColor(int itemId)
	{
		PotionFamily family = PotionFamily.forItem(itemId);
		return family == null ? null : tagColors[family.ordinal()];
	}

	private void reload()
	{
		thresholds[0] = config.attackThreshold();
		thresholds[1] = config.strengthThreshold();
		thresholds[2] = config.defenceThreshold();
		thresholds[3] = config.rangedThreshold();
		thresholds[4] = config.magicThreshold();
		thresholds[Stat.PRAYER_INDEX] = config.prayerThreshold();

		statColors[0] = config.attackColor();
		statColors[1] = config.strengthColor();
		statColors[2] = config.defenceColor();
		statColors[3] = config.rangedColor();
		statColors[4] = config.magicColor();
		statColors[Stat.PRAYER_INDEX] = config.prayerColor();

		for (PotionFamily family : FAMILIES)
		{
			familyColors[family.ordinal()] = family.colorOverride.apply(config);
		}

		inCombatOnly = config.showTags() == PotionTagsConfig.ShowTags.IN_COMBAT;
		hitsCountAsCombat = config.hitsCountAsCombat();
		// Seconds to game ticks (0.6 s), rounded up
		combatTimeoutTicks = (config.combatTimeout() * 5 + 2) / 3;
		if (!inCombatOnly)
		{
			combatTicksLeft = 0;
		}

		lowStats = 0;
		// Stats stay valid while loading, hopping or reconnecting
		if (client.getGameState().getState() >= GameState.LOADING.getState())
		{
			for (int i = 0; i < Stat.COUNT; i++)
			{
				int level = client.getRealSkillLevel(Stat.skillAt(i));
				int boosted = client.getBoostedSkillLevel(Stat.skillAt(i));
				if (isLow(i, level, boosted))
				{
					lowStats |= 1 << i;
				}
			}
		}

		rebuildTags();
	}

	private boolean isLow(int index, int level, int boosted)
	{
		int threshold = thresholds[index];
		if (threshold <= 0)
		{
			return false;
		}
		if (index == Stat.PRAYER_INDEX)
		{
			return level - boosted >= threshold;
		}
		return boosted - level <= threshold;
	}

	private void rebuildTags()
	{
		Color[] colors = new Color[FAMILIES.length];
		for (PotionFamily family : FAMILIES)
		{
			int low = family.stats & lowStats;
			if (low == 0)
			{
				continue;
			}

			Color override = familyColors[family.ordinal()];
			if (override != null)
			{
				colors[family.ordinal()] = override;
			}
			// Multi-stat pots are only tagged once given their own colour
			else if (Integer.bitCount(family.stats) == 1)
			{
				colors[family.ordinal()] = statColors[Integer.numberOfTrailingZeros(low)];
			}
		}
		tagColors = colors;
		updateShowing();
	}

	private void updateShowing()
	{
		// Every stat has at least one family, so any low stat means something is tagged
		showing = lowStats != 0 && (!inCombatOnly || combatTicksLeft > 0);
	}

	@Provides
	PotionTagsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PotionTagsConfig.class);
	}
}

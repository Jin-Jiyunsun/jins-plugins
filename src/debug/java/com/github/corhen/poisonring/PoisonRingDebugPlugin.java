package com.github.corhen.poisonring;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.HitsplatID;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Dev-only: logs poison/venom timing to client.log, to compare the real hits with the ring
@PluginDescriptor(
	name = "Poison Ring Debug",
	description = "Logs poison and venom timing for investigation",
	developerPlugin = true
)
public class PoisonRingDebugPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(PoisonRingDebugPlugin.class);

	@Inject
	private Client client;

	@Inject
	private PluginManager pluginManager;

	private PoisonRingPlugin ring;
	private int lastPoison;
	private int lastRingTicks;
	private int inflictedTick = -1;
	private String inflictedType;

	@Override
	protected void startUp()
	{
		lastPoison = client.getVarpValue(VarPlayerID.POISON);
	}

	@Override
	protected void shutDown()
	{
		ring = null;
	}

	// Runs after the ring's own countdown, so the tick matches a hitsplat landing at the same moment
	@Subscribe(priority = -1)
	public void onGameTick(GameTick event)
	{
		// The two plugins can start in either order, so attach lazily
		if (ring == null)
		{
			for (Plugin plugin : pluginManager.getPlugins())
			{
				if (plugin instanceof PoisonRingPlugin)
				{
					ring = (PoisonRingPlugin) plugin;
				}
			}
			return;
		}

		int ringTicks = ring.getTicksUntilDamage();
		if (ringTicks == 0 && lastRingTicks > 0)
		{
			record("RING EMPTIED");
		}
		lastRingTicks = ringTicks;
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarpId() != VarPlayerID.POISON)
		{
			return;
		}
		int value = event.getValue();
		record("varp " + lastPoison + " -> " + value + " (" + describe(value) + ")");

		// Inflicted from clean, or poison upgraded to venom: wait for the first hit after it
		boolean fresh = lastPoison <= 0 && value > 0;
		boolean upgraded = lastPoison > 0 && lastPoison < 1000000 && value >= 1000000;
		if (fresh || upgraded)
		{
			inflictedTick = client.getTickCount();
			inflictedType = upgraded ? "poison upgraded to venom" : describe(value);
			record("INFLICTED " + inflictedType);
		}
		lastPoison = value;
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		if (event.getActor() != client.getLocalPlayer())
		{
			return;
		}
		int type = event.getHitsplat().getHitsplatType();
		String name = type == HitsplatID.POISON ? "POISON" : type == HitsplatID.VENOM ? "VENOM" : "type " + type;
		record("hitsplat " + name + " " + event.getHitsplat().getAmount());

		boolean poisonHit = type == HitsplatID.POISON || type == HitsplatID.VENOM;
		if (poisonHit && inflictedTick >= 0)
		{
			record("FIRST HIT " + (client.getTickCount() - inflictedTick) + " ticks after " + inflictedType);
			inflictedTick = -1;
		}
	}

	private void record(String what)
	{
		String ringState = ring == null ? "?" : String.valueOf(ring.getTicksUntilDamage());
		log.debug("[PoisonProbe] tick {} | ring {} | {}", client.getTickCount(), ringState, what);
	}

	private static String describe(int value)
	{
		if (value >= 1000000)
		{
			return "venom";
		}
		if (value > 0)
		{
			return "poison";
		}
		return value < 0 ? "poison immune" : "none";
	}
}

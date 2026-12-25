package com.livelyfishingspots;

import com.google.inject.Provides;
import java.util.HashSet;
import java.util.Set;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Renderable;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.WorldEntityDespawned;
import net.runelite.api.events.WorldEntitySpawned;
import net.runelite.api.gameval.NpcID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;

/**
 * Shows fish swimming at fishing spots. Visual only: no clickboxes or menu options, and the spots are untouched.
 */
@Slf4j
@PluginDescriptor(
	name = "Lively Fishing Spots",
	description = "Fish swimming at fishing spots, rivers, lakes and shores",
	tags = {"fishing", "fish", "spot", "sailing", "sea", "river", "lake", "shore", "shoal", "swimming", "visual"}
)
public class LivelyFishingSpotsPlugin extends Plugin
{
	// 117 HD, the only renderer with see-through water.
	private static final String HD_PLUGIN = "117 HD";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private LivelyFishingSpotsConfig config;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	// Hides the game's own wandering fish at the Sailing shoals while the setting is on and 117 HD shows the water
	// see-through (elsewhere ours are under solid water, so hiding theirs would leave none).
	private final RenderCallback renderCallback = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			return !hideWanderingFish || !(renderable instanceof NPC)
				|| ((NPC) renderable).getId() != NpcID.SAILING_SHOAL_WANDERING_FISH;
		}
	};
	private volatile boolean hideWanderingFish;
	private volatile boolean seeThrough;

	// Created in startUp, as they need the client.
	private FishModels fishModels;
	private SeaSpotFish seaSpotFish;
	private RiverSpotFish riverSpotFish;
	private ShoalFish shoalFish;
	private ActionSplashes actionSplashes;
	// Last Fishing XP seen, or -1, to tell each catch's drop.
	private int fishingXp = -1;

	@Provides
	LivelyFishingSpotsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(LivelyFishingSpotsConfig.class);
	}

	/**
	 * Hands the river fish their player settings.
	 */
	private void riverSettings()
	{
		riverSpotFish.setShown(config.riverFish(), config.freeRoamFish());
		riverSpotFish.setSwimming(config.riverSwimming());
		riverSpotFish.setAmount(config.riverFishAmount());
		riverSpotFish.setLakeAmount(config.lakeFishAmount());
	}

	@Override
	protected void startUp()
	{
		fishModels = new FishModels(client);
		shoalFish = new ShoalFish(client, fishModels);
		seaSpotFish = new SeaSpotFish(client, fishModels, shoalFish);
		seaSpotFish.setAmount(config.seaFishAmount());
		riverSpotFish = new RiverSpotFish(client, fishModels);
		actionSplashes = new ActionSplashes(client, riverSpotFish);
		actionSplashes.setShown(config.fishingSplashes());
		shoalFish.setShown(config.shoalFish());
		shoalFish.setAmount(config.shoalFishAmount());
		seeThrough = seeThroughWater();
		shoalFish.setSeeThrough(seeThrough);
		hideWanderingFish = config.hideWanderingFish() && seeThrough;
		renderCallbackManager.register(renderCallback);
		riverSettings();
		riverSpotFish.warmUp();
		seaSpotFish.setSeeThrough(seeThroughWater());
		riverSpotFish.setSeeThrough(seeThroughWater());
		clientThread.invoke(() ->
		{
			addSpotFish();
			shoalFish.findAll();
		});
		log.debug("Lively Fishing Spots started");
	}

	@Override
	protected void shutDown()
	{
		renderCallbackManager.unregister(renderCallback);
		SeaSpotFish fish = seaSpotFish;
		RiverSpotFish riverFish = riverSpotFish;
		ShoalFish shoals = shoalFish;
		FishModels models = fishModels;
		ActionSplashes splashes = actionSplashes;
		// Nothing to clear if starting up failed partway.
		if (fish == null || riverFish == null || shoals == null || models == null || splashes == null)
		{
			return;
		}
		clientThread.invoke(() ->
		{
			splashes.clear();
			fish.clear();
			riverFish.clear();
			shoals.clear();
			models.clear();
		});
		log.debug("Lively Fishing Spots stopped");
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// A map load drops the fish and can move the spots in the scene without despawning them.
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			// Another account may log in next.
			fishingXp = -1;
		}
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING
			|| event.getGameState() == GameState.LOGGED_IN)
		{
			// Splashes are brief, and their scene coordinates change: just gone.
			actionSplashes.clear();
			riverSpotFish.bobber = null;
		}
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			// The spots will be new ones.
			riverSpotFish.clear();
			shoalFish.clear();
		}
		if (event.getGameState() == GameState.LOGGED_IN)
		{
			WorldView top = client.getTopLevelWorldView();
			if (top != null)
			{
				seaSpotFish.reload(top.npcs());
				// Rivers and lakes are kept, moved to the new scene coordinates.
				riverSpotFish.reload(top);
				// Shoals keep their fish, moved with the scene.
				shoalFish.reload();
			}
			else
			{
				riverSpotFish.clear();
			}
			addSpotFish();
		}
	}

	/**
	 * Remakes the fish when 117 HD is toggled, as it decides whether under-water fish can be seen.
	 */
	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		if (HD_PLUGIN.equals(event.getPlugin().getName()))
		{
			boolean on = event.isLoaded();
			seeThrough = on;
			hideWanderingFish = config.hideWanderingFish() && on;
			clientThread.invoke(() ->
			{
				seaSpotFish.setSeeThrough(on);
				riverSpotFish.setSeeThrough(on);
				shoalFish.setSeeThrough(on);
				seaSpotFish.clear();
				riverSpotFish.clear();
				shoalFish.removeFish();
				fishModels.clear();
				addSpotFish();
			});
		}
	}

	/**
	 * Whether the water is see-through, which only 117 HD draws.
	 */
	private boolean seeThroughWater()
	{
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (HD_PLUGIN.equals(plugin.getName()) && pluginManager.isPluginActive(plugin))
			{
				return true;
			}
		}
		return false;
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		long started = RiverSpotFish.probe.start();
		if (config.seaFish())
		{
			seaSpotFish.add(event.getNpc());
		}
		riverSpotFish.add(event.getNpc());
		RiverSpotFish.probe.add(Probe.SPOTS, started);
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		// A fishing spot going can leave a kind out of sight; then free its models.
		long started = RiverSpotFish.probe.start();
		boolean sea = seaSpotFish.remove(event.getNpc());
		if (riverSpotFish.remove(event.getNpc()) || sea)
		{
			freeModels();
		}
		RiverSpotFish.probe.add(Probe.SPOTS, started);
	}

	@Subscribe
	public void onWorldEntitySpawned(WorldEntitySpawned event)
	{
		shoalFish.entitySpawned(event.getWorldEntity());
	}

	@Subscribe
	public void onWorldEntityDespawned(WorldEntityDespawned event)
	{
		shoalFish.entityDespawned(event.getWorldEntity());
		freeModels();
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		shoalFish.objectSpawned(event.getGameObject());
	}

	/**
	 * Drops the models of every kind no sea spot, shoal, river or lake shows.
	 */
	private void freeModels()
	{
		Set<Integer> swimming = new HashSet<>();
		seaSpotFish.addKinds(swimming);
		shoalFish.addKinds(swimming);
		riverSpotFish.addKinds(swimming);
		fishModels.keepOnly(swimming);
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		long started = RiverSpotFish.probe.start();
		riverSpotFish.activate();
		// So does a river or lake going.
		if (riverSpotFish.shoalGone)
		{
			riverSpotFish.shoalGone = false;
			freeModels();
		}
		RiverSpotFish.probe.add(Probe.STARTING, started);
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		Probe probe = RiverSpotFish.probe;
		long started = probe.start();
		fishModels.makeQueued();
		started = probe.add(Probe.MODELS, started);
		seaSpotFish.swim();
		started = probe.add(Probe.SEA, started);
		shoalFish.swim();
		started = probe.add(Probe.SHOALS, started);
		riverSpotFish.swim();
		probe.add(Probe.RIVERS, started);
		actionSplashes.tick();
		riverSpotFish.bobber = actionSplashes.bobber();
		probe.endTick();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		String key = event.getKey();
		if (LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()) && ("riverFish".equals(key)
			|| "freeRoamFish".equals(key) || "riverSwimming".equals(key)
			|| "riverFishAmount".equals(key) || "lakeFishAmount".equals(key)))
		{
			clientThread.invoke(() ->
			{
				riverSettings();
				refresh();
			});
		}
		if (LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()) && "hideWanderingFish".equals(key))
		{
			hideWanderingFish = config.hideWanderingFish() && seeThrough;
		}
		// A new shoal amount: the shoals in sight start again with it.
		if (LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()) && "shoalFishAmount".equals(key))
		{
			clientThread.invoke(() ->
			{
				shoalFish.setAmount(config.shoalFishAmount());
				shoalFish.removeFish();
			});
		}
		if (LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()) && "fishingSplashes".equals(key))
		{
			clientThread.invoke(() -> actionSplashes.setShown(config.fishingSplashes()));
		}
		if (LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()) && "shoalFish".equals(key))
		{
			clientThread.invoke(() -> shoalFish.setShown(config.shoalFish()));
		}
		// Sea fish on or off, or a new sea amount: the sea spots' fish go, then come back at the spots in sight if on.
		if (LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()) && ("seaFish".equals(key)
			|| "seaFishAmount".equals(key)))
		{
			clientThread.invoke(() ->
			{
				seaSpotFish.setAmount(config.seaFishAmount());
				seaSpotFish.clear();
				addSpotFish();
			});
		}
	}

	/**
	 * Passes each Fishing XP drop to the river fish; the first one after login only sets the baseline.
	 */
	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		if (event.getSkill() != Skill.FISHING)
		{
			return;
		}
		int xp = event.getXp();
		if (fishingXp >= 0 && xp > fishingXp)
		{
			riverSpotFish.caught(xp - fishingXp);
		}
		fishingXp = xp;
	}

	/**
	 * Notes the option clicked on a river spot. Read only; the click is untouched.
	 */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		riverSpotFish.chose(event.getMenuEntry().getNpc(), event.getMenuOption());
	}

	/**
	 * Adds fish at the spots in sight that have none.
	 */
	void addSpotFish()
	{
		WorldView top = client.getTopLevelWorldView();
		if (top == null || riverSpotFish == null)
		{
			return;
		}
		for (NPC npc : top.npcs())
		{
			if (config.seaFish())
			{
				seaSpotFish.add(npc);
			}
			riverSpotFish.add(npc);
		}
	}

	/**
	 * Starts the river fish again from the spots in sight. Client thread.
	 */
	void refresh()
	{
		if (riverSpotFish != null)
		{
			riverSpotFish.clear();
			addSpotFish();
		}
	}

	// For the dev-only debug plugin.
	FishModels fishModels()
	{
		return fishModels;
	}

	SeaSpotFish seaSpotFish()
	{
		return seaSpotFish;
	}

	ShoalFish shoalFish()
	{
		return shoalFish;
	}

	RiverSpotFish riverSpotFish()
	{
		return riverSpotFish;
	}
}

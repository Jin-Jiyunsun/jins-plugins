package com.livelyfishingspots;

import com.google.inject.Provides;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.Tile;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.OverlayMenuClicked;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Filepath;

/**
 * Dev only, never shipped: baking rivers and lakes, tuning spinners, debug drawing and the debug panel, built with
 * the dev client from src/debug. Finds the plugin in RuneLite's plugin list; its menu entries never reach the game.
 */
@Slf4j
@PluginDescriptor(
	name = "Lively Fishing Spots debug",
	description = "Dev tools for Lively Fishing Spots: baking, tuning and debug drawing",
	developerPlugin = true,
	// Its folder: .runelite/plugin-data/lively-fishing-spots-debug (the old .runelite folder is moved into it).
	internalName = "lively-fishing-spots-debug",
	legacyDataDirectory = "lively-fishing-spots"
)
public class LivelyFishingSpotsDebugPlugin extends Plugin
{
	// The Look value each look spinner sets.
	private static final int[] LOOK_PLACES = {3, 4, 0, 1, 2, 6, 10, 11, 12, 18, 19, 17, 5};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private LivelyFishingSpotsDebugConfig config;

	@Inject
	private RiverDebugOverlay riverDebugOverlay;

	@Inject
	private FishCountOverlay fishCountOverlay;

	// The plugin, and the rivers it has now (a new one each time it starts), with the baker and drawing for them.
	private LivelyFishingSpotsPlugin main;
	private RiverSpotFish rivers;
	private RiverBaker baker;
	private RiverDrawing drawing;
	// Whether Pick routes is on, kept so menu building doesn't look it up each entry; and whether Bake water bodies
	// is on.
	private boolean debugPick;
	private boolean debugBake;
	// Checks for changed bake files, and when each was last changed, by name.
	private ScheduledFuture<?> bakeWatch;
	private final Map<String, Long> bakeTimes = new ConcurrentHashMap<>();
	// Values tuned live from tuning.txt in the debug plugin's folder ("name value" lines), and when it last changed.
	private static final Map<String, IntConsumer> TUNING = new HashMap<>();

	static
	{
		// Circling shrimps and anchovies (krill models) at shore net spots: how high they circle, the nearest the
		// surface they come, and how much deeper the inner lanes and each fish go.
		TUNING.put("krillrise", v -> ShoreFish.KRILL_CIRCLE_RISE = v);
		TUNING.put("krilltop", v -> ShoreFish.KRILL_TOP = v);
		TUNING.put("krillinner", v -> ShoreFish.KRILL_INNER_DEEPER = v);
		TUNING.put("krillspread", v -> ShoreFish.KRILL_DEPTH_SPREAD = v);
		TUNING.put("krillbedshare", v -> RiverSpotFish.KRILL_BED_SHARE = v / 100.0);
		// Pausing lake fish: how fast they calm (per thousand a client tick), and the shares of their least tail beats
		// and swing they keep (percent).
		TUNING.put("pausecalmease", v -> RiverSpotFish.PAUSE_CALM_EASE = v / 1000.0);
		TUNING.put("pausebeats", v -> RiverSpotFish.PAUSE_BEATS = v / 100.0);
		TUNING.put("pausewag", v -> RiverSpotFish.PAUSE_WAG = v / 100.0);
		// The rod's bobber: place, width, float, bob and look (each half's colour, with hd on the end for 117 HD).
		TUNING.put("bobberahead", v -> ActionSplashes.BOBBER_AHEAD = v);
		TUNING.put("bobberside", v -> ActionSplashes.BOBBER_SIDE = v);
		// In hundredths of a unit.
		TUNING.put("bobberwidth", v -> ActionSplashes.BOBBER_WIDTH = Math.max(1, v) / 100.0);
		TUNING.put("bobberdepth", v -> ActionSplashes.BOBBER_SINK = v / 100.0);
		TUNING.put("bobberswing", v -> ActionSplashes.BOBBER_BOB = v / 100.0);
		TUNING.put("bobberperiod", v -> ActionSplashes.BOBBER_PERIOD = Math.max(1, v));
		TUNING.put("bobberstep", v -> ActionSplashes.BOBBER_STEP = Math.max(1, v));
		TUNING.put("bobbergrace", v -> ActionSplashes.BOBBER_GRACE = v);
		TUNING.put("bobbersplit", v -> ActionSplashes.BOBBER_SPLIT = v);
		for (int hd = 0; hd < 2; hd++)
		{
			int r = hd;
			String end = hd == 0 ? "" : "hd";
			TUNING.put("bobbertophue" + end, v -> ActionSplashes.BOBBER_TOP_HUE[r] = v & 63);
			TUNING.put("bobbertopsaturation" + end, v -> ActionSplashes.BOBBER_TOP_SATURATION[r] = v & 7);
			TUNING.put("bobbertoplightness" + end, v -> ActionSplashes.BOBBER_TOP_LIGHTNESS[r] = v & 127);
			TUNING.put("bobberbottomhue" + end, v -> ActionSplashes.BOBBER_BOTTOM_HUE[r] = v & 63);
			TUNING.put("bobberbottomsaturation" + end, v -> ActionSplashes.BOBBER_BOTTOM_SATURATION[r] = v & 7);
			TUNING.put("bobberbottomlightness" + end, v -> ActionSplashes.BOBBER_BOTTOM_LIGHTNESS[r] = v & 127);
		}
		// The fished ring gliding out to the bobber: how quickly, and the most a client tick (both in hundredths).
		TUNING.put("ringglide", v -> RiverSpotFish.GLIDE_EASE = v / 100.0);
		TUNING.put("ringglidemost", v -> RiverSpotFish.GLIDE_MOST = v / 100.0);
		// Fish flocking round rings fished with a rod: on (1) or in the old lanes (0); how far they drift in and out and how far off counts
		// as there (local units); the pulls (percent of the sea's) and pace (percent). For lanes, their lean
		// (degrees); for both, depth spread with 117 HD.
		TUNING.put("ringflock", v -> RiverSpotFish.RING_FLOCK = v != 0);
		TUNING.put("ringspread", v -> RiverSpotFish.RING_SPREAD = v);
		TUNING.put("ringband", v -> RiverSpotFish.RING_BAND = v);
		TUNING.put("ringorbit", v -> RiverSpotFish.RING_ORBIT = v / 100.0);
		TUNING.put("ringseparate", v -> RiverSpotFish.RING_SEPARATE = v / 100.0);
		TUNING.put("ringspace", v -> RiverSpotFish.RING_SPACE = v / 100.0);
		TUNING.put("ringalign", v -> RiverSpotFish.RING_ALIGN = v / 100.0);
		TUNING.put("ringcohere", v -> RiverSpotFish.RING_COHERE = v / 100.0);
		TUNING.put("ringwander", v -> RiverSpotFish.RING_WANDER = v / 100.0);
		TUNING.put("ringpace", v -> RiverSpotFish.RING_PACE = v / 100.0);
		TUNING.put("ringlean", v -> RiverSpotFish.RING_LEAN = v);
		TUNING.put("ringdepth", v -> RiverSpotFish.RING_DEPTH = v);
		// Each action splash's values, as its name and the value's: harpoonahead, potinframe and so on.
		for (ActionSplashes.Strike strike : ActionSplashes.STRIKES)
		{
			TUNING.put(strike.name + "ahead", v -> strike.ahead = v);
			TUNING.put(strike.name + "side", v -> strike.side = v);
			TUNING.put(strike.name + "size", v -> strike.size = v);
			TUNING.put(strike.name + "frame", v -> strike.frame = v);
			TUNING.put(strike.name + "delay", v -> strike.delay = v);
			TUNING.put(strike.name + "rise", v -> strike.rise = v);
			TUNING.put(strike.name + "kind", v -> strike.kind = Math.max(0, Math.min(1, v)));
			for (int hd = 0; hd < 2; hd++)
			{
				int r = hd;
				String end = hd == 0 ? "" : "hd";
				TUNING.put(strike.name + "hue" + end, v -> strike.hue[r] = Math.max(-1, Math.min(63, v)));
				TUNING.put(strike.name + "saturation" + end, v -> strike.saturation[r] = Math.max(0, Math.min(7, v)));
				TUNING.put(strike.name + "lightness" + end, v -> strike.lightness[r] = Math.max(-1, Math.min(127, v)));
				TUNING.put(strike.name + "alpha" + end, v -> strike.alpha[r] = Math.max(0, Math.min(255, v)));
			}
		}
	}
	private volatile long tuningTime;
	// The picked route start awaiting its end, or null; whether it's a fork of a baked river; its waypoints.
	private WorldPoint pickedStart;
	private boolean pickingFork;
	private final List<WorldPoint> pickedWays = new ArrayList<>();
	// A river's route point, or a lake's spawn point, picked up to move, or null; and which.
	private WorldPoint movingPoint;
	private boolean movingSpawn;
	// One still fish held above the player to tune a look: its kind (0 for none), height, facing (degrees), tail and
	// lean steps.
	private RuneLiteObject preview;
	private int previewItem;
	private int previewHeight;
	private int previewFacing;
	private int previewTail;
	private int previewLean;

	@Provides
	LivelyFishingSpotsDebugConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(LivelyFishingSpotsDebugConfig.class);
	}

	@Override
	protected void startUp()
	{
		main = pluginManager.getPlugins().stream().filter(LivelyFishingSpotsPlugin.class::isInstance)
			.map(LivelyFishingSpotsPlugin.class::cast).findFirst().orElse(null);
		debugPick = config.debugPick();
		debugBake = config.debugRiverBake();
		readPreview();
		TickTimes.clear();
		RiverSpotFish.probe = TickTimes.PROBE;
		overlayManager.add(riverDebugOverlay);
		overlayManager.add(fishCountOverlay);
		// The bakes in .runelite, read now and whenever they change; they take over the plugin's own of the same name.
		bakeTimes.clear();
		tuningTime = 0;
		bakeWatch = executor.scheduleWithFixedDelay(() ->
		{
			checkBakes(true);
			checkTuning();
		}, 0, 2, TimeUnit.SECONDS);
		clientThread.invoke(this::attached);
	}

	@Override
	protected void shutDown()
	{
		RiverSpotFish.probe = Probe.NONE;
		if (bakeWatch != null)
		{
			bakeWatch.cancel(false);
			bakeWatch = null;
		}
		overlayManager.remove(riverDebugOverlay);
		overlayManager.remove(fishCountOverlay);
		rivers = null;
		RuneLiteObject held = preview;
		preview = null;
		if (held != null)
		{
			clientThread.invoke(() -> held.setActive(false));
		}
	}

	private void readPreview()
	{
		previewItem = config.debugPreviewFish().item;
		previewHeight = config.debugPreviewHeight();
		previewFacing = config.debugPreviewFacing();
		previewTail = config.debugPreviewTail();
		previewLean = config.debugPreviewLean();
	}

	/**
	 * Holds the preview fish above the player (aboard a boat, above where the boat has them in the world), in the
	 * look's current model.
	 */
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		WorldView top = client.getTopLevelWorldView();
		Player me = client.getLocalPlayer();
		boolean shown = previewItem != 0 && main != null && pluginManager.isPluginActive(main) && top != null
			&& me != null;
		LocalPoint at = shown ? me.getLocalLocation() : null;
		WorldView aboard = shown ? me.getWorldView() : null;
		if (at != null && aboard != null && aboard.getId() != top.getId())
		{
			WorldEntity boat = top.worldEntities().byIndex(aboard.getId());
			at = boat == null ? null : boat.transformToMainWorld(at);
		}
		Model model = at == null ? null : main.fishModels().model(previewItem, FishModels.look(previewItem).size, 0,
			previewLean, previewTail & 15);
		if (model == null)
		{
			if (preview != null)
			{
				preview.setActive(false);
			}
			return;
		}
		if (preview == null)
		{
			preview = client.createRuneLiteObject();
		}
		LocalPoint place = new LocalPoint(at.getX(), at.getY(), top.getId());
		preview.setModel(model);
		preview.setLocation(place, top.getPlane());
		preview.setZ(Perspective.getTileHeight(client, place, top.getPlane()) - previewHeight);
		preview.setOrientation((previewFacing + FishModels.look(previewItem).turn) * 2048 / 360 & 2047);
		preview.setActive(true);
	}

	/**
	 * Follows the plugin's rivers, new each time it starts: a baker and drawing for them, every spinner's value set,
	 * fish restarted, pending side channels laid and the .runelite bakes read in. False if the plugin isn't running.
	 */
	private boolean attached()
	{
		RiverSpotFish now = main == null || !pluginManager.isPluginActive(main) ? null : main.riverSpotFish();
		if (now != rivers)
		{
			rivers = now;
			baker = now == null ? null : new RiverBaker(client, now, this::saveBaked);
			drawing = now == null ? null : new RiverDrawing(client, now);
			if (drawing != null)
			{
				drawing.setShoals(main.shoalFish());
			}
			riverDebugOverlay.setRivers(drawing, baker);
			fishCountOverlay.setSources(main == null ? null : main.seaSpotFish(), now,
				main == null ? null : main.fishModels());
			if (now != null)
			{
				tune();
				tuneLooks();
				main.seaSpotFish().clear();
				main.fishModels().clear();
				main.refresh();
				baker.layBranches();
				// The bakes in .runelite are read into the new rivers on the next check.
				bakeTimes.clear();
			}
		}
		return rivers != null;
	}

	// Game ticks between logging the made models by kind, and the last logged.
	private static final int MODEL_LOG_TICKS = 25;
	private int modelLogTicks;
	private String modelsLogged = "";

	/**
	 * Logs how many models each kind has made, when that's changed (every MODEL_LOG_TICKS game ticks at most).
	 */
	private void logModels()
	{
		if (++modelLogTicks < MODEL_LOG_TICKS || main == null || main.fishModels() == null)
		{
			return;
		}
		modelLogTicks = 0;
		Map<Integer, Integer> counts = main.fishModels().countsByItem();
		String text = counts.entrySet().stream()
			.sorted(Map.Entry.<Integer, Integer>comparingByValue().reversed())
			.map(entry -> client.getItemDefinition(entry.getKey()).getName() + " " + entry.getValue())
			.collect(Collectors.joining(", "));
		if (!text.equals(modelsLogged))
		{
			modelsLogged = text;
			log.debug("Models by kind ({} in all): {}", counts.values().stream().mapToInt(Integer::intValue).sum(), text);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		logModels();
		long started = TickTimes.start();
		// Kept to the plugin's rivers, should it have started again.
		if (attached() && debugBake)
		{
			baker.record();
		}
		TickTimes.add(TickTimes.BAKING, started);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!LivelyFishingSpotsConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		String key = event.getKey();
		if ("debugPick".equals(key))
		{
			debugPick = config.debugPick();
			return;
		}
		if (key.startsWith("debugPreview"))
		{
			readPreview();
			return;
		}
		boolean look = key.startsWith("debugLook");
		if (look || key.startsWith("debugRiver") || key.startsWith("debugLeap"))
		{
			clientThread.invoke(() ->
			{
				if (!attached())
				{
					return;
				}
				if ("debugRiverBake".equals(key) && !config.debugRiverBake())
				{
					// Saved, and shown at once.
					Map<String, String> files = baker.save();
					saveBaked(files);
					files.forEach((name, text) -> Bakes.reloadBaked(rivers, name, text));
				}
				if ("debugRiverLakeShare".equals(key) && !config.debugRiverBake())
				{
					String name = baker.setNearestShare(config.debugRiverLakeShare());
					log.debug("Fish share {} set on {}", config.debugRiverLakeShare(), name);
				}
				debugBake = config.debugRiverBake();
				tune();
				if (look)
				{
					tuneLooks();
				}
				// A forced kind starts the shoal fish again.
				if ("debugLookShoalForce".equals(key))
				{
					main.shoalFish().removeFish();
				}
				// Shape and look changes rebuild the river shoals.
				if (look || LivelyFishingSpotsDebugConfig.REBUILD.contains(key))
				{
					main.refresh();
				}
			});
		}
	}

	/**
	 * Adds picking to the tile menu: rivers, forks, route points, lake spawns, fish blockers and allowers.
	 * Local only; nothing is sent to the game.
	 */
	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (!debugPick || event.getType() != MenuAction.WALK.getId() || !attached())
		{
			return;
		}
		WorldView top = client.getTopLevelWorldView();
		Tile tile = top == null ? null : top.getSelectedSceneTile();
		if (tile == null)
		{
			return;
		}
		WorldPoint at = tile.getWorldLocation();
		baker.clearPreviews();
		// The rows in reading order, top to bottom; each new menu entry goes above the last, so they're made from the
		// bottom up.
		List<Runnable> rows = new ArrayList<>();
		// A river being picked, or a fork (a side channel of a baked river): its end and waypoints.
		if (pickedStart != null)
		{
			String kind = pickingFork ? "Fork" : "River";
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint(kind + " end", pickingFork)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry ->
				{
					List<WorldPoint> points = new ArrayList<>();
					points.add(pickedStart);
					points.addAll(pickedWays);
					points.add(at);
					if (!pickingFork)
					{
						baker.newRiver(points);
						main.refresh();
					}
					else if (!baker.addBranch(points))
					{
						log.debug("Fork from {} to {}: no baked river near both ends", points.get(0), at);
					}
					pickedStart = null;
					pickedWays.clear();
					drawing.setPicking(List.of());
				}));
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint(kind + " waypoint", pickingFork)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry ->
				{
					pickedWays.add(at);
					List<WorldPoint> points = new ArrayList<>();
					points.add(pickedStart);
					points.addAll(pickedWays);
					drawing.setPicking(points);
				}));
		}
		// A river's route point, or a lake's spawn point, picked up to move: put down here.
		if (movingPoint != null)
		{
			WorldPoint from = movingPoint;
			boolean lake = movingSpawn;
			rows.add(() -> client.getMenu().createMenuEntry(-1)
				.setOption(tint(lake ? "Put lake spawn here" : "Put river point here", false)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry ->
				{
					baker.moveRoutePoint(from, at, lake);
					movingPoint = null;
					main.refresh();
				}));
		}
		for (int kind = 0; kind < 2; kind++)
		{
			boolean fork = kind == 1;
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint(fork ? "Fork start" : "River start", fork))
				.setTarget("").setType(MenuAction.RUNELITE).onClick(entry ->
				{
					pickedStart = at;
					pickingFork = fork;
					pickedWays.clear();
					drawing.setPicking(List.of(at));
				}));
		}
		rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint("Lake spawn", false)).setTarget("")
			.setType(MenuAction.RUNELITE).onClick(entry ->
			{
				baker.addLakeSpawn(at);
				main.refresh();
			}));
		if (!baker.isRoutePoint(at, false))
		{
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint("Add river point", false)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry ->
				{
					baker.addRoutePoint(at);
					main.refresh();
				}));
		}
		// A river's route points, or a lake's spawn points: moved (picked up, then put down) or removed.
		for (boolean lake : new boolean[]{false, true})
		{
			if (!baker.isRoutePoint(at, lake))
			{
				continue;
			}
			String what = lake ? "lake spawn" : "river point";
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint("Move " + what, false)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry ->
				{
					movingPoint = at;
					movingSpawn = lake;
				}));
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint("Remove " + what, false)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry ->
				{
					baker.removeRoutePoint(at, lake);
					main.refresh();
				}));
		}
		// Fish blockers, allowers, surfacers and divers, the whole tile or a half, each in a submenu; or clearing the one
		// there. Each shows what it would place or remove while hovered.
		String[] markNames = {"Fish blocker", "Fish allower", "Fish surfacer", "Fish diver", "Fish hiding spot"};
		for (int k = 0; k < markNames.length; k++)
		{
			int kind = k;
			// Coloured as they're drawn.
			String name = ColorUtil.wrapWithColorTag(markNames[kind], RiverBaker.markColour(kind));
			if (baker.hasMark(at, kind))
			{
				rows.add(() ->
				{
					MenuEntry remove = client.getMenu().createMenuEntry(-1).setOption("Remove " + name).setTarget("")
						.setType(MenuAction.RUNELITE).onClick(entry -> baker.setMark(at, null, kind));
					baker.preview(remove, at, baker.markAt(at, kind), kind);
				});
				continue;
			}
			rows.add(() ->
			{
				// Clicked itself, the whole tile.
				MenuEntry parent = client.getMenu().createMenuEntry(-1).setOption(name).setTarget("")
					.setType(MenuAction.RUNELITE).onClick(entry -> baker.setMark(at, RiverBaker.Half.WHOLE, kind));
				baker.preview(parent, at, RiverBaker.Half.WHOLE, kind);
				// Whole tile, then the halves, then the quarters, top to bottom: made from the bottom up.
				Menu halves = parent.createSubMenu();
				RiverBaker.Half[] all = RiverBaker.Half.values();
				for (int h = all.length - 1; h >= 0; h--)
				{
					RiverBaker.Half half = all[h];
					String label = half.label;
					// Coloured as their parent.
					MenuEntry option = halves.createMenuEntry(-1)
						.setOption(ColorUtil.wrapWithColorTag(label, RiverBaker.markColour(kind))).setTarget("")
						.setType(MenuAction.RUNELITE).onClick(entry -> baker.setMark(at, half, kind));
					baker.preview(option, at, half, kind);
				}
			});
		}
		if (baker.hasFork(at))
		{
			// The share of fish taking it, by width first, then most to least: made from the bottom up.
			rows.add(() ->
			{
				Menu shares = client.getMenu().createMenuEntry(-1).setOption(tint("Fork share", true)).setTarget("")
					.setType(MenuAction.RUNELITE).createSubMenu();
				int[] all = {-1, 90, 75, 50, 25, 10};
				for (int k = all.length - 1; k >= 0; k--)
				{
					int share = all[k];
					shares.createMenuEntry(-1).setOption(tint(share < 0 ? "By width" : share + "%", true)).setTarget("")
						.setType(MenuAction.RUNELITE).onClick(entry -> baker.setForkShare(at, share));
				}
			});
			rows.add(() -> client.getMenu().createMenuEntry(-1).setOption(tint("Remove fork", true)).setTarget("")
				.setType(MenuAction.RUNELITE).onClick(entry -> baker.removeFork(at)));
		}
		for (int k = rows.size() - 1; k >= 0; k--)
		{
			rows.get(k).run();
		}
	}

	/**
	 * A picking menu option coloured as what it picks is drawn: forks light blue, rivers and lakes yellow.
	 */
	private static String tint(String option, boolean fork)
	{
		return ColorUtil.wrapWithColorTag(option, fork ? new Color(120, 200, 255) : Color.YELLOW);
	}

	/**
	 * The folder bakes made while playing are saved to and read from:
	 * .runelite/plugin-data/lively-fishing-spots-debug/baked.
	 */
	private Filepath bakedFolder() throws IOException
	{
		return getPluginDirectory().join("baked");
	}

	/**
	 * Looks for bake files that are new or changed since last looked, and when reloading, hands each one's text to
	 * the rivers on the client thread. Off the client thread.
	 */
	private void checkBakes(boolean reload)
	{
		try
		{
			Filepath folder = bakedFolder();
			if (!folder.isDirectory())
			{
				return;
			}
			List<Filepath> files;
			try (Stream<Filepath> found = folder.walk(1))
			{
				files = found.filter(file -> file.isFile() && file.getFileName().endsWith(".txt"))
					.collect(Collectors.toList());
			}
			for (Filepath file : files)
			{
				String name = file.getFileName();
				long changed = file.getLastModifiedTime().toMillis();
				Long seen = bakeTimes.put(name, changed);
				if (reload && (seen == null || seen != changed))
				{
					String text;
					try (InputStream in = file.openInputStream())
					{
						text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
					}
					clientThread.invoke(() ->
					{
						if (attached())
						{
							Bakes.reloadBaked(rivers, name, text);
						}
					});
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("Couldn't check the bakes", e);
		}
	}

	/**
	 * Reads tuning.txt when it's new or changed and sets its values on the client thread. Off the client thread.
	 */
	private void checkTuning()
	{
		try
		{
			Filepath file = getPluginDirectory().join("tuning.txt");
			if (!file.isFile())
			{
				return;
			}
			long changed = file.getLastModifiedTime().toMillis();
			if (changed == tuningTime)
			{
				return;
			}
			tuningTime = changed;
			String text;
			try (InputStream in = file.openInputStream())
			{
				text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			clientThread.invoke(() ->
			{
				for (String line : text.split("\\R"))
				{
					String[] parts = line.trim().split("\\s+");
					IntConsumer set = parts.length == 2 ? TUNING.get(parts[0]) : null;
					if (set != null)
					{
						try
						{
							set.accept(Integer.parseInt(parts[1]));
						}
						catch (NumberFormatException e)
						{
							log.debug("Bad tuning line: {}", line);
						}
					}
				}
				log.debug("Tuning read: {}", text.trim().replaceAll("\\s*\\R\\s*", ", "));
			});
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("Couldn't read the tuning", e);
		}
	}

	/**
	 * Writes baked rivers and lakes to the bakes folder, off the client thread.
	 */
	private void saveBaked(Map<String, String> files)
	{
		executor.execute(() ->
		{
			Filepath folder;
			try
			{
				folder = bakedFolder();
				folder.createDirectories();
			}
			catch (IOException | RuntimeException e)
			{
				log.warn("Couldn't make the bakes folder", e);
				return;
			}
			for (Map.Entry<String, String> entry : files.entrySet())
			{
				try
				{
					Filepath file = folder.join(entry.getKey());
					file.write(entry.getValue());
					// Already in use, so the watch for changed bakes skips it.
					bakeTimes.put(entry.getKey(), file.getLastModifiedTime().toMillis());
					log.debug("Baked {}", file);
				}
				catch (IOException | RuntimeException e)
				{
					log.warn("Couldn't save {}", entry.getKey(), e);
				}
			}
		});
	}

	/**
	 * The debug panel's right-click menu, collapsing or expanding a section; kept in the config.
	 */
	@Subscribe
	public void onOverlayMenuClicked(OverlayMenuClicked event)
	{
		if (event.getOverlay() != fishCountOverlay)
		{
			return;
		}
		String name = event.getEntry().getTarget();
		Set<String> collapsed = new LinkedHashSet<>(Arrays.asList(config.debugPanelCollapsed().split(",")));
		collapsed.remove("");
		if (!collapsed.remove(name))
		{
			collapsed.add(name);
		}
		String list = String.join(",", collapsed);
		configManager.setConfiguration(LivelyFishingSpotsConfig.GROUP, "debugPanelCollapsed", list);
		fishCountOverlay.menu(list);
	}

	/**
	 * Sets each river fish's look from the spinners.
	 */
	private void tuneLooks()
	{
		// Shore shrimps and anchovies share the krill look.
		int[] krill = {config.debugLookKrillSink(), config.debugLookKrillRise(), config.debugLookKrillRoll(), config.debugLookKrillTilt(), config.debugLookKrillSize(), config.debugLookKrillTurn(), config.debugLookKrillLightest(), config.debugLookKrillWag(), config.debugLookKrillTip(), config.debugLookKrillPace(), config.debugLookKrillSurge(), config.debugLookKrillTipPivot(), config.debugLookKrillPivot()};
		main.fishModels().tuneLook(FishModels.SHORE_SHRIMP, LOOK_PLACES, krill);
		main.fishModels().tuneLook(FishModels.SHORE_ANCHOVIES, LOOK_PLACES, krill);
		ShoreFish.KRILL_BACKWARDS = config.debugLookKrillBackwards() / 100.0;
		ShoreFish.RING_SPAWN_KRILL_MOST = config.debugLookKrillRingMost();
		ShoreFish.KRILL_LANE_EVERY = config.debugLookKrillLaneEvery() * 50;
		ShoreFish.KRILL_COME_SPREAD = config.debugLookKrillComeSpread();
		ShoreFish.KRILL_STREAM = config.debugLookKrillStream() / 20;
		FishModels.ONE_SIDED_DEPTH.put(ItemID.RAW_LOBSTER, config.debugLookLobsterThickness());
		main.fishModels().tuneLook(ItemID.RAW_LOBSTER, LOOK_PLACES, new int[]{config.debugLookLobsterSink(), config.debugLookLobsterRise(), config.debugLookLobsterRoll(), config.debugLookLobsterTilt(), config.debugLookLobsterSize(), config.debugLookLobsterTurn(), config.debugLookLobsterLightest(), config.debugLookLobsterWag(), config.debugLookLobsterTip(), config.debugLookLobsterPace(), config.debugLookLobsterSurge(), config.debugLookLobsterTipPivot(), config.debugLookLobsterPivot()});
		main.fishModels().tuneLook(ItemID.TBWT_RAW_KARAMBWANJI, LOOK_PLACES, new int[]{config.debugLookKarambwanjiSink(), config.debugLookKarambwanjiRise(), config.debugLookKarambwanjiRoll(), config.debugLookKarambwanjiTilt(), config.debugLookKarambwanjiSize(), config.debugLookKarambwanjiTurn(), config.debugLookKarambwanjiLightest(), config.debugLookKarambwanjiWag(), config.debugLookKarambwanjiTip(), config.debugLookKarambwanjiPace(), config.debugLookKarambwanjiSurge(), config.debugLookKarambwanjiTipPivot(), config.debugLookKarambwanjiPivot()});
		FishModels.THICKNESS.put(ItemID.RAW_SHARK, config.debugLookSharkThickness());
		FishModels.WAG_FROM.put(ItemID.RAW_SHARK, config.debugLookSharkWagFrom());
		main.fishModels().remake(ItemID.RAW_SHARK);
		Integer swordfishWas = FishModels.WAG_FROM.put(ItemID.RAW_SWORDFISH, config.debugLookSwordfishWagFrom());
		if (swordfishWas == null || swordfishWas != config.debugLookSwordfishWagFrom())
		{
			main.fishModels().remake(ItemID.RAW_SWORDFISH);
		}
		main.fishModels().tuneTilt(ItemID.RAW_SWORDFISH, config.debugLookSwordfishTilt());
		// Sailing shoal fish, remade and put back on only when changed.
		if (main.fishModels().tuneShoal(FishModels.SHOAL_KRILL, config.debugLookShoalKrillPreTurn(), config.debugLookShoalKrillRoll(), config.debugLookShoalKrillTilt(), config.debugLookShoalKrillTurn(), config.debugLookShoalKrillSize(), config.debugLookShoalKrillLightest(), config.debugLookShoalKrillThickness()))
		{
			main.shoalFish().retune(FishModels.SHOAL_KRILL);
		}
		if (main.fishModels().tuneShoal(ItemID.RAW_HADDOCK, config.debugLookShoalHaddockPreTurn(), config.debugLookShoalHaddockRoll(), config.debugLookShoalHaddockTilt(), config.debugLookShoalHaddockTurn(), config.debugLookShoalHaddockSize(), config.debugLookShoalHaddockLightest(), config.debugLookShoalHaddockThickness()))
		{
			main.shoalFish().retune(ItemID.RAW_HADDOCK);
		}
		if (main.fishModels().tuneShoal(ItemID.RAW_YELLOWFIN, config.debugLookShoalYellowfinPreTurn(), config.debugLookShoalYellowfinRoll(), config.debugLookShoalYellowfinTilt(), config.debugLookShoalYellowfinTurn(), config.debugLookShoalYellowfinSize(), config.debugLookShoalYellowfinLightest(), config.debugLookShoalYellowfinThickness()))
		{
			main.shoalFish().retune(ItemID.RAW_YELLOWFIN);
		}
		if (main.fishModels().tuneShoal(ItemID.RAW_HALIBUT, config.debugLookShoalHalibutPreTurn(), config.debugLookShoalHalibutRoll(), config.debugLookShoalHalibutTilt(), config.debugLookShoalHalibutTurn(), config.debugLookShoalHalibutSize(), config.debugLookShoalHalibutLightest(), config.debugLookShoalHalibutThickness()))
		{
			main.shoalFish().retune(ItemID.RAW_HALIBUT);
		}
		if (main.fishModels().tuneShoal(ItemID.RAW_BLUEFIN, config.debugLookShoalBluefinPreTurn(), config.debugLookShoalBluefinRoll(), config.debugLookShoalBluefinTilt(), config.debugLookShoalBluefinTurn(), config.debugLookShoalBluefinSize(), config.debugLookShoalBluefinLightest(), config.debugLookShoalBluefinThickness()))
		{
			main.shoalFish().retune(ItemID.RAW_BLUEFIN);
		}
		// The third bend, the lobe and where the wag starts aren't in the look, so a change to them alone remakes the
		// models here.
		int[] marlinBends = {config.debugLookShoalMarlinJoint(), config.debugLookShoalMarlinBend(), config.debugLookShoalMarlinJoint2(), config.debugLookShoalMarlinBend2(), config.debugLookShoalMarlinJoint3(), config.debugLookShoalMarlinBend3()};
		int[] marlinWas = FishModels.SHOAL_BENDS.put(ItemID.RAW_MARLIN, marlinBends);
		int[] marlinLobe = {config.debugLookShoalMarlinLobeRoot(), config.debugLookShoalMarlinLobeSwing(), config.debugLookShoalMarlinFinHeight()};
		int[] lobeWas = FishModels.SHOAL_LOBES.put(ItemID.RAW_MARLIN, marlinLobe);
		boolean reshapeChanged = marlinWas == null || marlinWas[4] != marlinBends[4] || marlinWas[5] != marlinBends[5]
			|| lobeWas == null || !Arrays.equals(lobeWas, marlinLobe);
		Integer wagWas = FishModels.WAG_FROM.put(ItemID.RAW_MARLIN, config.debugLookShoalMarlinWagFrom());
		reshapeChanged |= wagWas == null || wagWas != config.debugLookShoalMarlinWagFrom();
		if (reshapeChanged)
		{
			main.fishModels().remake(ItemID.RAW_MARLIN);
		}
		if (main.fishModels().tuneShoal(ItemID.RAW_MARLIN, config.debugLookShoalMarlinPreTurn(), config.debugLookShoalMarlinRoll(), config.debugLookShoalMarlinTilt(), config.debugLookShoalMarlinTurn(), config.debugLookShoalMarlinSize(), config.debugLookShoalMarlinLightest(), config.debugLookShoalMarlinThickness()) || reshapeChanged)
		{
			main.shoalFish().retune(ItemID.RAW_MARLIN);
		}
	}

	/**
	 * Reads the tuning spinners.
	 */
	private void tune()
	{
		RiverDrawing.drawRanges = config.debugRiverDrawRange();
		RiverDrawing.drawBanks = config.debugRiverDrawBanks();
		RiverDrawing.drawPath = config.debugRiverDrawPath();
		RiverDrawing.drawShade = config.debugRiverDrawShade();
		RiverDrawing.drawSpots = config.debugRiverDrawRings();
		RiverDrawing.drawFish = config.debugRiverDrawFish();
		RiverDrawing.drawSchools = config.debugRiverDrawSchools();
		RiverDrawing.drawPicked = config.debugRiverDrawPoints();
		RiverDrawing.drawPivots = config.debugRiverDrawPivots();
		RiverSpotFish.WEIGHTS.put(ItemID.RAW_TROUT, config.debugRiverShareTrout());
		RiverSpotFish.WEIGHTS.put(ItemID.RAW_SALMON, config.debugRiverShareSalmon());
		RiverSpotFish.WEIGHTS.put(ItemID.RAW_PIKE, config.debugRiverSharePike());
		RiverSpotFish.RAINBOW_SHARE = config.debugRiverShareRainbow() / 100.0;
		RiverSpotFish.BODY_EVERY = config.debugRiverBodyMinutes() * 60 * 50.0;
		RiverSpotFish.BODY_TEST = config.debugRiverBodyTest();
		RiverSpotFish.BODY_FEET = config.debugRiverBodyFeet() * 2048 / 360;
		RiverSpotFish.BOB_CYCLES = config.debugRiverBobCycles();
		RiverSpotFish.BOB_REST_CYCLES = config.debugRiverBobRestCycles();
		RiverSpotFish.DEEP_LEAST = config.debugRiverDeepLeast();
		RiverSpotFish.DEEP_MOST = config.debugRiverDeepMost();
		RiverSpotFish.DIVE_DEPTH = config.debugRiverDiveDepth();
		RiverSpotFish.DIVE_EASE = config.debugRiverDiveSpeed() / 100.0;
		RiverSpotFish.DEPTH_TILT = config.debugRiverDepthTilt() / 100.0;
		RiverSpotFish.BED_SHARE = config.debugRiverBedShare() / 100.0;
		RiverSpotFish.WIGGLE_SPEED = config.debugRiverWiggleSpeed() / 100.0;
		RiverSpotFish.SWORDFISH_BED_SHARE = config.debugRiverSwordfishBedShare() / 100.0;
		RiverSpotFish.ANGLERFISH_BED_SHARE = config.debugRiverAnglerfishBedShare() / 100.0;
		RiverSpotFish.SCHOOL_DEPTH_SPREAD = config.debugRiverSchoolDepth() / 100.0;
		RiverSpotFish.LOBSTER_BED_SINK = config.debugRiverLobsterBedSink();
		RiverSpotFish.LOBSTER_ROLL = config.debugRiverLobsterRoll() / 100.0;
		RiverSpotFish.LOBSTER_DIVE_SPEED = config.debugRiverLobsterDiveSpeed() / 50.0;
		RiverSpotFish.LOBSTER_DIVE_TILT = config.debugRiverLobsterDiveTilt() / 100.0;
		RiverSpotFish.LOBSTER_TIP_EASE = config.debugRiverLobsterTipEase() / 100.0;
		ShoreFish.KRILL_INNER_DEEPER = config.debugRiverKrillInnerDeeper();
		ShoreFish.KRILL_DEPTH_SPREAD = config.debugRiverKrillDepthSpread();
		ShoreFish.LOBSTER_CIRCLE_SPREAD = config.debugRiverLobsterCircleSpread();
		RiverSpotFish.JOIN_SPEED = config.debugRiverJoinSpeed() / 100.0;
		RiverSpotFish.LAKE_STURGEON_SHARE = config.debugRiverLakeSturgeon() / 100.0;
		RiverSpotFish.CLIMB_TILT = config.debugRiverClimbTilt() / 100.0;
		RiverSpotFish.CLIMB_WAG = config.debugRiverClimbWag() / 100.0;
		RiverSpotFish.DECIDE_EVERY = config.debugRiverDecideEvery();
		RiverSpotFish.RIVER_FISH_TARGET = config.debugRiverFishTarget();
		RiverSpotFish.SPLASH_MODEL[0] = config.debugLeapSplashOut().model;
		RiverSpotFish.SPLASH_ANIMATION[0] = config.debugLeapSplashOut().animation;
		RiverSpotFish.SPLASH_SIZE[0] = config.debugLeapSplashOutSize();
		RiverSpotFish.SPLASH_MODEL[1] = config.debugLeapSplash().model;
		RiverSpotFish.SPLASH_ANIMATION[1] = config.debugLeapSplash().animation;
		RiverSpotFish.SPLASH_SIZE[1] = config.debugLeapSplashSize();
		RiverSpotFish.SPLASH_AHEAD = config.debugLeapSplashAhead();
		RiverSpotFish.SPLASH_HUE[0] = config.debugLeapSplashHue();
		RiverSpotFish.SPLASH_SATURATION[0] = config.debugLeapSplashSaturation();
		RiverSpotFish.SPLASH_LIGHTER[0] = config.debugLeapSplashLighter();
		RiverSpotFish.SPLASH_HUE[1] = config.debugLeapSplashHueHd();
		RiverSpotFish.SPLASH_SATURATION[1] = config.debugLeapSplashSaturationHd();
		RiverSpotFish.SPLASH_LIGHTER[1] = config.debugLeapSplashLighterHd();
		RiverSpotFish.CIRCLE_LANES = config.debugRiverCircleLanes();
		RiverSpotFish.CIRCLE_LANE_SPACING = config.debugRiverCircleLaneSpacing();
		RiverSpotFish.CIRCLE_SIZE = config.debugRiverCircleSize();
		RiverSpotFish.CIRCLE_MOST = config.debugRiverCircleMost();
		RiverSpotFish.INNER_LANE_SPEED = config.debugRiverInnerLaneSpeed() / 100.0;
		RiverSpotFish.CIRCLE_CLEARANCE = config.debugRiverCircleClearance();
		RiverSpotFish.SCATTER_RATE = 1.0 / (config.debugRiverScatterSeconds() * 50.0);
		ShoalFish.SEPARATE = config.debugLookShoalSeparate() / 100.0;
		ShoalFish.ALIGN = config.debugLookShoalAlign() / 100.0;
		ShoalFish.COHERE = config.debugLookShoalCohere() / 100.0;
		ShoalFish.SEEK = config.debugLookShoalSeek() / 100.0;
		ShoalFish.FOLLOW = config.debugLookShoalFollow() / 100.0;
		ShoalFish.SPACE = config.debugLookShoalSpace() / 10.0;
		ShoalFish.VIEW = config.debugLookShoalView() / 10.0;
		ShoalFish.RADIUS = config.debugLookShoalRadius();
		ShoalFish.CRUISE = config.debugLookShoalCruise() / 10.0;
		ShoalFish.SWELL = config.debugLookShoalSwell() / 100.0;
		ShoalFish.SLOWEST = config.debugLookShoalSlowest() / 10.0;
		ShoalFish.TURN = Math.toRadians(config.debugLookShoalTurn() / 50.0);
		ShoalFish.ARC = config.debugLookShoalArc() / 10.0;
		ShoalFish.LEAN = 170 * config.debugLookShoalLean() / 100.0;
		ShoalFish.BEND = config.debugLookShoalBend() / 100.0;
		ShoalFish.TAIL_WAG = config.debugLookShoalTailWag();
		ShoalFish.WAG_TOP = config.debugLookShoalWagTop() / 10.0;
		ShoalFish.WAG_FRAMES = config.debugLookShoalWagFrames();
		ShoalFish.MODERATE_DEPTH = config.debugLookShoalModerate();
		ShoalFish.DEEP_DEPTH = config.debugLookShoalDeep();
		ShoalFish.FORCED = config.debugLookShoalForce().item;
		ShoalFish.TRAVEL_LEASH = config.debugLookShoalTravelLeash();
		ShoalFish.SHAPE_EVERY = config.debugLookShoalShapeEvery() * 50;
		ShoalFish.WAG_SLOW = config.debugLookShoalWagSlow() / 10.0;
		ShoalFish.WAG_FAST = config.debugLookShoalWagFast() / 10.0;
		ShoalFish.MARLIN_WAG_FAST = config.debugLookShoalMarlinWagFast() / 100.0;
		ShoalFish.SHAPE_HOLD = config.debugLookShoalFigureEightHold() / 100.0;
		ShoalFish.LISSAJOUS_SHARE = config.debugLookShoalLissajous() / 100.0;
		ShoalFish.LISSAJOUS_SIZE = config.debugLookShoalLissajousSize() / 100.0;
		ShoalFish.FIGURE_EIGHT_SHARE = config.debugLookShoalFigureEight() / 100.0;
		ShoalFish.FIGURE_EIGHT_SIZE = config.debugLookShoalFigureEightSize() / 100.0;
		ShoalFish.KRILL_COHERE = config.debugLookShoalKrillCohere() / 100.0;
		ShoalFish.TRAVEL_SPOT = config.debugLookShoalTravelSpot() / 100.0;
		ShoalFish.TAIL = config.debugLookShoalTail() / 100.0;
		ShoalFish.TRAVEL_WHIM = config.debugLookShoalTravelWhim() / 100.0;
		ShoalFish.ORBIT_SPREAD = config.debugLookShoalOrbitSpread() / 100.0;
		ShoalFish.WHIM = config.debugLookShoalWhim() / 100.0;
		ShoalFish.TRAVEL_SEPARATE = config.debugLookShoalTravelSeparate() / 100.0;
		ShoalFish.TRAVEL_ALIGN = config.debugLookShoalTravelAlign() / 100.0;
		ShoalFish.TRAVEL_COHERE = config.debugLookShoalTravelCohere() / 100.0;
		ShoalFish.TRAVEL_SEEK = config.debugLookShoalTravelSeek() / 100.0;
		ShoalFish.TRAVEL_RADIUS = config.debugLookShoalTravelRadius();
		ShoalFish.ORBIT = config.debugLookShoalOrbit() / 100.0;
		ShoalFish.ORBIT_RADIUS = config.debugLookShoalOrbitRadius();
		ShoalFish.DEPTH_SPREAD = config.debugLookShoalDepthSpread();
		ShoalFish.WANDER_DEPTH = config.debugLookShoalDepthDrift();
		ShoalFish.STEER_EASE = config.debugLookShoalSteerEase() / 100.0;
		RiverSpotFish.KARAMBWANJI_SCATTER_RATE = 1.0 / (config.debugLookKarambwanjiScatterSeconds() * 50.0);
		RiverSpotFish.KARAMBWANJI_SPLIT_SHARE = config.debugLookKarambwanjiSplitShare() / 100.0;
		RiverSpotFish.KARAMBWANJI_MERGE_WAIT = config.debugLookKarambwanjiMergeSeconds() * 50;
		RiverSpotFish.KARAMBWANJI_REGROUP_LEAST = config.debugLookKarambwanjiRegroupLeast() / 20;
		RiverSpotFish.KARAMBWANJI_REGROUP_MOST = Math.max(RiverSpotFish.KARAMBWANJI_REGROUP_LEAST,
			config.debugLookKarambwanjiRegroupMost() / 20);
		RiverSpotFish.KARAMBWANJI_REGROUP_RANGE = config.debugLookKarambwanjiRegroupRange();
		RiverSpotFish.KARAMBWANJI_PAUSE_LEAST = config.debugLookKarambwanjiPauseLeast() / 20;
		RiverSpotFish.KARAMBWANJI_PAUSE_MOST = Math.max(RiverSpotFish.KARAMBWANJI_PAUSE_LEAST,
			config.debugLookKarambwanjiPauseMost() / 20);
		RiverSpotFish.KARAMBWANJI_HOVER = config.debugLookKarambwanjiHover() / 100.0;
		RiverSpotFish.LAKE_JOIN_CHANCE = config.debugRiverLakeJoinChance();
		RiverSpotFish.CURRENT_SHARE = config.debugRiverCurrentShare() / 100.0;
		RiverSpotFish.CURRENT_MIDDLE_CLEAR = config.debugRiverCurrentMiddleClear();
		RiverSpotFish.CURRENT_EDGE_LEAST = config.debugRiverCurrentEdgeLeast();
		RiverSpotFish.CURRENT_EDGE_MOST = Math.max(config.debugRiverCurrentEdgeLeast(), config.debugRiverCurrentEdgeMost());
		RiverSpotFish.CURRENT_LEAST = Math.toRadians(config.debugRiverCurrentLeast());
		RiverSpotFish.CURRENT_MOST = Math.toRadians(Math.max(config.debugRiverCurrentLeast(), config.debugRiverCurrentMost()));
		// Eager circles: every passing fish joins, and fillers come at once.
		boolean eager = config.debugRiverEagerCircles();
		RiverSpotFish.JOIN_CHANCE = eager ? 100 : 60;
		RiverSpotFish.LAKE_JOIN_CHANCE = eager ? 100 : RiverSpotFish.LAKE_JOIN_CHANCE;
		RiverSpotFish.REFILL_AFTER = eager ? 50 : 500;
		RiverSpotFish.REFILL_GAP_LEAST = eager ? 25 : 100;
		RiverSpotFish.REFILL_GAP_MOST = eager ? 50 : 300;
		RiverSpotFish.FISH_RANGE = config.debugRiverFishRange();
		RiverSpotFish.LOAD_MORE = config.debugRiverLoadMore();
		RiverSpotFish.LAKE_SPEED = config.debugRiverLakeSpeed() / 100.0;
		RiverSpotFish.RING_COME_IN = config.debugRiverRingComeIn();
		ShoreFish.LOBSTER_HOME_CHANCE = config.debugRiverLobsterHome() / 100.0;
		ShoreFish.LOBSTER_HOME_RADIUS = config.debugRiverLobsterHomeRadius() * 128;
		ShoreFish.SPOT_LOBSTERS = config.debugRiverSpotLobsters();
		ShoreFish.SPOT_LOBSTER_RANGE = config.debugRiverSpotLobsterRange() * 128;
		RiverSpotFish.LOBSTER_SWIM_OFF_SHRINK = config.debugRiverLobsterSwimOff() / 20;
		RiverSpotFish.STUCK_TICKS = config.debugRiverStuckAfter() * 50;
		RiverSpotFish.BED_BANK_ROOM = config.debugRiverBedBankRoom();
		ShoreFish.SPOT_LOBSTER_JOIN = config.debugRiverSpotLobsterJoin() * 128;
		ShoreFish.SPOT_LOBSTER_JOIN_AFTER = config.debugRiverSpotLobsterJoinAfter() / 20;
		ShoreFish.LOBSTER_COME_IN = config.debugRiverLobsterComeIn() / 100.0;
		ShoreFish.CIRCLE_RISE = config.debugRiverLobsterCircleRise();
		RiverSpotFish.BED_CLOSE = config.debugRiverLobsterBedClose();
		RiverSpotFish.BED_LOOK = config.debugRiverLobsterBedLook();
		ShoreFish.LOBSTER_BANK_ROOM = config.debugRiverLobsterBankRoom();
		ShoreFish.LOBSTER_BANK_PUSH = config.debugRiverLobsterBankPush();
		ShoreFish.LOBSTER_BANK_FLOOR = config.debugRiverLobsterBankFloor();
		RiverSpotFish.CIRCLE_OFFSET = config.debugRiverCircleOffset();
		RiverSpotFish.RING_MANUAL = config.debugRiverRingManual();
		RiverSpotFish.RING_EAST = config.debugRiverRingEast();
		RiverSpotFish.RING_NORTH = config.debugRiverRingNorth();
		RiverSpotFish.TRAVEL_SPACING = config.debugRiverTravelSpacing();
		RiverSpotFish.SPREAD = config.debugRiverSpread() / 100.0;
		RiverSpotFish.WANDER = config.debugRiverWander() / 100.0;
	}
}

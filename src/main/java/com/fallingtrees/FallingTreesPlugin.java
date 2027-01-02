package com.fallingtrees;

import com.google.inject.Provides;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.ModelData;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.PlayerDespawned;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.Hooks;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.util.Text;

@PluginDescriptor(
	name = "Falling Trees",
	description = "Trees you cut down fall over, and your axe knocks leaves off them",
	tags = {"woodcutting", "wc", "forestry", "tree", "chop", "felling", "stump", "leaves", "twigs", "animation", "immersion", "immersive"}
)
public class FallingTreesPlugin extends Plugin
{
	// The animation frame where the axe meets the tree (where the chop sound plays).
	private static final Map<Integer, Integer> HIT_FRAMES = new HashMap<>();
	// The same as sorted animation ids and their frames, for lookups without boxing.
	private static final int[] HIT_ANIMATIONS;
	private static final int[] HIT_FRAME_AT;
	// A tree only falls if you chopped it this recently (game ticks).
	private static final int CHOPPED_WITHIN = 10;
	// Within this many local units of the tree's middle, plus its canopy reach, counts as chopping it.
	private static final int CHOP_REACH = 256;
	// Most leaves out at once; the most in the air for your axe hits to still add more (leaving room for bursts); and
	// other players' hits' budget of leaves in the air, split evenly between the trees they're cutting.
	private static final int MOST_LEAVES = 150;
	private static final int MOST_FOR_CHOPS = 60;
	private static final int MOST_FOR_OTHERS_CHOPS = 60;
	// Leaves out from one tree other players cut can always reach this many, however many trees they're cutting.
	private static final int LEAST_OTHERS_SHARE = 6;
	// Twigs out at once.
	private static final int MOST_TWIGS = 40;
	// Nanoseconds of building ahead of time a client tick.
	private static final long WORK_BUDGET = 1_000_000;
	// Degrees the fall direction may stray either way from the chopper's right.
	private static final double FALL_SPREAD = 20;
	// Other players' trees only fall while fewer than this are falling; yours always do.
	private static final int MOST_OTHERS_FALLING = 3;
	// Stumps 117 HD draws with terrainVertexSnap (its model_overrides.json), pulling their low corners onto the ground.
	// The Isle of Souls ones (40751-40761) have no gameval constant.
	private static final Set<Integer> HD_SNAPPED_STUMPS = Set.of(ObjectID.OAKTREE_STUMP, ObjectID.ACHEY_TREE_STUMP,
		ObjectID.MATURE_JUNIPER_TREE_STUMP, ObjectID.MM_BUSH_KHARAZI_JUNGLE_TREE1_STUMP,
		ObjectID.MM_BUSH_KHARAZI_JUNGLE_TREE2_STUMP, ObjectID.HOLLOW_TREE_STUMP, ObjectID.HOLLOW_TREE_STUMP_BIG,
		40751, 40753, 40755, 40757, 40761);
	// 117 HD snaps corners lower than this share of the model's height.
	private static final float HD_SNAP_SHARE = 0.125f;
	private static final String HD_PLUGIN_NAME = "117 HD";
	// 117 HD multiplies trees' trunks by its bark texture, which averages this in linear light; the copy has no bark.
	private static final double HD_BARK_DARKNESS = 0.37;
	// Leaves each axe hit knocks loose and a landing throws out; percent chance a hit knocks a twig loose, and twigs a
	// landing snaps off.
	private static final int LEAVES_PER_CHOP = 3;
	private static final int LEAVES_WHEN_FELLED = 25;
	private static final int TWIG_CHANCE_PER_CHOP = 33;
	private static final int TWIGS_WHEN_FELLED = 6;
	// Redwood bark (Woodcutting Guild, cut but never felled): its colour, and how far ahead of the chopper it is.
	private static final Set<Integer> REDWOODS = Set.of(ObjectID.REDWOODTREE_L, ObjectID.REDWOODTREE_R);
	private static final int REDWOOD_BARK = 2599;
	private static final int REDWOOD_BARK_AHEAD = 70;
	// Most bark chips an axe hit kicks out of any trunk, and how far out from a tree's middle its bark is.
	private static final int CHIPS_PER_HIT = 2;
	private static final int TRUNK_RADIUS = 24;
	// A player's facing, and 45 degrees either side, for finding what they're chopping.
	private static final double[] FACING_TURNS = {0, Math.PI / 4, -Math.PI / 4};
	private static final GameObject[] NO_OBJECTS = new GameObject[0];

	static
	{
		for (int animation : new int[]{
			AnimationID.HUMAN_WOODCUTTING_BRONZE_AXE, AnimationID.HUMAN_WOODCUTTING_IRON_AXE,
			AnimationID.HUMAN_WOODCUTTING_STEEL_AXE, AnimationID.HUMAN_WOODCUTTING_BLACK_AXE,
			AnimationID.HUMAN_WOODCUTTING_MITHRIL_AXE, AnimationID.HUMAN_WOODCUTTING_ADAMANT_AXE,
			AnimationID.HUMAN_WOODCUTTING_RUNE_AXE, AnimationID.HUMAN_WOODCUTTING_DRAGON_AXE,
			AnimationID.HUMAN_WOODCUTTING_INFERNAL_AXE, AnimationID.HUMAN_WOODCUTTING_BLESSED_AXE,
			AnimationID.HUMAN_WOODCUTTING_3A_AXE, AnimationID.HUMAN_WOODCUTTING_GILDED_AXE,
			AnimationID.HUMAN_WOODCUTTING_CRYSTAL_AXE, AnimationID.HUMAN_WOODCUTTING_GAUNTLET_AXE_HM,
			AnimationID.HUMAN_WOODCUTTING_TRAILBLAZER_AXE, AnimationID.HUMAN_WOODCUTTING_TRAILBLAZER_AXE_NO_INFERNAL,
			AnimationID.HUMAN_WOODCUTTING_TRAILBLAZER_RELOADED_AXE,
			AnimationID.HUMAN_WOODCUTTING_TRAILBLAZER_RELOADED_AXE_NO_INFERNAL,
			AnimationID.HUMAN_WOODCUTTING_LEAGUE_AXE})
		{
			HIT_FRAMES.put(animation, 3);
		}
		for (int animation : new int[]{
			AnimationID.FORESTRY_2H_AXE_CHOPPING_BRONZE, AnimationID.FORESTRY_2H_AXE_CHOPPING_IRON,
			AnimationID.FORESTRY_2H_AXE_CHOPPING_STEEL, AnimationID.FORESTRY_2H_AXE_CHOPPING_BLACK,
			AnimationID.FORESTRY_2H_AXE_CHOPPING_MITHRIL, AnimationID.FORESTRY_2H_AXE_CHOPPING_ADAMANT,
			AnimationID.FORESTRY_2H_AXE_CHOPPING_RUNE, AnimationID.FORESTRY_2H_AXE_CHOPPING_DRAGON,
			AnimationID.FORESTRY_2H_AXE_CHOPPING_CRYSTAL, AnimationID.FORESTRY_2H_AXE_CHOPPING_CRYSTAL_INACTIVE,
			AnimationID.FORESTRY_2H_AXE_CHOPPING_3A, AnimationID.HUMAN_2H_AXE_CHOPPING})
		{
			HIT_FRAMES.put(animation, 8);
		}
		HIT_FRAMES.put(AnimationID.HUMAN_WOODCUTTING_DEMONIC_PACT, 9);
		HIT_ANIMATIONS = HIT_FRAMES.keySet().stream().mapToInt(Integer::intValue).sorted().toArray();
		HIT_FRAME_AT = new int[HIT_ANIMATIONS.length];
		for (int i = 0; i < HIT_ANIMATIONS.length; i++)
		{
			HIT_FRAME_AT[i] = HIT_FRAMES.get(HIT_ANIMATIONS[i]);
		}
	}

	// Asked whether other plugins hide a player.
	@Inject
	private Hooks hooks;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private EventBus eventBus;

	@Inject
	private HdModels hdModels;

	@Inject
	private FallingTreesConfig config;

	@Inject
	private TreeModels trees;

	@Inject
	private LeafModels leafModels;

	@Inject
	private TwigModels twigModels;

	private final Random random = new Random();
	private final List<Leaf> leaves = new ArrayList<>();
	private final List<Twig> twigs = new ArrayList<>();
	private final List<FallingTree> falling = new ArrayList<>();
	// Felled trees being set up, a stage a client tick (see FallSetup).
	private final List<FallSetup> setups = new ArrayList<>();
	// Models to build ahead of time, run for up to WORK_BUDGET each client tick.
	private final ArrayDeque<Runnable> work = new ArrayDeque<>();

	// The tree being chopped: its scene object, the id the menu gave, and the tree it shows as now.
	private GameObject target;
	private int targetId;
	private int targetTree;
	// Canopy and upper-tree triangles (see TreeModels.canopyTriangles and upperTriangles) by tree id * 4 + turn.
	private final Map<Integer, float[]> canopies = new HashMap<>();
	private final Map<Integer, float[]> uppers = new HashMap<>();
	// Trees other players hit lately: when, the tree it showed as, and where they stood. Only with Everyone's.
	private final Map<GameObject, Chop> othersChops = new HashMap<>();
	// Other players' last animation and frame, to catch their axe hits.
	private final Map<Player, int[]> othersFrames = new HashMap<>();
	// Whether 117 HD is running: checked on start, then kept up to date as plugins start and stop (on any thread).
	private volatile boolean hdRunning;
	private int lastChopTick = Integer.MIN_VALUE / 2;
	// The level leaves and twigs are on (the one you were on when they were last updated).
	private int effectsPlane;
	private int lastAnimation = -1;
	private int lastFrame = -1;

	@Override
	protected void startUp() throws Exception
	{
		trees.load();
		eventBus.register(hdModels);
		hdRunning = false;
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (plugin.getName().equals(HD_PLUGIN_NAME) && pluginManager.isPluginActive(plugin))
			{
				hdRunning = true;
			}
		}
	}

	@Override
	protected void shutDown()
	{
		eventBus.unregister(hdModels);
		clientThread.invoke(() ->
		{
			clearEffects();
			target = null;
			trees.clear();
			leafModels.clear();
			twigModels.clear();
			canopies.clear();
			uppers.clear();
			work.clear();
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			clearEffects();
			target = null;
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		MenuAction action = event.getMenuAction();
		if (action != MenuAction.GAME_OBJECT_FIRST_OPTION && action != MenuAction.GAME_OBJECT_SECOND_OPTION
			&& action != MenuAction.GAME_OBJECT_THIRD_OPTION && action != MenuAction.GAME_OBJECT_FOURTH_OPTION
			&& action != MenuAction.GAME_OBJECT_FIFTH_OPTION)
		{
			return;
		}
		if (!Text.removeTags(event.getMenuOption()).toLowerCase().startsWith("chop"))
		{
			return;
		}
		target = findObject(event.getId(), event.getParam0(), event.getParam1());
		targetId = event.getId();
		targetTree = shownAs(targetId);
		if (trees.type(targetTree) == null)
		{
			target = null;
		}
		if (target != null && (config.treesFall() || hitEffects()))
		{
			prepare(target, targetTree);
		}
	}

	/**
	 * Queues building what axe hits on a tree need, its leaves, twigs and where they come from, ahead of the first
	 * swing. A hit before it's done builds what it needs itself.
	 */
	private void prepare(GameObject tree, int treeId)
	{
		TreeType type = trees.type(treeId);
		int rotation = tree.getConfig() >> 6 & 3;
		int key = treeId * 4 + rotation;
		work.add(() ->
		{
			TreeShape shape = trees.shape(treeId, type);
			if (shape == null)
			{
				return;
			}
			boolean leafy = shape.leafColour != -1 && config.leaves();
			if (leafy)
			{
				work.add(() -> canopies.computeIfAbsent(key, k -> trees.canopyTriangles(type, rotation)));
			}
			if (config.twigs())
			{
				work.add(() -> uppers.computeIfAbsent(key, k -> trees.upperTriangles(type, rotation)));
				work.add(() -> warm(twigModels.forColour(twigColour(shape))));
			}
			if (config.impactBark())
			{
				work.add(() -> warm(twigModels.chipForColour(twigColour(shape))));
			}
			if (leafy)
			{
				work.add(() -> warm(leafModels.forColour(shape.leafColour, true)));
			}
		});
	}

	/**
	 * Queues lighting every frame of some leaf or twig shapes ahead of time, unless already queued.
	 */
	private void warm(Frames[] sets)
	{
		for (int s = 0; sets != null && s < sets.length; s++)
		{
			Frames set = sets[s];
			if (set.queued)
			{
				continue;
			}
			set.queued = true;
			for (int k = 0; k < set.size(); k++)
			{
				int frame = k;
				work.add(() -> set.get(frame));
			}
		}
	}

	/**
	 * The game object with an id on a scene tile, or null.
	 */
	private GameObject findObject(int id, int sceneX, int sceneY)
	{
		WorldView view = client.getTopLevelWorldView();
		Scene scene = view.getScene();
		Tile[][] tiles = scene.getTiles()[view.getPlane()];
		if (sceneX < 0 || sceneY < 0 || sceneX >= tiles.length || sceneY >= tiles[sceneX].length
			|| tiles[sceneX][sceneY] == null)
		{
			return null;
		}
		for (GameObject object : tiles[sceneX][sceneY].getGameObjects())
		{
			if (object != null && object.getId() == id)
			{
				return object;
			}
		}
		return null;
	}

	/**
	 * The object an id shows as now: itself, or for objects that change with the game's state (farming patches),
	 * the one currently shown. -1 if none.
	 */
	private int shownAs(int id)
	{
		ObjectComposition composition = client.getObjectDefinition(id);
		if (composition.getImpostorIds() == null)
		{
			return id;
		}
		ObjectComposition shown = composition.getImpostor();
		return shown == null ? -1 : shown.getId();
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		Player player = client.getLocalPlayer();
		if (player != null && hitFrame(player.getAnimation()) != -1)
		{
			lastChopTick = client.getTickCount();
		}
		int now = client.getTickCount();
		othersChops.values().removeIf(chop -> now - chop.tick > CHOPPED_WITHIN);
		// A farming patch tree is cut down by the patch changing what it shows, not by despawning.
		if (target != null && targetTree != targetId)
		{
			int shown = shownAs(targetId);
			if (shown != targetTree)
			{
				if (trees.type(shown) == null)
				{
					felled();
				}
				else
				{
					targetTree = shown;
				}
			}
		}
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned event)
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		if (event.getGameObject() == target)
		{
			felled();
			return;
		}
		Chop chop = othersChops.remove(event.getGameObject());
		if (chop != null && config.treesFall() && falling.size() + setups.size() < MOST_OTHERS_FALLING)
		{
			fall(event.getGameObject(), chop.tree, chop.from);
		}
	}

	@Subscribe
	public void onPlayerDespawned(PlayerDespawned event)
	{
		othersFrames.remove(event.getPlayer());
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		Player player = client.getLocalPlayer();
		if (player != null)
		{
			int animation = player.getAnimation();
			int frame = player.getAnimationFrame();
			int hit = hitFrame(animation);
			if (hit != -1 && frame == hit && (frame != lastFrame || animation != lastAnimation))
			{
				if (target != null && (config.leaves() || config.twigs()))
				{
					chopped(target, targetTree, player, true);
				}
				if (target != null && config.impactBark())
				{
					treeChips(target, targetTree, player);
				}
				// Not through the target: redwoods are "Cut", and a tree chopped before may still be the target.
				if (config.impactBark() && facedRedwood(player))
				{
					redwoodHit(player);
				}
			}
			lastAnimation = animation;
			lastFrame = frame;
		}
		// Others' hits feed their leaves and twigs, and their trees falling.
		if (config.whoseTrees() == Whose.EVERYONE && player != null && (config.treesFall() || hitEffects()))
		{
			othersChopping(player);
		}
		setups.removeIf(FallSetup::step);
		long start = System.nanoTime();
		while (!work.isEmpty() && System.nanoTime() - start < WORK_BUDGET)
		{
			work.poll().run();
		}
		updateEffects();
	}

	/**
	 * Whether axe hits knock anything loose.
	 */
	private boolean hitEffects()
	{
		return config.leaves() || config.twigs() || config.impactBark();
	}

	/**
	 * The frame of a woodcutting animation where the axe meets the tree, or -1 for any other animation.
	 */
	private static int hitFrame(int animation)
	{
		// Every player's animation is looked up every client tick, so no boxing: a search of the sorted ids.
		int at = Arrays.binarySearch(HIT_ANIMATIONS, animation);
		return at < 0 ? -1 : HIT_FRAME_AT[at];
	}

	/**
	 * Other players' axe hits: knock leaves out of the tree each one faces, and remember it in case it falls.
	 */
	private void othersChopping(Player you)
	{
		for (Player player : client.getTopLevelWorldView().players())
		{
			if (player == null || player == you)
			{
				continue;
			}
			int animation = player.getAnimation();
			int frame = player.getAnimationFrame();
			int[] last = othersFrames.computeIfAbsent(player, p -> new int[]{-1, -1});
			int hit = hitFrame(animation);
			// A player hidden by another plugin (Entity Hider and the like) knocks nothing loose and fells nothing.
			if (hit != -1 && frame == hit && (frame != last[1] || animation != last[0]) && hooks.draw(player, false)
				&& !stackedUnder(player, you))
			{
				GameObject tree = facedTree(player);
				if (tree == null && config.impactBark() && facedRedwood(player))
				{
					redwoodHit(player);
				}
				if (tree != null)
				{
					int treeId = shownAs(tree.getId());
					int now = client.getTickCount();
					Chop chop = othersChops.computeIfAbsent(tree, t -> new Chop());
					chop.tick = now;
					chop.tree = treeId;
					chop.from = player.getLocalLocation();
					// One chopper's worth of twigs a tree: the closest of those cutting it, or whoever hits once that one has
					// stopped.
					LocalPoint at = tree.getLocalLocation();
					if (chop.twigChopper == null || now - chop.twigTick > CHOPPED_WITHIN
						|| at.distanceTo(player.getLocalLocation()) < at.distanceTo(chop.twigChopper.getLocalLocation()))
					{
						chop.twigChopper = player;
					}
					if (chop.twigChopper == player)
					{
						chop.twigTick = now;
					}
					// Every chopper knocks leaves loose (the tree's share caps a crowd); only the closest knocks twigs.
					if (config.leaves() || chop.twigChopper == player && config.twigs())
					{
						chopped(tree, treeId, player, chop.twigChopper == player);
					}
					if (config.impactBark())
					{
						treeChips(tree, treeId, player);
					}
				}
			}
			last[0] = animation;
			last[1] = frame;
		}
	}

	/**
	 * The tree on the tile a player faces (or either side of it), or null.
	 */
	private GameObject facedTree(Player player)
	{
		return faced(player, object -> trees.type(shownAs(object.getId())) != null);
	}

	/**
	 * Whether a player faces a redwood's bark (the tile ahead, or either side of it).
	 */
	private boolean facedRedwood(Player player)
	{
		return faced(player, object -> REDWOODS.contains(object.getId())) != null;
	}

	/**
	 * The first object matching a test on the tile a player faces, or on the tiles 45 degrees either side; null if none.
	 */
	private GameObject faced(Player player, Predicate<GameObject> test)
	{
		WorldView view = client.getTopLevelWorldView();
		LocalPoint at = player.getLocalLocation();
		// Orientation 0 faces south and turns through west.
		double facing = player.getOrientation() * Math.PI * 2 / 2048;
		for (double turn : FACING_TURNS)
		{
			LocalPoint ahead = new LocalPoint(at.getX() - (int) Math.round(Math.sin(facing + turn) * Perspective.LOCAL_TILE_SIZE),
				at.getY() - (int) Math.round(Math.cos(facing + turn) * Perspective.LOCAL_TILE_SIZE), view);
			if (!view.contains(ahead))
			{
				continue;
			}
			Tile tile = view.getScene().getTiles()[view.getPlane()][ahead.getSceneX()][ahead.getSceneY()];
			for (GameObject object : tile == null ? NO_OBJECTS : tile.getGameObjects())
			{
				if (object != null && test.test(object))
				{
					return object;
				}
			}
		}
		return null;
	}

	/**
	 * Whether another player chopping on the same tile counts first (you always do, then shown others in the scene's
	 * order), so a stack of choppers knocks out only one player's worth.
	 */
	private boolean stackedUnder(Player player, Player you)
	{
		LocalPoint at = player.getLocalLocation();
		if (at.equals(you.getLocalLocation()) && hitFrame(you.getAnimation()) != -1)
		{
			return true;
		}
		for (Player other : client.getTopLevelWorldView().players())
		{
			if (other == player)
			{
				return false;
			}
			if (other != null && other != you && at.equals(other.getLocalLocation()) && hitFrame(other.getAnimation()) != -1
				&& hooks.draw(other, false))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * An axe hit on a redwood: bark chips from the bark in front of the chopper. Redwoods never fall and have no canopy
	 * within reach, so this is all a hit on one does.
	 */
	private void redwoodHit(Player chopper)
	{
		LocalPoint at = chopper.getLocalLocation();
		// Orientation 0 faces south and turns through west.
		double facing = chopper.getOrientation() * Math.PI * 2 / 2048;
		double aheadX = -Math.sin(facing);
		double aheadY = -Math.cos(facing);
		barkChips(at.getX() + aheadX * REDWOOD_BARK_AHEAD, at.getY() + aheadY * REDWOOD_BARK_AHEAD, -aheadX, -aheadY,
			hdRunning ? TreeModels.darken(REDWOOD_BARK, HD_BARK_DARKNESS) & 0xFFFF : REDWOOD_BARK);
	}

	/**
	 * A small chip or two of bark kicked out from (x, y) at chest height, flying roughly
	 * along the unit direction (awayX, awayY), back towards the chopper.
	 */
	private void barkChips(double x, double y, double awayX, double awayY, int colour)
	{
		Frames[] chipSet = twigModels.chipForColour(colour);
		if (chipSet == null)
		{
			return;
		}
		int count = 1 + random.nextInt(CHIPS_PER_HIT);
		for (int i = 0; i < count; i++)
		{
			double side = (random.nextDouble() * 2 - 1) * 30;
			double back = 60 + random.nextDouble() * 80;
			double sideways = (random.nextDouble() * 2 - 1) * 60;
			addTwig(chipSet, x - awayY * side, y + awayX * side, 60 + random.nextDouble() * 50,
				awayX * back - awayY * sideways, awayY * back + awayX * sideways, 120 + random.nextDouble() * 100);
		}
	}

	/**
	 * An axe hit on a tree kicks bark chips out of the trunk on the side facing the chopper: every chopper's hits, unlike
	 * leaves and twigs.
	 */
	private void treeChips(GameObject tree, int treeId, Player chopper)
	{
		TreeType type = trees.type(treeId);
		TreeShape shape = type == null ? null : trees.shape(treeId, type);
		LocalPoint at = tree.getLocalLocation();
		LocalPoint from = chopper.getLocalLocation();
		if (shape == null || at.distanceTo(from) > CHOP_REACH + shape.reach)
		{
			return;
		}
		double dx = from.getX() - at.getX();
		double dy = from.getY() - at.getY();
		double length = Math.hypot(dx, dy);
		if (length >= 1)
		{
			barkChips(at.getX() + dx / length * TRUNK_RADIUS, at.getY() + dy / length * TRUNK_RADIUS, dx / length,
				dy / length, twigColour(shape));
		}
	}

	/**
	 * An axe hit on a tree: knock a few leaves out of its canopy, and now and then a twig out of its branches.
	 */
	private void chopped(GameObject tree, int treeId, Player chopper, boolean withTwig)
	{
		TreeType type = trees.type(treeId);
		TreeShape shape = type == null ? null : trees.shape(treeId, type);
		LocalPoint at = tree.getLocalLocation();
		if (shape == null || at.distanceTo(chopper.getLocalLocation()) > CHOP_REACH + shape.reach)
		{
			return;
		}
		int rotation = tree.getConfig() >> 6 & 3;
		boolean mine = chopper == client.getLocalPlayer();
		Frames[] leafSet = shape.leafColour == -1 || !config.leaves() ? null : leafModels.forColour(shape.leafColour, true);
		// Builds the rest ahead of time, for other players' trees which no click prepared.
		warm(leafSet);
		float[] canopy = leafSet == null ? null : canopies.computeIfAbsent(treeId * 4 + rotation, key -> trees.canopyTriangles(type, rotation));
		// Other players' hits knock half as many loose (1 or 2, 1.5 on average).
		int count = mine ? LEAVES_PER_CHOP : (LEAVES_PER_CHOP + random.nextInt(2)) / 2;
		for (int i = 0; i < count && leafSet != null && canopy.length > 0; i++)
		{
			double[] from = pointOn(canopy);
			double speed = 20 + random.nextDouble() * 40;
			double vh = 20 + random.nextDouble() * 40;
			if (mine ? fallingLeaves() < MOST_FOR_CHOPS : othersLeavesFrom(tree) < othersShare())
			{
				Leaf leaf = addLeaf(leafSet, at.getX() + from[0], at.getY() + from[1], from[2], from[3] * speed, from[4] * speed, vh);
				if (leaf != null && !mine)
				{
					leaf.source = tree;
				}
			}
		}
		if (withTwig && config.twigs() && random.nextInt(100) < TWIG_CHANCE_PER_CHOP)
		{
			float[] upper = uppers.computeIfAbsent(treeId * 4 + rotation, key -> trees.upperTriangles(type, rotation));
			Frames[] twigSet = twigModels.forColour(twigColour(shape));
			warm(twigSet);
			if (upper.length > 0 && twigSet != null)
			{
				double[] from = pointOn(upper);
				double speed = 30 + random.nextDouble() * 50;
				addTwig(twigSet, at.getX() + from[0], at.getY() + from[1], from[2], from[3] * speed, from[4] * speed,
					random.nextDouble() * 60);
			}
		}
	}

	/**
	 * A random point on a random one of some triangles (see TreeModels.canopyTriangles), as (x, north, up), and the
	 * unit direction (x, north) outwards from the trunk.
	 */
	private double[] pointOn(float[] triangles)
	{
		int t = random.nextInt(triangles.length / 9) * 9;
		double u = random.nextDouble();
		double w = random.nextDouble();
		if (u + w > 1)
		{
			u = 1 - u;
			w = 1 - w;
		}
		double x = triangles[t] + u * (triangles[t + 3] - triangles[t]) + w * (triangles[t + 6] - triangles[t]);
		double y = triangles[t + 1] + u * (triangles[t + 4] - triangles[t + 1]) + w * (triangles[t + 7] - triangles[t + 1]);
		double up = triangles[t + 2] + u * (triangles[t + 5] - triangles[t + 2]) + w * (triangles[t + 8] - triangles[t + 2]);
		double angle = Math.hypot(x, y) < 1 ? random.nextDouble() * Math.PI * 2 : Math.atan2(y, x);
		return new double[]{x, y, up, Math.cos(angle), Math.sin(angle)};
	}

	/**
	 * A tree's twigs take its trunk's colour, darkened like the trunk where 117 HD gives trees bark.
	 */
	private int twigColour(TreeShape shape)
	{
		return hdRunning ? TreeModels.darken(shape.barkColour, HD_BARK_DARKNESS) & 0xFFFF : shape.barkColour;
	}

	/**
	 * The tree you were chopping is gone: tip a copy of it over, to your right.
	 */
	private void felled()
	{
		GameObject tree = target;
		int treeId = targetTree;
		target = null;
		Player player = client.getLocalPlayer();
		if (config.treesFall() && player != null && client.getTickCount() - lastChopTick <= CHOPPED_WITHIN)
		{
			fall(tree, treeId, player.getLocalLocation());
		}
	}

	/**
	 * A tree is gone: tip a copy of it over, to the right of where its chopper stood facing it. A right-handed swing
	 * cuts the wedge into that side, so the tree tips that way.
	 */
	private void fall(GameObject tree, int treeId, LocalPoint from)
	{
		TreeType type = trees.type(treeId);
		TreeShape shape = type == null ? null : trees.shape(treeId, type);
		int rotation = tree.getConfig() >> 6 & 3;
		ModelData model = type == null ? null : trees.build(type, rotation);
		if (shape == null || model == null)
		{
			return;
		}
		LocalPoint at = tree.getLocalLocation();
		int plane = tree.getPlane();
		double wayX = at.getX() - from.getX();
		double wayY = at.getY() - from.getY();
		double length = Math.hypot(wayX, wayY);
		if (length < 1)
		{
			double angle = random.nextDouble() * Math.PI * 2;
			wayX = Math.cos(angle);
			wayY = Math.sin(angle);
		}
		else
		{
			wayX /= length;
			wayY /= length;
		}
		// A quarter turn clockwise from the way the chopper faced the tree, give or take a little
		double turn = -Math.PI / 2 + Math.toRadians(FALL_SPREAD) * (random.nextDouble() * 2 - 1);
		double towardsX = wayX * Math.cos(turn) - wayY * Math.sin(turn);
		double towardsY = wayX * Math.sin(turn) + wayY * Math.cos(turn);
		setups.add(new FallSetup(model, type, treeId, shape, at, plane, towardsX, towardsY));
	}

	/**
	 * A felled tree's copy being set up over a few client ticks, so the work isn't all in one frame. It starts the
	 * client tick after the tree goes, once the stump has spawned.
	 */
	private final class FallSetup
	{
		private final ModelData model;
		private final TreeType type;
		private final int treeId;
		private final TreeShape shape;
		private final LocalPoint at;
		private final int plane;
		private final double towardsX;
		private final double towardsY;
		private final Frames[] leafSet;
		private int stage;
		private ModelData cap;
		// Whether the cap was made from the trunk's own cut, so it already fits.
		private boolean capFits;
		private float cut;
		// Shown standing from the first stage, and falling once set up.
		private FallingTree tree;

		FallSetup(ModelData model, TreeType type, int treeId, TreeShape shape, LocalPoint at, int plane,
			double towardsX, double towardsY)
		{
			this.model = model;
			this.type = type;
			this.treeId = treeId;
			this.shape = shape;
			this.at = at;
			this.plane = plane;
			this.towardsX = towardsX;
			this.towardsY = towardsY;
			// Null for a bare tree, or with leaves turned off (the canopy still comes off on landing, just no plume).
			leafSet = shape.leafColour == -1 || !config.leaves() ? null : leafModels.forColour(shape.leafColour, false);
		}

		/**
		 * Does the next stage. True once the tree is falling.
		 */
		boolean step()
		{
			switch (stage++)
			{
				case 0:
					// Cut at the stump's height and shown standing; its leaves and twigs start building for the landing.
					GameObject stumpObject = stumpObject(at, plane);
					ModelData stump = stumpObject == null ? null : trees.build(stumpType(stumpObject), stumpObject.getConfig() >> 6 & 3);
					cap = stump == null ? null : trees.capFrom(stump);
					// A sloping ring (dead trees) doesn't fit the flat cut: closed with bark instead.
					boolean sloping = cap != null && TreeModels.slopes(cap);
					if (sloping)
					{
						cap = null;
					}
					if (cap != null && HD_SNAPPED_STUMPS.contains(stumpObject.getId()) && hdRunning)
					{
						snapLikeHd(cap, stumpObject, at, plane);
					}
					// With its plugin API 117 HD gives the copy real bark; without, the trunk is darkened to match.
					boolean hdBark = hdRunning && hdModels.available();
					boolean darken = hdRunning && !hdBark;
					if (darken)
					{
						TreeModels.darkenTrunk(model, HD_BARK_DARKNESS);
						if (cap != null)
						{
							TreeModels.darkenTrunk(cap, HD_BARK_DARKNESS);
						}
					}
					cut = cap != null ? TreeModels.top(cap) : stump == null ? 0 : TreeModels.top(stump);
					TreeModels.cutBelow(model, cut);
					if (cap == null && stump != null)
					{
						// The stump's top is too jagged or sloping to make one: closed with a flat disc in its top's colour.
						int colour = sloping ? -1 : TreeModels.topColour(stump);
						cap = trees.capFromCut(model, cut, colour >= 0 ? colour : shape.barkColour);
						if (cap != null && darken)
						{
							TreeModels.darkenTrunk(cap, HD_BARK_DARKNESS);
						}
						capFits = true;
					}
					tree = new FallingTree(client, hdBark ? hdModels : null, treeId, model, type, at, plane, towardsX,
						towardsY, shape, leafSet);
					warm(leafSet);
					if (config.twigs())
					{
						warm(twigModels.forColour(twigColour(shape)));
					}
					return false;
				case 1:
					if (cap != null && !capFits)
					{
						// The cap takes the trunk's shape, then the trunk's edge closes onto it.
						TreeModels.fitCapToCut(cap, model, cut);
						TreeModels.snapCutToRim(model, cap, cut);
					}
					return false;
				default:
					ModelData full = model;
					// A leafy canopy goes when it lands, as its leaves burst out; bare branches stay.
					ModelData landed = shape.leafColour == -1 ? full : trees.withoutCanopy(full);
					if (cap != null)
					{
						// The stump's top closes the cut end; added after the canopy work, which would take its texture for
						// leaves. Tucked a unit in, so merging doesn't join its corners to the trunk's.
						TreeModels.raise(cap, 1);
						full = client.mergeModels(full, cap);
						landed = client.mergeModels(landed, cap);
					}
					tree.ready(full, landed, cut);
					falling.add(tree);
					return true;
			}
		}
	}

	/**
	 * The stump now standing where the tree stood, or null if none.
	 */
	private GameObject stumpObject(LocalPoint at, int plane)
	{
		WorldView view = client.getTopLevelWorldView();
		if (!view.contains(at))
		{
			return null;
		}
		Tile tile = view.getScene().getTiles()[plane][at.getSceneX()][at.getSceneY()];
		for (GameObject object : tile == null ? NO_OBJECTS : tile.getGameObjects())
		{
			if (object != null && at.equals(object.getLocalLocation()) && stumpType(object) != null)
			{
				return object;
			}
		}
		return null;
	}

	/**
	 * A stump object's type, or that of what a farming patch shows it as; null if it isn't a stump.
	 */
	private TreeType stumpType(GameObject object)
	{
		TreeType type = trees.stump(object.getId());
		return type != null ? type : trees.stump(shownAs(object.getId()));
	}

	/**
	 * Moves a cap's corners to where 117 HD draws them on a stump it snaps to the ground: a corner lower than an eighth
	 * of the model's height is pulled towards the ground under it, the lower the more (SceneUploader's
	 * terrainVertexSnap). The cap is in the copy's terms, standing at the ground under the tree's middle.
	 */
	private void snapLikeHd(ModelData cap, GameObject stump, LocalPoint at, int plane)
	{
		float modelHeight = stump.getRenderable() == null ? 0 : stump.getRenderable().getModelHeight();
		if (modelHeight <= 0)
		{
			return;
		}
		WorldView view = client.getTopLevelWorldView();
		int copyBase = Perspective.getTileHeight(client, at, plane);
		int stumpBase = stump.getZ();
		float[] x = cap.getVerticesX();
		float[] y = cap.getVerticesY();
		float[] z = cap.getVerticesZ();
		for (int v = 0; v < cap.getVerticesCount(); v++)
		{
			float share = Math.abs(y[v] / modelHeight);
			if (share > HD_SNAP_SHARE)
			{
				continue;
			}
			LocalPoint over = new LocalPoint(stump.getX() + Math.round(x[v]), stump.getY() + Math.round(z[v]), view);
			if (!view.contains(over))
			{
				continue;
			}
			// Heights grow downwards; the snapped corner, then back in the copy's terms.
			float ground = Perspective.getTileHeight(client, over, plane);
			float drawn = ground + (stumpBase + y[v] - ground) * (share / HD_SNAP_SHARE);
			y[v] = drawn - copyBase;
		}
	}

	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		if (event.getPlugin().getName().equals(HD_PLUGIN_NAME))
		{
			hdRunning = event.isLoaded();
		}
	}

	/**
	 * A fallen tree hits the ground: leaves fly out of its canopy, and twigs snap off its branches.
	 */
	private void burst(FallingTree tree)
	{
		TreeShape shape = tree.shape;
		Frames[] twigSet = config.twigs() ? twigModels.forColour(twigColour(shape)) : null;
		// Bare branches snap where they hit the ground: the lower half nearer the stump, close to the trunk's line and low.
		boolean bare = shape.leafColour == -1;
		for (int i = 0; i < TWIGS_WHEN_FELLED && twigSet != null; i++)
		{
			double along = shape.height * (bare ? 0.15 + 0.4 * random.nextDouble() : 0.3 + 0.7 * random.nextDouble());
			double side = (random.nextDouble() * 2 - 1) * shape.reach * (bare ? 0.25 : 0.6);
			double angle = random.nextDouble() * Math.PI * 2;
			double speed = 40 + random.nextDouble() * 100;
			addTwig(twigSet,
				tree.at.getX() + tree.wayX * along - tree.wayY * side,
				tree.at.getY() + tree.wayY * along + tree.wayX * side,
				bare ? 5 + random.nextDouble() * 15 : 10 + random.nextDouble() * shape.reach * 0.5,
				Math.cos(angle) * speed + tree.wayX * 40, Math.sin(angle) * speed + tree.wayY * 40,
				200 + random.nextDouble() * 180);
		}
		if (tree.leaves == null)
		{
			return;
		}
		for (int i = 0; i < LEAVES_WHEN_FELLED; i++)
		{
			double along = shape.height * (0.5 + 0.5 * random.nextDouble());
			double side = (random.nextDouble() * 2 - 1) * shape.reach;
			double angle = random.nextDouble() * Math.PI * 2;
			double speed = 40 + random.nextDouble() * 120;
			addLeaf(tree.leaves,
				tree.at.getX() + tree.wayX * along - tree.wayY * side,
				tree.at.getY() + tree.wayY * along + tree.wayX * side,
				10 + random.nextDouble() * shape.reach * 0.8,
				Math.cos(angle) * speed + tree.wayX * 60, Math.sin(angle) * speed + tree.wayY * 60,
				150 + random.nextDouble() * 250);
		}
	}

	/**
	 * How many leaves other players' hits may have out from any one tree: their budget split evenly between the trees
	 * they're cutting, so one busy tree can't take it all.
	 */
	private int othersShare()
	{
		return Math.max(LEAST_OTHERS_SHARE, MOST_FOR_OTHERS_CHOPS / Math.max(1, othersChops.size()));
	}

	/**
	 * Leaves still in the air that other players' hits knocked from a tree. Resting ones don't count: they'd use the
	 * share up for seconds after landing.
	 */
	private int othersLeavesFrom(GameObject tree)
	{
		int count = 0;
		for (Leaf leaf : leaves)
		{
			count += leaf.source == tree && leaf.falling() ? 1 : 0;
		}
		return count;
	}

	/**
	 * Leaves still in the air.
	 */
	private int fallingLeaves()
	{
		int count = 0;
		for (Leaf leaf : leaves)
		{
			count += leaf.falling() ? 1 : 0;
		}
		return count;
	}

	private Leaf addLeaf(Frames[] models, double x, double y, double height, double vx, double vy, double vh)
	{
		if (leaves.size() >= MOST_LEAVES)
		{
			return null;
		}
		Frames shape = models[random.nextInt(models.length)];
		Leaf leaf = new Leaf(client, shape, x, y, height, vx, vy, vh, random);
		leaves.add(leaf);
		return leaf;
	}

	private void addTwig(Frames[] models, double x, double y, double height, double vx, double vy, double vh)
	{
		if (twigs.size() >= MOST_TWIGS)
		{
			return;
		}
		Frames shape = models[random.nextInt(models.length)];
		twigs.add(new Twig(client, shape, x, y, height, vx, vy, vh, random));
	}

	private void updateEffects()
	{
		WorldView view = client.getTopLevelWorldView();
		if (view.getPlane() != effectsPlane)
		{
			// Leaves and twigs live on the level you're on; going up or down a level, they go rather than follow.
			leaves.forEach(Leaf::remove);
			leaves.clear();
			twigs.forEach(Twig::remove);
			twigs.clear();
			effectsPlane = view.getPlane();
		}
		if (leaves.isEmpty() && twigs.isEmpty() && falling.isEmpty())
		{
			return;
		}
		for (Iterator<FallingTree> it = falling.iterator(); it.hasNext(); )
		{
			FallingTree tree = it.next();
			if (!tree.update())
			{
				tree.remove();
				it.remove();
			}
			else if (tree.justLanded())
			{
				burst(tree);
			}
		}
		for (Iterator<Leaf> it = leaves.iterator(); it.hasNext(); )
		{
			Leaf leaf = it.next();
			if (!leaf.update(client, view, view.getPlane()))
			{
				leaf.remove();
				it.remove();
			}
		}
		for (Iterator<Twig> it = twigs.iterator(); it.hasNext(); )
		{
			Twig twig = it.next();
			if (!twig.update(client, view, view.getPlane()))
			{
				twig.remove();
				it.remove();
			}
		}
	}

	private void clearEffects()
	{
		for (FallSetup setup : setups)
		{
			if (setup.tree != null)
			{
				setup.tree.remove();
			}
		}
		setups.clear();
		othersChops.clear();
		othersFrames.clear();
		leaves.forEach(Leaf::remove);
		leaves.clear();
		twigs.forEach(Twig::remove);
		twigs.clear();
		falling.forEach(FallingTree::remove);
		falling.clear();
	}

	/**
	 * Other players' hits on a tree.
	 */
	private static final class Chop
	{
		// When and from where it was last hit, and the tree it showed as.
		int tick;
		int tree;
		LocalPoint from;
		// Whose hits knock its twigs loose (the closest chopper), and when they last hit.
		Player twigChopper;
		int twigTick;
	}

	@Provides
	FallingTreesConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FallingTreesConfig.class);
	}
}

package com.fallingtrees;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Set;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.Model;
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
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.Text;

@Slf4j
@PluginDescriptor(
	name = "Falling Trees",
	description = "Trees you cut down fall over, and your axe knocks leaves off them",
	tags = {"woodcutting", "tree", "leaves", "animation", "immersion"}
)
public class FallingTreesPlugin extends Plugin
{
	// The animation frame where the axe meets the tree (where the chop sound plays).
	private static final Map<Integer, Integer> HIT_FRAMES = new HashMap<>();
	// A tree only falls if you chopped it this recently (game ticks).
	private static final int CHOPPED_WITHIN = 10;
	// Within this many local units of the tree's middle, plus its canopy reach, counts as chopping it.
	private static final int CHOP_REACH = 256;
	// Leaves out at once: all of them, and the most there can be for chop leaves to still spawn (others' fewer, so
	// yours and felled trees' bursts keep room).
	private static final int MOST_LEAVES = 150;
	private static final int MOST_FOR_CHOPS = 60;
	private static final int MOST_FOR_OTHERS_CHOPS = 30;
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
	}

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private EventBus eventBus;

	@Inject
	private FallingTreesConfig config;

	@Inject
	private TreeModels trees;

	@Inject
	private LeafModels leafModels;

	private final Random random = new Random();
	private final List<Leaf> leaves = new ArrayList<>();
	private final List<FallingTree> falling = new ArrayList<>();
	// Felled trees wait a client tick for their stumps to appear, to be cut at the stump's height.
	private final List<Runnable> pendingFalls = new ArrayList<>();
	// Set when 117 HD answers a ping.
	private boolean hdAnswered;

	// The tree being chopped: its scene object, the id the menu gave, and the tree it shows as now.
	private GameObject target;
	private int targetId;
	private int targetTree;
	// Canopy triangles (see TreeModels.canopyTriangles) by tree id * 4 + turn.
	private final Map<Integer, float[]> canopies = new HashMap<>();
	// Trees other players hit lately: when, the tree it showed as, and where they stood. Only with Everyone's.
	private final Map<GameObject, Chop> othersChops = new HashMap<>();
	// Other players' last animation and frame, to catch their axe hits.
	private final Map<Player, int[]> othersFrames = new HashMap<>();
	private int lastChopTick = Integer.MIN_VALUE / 2;
	private int lastAnimation = -1;
	private int lastFrame = -1;

	@Override
	protected void startUp() throws Exception
	{
		trees.load();
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(() ->
		{
			clearEffects();
			target = null;
			trees.clear();
			leafModels.clear();
			canopies.clear();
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
		if (player != null && HIT_FRAMES.containsKey(player.getAnimation()))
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
		if (chop != null && config.treesFall() && falling.size() + pendingFalls.size() < MOST_OTHERS_FALLING)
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
			Integer hit = HIT_FRAMES.get(animation);
			if (hit != null && frame == hit && (frame != lastFrame || animation != lastAnimation) && target != null)
			{
				chopped(target, targetTree, player);
			}
			lastAnimation = animation;
			lastFrame = frame;
		}
		if (config.whoseTrees() == Whose.EVERYONE && player != null)
		{
			othersChopping(player);
		}
		for (Runnable fall : pendingFalls)
		{
			fall.run();
		}
		pendingFalls.clear();
		updateEffects();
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
			Integer hit = HIT_FRAMES.get(animation);
			if (hit != null && frame == hit && (frame != last[1] || animation != last[0]))
			{
				GameObject tree = facedTree(player);
				if (tree != null)
				{
					int treeId = shownAs(tree.getId());
					int now = client.getTickCount();
					Chop chop = othersChops.computeIfAbsent(tree, t -> new Chop());
					chop.tick = now;
					chop.tree = treeId;
					chop.from = player.getLocalLocation();
					// One chopper's worth of leaves a tree: the closest of those cutting it, or whoever hits once that one has
					// stopped.
					LocalPoint at = tree.getLocalLocation();
					if (chop.leafChopper == null || now - chop.leafTick > CHOPPED_WITHIN
						|| at.distanceTo(player.getLocalLocation()) < at.distanceTo(chop.leafChopper.getLocalLocation()))
					{
						chop.leafChopper = player;
					}
					if (chop.leafChopper == player)
					{
						chop.leafTick = now;
						chopped(tree, treeId, player);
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
		WorldView view = client.getTopLevelWorldView();
		LocalPoint at = player.getLocalLocation();
		// Orientation 0 faces south and turns through west.
		double facing = player.getOrientation() * Math.PI * 2 / 2048;
		for (double turn : new double[]{0, Math.PI / 4, -Math.PI / 4})
		{
			LocalPoint ahead = new LocalPoint(at.getX() - (int) Math.round(Math.sin(facing + turn) * Perspective.LOCAL_TILE_SIZE),
				at.getY() - (int) Math.round(Math.cos(facing + turn) * Perspective.LOCAL_TILE_SIZE), view);
			if (!view.contains(ahead))
			{
				continue;
			}
			Tile tile = view.getScene().getTiles()[view.getPlane()][ahead.getSceneX()][ahead.getSceneY()];
			for (GameObject object : tile == null ? new GameObject[0] : tile.getGameObjects())
			{
				if (object != null && trees.type(shownAs(object.getId())) != null)
				{
					return object;
				}
			}
		}
		return null;
	}

	/**
	 * An axe hit on a tree: knock a few leaves out of its canopy.
	 */
	private void chopped(GameObject tree, int treeId, Player chopper)
	{
		TreeType type = trees.type(treeId);
		TreeShape shape = type == null ? null : trees.shape(treeId, type);
		LocalPoint at = tree.getLocalLocation();
		if (shape == null || shape.leafColour == -1 || at.distanceTo(chopper.getLocalLocation()) > CHOP_REACH + shape.reach)
		{
			return;
		}
		int rotation = tree.getConfig() >> 6 & 3;
		float[] canopy = canopies.computeIfAbsent(treeId * 4 + rotation, key -> trees.canopyTriangles(type, rotation));
		Model[][] models = leafModels.forColour(shape.leafColour, true);
		boolean mine = chopper == client.getLocalPlayer();
		for (int i = 0; i < config.leavesPerChop() && models != null && canopy.length > 0; i++)
		{
			// A random point on a random canopy triangle.
			int t = random.nextInt(canopy.length / 9) * 9;
			double u = random.nextDouble();
			double w = random.nextDouble();
			if (u + w > 1)
			{
				u = 1 - u;
				w = 1 - w;
			}
			double x = canopy[t] + u * (canopy[t + 3] - canopy[t]) + w * (canopy[t + 6] - canopy[t]);
			double y = canopy[t + 1] + u * (canopy[t + 4] - canopy[t + 1]) + w * (canopy[t + 7] - canopy[t + 1]);
			double up = canopy[t + 2] + u * (canopy[t + 5] - canopy[t + 2]) + w * (canopy[t + 8] - canopy[t + 2]);
			// Outwards from the trunk.
			double angle = Math.hypot(x, y) < 1 ? random.nextDouble() * Math.PI * 2 : Math.atan2(y, x);
			double speed = 20 + random.nextDouble() * 40;
			double vx = Math.cos(angle) * speed;
			double vy = Math.sin(angle) * speed;
			double vh = 20 + random.nextDouble() * 40;
			if (leaves.size() < (mine ? MOST_FOR_CHOPS : MOST_FOR_OTHERS_CHOPS))
			{
				addLeaf(models, at.getX() + x, at.getY() + y, up, vx, vy, vh);
			}
		}
	}

	/**
	 * The tree you were chopping is gone: tip a copy of it over, away from you.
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
	 * A tree is gone: tip a copy of it over, away from where its chopper stood.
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
		Model[][] leafSet = shape.leafColour == -1 ? null : leafModels.forColour(shape.leafColour, false);
		double towardsX = wayX;
		double towardsY = wayY;
		pendingFalls.add(() ->
		{
			GameObject stumpObject = stumpObject(at, plane);
			ModelData stump = stumpObject == null ? null : trees.build(stumpType(stumpObject), stumpObject.getConfig() >> 6 & 3);
			ModelData cap = stump == null ? null : trees.capFrom(stump);
			if (cap != null && HD_SNAPPED_STUMPS.contains(stumpObject.getId()) && hdRunning())
			{
				snapLikeHd(cap, stumpObject, at, plane);
			}
			float cut = cap != null ? TreeModels.top(cap) : stump == null ? 0 : TreeModels.top(stump);
			TreeModels.cutBelow(model, cut);
			if (cap != null)
			{
				// The cap takes the trunk's shape, then the trunk's edge closes onto it.
				TreeModels.fitCapToCut(cap, model, cut);
				TreeModels.snapCutToRim(model, cap, cut);
			}
			ModelData full = trees.withCanopyBackFaces(model);
			// A leafy canopy goes when it lands, as its leaves burst out; bare branches stay.
			ModelData landed = leafSet == null ? full : trees.withoutCanopy(full);
			if (cap != null)
			{
				// Closes the cut end with the stump's own top. Added after the canopy work, which treats textured faces as
				// leaves and the top can be textured.
				// Tucked a unit into the trunk's end, so merging doesn't join its corners to the trunk's.
				TreeModels.raise(cap, 1);
				full = client.mergeModels(full, cap);
				landed = client.mergeModels(landed, cap);
			}
			FallingTree fallen = new FallingTree(client, full, landed, type, at, plane, towardsX, towardsY, cut, shape,
				leafSet);
			drawAsObject(fallen.models(), fallen.upright(), treeId);
			falling.add(fallen);
		});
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
		for (GameObject object : tile == null ? new GameObject[0] : tile.getGameObjects())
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

	/**
	 * Whether 117 HD with the plugin API is running: it answers a ping straight away.
	 */
	private boolean hdRunning()
	{
		hdAnswered = false;
		eventBus.post(new PluginMessage("117hd:v1.0:fallingtrees", "command:ping:running", Map.of()));
		return hdAnswered;
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		if (message.getNamespace().equals("117hd:v1.0:117hd:fallingtrees") && message.getName().equals("result:ping:running"))
		{
			hdAnswered = true;
		}
	}

	/**
	 * Asks 117 HD to draw these models with the tree's own materials, textured as the upright pose is so the bark
	 * stays put while it falls. Nothing happens without 117 HD.
	 */
	private void drawAsObject(Model[] models, Model upright, int objectId)
	{
		eventBus.post(new PluginMessage("117hd:v1.0:fallingtrees", "command:setObjectId",
			Map.of("models", models, "uvModel", upright, "objectId", objectId)));
	}

	/**
	 * Takes a fallen tree out of the scene, and its models out of 117 HD, which otherwise looks every dynamic model up
	 * until they're collected.
	 */
	private void remove(FallingTree tree)
	{
		tree.remove();
		eventBus.post(new PluginMessage("117hd:v1.0:fallingtrees", "command:setObjectId",
			Map.of("models", tree.models(), "objectId", -1)));
	}

	/**
	 * A fallen tree's canopy hits the ground: leaves fly out of it.
	 */
	private void burst(FallingTree tree)
	{
		if (tree.leaves == null)
		{
			return;
		}
		TreeShape shape = tree.shape;
		for (int i = 0; i < config.leavesWhenFelled(); i++)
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

	private void addLeaf(Model[][] models, double x, double y, double height, double vx, double vy, double vh)
	{
		if (leaves.size() >= MOST_LEAVES)
		{
			return;
		}
		Model[] shape = models[random.nextInt(models.length)];
		leaves.add(new Leaf(client, shape, x, y, height, vx, vy, vh, random));
	}

	private void updateEffects()
	{
		if (leaves.isEmpty() && falling.isEmpty())
		{
			return;
		}
		WorldView view = client.getTopLevelWorldView();
		for (Iterator<FallingTree> it = falling.iterator(); it.hasNext(); )
		{
			FallingTree tree = it.next();
			if (!tree.update())
			{
				remove(tree);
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
	}

	private void clearEffects()
	{
		pendingFalls.clear();
		othersChops.clear();
		othersFrames.clear();
		leaves.forEach(Leaf::remove);
		leaves.clear();
		falling.forEach(this::remove);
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
		// Whose hits knock its leaves loose, and when they last did.
		Player leafChopper;
		int leafTick;
	}

	@Provides
	FallingTreesConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FallingTreesConfig.class);
	}
}

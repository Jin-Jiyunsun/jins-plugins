package com.makeoverapprentice;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.ColorTextureOverride;
import net.runelite.api.GameState;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.NpcOverrides;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.api.kit.KitType;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Hides the player's own head and draws an NPC's in its place, or a copy of their own, moved each frame the way the
 * hidden head moves.
 */
@PluginDescriptor(
	name = "Makeover Apprentice",
	description = "Wear NPC hairstyles, beards, glasses, earrings and pipes that only you can see",
	tags = {"hair", "hairstyle", "head", "beard", "glasses", "earring", "pipe", "elf", "cosmetic", "transmog", "npc", "fashion", "outline"}
)
public class MakeoverApprenticePlugin extends Plugin
{
	// How far below its modelled height the standing pose puts the player's head, in model units.
	private static final int HEAD_DROP = 2;

	// The game's skin tones, in the order of the player's skin colour setting.
	private static final short[] SKIN_TONES = {
		4550, 4537, 5681, 5673, 5790, 6806, 8076, 4574, 17050, 0, 127, -31821, -17991, 918
	};
	// The index of skin in the player's colour settings.
	private static final int SKIN_SLOT = 4;

	// The game's hair colours, main colour and shade, in the order of the player's hair colour setting.
	private static final short[] HAIR_TONES = {
		6798, 107, 10283, 16, 4797, 7744, 5799, 4634, -31839, 22433, 2983, -11343, 8, 5281, 10438, 3650,
		-27322, -21845, 200, 571, 908, 21830, 28946, -15701, -14010, -22122, 937, 8130, -13422, 30385
	};
	private static final short[] HAIR_SHADES = {
		6554, 115, 10304, 28, 5702, 7756, 5681, 4510, -31835, 22437, 2859, -11339, 16, 5157, 10446, 3658,
		-27314, -21965, 472, 580, 784, 21966, 28950, -15697, -14002, -22116, 945, 8144, -13414, 30389
	};
	// The index of hair in the player's colour settings.
	private static final int HAIR_SLOT = 0;
	// How the second hair shade differs from a custom main colour.
	private static final int SHADE_SATURATION = -1;
	private static final int SHADE_LUMINANCE = 10;

	// How long the last hat stays on while another is loading, in client cycles of 20 ms, and how many frames the
	// player's own hair gets to load.
	private static final int HAT_LOADING = 50;

	// The bottom of the player's neck in the standing pose, by body type.
	private static final int NECK_BOTTOM_A = -162;
	private static final int NECK_BOTTOM_B = -159;
	// How far above that the head's skin starts being hidden.
	private static final int NECK_CUT = 10;
	// Neck faces all reach down to within this of the bottom of the skin. The chin's underside doesn't.
	private static final float NECK_END = 4.5f;
	// How far above the bottom of the neck its highest faces start, which a scarf covers.
	private static final int SCARF_TOP = 14;
	// The third colour of faces with one shade all over.
	private static final int FLAT = -1;
	// Where the back of the jaw is: its lowest and highest points above the bottom of the neck, and how far to the
	// front (less is further).
	private static final float JAW_BOTTOM = 7;
	private static final float JAW_TOP = 15.5f;
	private static final float JAW_FRONT = -12;
	// The most faces of the player's own head to keep, more than the neck has.
	private static final int KEPT = 12;
	// How far behind the player's neck its copy is.
	private static final double NECK_BEHIND = 0.5;
	// The least size of a chin's underside. Heads with less keep the player's own there.
	private static final int CHIN_SIZE = 20;
	// How far apart points of the head and the player's neck can be where the two meet.
	private static final float NECK_JOIN = 2;
	// The most two points can be apart without a visible slit.
	private static final float NECK_GAP = 0.5f;
	// How far above the bottom of the player's neck, and how far from its corners, the bottom corners of a head's own
	// neck can be.
	private static final float STUB_BOTTOM = 2;
	private static final float STUB_JOIN = 3;

	// How long the player can be missing from the scene before they count as hidden, in client cycles of 20 ms, and the
	// same right after loading.
	private static final int GONE = 5;
	private static final int GONE_LOADING = 150;

	// Interfaces that show the player's own model.
	private static final int[] PLAYER_MODELS = {
		InterfaceID.Equipment.CONTENTS_MODEL2,
		InterfaceID.Bankmain.WORNITEMS_CONTAINER_MODEL0,
		InterfaceID.Makeover.PLAYER_MODEL,
		InterfaceID.PlayerDesign.PLAYER,
		InterfaceID.LeagueSummary.PLAYER_MODEL_GRAPHIC,
		InterfaceID.HcSummary.PLAYER_MODEL_GRAPHIC
	};

	// The plugin that clears tiles in the player's shape, and its setting for that. See HeadCutout.
	private static final String TILE_PLUGIN = "Improved Tile Indicators";
	private static final String TILE_GROUP = "improvedtileindicators";
	private static final String TILES_BELOW_PLAYER = "currentTileBelowPlayer";
	private static final String MAIN_SAVED = "[Makeover Apprentice] Your current look has been saved as your main look. "
		+ "You can change it in the Looks tab of the sidebar panel.";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private MakeoverApprenticeConfig config;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private DrawManager drawManager;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ColourSettings colours;

	@Inject
	private GearLooks gearLooks;

	@Inject
	private SavedLooks savedLooks;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Sidebar sidebar;

	@Inject
	private HeadBuilder headBuilder;

	@Inject
	private DialogueHead dialogueHead;

	@Inject
	private ViewerHead viewerHead;

	@Inject
	private PlayerBody body;

	@Inject
	private WornOutline wornOutline;

	@Inject
	private HeadCutout headCutout;

	@Inject
	private FaceWear faceWear;

	@Inject
	private FaceWear beardWear;
	// The player's copy by another plugin, which all of it follows if there's one.
	private final PlayerCopy playerCopy = new PlayerCopy();

	// Whether the head is shown this frame, so the draw hook can move it.
	private boolean tracking;
	private final RenderCallback drawCallback = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			Player player = client.getLocalPlayer();
			if (!ui && renderable == player && !asking)
			{
				added = true;
				if (tracking)
				{
					headObject.place(player);
				}
				faceWear.place(player);
				beardWear.place(player);
			}
			return true;
		}
	};
	// Only registered while that plugin is on.
	private final RenderCallback copyCallback = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			Model copy = ui ? null : playerCopy.add(renderable);
			if (copy != null)
			{
				followCopy(copy);
			}
			return true;
		}

		@Override
		public boolean drawObject(Scene scene, TileObject object)
		{
			playerCopy.draw(object);
			return true;
		}
	};

	// The look the head was last built for, or null if the game's own shows.
	private Look built;
	// Whether it uses its own neck because the player's has a gap.
	private boolean gap;
	// The skin faces of the player's own head, how many frames those have gone by colour while models load (0 once
	// known), and the neck's faces.
	private BitSet ownSkin = new BitSet();
	private int skinTries;
	private List<Integer> ownNeck = new ArrayList<>();
	// Points of the head's neck, each with the player's neck point it follows, and the head point it's joined to
	// instead or -1.
	private final List<int[]> neckPairs = new ArrayList<>();
	// The offset of each from the point it follows, for a neck used in place of the player's.
	private final List<float[]> neckOffsets = new ArrayList<>();
	// The faces of the player's own neck that are drawn with the head instead.
	private final List<Integer> neckFaces = new ArrayList<>();
	// The points of the neck's copy, if the player's own still shows in front of it.
	private int[] neckCopy = new int[0];
	// Player face corners with changed light: the face, the corner, the shade, and for smooth faces the point and its
	// normal.
	private final List<int[]> relit = new ArrayList<>();
	// Faces of the player's own head that stay, and the points they're moved to. See findKept.
	private final List<Integer> keptFaces = new ArrayList<>();
	private int[] keptPoints;
	// The standing positions of those points while the same head is worn, or null if not found yet.
	private float[][] keptPlace;
	// The unlit colour of each of the head's faces.
	private short[] headUnlit;
	// The head's lit colours before its neck is joined to the body.
	private int[][] headBase;
	private boolean neckJoined;
	// Which of the head's faces are skin.
	private boolean[] headSkin;
	private int headExtras;
	// A hat that's still loading, and since when.
	private Hat loadingHat;
	private int loadingSince;
	// The hat on a chosen head.
	private HatInFront hatInFront;
	// The hat's layers on the player's own hair.
	private HatLayers hatLayers;
	// The worn head, moved every frame, and its rest positions.
	private PlayerObject headObject;
	private Model headModel;
	private float[][] headRest;
	// The camera position the hat and neck are placed for this frame, or null, and all points before that.
	private double[] facedCamera;
	private float[][] unfaced;
	// A point of the head that no shown face uses, or -1. See measure.
	private int sparePoint = -1;
	// The head's own transparency, and the fade last copied from the player.
	private byte[] headAlpha;
	private int headFade;

	// The model of the player that the head follows.
	private PlayerBody.Found followed;
	// The graphics plugin that drew the last frame, or null.
	private DrawCallbacks renderer;
	// The tint on the head, packed into one int, and its colours without it.
	private int headTint;
	private int[][] headShades;
	// Whether the player was put in the scene in the last frame, whether they have been since the last loading, when
	// they last were, and whether they count as hidden.
	private boolean added;
	private boolean everAdded;
	private int lastAdded;
	private boolean gone;
	// Whether another plugin hides the player, and whether the plugins are being asked now.
	private boolean hiddenByPlugin;
	private boolean asking;
	// Whether an NPC is a copy of the player.
	private boolean copied;
	// The choices everything has been preloaded for, see preload.
	private List<Object> preloaded;

	// Whether the last scene was drawn.
	private boolean sceneDrawn;
	// Whether an interface with the player's model covers it.
	private boolean sceneCovered;
	private final Overlay afterScene = new AfterScene(this::endScene, Overlay.PRIORITY_DEFAULT);
	private final Overlay outline = new AfterScene(() -> wornOutline.draw(), Overlay.PRIORITY_HIGH);
	// Shows the player's own head again for interfaces and other plugins, after all overlays that go by what's hidden.
	private final Overlay afterOverlays = new AfterScene(this::endOverlays, Overlay.PRIORITY_HIGHEST + 1);
	// The same for frames without a scene, when overlays don't run.
	private final Runnable afterFrame = this::endFrame;
	// Whether Improved Tile Indicators keeps tiles below the player, so they should be below the worn head too.
	private boolean tilesBelow;
	private final Overlay beforeTiles = new AfterScene(this::flattenHead, HeadCutout.BEFORE_TILES);
	private final Overlay afterTiles = new AfterScene(() -> headCutout.clear(headToClear()), HeadCutout.AFTER_TILES);
	// The headgear's replaced colours, and the equipment id they're for.
	private ColorTextureOverride headgearColours;
	private int colouredHeadgear;

	@Override
	protected void startUp()
	{
		renderCallbackManager.register(drawCallback);
		clientThread.invoke(() -> expectCopy(isActive(PlayerCopy.PLUGIN)));
		overlays().forEach(overlayManager::add);
		drawManager.registerEveryFrameListener(afterFrame);
		colours.load();
		gearLooks.changeLooks();
		gearLooks.changeWorn();
		SwingUtilities.invokeLater(savedLooks::keepMain);
		sidebar.start();
	}

	@Override
	protected void shutDown()
	{
		renderCallbackManager.unregister(drawCallback);
		overlays().forEach(overlayManager::remove);
		drawManager.unregisterEveryFrameListener(afterFrame);
		sidebar.stop();
		clientThread.invoke(() ->
		{
			expectCopy(false);
			dialogueHead.show(null);
			viewerHead.forget();
			clear();
			faceWear.forget();
			beardWear.forget();
			sidebar.forget();
			headBuilder.forget();
		});
	}

	private Stream<Overlay> overlays()
	{
		return Stream.of(dialogueHead, viewerHead, beforeTiles, afterTiles, afterScene, outline, afterOverlays);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// The game drops the drawn head when a scene loads, so it's added again. Hopping and logging out start over.
		GameState state = event.getGameState();
		added = false;
		everAdded = false;
		lastAdded = client.getGameCycle();
		gone = false;
		gearLooks.changeWorn();
		if (state == GameState.LOADING || state == GameState.LOGGED_IN)
		{
			hideObject();
			hideOnFace();
		}
		else if (state == GameState.HOPPING || state == GameState.LOGIN_SCREEN)
		{
			clear();
			hideOnFace();
			if (state == GameState.LOGIN_SCREEN)
			{
				sidebar.logOut();
			}
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (event.getGroupId() == InterfaceID.CHAT_RIGHT)
		{
			dialogueHead.restart();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		copied = hasCopy(client.getTopLevelWorldView());
		// That setting is on by default.
		tilesBelow = isActive(TILE_PLUGIN)
			&& !"false".equals(configManager.getConfiguration(TILE_GROUP, TILES_BELOW_PLAYER));
		if (savedLooks.shouldTell())
		{
			chatMessageManager.queue(QueuedMessage.builder()
				.type(ChatMessageType.CONSOLE)
				.runeLiteFormattedMessage(new ChatMessageBuilder().append(ChatColorType.HIGHLIGHT).append(MAIN_SAVED).build())
				.build());
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (MakeoverApprenticeConfig.GROUP.equals(event.getGroup()))
		{
			colours.load();
			if (SavedLooks.KEY.equals(event.getKey()))
			{
				gearLooks.changeLooks();
			}
			sidebar.update();
		}
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged event)
	{
		colours.load();
		gearLooks.changeLooks();
		SwingUtilities.invokeLater(savedLooks::keepMain);
		sidebar.update();
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.WORN)
		{
			gearLooks.changeWorn();
		}
	}

	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		if (PlayerCopy.PLUGIN.equals(event.getPlugin().getName()))
		{
			clientThread.invoke(() -> expectCopy(event.isLoaded()));
		}
	}

	/** Looks for a copy of the player from now on, or stops doing so. */
	private void expectCopy(boolean expected)
	{
		renderCallbackManager.unregister(copyCallback);
		if (expected)
		{
			renderCallbackManager.register(copyCallback);
		}
		playerCopy.expect(expected);
	}

	private boolean isActive(String name)
	{
		return pluginManager.getPlugins().stream().anyMatch(plugin -> name.equals(plugin.getName()) && pluginManager.isPluginActive(plugin));
	}

	/** Whether a world, or a boat in it, has an NPC that uses the player's own model. */
	private static boolean hasCopy(@Nullable WorldView view)
	{
		if (view == null)
		{
			return false;
		}
		for (NPC npc : view.npcs())
		{
			NpcOverrides overrides = npc == null ? null : npc.getModelOverrides();
			if (overrides != null && overrides.useLocalPlayer())
			{
				return true;
			}
		}
		for (WorldView boat : view.worldViews())
		{
			if (hasCopy(boat))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Keeps track of whether the game puts the player in the scene, as the server can hide them.
	 *
	 * @param drawn whether the last scene was drawn
	 */
	private void lookForPlayer(boolean drawn)
	{
		int now = client.getGameCycle();
		hiddenByPlugin = isHiddenByPlugin();
		if (added || hiddenByPlugin || !drawn && !gone)
		{
			lastAdded = now;
		}
		everAdded |= added;
		added = false;
		gone = now - lastAdded > (everAdded ? GONE : GONE_LOADING);
	}

	/** Whether another plugin hides the player. drawCallback misses this for plugins that start after this one. */
	private boolean isHiddenByPlugin()
	{
		Player player = client.getLocalPlayer();
		asking = true;
		boolean shown = player == null || renderCallbackManager.addEntity(player, false);
		asking = false;
		return !shown;
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		playerCopy.start();
		PlayerComposition composition = PlayerBody.composition(client);
		if (composition != null)
		{
			gearLooks.update(composition);
		}
		wearHead();
		addToFace();
		dialogueHead.show(transformed() ? null : built == null || isBare(built) ? ownFace() : built);
		sidebar.beforeRender(this::previewLook, this::savedLook);
	}

	/**
	 * Adds what fits on the face in headgear that hides the hair: the nose's underside, glasses, a pipe and a beard.
	 * Only with a graphics plugin, as they'd be painted over the headgear without one.
	 */
	private void addToFace()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = PlayerBody.composition(client);
		if (composition == null || gone || hiddenByPlugin || !client.isGpu() || !PlayerBody.hidesHair(composition) || PlayerBody.isInvisible(composition)
			|| PlayerBody.isLeftAlone(composition) || composition.getTransformedNpcId() != -1)
		{
			hideOnFace();
			return;
		}
		MakeoverApprenticeConfig config = shownConfig();
		ColourSettings colours = shownColours();
		int headgear = PlayerBody.headgear(composition);
		boolean bodyB = composition.getGender() == 1;
		int ownBeard = PlayerBody.worn(composition, KitType.JAW);
		boolean open = ownBeard != 0;
		// Others would show the player's model without its jaw.
		boolean keepsBeard = copied || sceneCovered;
		Beard beard = open && !keepsBeard ? headBuilder.beardWith(headgear, bodyB, config.beardBodyTypeA()) : Beard.OWN;
		if (open || headBuilder.isOnlyForGlasses(headgear, bodyB))
		{
			Glasses glasses = glassesWithHelm();
			int glassesColour = colours.get(ColourSetting.GLASSES);
			Pipe pipe = config.pipe();
			int pipeColour = colours.get(ColourSetting.PIPE);
			faceWear.show(player, playerCopy, Arrays.asList(headgear, bodyB, glasses, glassesColour, pipe, pipeColour, beard, ownBeard),
				() -> headBuilder.faceExtras(headgear, bodyB, glasses, glassesColour, pipe, pipeColour, beard, ownBeard));
		}
		else
		{
			faceWear.hide();
		}
		if (keepsBeard)
		{
			beardWear.hide();
			return;
		}
		int skin = playerSkin(composition);
		int hair = wantedHair(composition, config, colours);
		int ownHair = hairColours(composition, HairColour.OWN, colours);
		boolean elfEars = config.ears() == Ears.ELVEN && headBuilder.hasBareEars(headgear, bodyB);
		int eyes = colours.getBothEyes(true);
		beardWear.show(player, playerCopy, Arrays.asList(headgear, bodyB, beard, ownBeard, skin, hair, ownHair, elfEars, eyes),
			() -> headBuilder.beardOnFace(headgear, bodyB, beard, ownBeard, skin, hair, ownHair, elfEars, eyes));
	}

	/** The glasses to wear with headgear that hides the hair. */
	private Glasses glassesWithHelm()
	{
		return config.glassesWithHelms() ? shownConfig().glasses() : Glasses.NONE;
	}

	/** What the look goes by: the settings, or a saved look that's set for the worn gear. */
	private MakeoverApprenticeConfig shownConfig()
	{
		SavedLook look = gearLooks.getLook();
		return look == null ? config : look;
	}

	private ColourSettings shownColours()
	{
		return gearLooks.getLook() == null ? colours : gearLooks.getColours();
	}

	private void hideOnFace()
	{
		faceWear.hide();
		beardWear.hide();
	}

	/** Whether a look is the player's own head with nothing added. */
	private static boolean isBare(Look look)
	{
		return look.getHead() instanceof OwnHead && look.getHair() == ((OwnHead) look.getHead()).getHair()
			&& look.getBeard() == Beard.OWN && look.getFacePaint() == -1 && look.getScarf() == -1
			&& look.getGlasses() == Glasses.NONE && look.getEarring() == Earring.NONE && look.getPipe() == Pipe.NONE && !look.isElfEars() && !look.hasCatEars();
	}

	/** Whether the player is transformed into an NPC. */
	private boolean transformed()
	{
		PlayerComposition composition = PlayerBody.composition(client);
		return composition != null && composition.getTransformedNpcId() != -1;
	}

	/** Puts headgear back that was taken off. */
	private void endScene()
	{
		sceneDrawn = true;
		body.putGearBack();
		if (headObject != null)
		{
			headObject.settle();
		}
		faceWear.settle();
		beardWear.settle();
		if (!playerCopy.isExpected())
		{
			beardWear.showJaw();
		}
	}

	/** Shows the player's own head again, or gets the worn one ready if an interface shows it. */
	private void endOverlays()
	{
		if (!showInViewer())
		{
			showOwn();
		}
	}

	/**
	 * Puts the worn head, or what's worn on the face, in the player's pose for the equipment stats or the bank, without
	 * the changes made for the camera or a copy of the player. What's hidden stays so until the end of the frame then.
	 */
	private boolean showInViewer()
	{
		Player player = client.getLocalPlayer();
		Model model = player != null && viewerHead.isOpen() ? player.getModel() : null;
		if (model == null)
		{
			return false;
		}
		if (tracking && followed.isOf(model) && followed.isHidden())
		{
			moveHead(model);
			viewerHead.show(List.of(camera -> headModel));
			return true;
		}
		List<Function<double[], Model>> onFace = new ArrayList<>();
		for (FaceWear wear : new FaceWear[]{beardWear, faceWear})
		{
			if (!tracking && wear.wearInViewer(model))
			{
				onFace.add(wear::seenFrom);
			}
		}
		viewerHead.show(onFace);
		return !onFace.isEmpty();
	}

	/** Shows the player's own head and jaw again. */
	private void showOwn()
	{
		body.showHead();
		beardWear.showJaw();
	}

	/** Shows the player as they really are until the next frame. */
	private void endFrame()
	{
		viewerHead.endFrame();
		body.putGearBack();
		showOwn();
	}

	/** Keeps tiles from being cleared in the shape of the player's own hidden head. */
	private void flattenHead()
	{
		if (tilesBelow && tracking && followed != null)
		{
			followed.flatten();
		}
	}

	private void unflattenHead()
	{
		if (followed != null)
		{
			followed.unflatten();
		}
	}

	/** Puts the hidden head's shape back, and gives the worn head if tiles should be below it, or null. */
	@Nullable
	private PlayerObject headToClear()
	{
		unflattenHead();
		return tilesBelow && tracking ? headObject : null;
	}

	/** Whether an interface shows the player's own model. */
	private boolean isInInterface()
	{
		for (int component : PLAYER_MODELS)
		{
			Widget widget = client.getWidget(component);
			if (widget != null && !widget.isHidden())
			{
				return true;
			}
		}
		return false;
	}

	/** Shows the chosen head on the player for this frame, or a copy of their own. */
	private void wearHead()
	{
		boolean drawn = sceneDrawn;
		sceneDrawn = false;
		sceneCovered = !drawn && isInInterface();
		lookForPlayer(drawn);
		tracking = false;
		// In case the last scene wasn't drawn, or an overlay broke off halfway.
		body.putGearBack();
		unflattenHead();
		wornOutline.start(!gone && !hiddenByPlugin);

		Player player = client.getLocalPlayer();
		PlayerComposition composition = PlayerBody.composition(client);
		if (composition == null)
		{
			clear();
			preload();
			return;
		}
		rememberColours(composition);
		// A copy of the player shares their model, so it would have no head.
		Look look = gone || copied ? null : wantedLook(composition, shownConfig(), shownColours());
		if (look == null || renderer != client.getDrawCallbacks()
			|| built != null && built.getHead().isBodyTypeB() != look.getHead().isBodyTypeB())
		{
			// Starts over on another body type or graphics plugin, as 117 HD needs models lit while it's on.
			clear();
		}
		if (renderer != client.getDrawCallbacks())
		{
			faceWear.forget();
			beardWear.forget();
		}
		renderer = client.getDrawCallbacks();
		// The last head stays on while another is loading.
		if (look == null || !look.equals(built) && !build(look) && built == null)
		{
			return;
		}

		if (hiddenByPlugin)
		{
			// Only taken out of the scene, so nothing has to be made again.
			body.showHead();
			hideObject();
			return;
		}
		if (sceneCovered)
		{
			// The scene is covered, so there's nothing to hide.
			body.showHead();
			return;
		}
		PlayerBody.Found found = body.dress(player, composition);
		if (found == null || player.getWorldView() == null || player.getLocalLocation() == null)
		{
			hideObject();
			return;
		}
		Model model = body.getModel();
		if (found != followed || skinTries > 0 && skinTries < HAT_LOADING)
		{
			skinTries = found == followed ? skinTries : 0;
			followed = found;
			// The neck is copied with the game's own light.
			found.start();
			findSkin(model, composition);
			gap = hasGap(model);
			findKept(model);
			hideOwnHead(model, composition);
			attachNeck(model);
			neckJoined = false;
		}
		else if (!found.isHidden())
		{
			found.hideAgain();
		}
		found.follow(model);
		joinNeck(model);
		found.relight(model, relit);
		for (int i = 0; i < keptFaces.size(); i++)
		{
			// Every other face is turned the other way.
			found.turn(keptFaces.get(i), keptPoints[0], keptPoints[1 + i % 2], keptPoints[2 - i % 2]);
		}
		track(player, model);
		wornOutline.follow(model, headObject);
		tracking = true;
	}

	/** The look the player should have: a chosen head or a copy of their own, or null for the game's. */
	@Nullable
	private Look wantedLook(PlayerComposition composition, MakeoverApprenticeConfig config, ColourSettings colours)
	{
		Head head = chosenHead(composition, config);
		if (PlayerBody.hidesHair(composition) || PlayerBody.isLeftAlone(composition) || PlayerBody.isInvisible(composition))
		{
			// Headgear that hides the hair, and players without a body, stay as the game shows them.
			return null;
		}
		if (head.isNone() && !hasOwnHair(composition))
		{
			return null;
		}
		head = copied(head, ownHead(composition));
		Hat hat = hat(composition);
		if (hat == null && loadingHat != null && client.getGameCycle() - loadingSince >= HAT_LOADING)
		{
			// The headgear's models can't be read.
			return null;
		}
		return look(composition, head, hat, PlayerBody.headgear(composition) != 0, config, colours);
	}

	/**
	 * The look for the panel's picture, by the settings: what's worn, or the chosen hairstyle without the headgear that
	 * hides it. Null if there's none.
	 */
	@Nullable
	private Look previewLook()
	{
		PlayerComposition composition = PlayerBody.composition(client);
		if (composition == null)
		{
			return built;
		}
		Look worn = gearLooks.getLook() == null || built == null ? built : wantedLook(composition, config, colours);
		Head head = chosenHead(composition, config);
		return worn != null || head.isNone() ? worn : look(composition, copied(head, ownHead(composition).bare()), null, false, config, colours);
	}

	/** A saved look as it would be on the player without headgear, or null if it can't be shown right now. */
	@Nullable
	private Look savedLook(SavedLook saved)
	{
		PlayerComposition composition = PlayerBody.composition(client);
		if (composition == null || composition.getGender() == 1 != saved.bodyB())
		{
			return null;
		}
		Head head = saved.bodyB() ? saved.headBodyTypeB() : saved.headBodyTypeA();
		if (head.isNone() && !hasOwnHair(composition))
		{
			return null;
		}
		return look(composition, copied(head, ownHead(composition).bare()), null, false, saved, ColourSettings.of(saved));
	}

	/** A chosen head, as a copy of the player's own if it's that one or a vanilla hairstyle. */
	private static Head copied(Head head, OwnHead own)
	{
		return head.isNone() ? own : head.isVanilla() ? own.with(head) : head;
	}

	/** Whether the player's own hair and its colours are known. A transmogged helmet can leave the hair slot empty. */
	private static boolean hasOwnHair(PlayerComposition composition)
	{
		return composition.getTransformedNpcId() == -1 && PlayerBody.worn(composition, KitType.HAIR) != 0
			&& playerSkin(composition) != -1 && playerHair(composition) != -1;
	}

	/** A head with everything in the settings, or in a saved look. */
	private Look look(PlayerComposition composition, Head head, @Nullable Hat hat, boolean headgear,
		MakeoverApprenticeConfig config, ColourSettings colours)
	{
		boolean own = head instanceof OwnHead;
		// Without the highlights, which replace the shade.
		Hat catEars = config.ears() == Ears.CAT ? Hat.catEars(hairColours(composition, config.hairColour(), colours)) : null;
		int ownBeard = PlayerBody.worn(composition, KitType.JAW);
		ownBeard = headBuilder.beardFaces(ownBeard, composition.getGender() == 1) == 0 ? 0 : ownBeard;
		// Masks hide the beard.
		boolean covered = ownBeard == 0 && headgear;
		Beard beard = covered || composition.getGender() == 1 ? Beard.OWN : config.beardBodyTypeA();
		// A chosen head always has the player's skin colour if it's known.
		return new Look(head, playerSkin(composition), wantedHair(composition, config, colours),
			beard, beard == Beard.OWN ? ownBeard : 0,
			hat == null ? config.glasses() : headBuilder.glassesWith(hat, composition.getGender() == 1, config.glasses()),
			colours.get(ColourSetting.GLASSES),
			config.earring(), config.earringSide(), colours.get(ColourSetting.EARRING),
			config.pipe(), colours.get(ColourSetting.PIPE),
			colours.getBothEyes(false), colours.getBothEyes(true), config.ears() == Ears.ELVEN,
			config.facePaint() ? colours.get(ColourSetting.FACE_PAINT) : -1,
			config.scarf() ? colours.get(ColourSetting.SCARF) : -1,
			!own && config.recolourBands() ? colours.get(ColourSetting.BANDS) : -1,
			!own && config.recolourDecorations() ? colours.get(ColourSetting.DECORATIONS) : -1,
			!own && config.highlights() ? colours.get(ColourSetting.HIGHLIGHTS) : -1, hat, catEars);
	}

	/**
	 * The player's own head for dialogue with only its eye colour changed, and with glasses, a pipe and a beard where
	 * headgear that hides the hair has room for them. Null if there's nothing to change.
	 */
	@Nullable
	private Look ownFace()
	{
		PlayerComposition composition = PlayerBody.composition(client);
		MakeoverApprenticeConfig config = shownConfig();
		ColourSettings colours = shownColours();
		int eyes = colours.getBothEyes(false);
		if (composition == null || !chosenHead(composition, config).isNone() && !PlayerBody.hidesHair(composition)
			|| PlayerBody.isLeftAlone(composition))
		{
			return null;
		}
		boolean open = PlayerBody.hidesHair(composition) && PlayerBody.worn(composition, KitType.JAW) != 0;
		int headgear = PlayerBody.headgear(composition);
		boolean bodyB = composition.getGender() == 1;
		Glasses glasses = open || PlayerBody.hidesHair(composition) && headBuilder.isOnlyForGlasses(headgear, bodyB)
			? headBuilder.glassesOnFace(headgear, bodyB, glassesWithHelm()) : Glasses.NONE;
		Pipe pipe = open ? headBuilder.pipeOnFace(headgear, bodyB, config.pipe()) : Pipe.NONE;
		Beard beard = open ? headBuilder.beardWith(headgear, bodyB, config.beardBodyTypeA()) : Beard.OWN;
		int ownHair = hairColours(composition, HairColour.OWN, colours);
		int hair = PlayerBody.hidesHair(composition) ? wantedHair(composition, config, colours) : ownHair;
		if (hair != ownHair && !headBuilder.showsHair(headgear, bodyB, beard, PlayerBody.worn(composition, KitType.JAW)))
		{
			hair = ownHair;
		}
		boolean elfEars = config.ears() == Ears.ELVEN && PlayerBody.hidesHair(composition) && headBuilder.hasBareEars(headgear, bodyB);
		if (eyes == HeadBuilder.PLAIN_EYES && glasses == Glasses.NONE && pipe == Pipe.NONE && beard == Beard.OWN && hair == ownHair && !elfEars)
		{
			return null;
		}
		return new Look(ownHead(composition), playerSkin(composition), hair, beard, 0, glasses,
			colours.get(ColourSetting.GLASSES), Earring.NONE, EarringSide.BOTH, 0, pipe, colours.get(ColourSetting.PIPE), eyes, HeadBuilder.BLACK_EYES, elfEars, -1, -1, -1, -1, -1, null, null);
	}

	private static Head chosenHead(PlayerComposition composition, MakeoverApprenticeConfig config)
	{
		return composition.getGender() == 0 ? config.headBodyTypeA() : config.headBodyTypeB();
	}

	/** The player's headgear, or null. The last one stays on for a moment while another is loading. */
	@Nullable
	private Hat hat(PlayerComposition composition)
	{
		int worn = PlayerBody.headgear(composition);
		if (worn == 0)
		{
			loadingHat = null;
			return null;
		}
		Hat hat = new Hat(worn, colours(composition, KitType.HEAD));
		Hat last = built == null ? null : built.getHat();
		if (hat.equals(last) || headBuilder.loadHat(hat, composition.getGender() != 0))
		{
			loadingHat = null;
			return hat;
		}
		if (!hat.equals(loadingHat))
		{
			loadingHat = hat;
			loadingSince = client.getGameCycle();
		}
		return client.getGameCycle() - loadingSince < HAT_LOADING ? last : null;
	}

	/** The replaced colours of a slot, or null. */
	@Nullable
	private short[] colours(PlayerComposition composition, KitType slot)
	{
		ColorTextureOverride override = composition.getColorTextureOverride(slot);
		short[] colours = override == null ? null : override.getColorToReplaceWith();
		boolean another = slot == KitType.HEAD && PlayerBody.headgear(composition) != colouredHeadgear;
		return colours == null || another ? null : colours.clone();
	}

	/**
	 * Remembers which headgear the replaced colours came with, as a transmog plugin can swap the item and leave the
	 * colours.
	 */
	private void rememberColours(PlayerComposition composition)
	{
		ColorTextureOverride override = composition.getColorTextureOverride(KitType.HEAD);
		if (override != headgearColours)
		{
			headgearColours = override;
			colouredHeadgear = PlayerBody.headgear(composition);
		}
	}

	/** The player's own head, with its parts in the game's order for dialogue: headgear, hair and beard. */
	private OwnHead ownHead(PlayerComposition composition)
	{
		KitType[] slots = {KitType.HEAD, KitType.HAIR, KitType.JAW};
		int[] worn = new int[slots.length];
		short[][] colours = new short[slots.length][];
		for (int i = 0; i < slots.length; i++)
		{
			worn[i] = PlayerBody.worn(composition, slots[i]);
			colours[i] = colours(composition, slots[i]);
		}
		return new OwnHead(composition.getGender() == 1, worn, colours, hairColours(composition, HairColour.OWN, this.colours));
	}

	/**
	 * Moves the head to match the player's own and places it. The draw hook places it again, as the player's position
	 * can still change during the frame.
	 */
	private void track(Player player, Model model)
	{
		moveHead(model);
		copyFade(model);
		copyTint(model);
		playerCopy.know(model);
		headObject.show(player);
	}

	/** Moves all that's worn along with a copy of the player. */
	private void followCopy(Model model)
	{
		if (tracking)
		{
			moveHead(model);
			wornOutline.follow(model, headObject);
		}
		faceWear.followCopy(model);
		beardWear.followCopy(model);
	}

	/** Moves the points of the head to where the hidden one's are in the player's model, or in a copy of it. */
	private void moveHead(Model model)
	{
		headObject.moveBack();
		HeadFit fit = followed.getFit();
		float[][] places = Meshes.places(headModel);
		float[][] own = Meshes.places(model);
		fit.fit(own);
		fit.apply(headRest, places);
		for (int i = 0; i < neckPairs.size(); i++)
		{
			int[] pair = neckPairs.get(i);
			float[] offset = neckOffsets.get(i);
			float[][] from = pair[2] == -1 ? own : places;
			int point = pair[2] == -1 ? pair[1] : pair[2];
			Meshes.put(places, pair[0], from[0][point] + offset[0], from[1][point] + offset[1], from[2][point] + offset[2]);
		}
		facedCamera = null;
		measure();
	}

	/** Moves the hat and neck into place for the camera. */
	private void faceCamera()
	{
		WorldView view = client.getWorldView(headObject.getWorldView());
		if (hatInFront == null && hatLayers == null && neckCopy.length == 0 || !client.isGpu() || view == null)
		{
			return;
		}
		double[] camera = Viewpoint.camera(client, view, headObject);
		if (Arrays.equals(camera, facedCamera))
		{
			return;
		}
		float[][] places = Meshes.places(headModel);
		// Starts from the places without a camera each time.
		Meshes.copy(facedCamera == null ? places : unfaced, facedCamera == null ? unfaced : places, 0, headRest[0].length);
		facedCamera = camera;
		Viewpoint.bringForward(headModel, neckCopy, camera, -NECK_BEHIND);
		if (hatInFront != null)
		{
			Viewpoint.bringForward(headModel, hatInFront.getPoints(), camera, hatInFront.getNearer());
		}
		if (hatLayers != null)
		{
			hatLayers.place(headModel, camera);
		}
		measure();
	}

	/**
	 * Measures the head again after it's moved. The spare point goes as far below the feet as the head is above them,
	 * as the GPU plugin sorts faces by the model's size and has too few slots for a head that's only high up.
	 */
	private void measure()
	{
		float[] y = headModel.getVerticesY();
		float top = 0;
		for (int point = 0; point < headRest[1].length; point++)
		{
			top = Math.max(top, -y[point]);
		}
		if (sparePoint != -1)
		{
			y[sparePoint] = top;
		}
		Meshes.measure(headModel);
	}

	/** Joins the worn head and the player's own neck. */
	private void joinNeck(Model model)
	{
		if (neckJoined)
		{
			return;
		}
		Meshes.copy(headBase, Meshes.colours(headModel), 0, headBase[2].length);
		hideNeckStub();
		takeNeck(model);
		lightWithBody(model);
		coverKept(model);
		sparePoint = Meshes.usedPoints(headModel).previousClearBit(headRest[1].length - 1);
		headTint = 0;
		neckJoined = true;
	}

	/** Hides the skin faces of the head's neck where the player's own neck shows instead. */
	private void hideNeckStub()
	{
		if (gap)
		{
			return;
		}
		int[] c3 = headModel.getFaceColors3();
		headNeck().forEach(face -> c3[face] = -2);
	}

	/** The skin faces of the head's own neck. */
	private List<Integer> headNeck()
	{
		float line = neckLine();
		float end = hasChin() ? headBottom() - NECK_END : line;
		int[][] corners = Meshes.corners(headModel);
		return IntStream.range(0, headSkin.length).filter(face -> isSkin(face) && isNeck(headRest[1], corners, face, line, end))
			.boxed().collect(Collectors.toList());
	}

	/** Finds the skin faces of the player's own head, and which of those are the neck. */
	private void findSkin(Model player, PlayerComposition composition)
	{
		HeadFaces.Ranges ranges = followed.getRanges();
		int[] colours = player.getFaceColors1();
		BitSet known = headBuilder.ownSkin(ranges, PlayerBody.worn(composition, KitType.HAIR),
			PlayerBody.worn(composition, KitType.JAW), built.getHead().isBodyTypeB());
		skinTries = known != null ? 0 : skinTries + 1;
		ownSkin = known != null ? known : IntStream.range(0, ranges.getFaceCount()).filter(face -> ranges.contains(face)
			&& built.getSkin() != -1 && colours[face] >> 7 == built.getSkin() >> 7).collect(BitSet::new, BitSet::set, BitSet::or);
		ownNeck = ownNeck(player, neckBottom() - NECK_CUT, neckBottom() - NECK_END);
	}

	/** The faces of the player's own skin that are part of the neck, see isNeck. */
	private List<Integer> ownNeck(Model player, float line, float end)
	{
		int[][] corners = Meshes.corners(player);
		return ownSkin.stream().filter(face -> isNeck(followed.getRest()[1], corners, face, line, end))
			.boxed().collect(Collectors.toList());
	}

	/** Whether the player's own neck leaves a gap that the head's own neck would close. */
	private boolean hasGap(Model player)
	{
		List<Integer> other = headNeck();
		// Without a graphics plugin, the head's own neck would be drawn over hair that hangs around it.
		if (other.isEmpty() || !client.isGpu() && (hangsLow() || !isWhole(other, headModel, headRest[1])))
		{
			return false;
		}
		// The player's neck can also end too low, or have another shape at the top.
		float middle = neckBottom() - NECK_END;
		float most = client.isGpu() ? NECK_JOIN : NECK_GAP;
		int[] points = points(player, ownNeck);
		return !isWhole(ownNeck, player, followed.getRest()[1]) || !meetsAllRound(player, other, most)
			|| Arrays.stream(points(headModel, other)).anyMatch(point -> headRest[1][point] < middle && nearest(point, points, most) == -1);
	}

	/** Whether each edge the head's neck shares with the rest of the head is also on the player's own neck. */
	private boolean meetsAllRound(Model player, List<Integer> headNeck, float most)
	{
		Map<Integer, Integer> own = new HashMap<>();
		neckTop(player, headNeck, most).forEach((point, head) -> own.put(head, point));
		Set<Long> edges = edges(Meshes.corners(player), shownNeck(player).stream());
		Set<Long> cut = edges(Meshes.corners(headModel), headNeck.stream());
		cut.retainAll(edges(Meshes.corners(headModel), roundNeck(headNeck).stream()));
		return cut.stream().allMatch(edge ->
		{
			Integer one = own.get((int) (edge >> 32));
			Integer other = own.get(edge.intValue());
			return one != null && other != null && edges.contains(edge(one, other));
		});
	}

	private static Set<Long> edges(int[][] corners, Stream<Integer> faces)
	{
		return faces.flatMap(face -> IntStream.range(0, corners.length)
			.mapToObj(i -> edge(corners[i][face], corners[(i + 1) % corners.length][face]))).collect(Collectors.toSet());
	}

	/** A key for an edge between two points, in either order. */
	private static long edge(int one, int other)
	{
		return (long) Math.min(one, other) << 32 | Math.max(one, other);
	}

	/** The head's faces that share a point with its neck. */
	private List<Integer> roundNeck(List<Integer> headNeck)
	{
		int[][] corners = Meshes.corners(headModel);
		BitSet neck = new BitSet();
		BitSet points = new BitSet();
		headNeck.forEach(neck::set);
		Arrays.stream(points(headModel, headNeck)).forEach(points::set);
		return IntStream.range(0, headExtras).filter(face -> headBase[2][face] != Meshes.HIDDEN && !neck.get(face)
			&& (points.get(corners[0][face]) || points.get(corners[1][face]) || points.get(corners[2][face])))
			.boxed().collect(Collectors.toList());
	}

	private static int[] points(Model model, List<Integer> faces)
	{
		return Meshes.points(Meshes.corners(model), faces.stream().mapToInt(Integer::intValue));
	}

	/**
	 * The faces of the player's own head that stay visible: the neck, and the chin's underside if the head has none.
	 */
	private List<Integer> shownNeck(Model player)
	{
		return ownNeck(player, neckLine(), hasChin() ? neckBottom() - NECK_END : neckLine());
	}

	/** Whether the head has hair that reaches the bottom of the neck. */
	private boolean hangsLow()
	{
		int[][] corners = Meshes.corners(headModel);
		return IntStream.range(0, headExtras).anyMatch(face -> headBase[2][face] != Meshes.HIDDEN && !headSkin[face]
			&& Meshes.most(headRest[1], corners, face) > neckBottom() - NECK_END);
	}

	/** Whether a neck goes all the way around: each edge from top to bottom is in two of its faces. */
	private boolean isWhole(List<Integer> neck, Model model, float[] restY)
	{
		int[][] corners = Meshes.corners(model);
		float middle = neckBottom() - NECK_END;
		Map<Long, Integer> edges = new HashMap<>();
		for (int face : neck)
		{
			for (int i = 0; i < corners.length; i++)
			{
				int one = corners[i][face];
				int other = corners[(i + 1) % corners.length][face];
				if (restY[one] < middle != restY[other] < middle)
				{
					edges.merge(edge(one, other), 1, Integer::sum);
				}
			}
		}
		return !edges.isEmpty() && edges.values().stream().allMatch(count -> count > 1);
	}

	/**
	 * Copies the player's own neck into spare faces of the head, for graphics plugins. With a collar the copy replaces
	 * the player's neck; without one it's just behind it to close the seam.
	 */
	private void takeNeck(Model player)
	{
		neckFaces.clear();
		neckCopy = new int[0];
		if (keptFaces.isEmpty())
		{
			return;
		}
		if (gap)
		{
			neckFaces.addAll(ownNeck);
			neckFaces.forEach(followed::hide);
			return;
		}
		int[][] corners = Meshes.corners(player);
		int[][] colours = Meshes.colours(player);
		int[][] facing = Meshes.facing(player);
		int[][] headCorners = Meshes.corners(headModel);
		int[][] headColours = Meshes.colours(headModel);
		int[][] headFacing = Meshes.facing(headModel);
		boolean known = facing[0] != null && headFacing[0] != null;
		BitSet used = new BitSet();
		BitSet drawn = new BitSet();
		IntStream.range(0, headBase[2].length).filter(face -> headBase[2][face] != Meshes.HIDDEN).forEach(face ->
		{
			drawn.set(face);
			Meshes.points(headCorners, face).forEach(used::set);
		});
		HeadFaces.Ranges ranges = followed.getRanges();
		Map<Integer, Integer> top = neckTop(player, headNeck(), NECK_JOIN);
		Map<Integer, Integer> points = new HashMap<>();
		for (int face = 0; face < ranges.getFaceCount(); face++)
		{
			int spare = drawn.nextClearBit(0);
			if (!ranges.contains(face) || keptFaces.contains(face) || colours[2][face] == Meshes.HIDDEN || spare >= headBase[2].length
				|| used.cardinality() + corners.length > headRest[0].length)
			{
				continue;
			}
			drawn.set(spare);
			boolean covered = built.getScarf() != -1 && ownSkin.get(face) && isScarf(followed.getRest()[1], corners, face, neckBottom());
			headUnlit[spare] = (short) (covered ? built.getScarf() : built.getSkin());
			for (int i = 0; i < corners.length; i++)
			{
				int own = corners[i][face];
				Integer point = points.get(own);
				if (point == null)
				{
					point = used.nextClearBit(0);
					used.set(point);
					points.put(own, point);
					neckPairs.add(new int[]{point, own, followed.getRest()[1][own] < neckBottom() - NECK_END ? top.getOrDefault(own, -1) : -1});
					neckOffsets.add(new float[3]);
					for (int axis = 0; axis < facing.length && known; axis++)
					{
						headFacing[axis][point] = facing[axis][own];
					}
				}
				headCorners[i][spare] = point;
				headColours[i][spare] = covered && i == 0 && colours[2][face] == FLAT ? scarfShade(built, colours[0][face]) : colours[i][face];
			}
			neckFaces.add(face);
		}
		if (!hasCollar(player))
		{
			// The player's own neck stays in front, and the copy goes right behind it.
			neckFaces.clear();
			neckCopy = points.values().stream().mapToInt(point -> point).toArray();
		}
		neckFaces.forEach(followed::hide);
	}

	/** Whether the player wears something that's drawn as late as the head, such as a skillcape's collar. */
	private boolean hasCollar(Model player)
	{
		byte[] orders = player.getFaceRenderPriorities();
		int[] shown = player.getFaceColors3();
		return orders != null && IntStream.range(0, player.getFaceCount()).anyMatch(face -> orders[face] >= HeadBuilder.HEAD_PRIORITY
			&& orders[face] < HatLayers.BY_DISTANCE && shown[face] != Meshes.HIDDEN && !followed.getRanges().contains(face));
	}

	/** The player's neck points that meet the head within this distance, each with the head's point there. */
	private Map<Integer, Integer> neckTop(Model player, List<Integer> headNeck, float most)
	{
		BitSet round = Meshes.set(Arrays.stream(points(headModel, roundNeck(headNeck))));
		int[] neck = points(player, shownNeck(player));
		Map<Integer, Integer> joined = new HashMap<>();
		for (int point : Arrays.stream(points(headModel, headNeck)).filter(round::get).toArray())
		{
			// The bottom follows the body.
			int own = nearest(point, neck, headRest[1][point] < neckBottom() - NECK_END ? most : NECK_GAP);
			if (own != -1)
			{
				joined.merge(own, point, (one, other) ->
					Meshes.away(headRest, one, followed.getRest(), own) <= Meshes.away(headRest, other, followed.getRest(), own) ? one : other);
			}
		}
		return joined;
	}

	/** The head's rest positions by axis, with the neck's joined points in place. */
	private float[][] restWithNeck()
	{
		float[][] body = followed.getRest();
		float[][] at = Meshes.copy(headRest, headRest[0].length);
		// A head's own neck keeps its place, as its offsets are from there.
		for (int i = 0; i < neckPairs.size() && !gap; i++)
		{
			int[] pair = neckPairs.get(i);
			for (int axis = 0; axis < at.length; axis++)
			{
				at[axis][pair[0]] = pair[2] != -1 ? headRest[axis][pair[2]] : body[axis][pair[1]] + neckOffsets.get(i)[axis];
			}
		}
		return at;
	}

	/** Lights the neck, and the places where head and body meet, as if they were one model, like the game does. */
	private void lightWithBody(Model player)
	{
		relit.clear();
		if (built.getSkin() == -1)
		{
			return;
		}
		float[][] at = restWithNeck();
		float[][] ownAt = followed.getRest();
		float[][] body = followed.getBody();
		float top = built.getScarf() == -1 ? neckLine() : neckBottom() - SCARF_TOP;
		for (float y : body[1])
		{
			top = Math.min(top, y);
		}
		SharedLight light = new SharedLight(top);
		int[][] headCorners = Meshes.corners(headModel);
		int[][] headColours = Meshes.colours(headModel);
		int scarf = built.getScarf();
		float bottom = headBottom();
		Set<Integer> scarfFaces = IntStream.range(0, scarf == -1 ? 0 : headSkin.length)
			.filter(face -> isSkin(face) && isScarf(headRest[1], headCorners, face, bottom)).boxed().collect(Collectors.toSet());
		Set<Integer> neck = new HashSet<>(headNeck());
		neck.addAll(scarfFaces);
		// Only smooth faces share their light.
		for (int face = 0; face < headColours[2].length; face++)
		{
			if (headColours[2][face] < 0)
			{
				continue;
			}
			light.add(SharedLight.Part.WORN_HEAD, at, headCorners[0][face], headCorners[1][face], headCorners[2][face]);
			for (int i = 0; i < headCorners.length && (headBase[2][face] == Meshes.HIDDEN || neck.contains(face)); i++)
			{
				light.addNeck(at, headCorners[i][face]);
			}
		}
		HeadFaces.Ranges ranges = followed.getRanges();
		int[][] corners = Meshes.corners(player);
		int[][] colours = Meshes.colours(player);
		BitSet ownPoints = new BitSet();
		for (int face = 0; face < ranges.getFaceCount(); face++)
		{
			if (!ranges.contains(face))
			{
				continue;
			}
			for (int[] corner : corners)
			{
				ownPoints.set(corner[face]);
			}
			if (followed.original(face) >= 0)
			{
				light.add(SharedLight.Part.OWN_HEAD, ownAt, corners[0][face], corners[1][face], corners[2][face]);
			}
			int neckFace = face;
			if (neckCopy.length == 0 && isShown(face, colours[2]))
			{
				// The player's neck, if it isn't copied.
				light.add(SharedLight.Part.WORN_HEAD, ownAt, corners[0][face], corners[1][face], corners[2][face]);
				Arrays.stream(corners).forEach(corner -> light.addNeck(ownAt, corner[neckFace]));
			}
		}
		for (int corner = 0; corner < body[0].length; corner += 3)
		{
			light.add(SharedLight.Part.BODY, body, corner, corner + 1, corner + 2);
		}

		scarfFaces.stream().filter(face -> headColours[2][face] == FLAT).forEach(face -> headColours[0][face] = scarfShade(built, headColours[0][face]));
		int[][] facing = Meshes.facing(headModel);
		short[] textures = headModel.getFaceTextures();
		for (int face = 0; face < headColours[2].length; face++)
		{
			for (int i = 0; i < headCorners.length && headColours[2][face] >= 0; i++)
			{
				int point = headCorners[i][face];
				int[] way = light.facingShared(at, point);
				if (way == null)
				{
					continue;
				}
				// Textured faces only have a brightness.
				boolean textured = textures != null && textures[face] != -1;
				int bright = SharedLight.brightness(way);
				headColours[i][face] = textured ? lightness(bright) : lit(scarfFaces.contains(face) ? scarf : headUnlit[face], bright);
				for (int axis = 0; axis < facing.length && facing[0] != null; axis++)
				{
					facing[axis][point] = way[axis];
				}
			}
		}
		// Where the player's own neck meets the head, it gets the head's light.
		Map<Integer, Integer> meets = new HashMap<>();
		neckPairs.stream().filter(pair -> pair[2] != -1).forEach(pair -> meets.put(pair[1], pair[2]));
		for (int face = 0; face < player.getFaceCount(); face++)
		{
			boolean covered = scarf != -1 && ownSkin.get(face) && isScarf(ownAt[1], corners, face, neckBottom());
			if (covered && colours[2][face] == FLAT && !keptFaces.contains(face))
			{
				relit.add(new int[]{face, 0, scarfShade(built, colours[0][face])});
			}
			for (int i = 0; i < corners.length && colours[2][face] >= 0 && (!ranges.contains(face) || isShown(face, colours[2])); i++)
			{
				int point = corners[i][face];
				int[] was = ownPoints.get(point) ? light.facing(SharedLight.Part.OWN_HEAD, ownAt, point) : null;
				int[] now = was == null ? null : meets.containsKey(point) ? light.facing(SharedLight.Part.WORN_HEAD, at, meets.get(point))
					: light.facing(SharedLight.Part.WORN_HEAD, ownAt, point);
				if (now == null || !covered && Arrays.equals(was, now))
				{
					continue;
				}
				int shade = colours[i][face];
				int before = SharedLight.brightness(was);
				int bright = SharedLight.brightness(now);
				int skin = built.getSkin();
				// The unlit colour is only known for skin. For the rest it's worked out from the old light.
				boolean isSkin = shade >> 7 == skin >> 7 && (shade & 127) == lightness((skin & 127) * before >> 7);
				int lightness = isSkin ? (skin & 127) * bright >> 7 : Math.round((shade & 127) * (float) bright / Math.max(1, before));
				relit.add(new int[]{face, i, covered ? lit(scarf, bright) : shade & ~127 | lightness(lightness), point, now[0], now[1], now[2]});
			}
		}
	}

	/** Whether a face of the player's own head shows, not counting the kept ones. */
	private boolean isShown(int face, int[] shown)
	{
		return followed.getRanges().contains(face) && shown[face] >= 0 && !keptFaces.contains(face);
	}

	/** A colour in a light of this brightness, in 128ths. */
	private static int lit(int colour, int bright)
	{
		return colour & 0xFF80 | lightness((colour & 127) * bright >> 7);
	}

	/** The scarf's shade in place of a flat skin face's. */
	private static int scarfShade(Look look, int shade)
	{
		int scarf = look.getScarf();
		return scarf & 0xFF80 | lightness((scarf & 127) * (shade & 127) / Math.max(1, look.getSkin() & 127));
	}

	/** Puts a look's scarf on the neck of a head that's shown without a body. */
	static void putScarf(WornHead worn, Look look)
	{
		Model model = worn.getModel();
		int[][] corners = Meshes.corners(model);
		int[][] colours = Meshes.colours(model);
		boolean[] skin = worn.getSkin();
		for (int face = 0; look.getScarf() != -1 && face < skin.length; face++)
		{
			if (skin[face] && colours[2][face] != Meshes.HIDDEN && isScarf(model.getVerticesY(), corners, face, neckBottom(look) - HEAD_DROP))
			{
				for (int[] shades : colours)
				{
					shades[face] = shades[face] == FLAT ? FLAT : scarfShade(look, shades[face]);
				}
			}
		}
	}

	/** Limits a lightness like the game does. */
	private static int lightness(int lightness)
	{
		return Math.max(2, Math.min(126, lightness));
	}

	/** Moves the kept faces to where the worn head covers them best, if there's such a place. */
	private void coverKept(Model player)
	{
		if (keptFaces.isEmpty() || !client.isGpu())
		{
			return;
		}
		float[][] rest = followed.getRest();
		// The neck follows the body, not the head.
		int[] points = Arrays.stream(followed.getRanges().corners(player)).distinct()
			.filter(point -> rest[1][point] < neckBottom() - JAW_BOTTOM).toArray();
		int[] same = keptPlace == null ? new int[0] : IntStream.range(0, keptPlace[0].length)
			.flatMap(i -> Arrays.stream(points).filter(point -> Meshes.away(rest, point, keptPlace, i) == 0).limit(1)).toArray();
		if (same.length == 3)
		{
			keptPoints = same;
			return;
		}
		int[] c3 = headModel.getFaceColors3();
		int[] best = new InsideHead(headModel, face -> c3[face] != Meshes.HIDDEN && headAlpha[face] == 0, restWithNeck()).find(points, rest);
		if (best != null)
		{
			keptPoints = best;
			keptPlace = Meshes.places(rest, best);
		}
	}

	/** Fades the head like the player's hidden one, as some animations do, or like the whole player. */
	private void copyFade(Model player)
	{
		int fade = player.getTransparency() & 0xFF;
		byte[] playerAlpha = player.getFaceTransparencies();
		if (playerAlpha != null)
		{
			int total = 0;
			int count = 0;
			HeadFaces.Ranges ranges = followed.getRanges();
			for (int face = 0; face < ranges.getFaceCount() && face < playerAlpha.length; face++)
			{
				if (ranges.contains(face))
				{
					total += playerAlpha[face] & 0xFF;
					count++;
				}
			}
			fade = count == 0 ? fade : stack(fade, total / count);
		}
		if (fade == headFade)
		{
			return;
		}
		headFade = fade;
		byte[] target = headModel.getFaceTransparencies();
		for (int face = 0; face < target.length; face++)
		{
			target[face] = (byte) stack(headAlpha[face] & 0xFF, fade);
		}
	}

	/** Two transparency values combined, where 255 is invisible. */
	static int stack(int a, int b)
	{
		return 255 - (255 - a) * (255 - b) / 255;
	}

	/** Gives the head the player's tint. */
	private void copyTint(Model player)
	{
		int amount = player.getOverrideAmount();
		int tint = amount <= 0 ? 0 : amount << 24 | (player.getOverrideHue() & 0xFF) << 16
			| (player.getOverrideSaturation() & 0xFF) << 8 | player.getOverrideLuminance() & 0xFF;
		if (tint == headTint)
		{
			return;
		}
		int[][] colours = Meshes.colours(headModel);
		if (headTint == 0)
		{
			headShades = Meshes.copy(colours);
		}
		headTint = tint;
		short[] textures = headModel.getFaceTextures();
		for (int i = 0; i < colours.length; i++)
		{
			for (int face = 0; face < colours[i].length; face++)
			{
				boolean textured = textures != null && textures[face] != -1;
				colours[i][face] = textured ? headShades[i][face] : tinted(headShades[i][face], player);
			}
		}
	}

	/** A shade with a player's tint, mixed in like graphics plugins do. Negative ones are marks, as for hidden faces. */
	static int tinted(int shade, Model player)
	{
		int amount = player.getOverrideAmount();
		return amount <= 0 || shade < 0 ? shade : mixed(shade >> 10 & 63, player.getOverrideHue(), amount) << 10
			| mixed(shade >> 7 & 7, player.getOverrideSaturation(), amount) << 7 | mixed(shade & 127, player.getOverrideLuminance(), amount);
	}

	/** A value this part of the way to another, in 128ths; -1 for the other leaves it unchanged. */
	private static int mixed(int from, int to, int part)
	{
		return to == -1 ? from : from + (part * (to - from) >> 7);
	}

	/** Loads the chosen models and the standing pose before the player appears, so the head is there right at login. */
	private void preload()
	{
		List<Object> wanted = Arrays.asList(config.headBodyTypeA(), config.headBodyTypeB(), config.beardBodyTypeA(), config.glasses(),
			config.earring(), config.pipe());
		if (wanted.equals(preloaded))
		{
			return;
		}
		boolean ready = headBuilder.loadFaces(!config.headBodyTypeA().isNone() && config.beardBodyTypeA() == Beard.OWN,
			!config.headBodyTypeB().isNone());
		for (Head head : new Head[]{config.headBodyTypeA(), config.headBodyTypeB()})
		{
			for (int piece : head.getPieces())
			{
				ready &= loaded(head.getNpcId(), piece);
			}
			ready &= !head.isVanilla() || headBuilder.loadHat(new Hat(PlayerComposition.KIT_OFFSET + head.getKit(), null), head.isBodyTypeB());
		}
		for (Accessory worn : new Accessory[]{config.beardBodyTypeA(), config.glasses(), config.earring(), config.pipe()})
		{
			ready &= loaded(worn.getNpcId(), worn.getPiece());
		}
		// The elf ears' models.
		ready &= loaded(HeadBuilder.ELF, 0);
		if (ready)
		{
			preloaded = wanted;
		}
	}

	/** Whether an NPC's model piece, if there's one, and the standing pose are loaded. Asking starts loading them. */
	private boolean loaded(int npcId, int piece)
	{
		if (npcId == -1)
		{
			return true;
		}
		ModelData part = headBuilder.loadPiece(npcId, piece);
		Model lit = part == null ? null : part.light();
		return lit != null && PlayerBody.standingLoaded(client, lit);
	}

	/** The colours the hair should have, with the highlights in place of the shade if they're on. */
	private static int wantedHair(PlayerComposition composition, MakeoverApprenticeConfig config, ColourSettings colours)
	{
		int hair = hairColours(composition, config.hairColour(), colours);
		return hair == -1 || !config.highlights() ? hair : packHair((short) (hair >>> 16), (short) colours.get(ColourSetting.HIGHLIGHTS));
	}

	/** The hair's main colour and shade packed into one int, or -1 if the player's aren't known. */
	private static int hairColours(PlayerComposition composition, HairColour from, ColourSettings colours)
	{
		if (from == HairColour.CUSTOM)
		{
			short main = (short) colours.get(ColourSetting.HAIR);
			short shade = JagexColor.packHSL(JagexColor.unpackHue(main),
				Math.max(0, JagexColor.unpackSaturation(main) + SHADE_SATURATION),
				Math.min(JagexColor.LUMINANCE_MAX, JagexColor.unpackLuminance(main) + SHADE_LUMINANCE));
			return packHair(main, shade);
		}
		int setting = playerHair(composition);
		return setting == -1 ? -1 : packHair(HAIR_TONES[setting], HAIR_SHADES[setting]);
	}

	private static int packHair(short main, short shade)
	{
		return (main & 0xFFFF) << 16 | shade & 0xFFFF;
	}

	/** The player's hair colour setting, or -1 if it isn't in the game's list. */
	private static int playerHair(PlayerComposition composition)
	{
		return colourSetting(composition, HAIR_SLOT, Math.min(HAIR_TONES.length, HAIR_SHADES.length));
	}

	/** The player's skin colour, or -1 if it isn't in the game's list. */
	private static int playerSkin(PlayerComposition composition)
	{
		int setting = colourSetting(composition, SKIN_SLOT, SKIN_TONES.length);
		return setting == -1 ? -1 : SKIN_TONES[setting] & 0xFFFF;
	}

	private static int colourSetting(PlayerComposition composition, int slot, int count)
	{
		int[] colours = composition.getColors();
		int setting = colours == null || colours.length <= slot ? -1 : colours[slot];
		return setting >= 0 && setting < count ? setting : -1;
	}

	/** Builds the head and takes its rest positions and colours. Returns false if it isn't available (yet). */
	private boolean build(Look look)
	{
		WornHead worn = headBuilder.build(look);
		if (worn == null)
		{
			return false;
		}
		Model model = worn.getModel();
		headSkin = worn.getSkin();
		headUnlit = worn.getColours();
		headExtras = worn.getExtras();
		hatInFront = worn.getHat();
		hatLayers = worn.getLayers();
		body.showHead();
		followed = null;
		int count = model.getVerticesCount();
		headRest = Meshes.copy(Meshes.places(model), count);
		for (int i = 0; i < count; i++)
		{
			headRest[1][i] += HEAD_DROP;
		}
		headAlpha = model.getFaceTransparencies().clone();
		headFade = 0;
		headModel = model;
		headBase = Meshes.copy(Meshes.colours(model));
		neckJoined = false;
		if (headObject == null)
		{
			headObject = new PlayerObject(client, model, this::faceCamera, playerCopy);
		}
		headObject.setModel(model);
		unfaced = new float[3][count];
		facedCamera = null;
		built = look;
		keptPlace = null;
		return true;
	}

	/**
	 * Picks faces of the player's own head to keep, hidden at the back of the jaw or by coverKept. Without any, arms
	 * and held items would be drawn in the wrong order with capes.
	 */
	private void findKept(Model player)
	{
		keptFaces.clear();
		if (!gap && !client.isGpu())
		{
			return;
		}
		float[][] rest = followed.getRest();
		int[][] corners = Meshes.corners(player);
		byte[] priorities = player.getFaceRenderPriorities();
		Set<Integer> shown = new HashSet<>(ownNeck);
		shown.addAll(shownNeck(player));
		Set<Integer> points = new HashSet<>();
		for (int face = ownSkin.nextSetBit(0); face != -1 && priorities != null; face = ownSkin.nextSetBit(face + 1))
		{
			if (keptFaces.size() < KEPT && priorities[face] == HeadBuilder.HEAD_PRIORITY && !shown.contains(face))
			{
				keptFaces.add(face);
			}
			Meshes.points(corners, face).filter(point -> rest[1][point] < neckBottom() - JAW_BOTTOM
				&& rest[1][point] > neckBottom() - JAW_TOP && rest[2][point] > JAW_FRONT).forEach(points::add);
		}
		// The largest triangle between those points, seen from above, always the same one of two mirrored ones.
		int[] jaw = points.stream().mapToInt(point -> point).toArray();
		float size = 0;
		for (int a : jaw)
		{
			for (int b : jaw)
			{
				for (int c : jaw)
				{
					float area = areaFromAbove(rest, a, b, c) + (rest[0][a] + rest[0][b] + rest[0][c]) / 100;
					if (area > size)
					{
						size = area;
						keptPoints = new int[]{a, b, c};
					}
				}
			}
		}
		if (size < 1 || keptFaces.size() < 2)
		{
			keptFaces.clear();
		}
	}

	/** Hides the player's own head except the neck. */
	private void hideOwnHead(Model model, PlayerComposition composition)
	{
		HeadFaces.Ranges ranges = followed.getRanges();
		Set<Integer> neck = new HashSet<>(shownNeck(model));
		neck.addAll(keptFaces);
		for (int face = 0; face < ranges.getFaceCount(); face++)
		{
			if (ranges.contains(face) && !neck.contains(face))
			{
				followed.hide(face);
			}
		}
		// Headgear that's left on comes first in the model.
		int hat = headBuilder.hatFaces(PlayerBody.headgear(composition), built.getHead().isBodyTypeB());
		for (int face = 0; face < hat && face < ranges.getHairStart(); face++)
		{
			followed.hide(face);
		}
	}

	/** Makes the bottom of a head's own neck follow the player's, so it stays on the body. */
	private void attachNeck(Model player)
	{
		neckPairs.clear();
		neckOffsets.clear();
		if (!gap)
		{
			return;
		}
		float end = neckBottom() - NECK_END;
		// Hair can hang near the bottom of the neck, so this is only for corners that some hairstyles leave out.
		int[] neck = below(followed.getRest(), end, points(player, ownNeck));
		int[] bottom = below(followed.getRest(), end, followed.getRanges().corners(player));
		Set<Integer> neckCorners = Arrays.stream(points(headModel, headNeck())).boxed().collect(Collectors.toSet());
		float[][] body = followed.getBody();
		for (int point : below(headRest, neckBottom() - STUB_BOTTOM, Meshes.points(Meshes.corners(headModel), IntStream.range(0, headExtras))))
		{
			int own = nearest(point, neck, STUB_JOIN);
			own = own == -1 ? nearest(point, bottom, STUB_JOIN) : own;
			if (own != -1)
			{
				attach(point, own, followed.getRest(), own);
			}
			else if (neckCorners.contains(point))
			{
				// For a hairstyle without that corner: to the player's top, the last of corners in the same place.
				int[] fromLast = IntStream.rangeClosed(1, body[0].length).map(i -> body[0].length - i).toArray();
				int corner = Meshes.nearest(headRest, point, body, fromLast, NECK_JOIN);
				own = corner == -1 ? -1 : followed.bodyPoint(player, corner);
				if (own != -1)
				{
					attach(point, own, body, corner);
				}
			}
		}
	}

	/** Makes a point of the head follow one of the player's, which is at this place while standing. */
	private void attach(int point, int own, float[][] places, int at)
	{
		neckPairs.add(new int[]{point, own, -1});
		neckOffsets.add(new float[]{headRest[0][point] - places[0][at],
			headRest[1][point] - places[1][at], headRest[2][point] - places[2][at]});
	}

	/** Those of the points that are below a height while standing (y points down), each once. */
	private static int[] below(float[][] rest, float height, int[] points)
	{
		return Arrays.stream(points).filter(point -> rest[1][point] > height).distinct().toArray();
	}

	/** The nearest of the player's points to a point of the head while standing, or -1 if none is close enough. */
	private int nearest(int point, int[] others, float most)
	{
		return Meshes.nearest(headRest, point, followed.getRest(), others, most);
	}

	/** Whether a skin face is part of the neck, not the chin, by its corners' heights (y points down). */
	private static boolean isNeck(float[] restY, int[][] corners, int face, float line, float end)
	{
		return Meshes.least(restY, corners, face) > line && Meshes.most(restY, corners, face) > end;
	}

	/** Whether a scarf covers a skin face, by its corners' heights and the bottom of the neck. */
	private static boolean isScarf(float[] restY, int[][] corners, int face, float bottom)
	{
		return Meshes.least(restY, corners, face) > bottom - SCARF_TOP && Meshes.most(restY, corners, face) > bottom - NECK_END;
	}

	/** Whether a face of the head is skin that shows. */
	private boolean isSkin(int face)
	{
		return headBase[2][face] != Meshes.HIDDEN && headSkin[face];
	}

	/** The bottom of the head's skin. */
	private float headBottom()
	{
		int[][] corners = Meshes.corners(headModel);
		float bottom = -Float.MAX_VALUE;
		for (int face = 0; face < headSkin.length; face++)
		{
			bottom = isSkin(face) ? Math.max(bottom, Meshes.most(headRest[1], corners, face)) : bottom;
		}
		return bottom;
	}

	/** Whether the head's chin has an underside of its own. */
	private boolean hasChin()
	{
		float line = neckLine();
		float end = headBottom() - NECK_END;
		int[][] corners = Meshes.corners(headModel);
		return IntStream.range(0, headSkin.length).filter(face -> isSkin(face) && Meshes.least(headRest[1], corners, face) > line
			&& Meshes.most(headRest[1], corners, face) <= end)
			.mapToDouble(face -> Math.abs(areaFromAbove(headRest, corners[0][face], corners[1][face], corners[2][face])) / 2)
			.sum() >= CHIN_SIZE;
	}

	/** Twice the area of a triangle as seen from above, with its sign for the way round. */
	private static float areaFromAbove(float[][] at, int a, int b, int c)
	{
		return (at[0][b] - at[0][a]) * (at[2][c] - at[2][a]) - (at[0][c] - at[0][a]) * (at[2][b] - at[2][a]);
	}

	/** Below this height (y points down) the player's own neck shows instead of the head's. */
	private float neckLine()
	{
		return neckBottom() - NECK_CUT;
	}

	private static int neckBottom(Look look)
	{
		return look.getHead().isBodyTypeB() ? NECK_BOTTOM_B : NECK_BOTTOM_A;
	}

	private int neckBottom()
	{
		return neckBottom(built);
	}

	/** Whether a model is the worn head. */
	boolean isHead(Model model)
	{
		return model == headModel;
	}

	private void hideObject()
	{
		if (headObject != null)
		{
			headObject.hide();
		}
	}

	private void clear()
	{
		hideObject();
		body.clear();
		wornOutline.forget();
		tracking = false;
		headObject = null;
		headModel = null;
		built = null;
		followed = null;
	}

	@Provides
	MakeoverApprenticeConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(MakeoverApprenticeConfig.class);
	}
}

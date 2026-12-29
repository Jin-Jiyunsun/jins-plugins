package com.makeoverapprentice;

import com.google.inject.Provides;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.ColorTextureOverride;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.NpcOverrides;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Renderable;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.api.kit.KitType;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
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
	// The light at which picked colours match, see gameColour.
	private static final float HALF_SHADE = 0.75f;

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
	private static final float SCARF_BOTTOM = 2;
	private static final float SCARF_JOIN = 3;
	// NPC ids of heads that keep their own neck, such as with a scarf.
	private static final Set<Integer> NO_NECK_CUT = new HashSet<>(Arrays.asList(
		NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP
	));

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
	private HeadBuilder headBuilder;

	@Inject
	private DialogueHead dialogueHead;

	@Inject
	private PlayerBody body;

	@Inject
	private WornOutline wornOutline;

	@Inject
	private NoseCover noseCover;

	@Inject
	private FaceWear faceWear;

	@Inject
	private FaceWear beardWear;

	// Whether the head is shown this frame, so the draw hook can move it.
	private boolean tracking;
	private final RenderCallback drawCallback = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			Player player = client.getLocalPlayer();
			if (!ui && renderable == player)
			{
				added = true;
				if (tracking)
				{
					place(headObject, player);
				}
				noseCover.place(player);
				faceWear.place(player);
				beardWear.place(player);
			}
			return true;
		}
	};

	// The look the head was last built for, or null if the game's own shows.
	private Look built;
	// The height of that head's neck cut, or 0 if it keeps its own neck.
	private int cutAt;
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
	// Player face corners with changed light: the face, the corner, the shade, the point and its normal.
	private final List<int[]> relit = new ArrayList<>();
	// Faces of the player's own head that stay, and the points they're moved to. See findKept.
	private final List<Integer> keptFaces = new ArrayList<>();
	private int[] keptPoints;
	// The standing positions of those points while the same head is worn, or null if not found yet.
	private float[][] keptPlace;
	// The unlit colour of each of the head's faces.
	private short[] headUnlit;
	// The head's lit colours before its neck is joined to the body.
	private int[] headBase1;
	private int[] headBase2;
	private int[] headBase3;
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
	private RuneLiteObject headObject;
	// The world it's in: the main one, or a boat's own.
	private WorldView headView;
	private Model headModel;
	private float[] headRestX;
	private float[] headRestY;
	private float[] headRestZ;
	// The camera position the hat and neck are placed for this frame, or null, and all points before that.
	private double[] facedCamera;
	private float[][] unfaced;
	// A point of the head that no shown face uses, or -1. See evenOut.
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
	// Whether an NPC is a copy of the player.
	private boolean copied;
	// The choices everything has been preloaded for, see preload.
	private List<Object> preloaded;

	// Whether the last scene was drawn.
	private boolean sceneDrawn;
	// Whether an interface with the player's model covers it.
	private boolean sceneCovered;
	private final Overlay afterScene = new AfterScene(this::endScene, Overlay.PRIORITY_DEFAULT);
	// Shows the player's own head again, for interfaces and other plugins that use the model between frames. Overlays
	// on the scene go by what's hidden, so it's after all of those.
	private final Overlay afterOverlays = new AfterScene(() -> body.showHead(), Overlay.PRIORITY_HIGHEST + 1);
	// The same for frames without a scene, as while it's loading, when overlays don't run.
	private final Runnable afterFrame = this::endFrame;
	// Whether Improved Tile Indicators keeps tiles below the player, so they should be below the worn head too.
	private volatile boolean tilesBelow;
	private final Overlay beforeTiles = new AfterScene(this::flattenHead, HeadCutout.BEFORE_TILES);
	private Overlay headCutout;
	// The headgear's replaced colours, and the equipment id they're for.
	private ColorTextureOverride headgearColours;
	private int colouredHeadgear;

	@Override
	protected void startUp()
	{
		renderCallbackManager.register(drawCallback);
		overlayManager.add(dialogueHead);
		overlayManager.add(afterScene);
		overlayManager.add(afterOverlays);
		drawManager.registerEveryFrameListener(afterFrame);
		overlayManager.add(beforeTiles);
		headCutout = new HeadCutout(client, this::headToClear);
		overlayManager.add(headCutout);
		overlayManager.add(wornOutline);
		findTiles();
	}

	@Override
	protected void shutDown()
	{
		renderCallbackManager.unregister(drawCallback);
		overlayManager.remove(dialogueHead);
		overlayManager.remove(afterScene);
		overlayManager.remove(afterOverlays);
		drawManager.unregisterEveryFrameListener(afterFrame);
		overlayManager.remove(beforeTiles);
		overlayManager.remove(headCutout);
		overlayManager.remove(wornOutline);
		clientThread.invoke(() ->
		{
			dialogueHead.show(null);
			clear();
			noseCover.forget();
			faceWear.forget();
			beardWear.forget();
			headBuilder.forget();
		});
	}

	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		if (TILE_PLUGIN.equals(event.getPlugin().getName()))
		{
			findTiles();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (TILE_GROUP.equals(event.getGroup()))
		{
			findTiles();
		}
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged event)
	{
		findTiles();
	}

	/** Checks whether Improved Tile Indicators is on and set to keep tiles below the player. */
	private void findTiles()
	{
		// It's on unless switched off.
		tilesBelow = !"false".equals(configManager.getConfiguration(TILE_GROUP, TILES_BELOW_PLAYER))
			&& pluginManager.getPlugins().stream()
				.anyMatch(plugin -> TILE_PLUGIN.equals(plugin.getName()) && pluginManager.isPluginActive(plugin));
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// Loading a scene drops the drawn head, so it's added again when loading starts and ends. The player's own head
		// stays hidden meanwhile. Hopping and logging out start over.
		GameState state = event.getGameState();
		added = false;
		everAdded = false;
		lastAdded = client.getGameCycle();
		gone = false;
		if (state == GameState.LOADING || state == GameState.LOGGED_IN)
		{
			hideObject();
			hideOnFace();
		}
		else if (state == GameState.HOPPING || state == GameState.LOGIN_SCREEN)
		{
			clear();
			hideOnFace();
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
		if (added || !drawn && !gone)
		{
			lastAdded = now;
		}
		everAdded |= added;
		added = false;
		gone = now - lastAdded > (everAdded ? GONE : GONE_LOADING);
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		wearHead();
		addToFace();
		dialogueHead.show(transformed() ? null : built == null || isBare(built) ? ownFace() : built);
	}

	/**
	 * Closes the nose in headgear that hides the hair, as on all other heads, and adds glasses, a pipe and a beard where
	 * there's room. Also colours hair that's part of it. Only with a graphics plugin, as without one they would be painted
	 * over the headgear.
	 */
	private void addToFace()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (composition == null || gone || !client.isGpu() || !PlayerBody.hidesHair(composition) || PlayerBody.isInvisible(composition)
			|| composition.getTransformedNpcId() != -1)
		{
			hideOnFace();
			return;
		}
		int headgear = PlayerBody.headgear(composition);
		boolean bodyB = composition.getGender() == 1;
		boolean open = PlayerBody.worn(composition, KitType.JAW) != 0;
		if (open)
		{
			noseCover.show(player, headgear, bodyB);
			Glasses glasses = config.glasses();
			int glassesColour = gameColour(config.glassesColour()) & 0xFFFF;
			Pipe pipe = config.pipe();
			int pipeColour = gameColour(config.pipeColour()) & 0xFFFF;
			faceWear.show(player, Arrays.asList(headgear, bodyB, glasses, glassesColour, pipe, pipeColour),
				() -> headBuilder.faceExtras(headgear, bodyB, glasses, glassesColour, pipe, pipeColour));
		}
		else
		{
			noseCover.hide();
			faceWear.hide();
		}
		if (copied || sceneCovered)
		{
			// Others would show the player's model without its jaw.
			beardWear.hide();
			return;
		}
		Beard beard = open ? headBuilder.beardWith(headgear, bodyB, config.beardBodyTypeA()) : Beard.OWN;
		int ownBeard = PlayerBody.worn(composition, KitType.JAW);
		int skin = playerSkin(composition);
		int hair = hairColours(composition, config.hairColour());
		int ownHair = hairColours(composition, HairColour.OWN);
		boolean elfEars = config.ears() == Ears.ELVEN && headBuilder.hasBareEars(headgear, bodyB);
		beardWear.show(player, Arrays.asList(headgear, bodyB, beard, ownBeard, skin, hair, ownHair, elfEars),
			() -> headBuilder.beardOnFace(headgear, bodyB, beard, ownBeard, skin, hair, ownHair, elfEars));
	}

	private void hideOnFace()
	{
		noseCover.hide();
		faceWear.hide();
		beardWear.hide();
	}

	/** Whether a look is the player's own head with nothing added. */
	private static boolean isBare(Look look)
	{
		return look.getHead() instanceof OwnHead && look.getHair() == ((OwnHead) look.getHead()).getHair()
			&& look.getBeard() == Beard.OWN && look.getFacePaint() == -1 && look.getGlasses() == Glasses.NONE && look.getEarring() == Earring.NONE
			&& look.getPipe() == Pipe.NONE && !look.isElfEars();
	}

	/** Whether the player is transformed into an NPC. */
	private boolean transformed()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		return composition != null && composition.getTransformedNpcId() != -1;
	}

	/** Puts headgear back that was taken off. */
	private void endScene()
	{
		sceneDrawn = true;
		body.putGearBack();
		beardWear.showJaw();
	}

	/** Shows the player as they really are until the next frame. */
	private void endFrame()
	{
		body.putGearBack();
		body.showHead();
		beardWear.showJaw();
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
	private RuneLiteObject headToClear()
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
		wornOutline.start(!gone);

		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (composition == null)
		{
			clear();
			preload();
			return;
		}
		rememberColours(composition);
		// A copy of the player shares their model, so it would have no head.
		Look look = gone || copied ? null : wantedLook(composition);
		if (look == null || renderer != client.getDrawCallbacks()
			|| built != null && built.getHead().isBodyTypeB() != look.getHead().isBodyTypeB())
		{
			// Starts over on another body type or graphics plugin, as 117 HD needs models lit while it's on.
			clear();
		}
		if (renderer != client.getDrawCallbacks())
		{
			noseCover.forget();
			faceWear.forget();
			beardWear.forget();
		}
		renderer = client.getDrawCallbacks();
		// The last head stays on while another is loading.
		if (look == null || !look.equals(built) && !build(look) && built == null)
		{
			return;
		}

		if (sceneCovered)
		{
			// The scene is covered, so there's nothing to hide.
			body.showHead();
			return;
		}
		PlayerBody.Found found = body.dress(player, composition);
		WorldView view = player.getWorldView();
		if (found == null || view == null || player.getLocalLocation() == null)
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
			gap = cutAt > 0 && hasGap(model);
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
		if (view != headView)
		{
			// The object is still in the old world.
			hideObject();
		}
		if (!client.isRuneLiteObjectRegistered(headObject))
		{
			client.registerRuneLiteObject(headObject);
			headView = view;
		}
		tracking = true;
	}

	/** The look the player should have: a chosen head or a copy of their own, or null for the game's. */
	@Nullable
	private Look wantedLook(PlayerComposition composition)
	{
		Head head = chosenHead(composition);
		Glasses glasses = config.glasses();
		Earring earring = config.earring();
		Pipe pipe = config.pipe();
		boolean own = head.isNone();
		if (PlayerBody.hidesHair(composition) || PlayerBody.isInvisible(composition))
		{
			// Headgear that hides the hair, and players without a body, stay as the game shows them.
			return null;
		}
		boolean elfEars = config.ears() == Ears.ELVEN;
		if (own)
		{
			// A copy needs known hair and colours. A transmogged helmet can leave the hair slot empty.
			if (composition.getTransformedNpcId() != -1 || PlayerBody.worn(composition, KitType.HAIR) == 0
				|| playerSkin(composition) == -1 || playerHair(composition) == -1)
			{
				return null;
			}
			head = ownHead(composition);
		}
		Hat hat = hat(composition);
		if (hat == null && loadingHat != null && client.getGameCycle() - loadingSince >= HAT_LOADING)
		{
			// The headgear's models can't be read.
			return null;
		}
		int ownBeard = PlayerBody.worn(composition, KitType.JAW);
		ownBeard = headBuilder.beardFaces(ownBeard, composition.getGender() == 1) == 0 ? 0 : ownBeard;
		// Masks hide the beard.
		boolean covered = ownBeard == 0 && PlayerBody.headgear(composition) != 0;
		Beard beard = covered || composition.getGender() == 1 ? Beard.OWN : config.beardBodyTypeA();
		// A chosen head always has the player's skin colour if it's known.
		return new Look(head, playerSkin(composition), hairColours(composition, config.hairColour()),
			beard, beard == Beard.OWN ? ownBeard : 0,
			hat == null ? glasses : headBuilder.glassesWith(hat, composition.getGender() == 1, glasses),
			gameColour(config.glassesColour()) & 0xFFFF,
			earring, config.earringSide(), gameColour(config.earringColour()) & 0xFFFF,
			pipe, gameColour(config.pipeColour()) & 0xFFFF,
			gameColour(config.eyeColour()) & 0xFFFF, elfEars,
			config.facePaint() ? gameColour(config.facePaintColour()) & 0xFFFF : -1, hat);
	}

	/**
	 * The player's own head for dialogue with only its eye colour changed, and with glasses, a pipe and a beard where
	 * headgear that hides the hair has room for them. Null if there's nothing to change.
	 */
	@Nullable
	private Look ownFace()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		short colour = gameColour(config.eyeColour());
		if (composition == null || !chosenHead(composition).isNone() && !PlayerBody.hidesHair(composition))
		{
			return null;
		}
		boolean open = PlayerBody.hidesHair(composition) && PlayerBody.worn(composition, KitType.JAW) != 0;
		int headgear = PlayerBody.headgear(composition);
		boolean bodyB = composition.getGender() == 1;
		Glasses glasses = open ? headBuilder.glassesOnFace(headgear, bodyB, config.glasses()) : Glasses.NONE;
		Pipe pipe = open ? headBuilder.pipeOnFace(headgear, bodyB, config.pipe()) : Pipe.NONE;
		Beard beard = open ? headBuilder.beardWith(headgear, bodyB, config.beardBodyTypeA()) : Beard.OWN;
		int ownHair = hairColours(composition, HairColour.OWN);
		int hair = PlayerBody.hidesHair(composition) ? hairColours(composition, config.hairColour()) : ownHair;
		if (hair != ownHair && !headBuilder.showsHair(headgear, bodyB, beard, PlayerBody.worn(composition, KitType.JAW)))
		{
			hair = ownHair;
		}
		boolean elfEars = config.ears() == Ears.ELVEN && PlayerBody.hidesHair(composition) && headBuilder.hasBareEars(headgear, bodyB);
		if (colour == HeadBuilder.BASE_EYES && glasses == Glasses.NONE && pipe == Pipe.NONE && beard == Beard.OWN && hair == ownHair && !elfEars)
		{
			return null;
		}
		return new Look(ownHead(composition), playerSkin(composition), hair, beard, 0, glasses,
			gameColour(config.glassesColour()) & 0xFFFF, Earring.NONE, EarringSide.BOTH, 0, pipe, gameColour(config.pipeColour()) & 0xFFFF, colour & 0xFFFF, elfEars, -1, null);
	}

	/** The head chosen for the player's body type. */
	private Head chosenHead(PlayerComposition composition)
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
		return new OwnHead(composition.getGender() == 1, worn, colours, hairColours(composition, HairColour.OWN));
	}

	/**
	 * Moves the head to match the player's own and places it. The draw hook places it again, as the player's position
	 * can still change during the frame.
	 */
	private void track(Player player, Model model)
	{
		HeadFit fit = followed.getFit();
		fit.fit(model.getVerticesX(), model.getVerticesY(), model.getVerticesZ());
		fit.apply(headRestX, headRestY, headRestZ,
			headModel.getVerticesX(), headModel.getVerticesY(), headModel.getVerticesZ(), headRestX.length);
		for (int i = 0; i < neckPairs.size(); i++)
		{
			int[] pair = neckPairs.get(i);
			float[] offset = neckOffsets.get(i);
			Model from = pair[2] == -1 ? model : headModel;
			int point = pair[2] == -1 ? pair[1] : pair[2];
			headModel.getVerticesX()[pair[0]] = from.getVerticesX()[point] + offset[0];
			headModel.getVerticesY()[pair[0]] = from.getVerticesY()[point] + offset[1];
			headModel.getVerticesZ()[pair[0]] = from.getVerticesZ()[point] + offset[2];
		}
		copyFade(model);
		copyTint(model);
		place(headObject, player);
		facedCamera = null;
		measure();
	}

	/**
	 * Moves the hat and neck into place for the camera. The game only moves the camera after BeforeRender, just before
	 * it asks for the object's model.
	 */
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
		float[][] places = HeadBuilder.places(headModel);
		for (int axis = 0; axis < places.length; axis++)
		{
			// Starts from the places without a camera each time.
			float[] from = facedCamera == null ? places[axis] : unfaced[axis];
			System.arraycopy(from, 0, facedCamera == null ? unfaced[axis] : places[axis], 0, headRestX.length);
		}
		facedCamera = camera;
		Viewpoint.bringForward(headModel, neckCopy, camera, -NECK_BEHIND);
		if (hatLayers != null)
		{
			hatLayers.place(headModel, camera);
		}
		else if (hatInFront != null)
		{
			Viewpoint.bringForward(headModel, hatInFront.getPoints(), camera, hatInFront.getNearer());
		}
		measure();
	}

	/** Works out the head's size again after it's moved. */
	private void measure()
	{
		evenOut();
		// Clears the measured bounds, so they're worked out again.
		headModel.translate(0, 0, 0);
		headModel.calculateBoundsCylinder();
	}

	/**
	 * Puts the spare point as far below the player's feet as the head is above them. The GPU plugin sorts faces into
	 * slots by the model's size, which has too few of them for a head that's only high up, with the camera level.
	 */
	private void evenOut()
	{
		if (sparePoint == -1)
		{
			return;
		}
		float[] y = headModel.getVerticesY();
		float top = 0;
		for (int point = 0; point < headRestY.length; point++)
		{
			top = Math.max(top, -y[point]);
		}
		y[sparePoint] = top;
	}

	/** Joins the worn head and the player's own neck. */
	private void joinNeck(Model model)
	{
		if (neckJoined)
		{
			return;
		}
		int[][] colours = HeadBuilder.colours(headModel);
		System.arraycopy(headBase1, 0, colours[0], 0, headBase1.length);
		System.arraycopy(headBase2, 0, colours[1], 0, headBase2.length);
		System.arraycopy(headBase3, 0, colours[2], 0, headBase3.length);
		hideNeckStub();
		takeNeck(model);
		lightWithBody(model);
		coverKept(model);
		sparePoint = HeadBuilder.usedPoints(headModel).previousClearBit(headRestY.length - 1);
		headTint = 0;
		neckJoined = true;
	}

	/** Hides the skin faces of the head's neck where the player's own neck shows instead. */
	private void hideNeckStub()
	{
		if (cutAt <= 0 || gap)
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
		int[][] corners = HeadBuilder.corners(headModel);
		return IntStream.range(0, headBase3.length).filter(face -> headBase3[face] != -2 && headSkin[face]
			&& isNeck(headRestY[corners[0][face]], headRestY[corners[1][face]], headRestY[corners[2][face]], line, end))
			.boxed().collect(Collectors.toList());
	}

	/** Finds the skin faces of the player's own head, and which of those are the neck. */
	private void findSkin(Model player, PlayerComposition composition)
	{
		HeadFaces.Ranges ranges = followed.getRanges();
		float[] restY = followed.getRestY();
		int[][] corners = HeadBuilder.corners(player);
		int[] colours = player.getFaceColors1();
		BitSet known = headBuilder.ownSkin(ranges, PlayerBody.worn(composition, KitType.HAIR),
			PlayerBody.worn(composition, KitType.JAW), built.getHead().isBodyTypeB());
		skinTries = known != null ? 0 : skinTries + 1;
		ownSkin = known != null ? known : IntStream.range(0, ranges.getFaceCount()).filter(face -> ranges.contains(face)
			&& built.getSkin() != -1 && colours[face] >> 7 == built.getSkin() >> 7).collect(BitSet::new, BitSet::set, BitSet::or);
		float line = neckBottom() - NECK_CUT;
		float end = neckBottom() - NECK_END;
		ownNeck = ownSkin.stream().filter(face -> isNeck(restY[corners[0][face]], restY[corners[1][face]], restY[corners[2][face]], line, end))
			.boxed().collect(Collectors.toList());
	}

	/** Whether the player's own neck leaves a gap that the head's own neck would close. */
	private boolean hasGap(Model player)
	{
		List<Integer> other = headNeck();
		int[][] corners = HeadBuilder.corners(player);
		int[][] headCorners = HeadBuilder.corners(headModel);
		// Without a graphics plugin, the head's own neck would be drawn over hair that hangs around it.
		if (other.isEmpty() || !client.isGpu() && (hangsLow() || !isWhole(other, headCorners, headRestY)))
		{
			return false;
		}
		// The player's neck can also end too low, or have another shape at the top.
		float middle = neckBottom() - NECK_END;
		float most = client.isGpu() ? NECK_JOIN : NECK_GAP;
		Set<Integer> points = points(player, ownNeck);
		return !isWhole(ownNeck, corners, followed.getRestY()) || !meetsAllRound(player, other, most)
			|| points(headModel, other).stream().anyMatch(point -> headRestY[point] < middle && nearest(point, points, most) == -1);
	}

	/** Whether each edge the head's neck shares with the rest of the head is also on the player's own neck. */
	private boolean meetsAllRound(Model player, List<Integer> headNeck, float most)
	{
		Map<Integer, Integer> own = new HashMap<>();
		neckTop(player, headNeck, most).forEach((point, head) -> own.put(head, point));
		Set<Long> edges = edges(HeadBuilder.corners(player), shownNeck(player).stream());
		Set<Long> cut = edges(HeadBuilder.corners(headModel), headNeck.stream());
		cut.retainAll(edges(HeadBuilder.corners(headModel), roundNeck(headNeck).stream()));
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
		int[][] corners = HeadBuilder.corners(headModel);
		BitSet neck = new BitSet();
		BitSet points = new BitSet();
		headNeck.forEach(neck::set);
		points(headModel, headNeck).forEach(points::set);
		return IntStream.range(0, headExtras).filter(face -> headBase3[face] != -2 && !neck.get(face)
			&& (points.get(corners[0][face]) || points.get(corners[1][face]) || points.get(corners[2][face])))
			.boxed().collect(Collectors.toList());
	}

	private static Set<Integer> points(Model model, List<Integer> faces)
	{
		Set<Integer> points = new HashSet<>();
		for (int[] corner : HeadBuilder.corners(model))
		{
			faces.forEach(face -> points.add(corner[face]));
		}
		return points;
	}

	/**
	 * The faces of the player's own head that stay visible: the neck, and the chin's underside if the head has none.
	 */
	private List<Integer> shownNeck(Model player)
	{
		float[] restY = followed.getRestY();
		int[][] corners = HeadBuilder.corners(player);
		float line = neckLine();
		float end = hasChin() ? neckBottom() - NECK_END : line;
		return ownSkin.stream().filter(face -> cutAt > 0
			&& isNeck(restY[corners[0][face]], restY[corners[1][face]], restY[corners[2][face]], line, end))
			.boxed().collect(Collectors.toList());
	}

	/** Whether the head has hair that reaches the bottom of the neck. */
	private boolean hangsLow()
	{
		return !below(headModel, face -> face < headExtras && headBase3[face] != -2 && !headSkin[face], headRestY, neckBottom() - NECK_END).isEmpty();
	}

	/** Whether a neck goes all the way around: each edge from top to bottom is in two of its faces. */
	private boolean isWhole(List<Integer> neck, int[][] corners, float[] restY)
	{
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
		if (cutAt == 0 || keptFaces.isEmpty())
		{
			return;
		}
		if (gap)
		{
			neckFaces.addAll(ownNeck);
			neckFaces.forEach(followed::hide);
			return;
		}
		int[][] corners = HeadBuilder.corners(player);
		int[][] colours = HeadBuilder.colours(player);
		int[][] facing = HeadBuilder.facing(player);
		int[][] headCorners = HeadBuilder.corners(headModel);
		int[][] headColours = HeadBuilder.colours(headModel);
		int[][] headFacing = HeadBuilder.facing(headModel);
		boolean known = facing[0] != null && headFacing[0] != null;
		BitSet used = new BitSet();
		BitSet drawn = new BitSet();
		for (int face = 0; face < headBase3.length; face++)
		{
			for (int i = 0; i < headCorners.length && headBase3[face] != -2; i++)
			{
				drawn.set(face);
				used.set(headCorners[i][face]);
			}
		}
		HeadFaces.Ranges ranges = followed.getRanges();
		Map<Integer, Integer> top = neckTop(player, headNeck(), NECK_JOIN);
		Map<Integer, Integer> points = new HashMap<>();
		for (int face = 0; face < ranges.getFaceCount(); face++)
		{
			int spare = drawn.nextClearBit(0);
			if (!ranges.contains(face) || keptFaces.contains(face) || colours[2][face] == -2 || spare >= headBase3.length
				|| used.cardinality() + corners.length > headRestX.length)
			{
				continue;
			}
			drawn.set(spare);
			headUnlit[spare] = (short) built.getSkin();
			for (int i = 0; i < corners.length; i++)
			{
				int own = corners[i][face];
				Integer point = points.get(own);
				if (point == null)
				{
					point = used.nextClearBit(0);
					used.set(point);
					points.put(own, point);
					neckPairs.add(new int[]{point, own, followed.getRestY()[own] < neckBottom() - NECK_END ? top.getOrDefault(own, -1) : -1});
					neckOffsets.add(new float[3]);
					for (int axis = 0; axis < facing.length && known; axis++)
					{
						headFacing[axis][point] = facing[axis][own];
					}
				}
				headCorners[i][spare] = point;
				headColours[i][spare] = colours[i][face];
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
			&& orders[face] < HatLayers.BY_DISTANCE && shown[face] != -2 && !followed.getRanges().contains(face));
	}

	/** The player's neck points that meet the head within this distance, each with the head's point there. */
	private Map<Integer, Integer> neckTop(Model player, List<Integer> headNeck, float most)
	{
		Set<Integer> edge = points(headModel, headNeck);
		edge.retainAll(points(headModel, roundNeck(headNeck)));
		Set<Integer> neck = points(player, shownNeck(player));
		Map<Integer, Integer> joined = new HashMap<>();
		for (int point : edge)
		{
			// The bottom follows the body.
			int own = nearest(point, neck, headRestY[point] < neckBottom() - NECK_END ? most : NECK_GAP);
			if (own != -1)
			{
				joined.merge(own, point, (one, other) -> away(one, own) <= away(other, own) ? one : other);
			}
		}
		return joined;
	}

	/** The head's rest positions by axis, with the neck's joined points in place. */
	private float[][] restWithNeck()
	{
		float[][] head = {headRestX, headRestY, headRestZ};
		float[][] body = {followed.getRestX(), followed.getRestY(), followed.getRestZ()};
		float[][] at = {headRestX.clone(), headRestY.clone(), headRestZ.clone()};
		// A head's own neck keeps its place, as its offsets are from there.
		for (int i = 0; i < neckPairs.size() && !gap; i++)
		{
			int[] pair = neckPairs.get(i);
			for (int axis = 0; axis < at.length; axis++)
			{
				at[axis][pair[0]] = pair[2] != -1 ? head[axis][pair[2]] : body[axis][pair[1]] + neckOffsets.get(i)[axis];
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
		float[][] ownAt = {followed.getRestX(), followed.getRestY(), followed.getRestZ()};
		float[][] body = followed.getBody();
		float top = neckLine();
		for (float y : body[1])
		{
			top = Math.min(top, y);
		}
		SharedLight light = new SharedLight(top);
		int[][] headCorners = HeadBuilder.corners(headModel);
		int[][] headColours = HeadBuilder.colours(headModel);
		Set<Integer> neck = new HashSet<>(headNeck());
		// Only smooth faces share their light.
		for (int face = 0; face < headColours[2].length; face++)
		{
			if (headColours[2][face] < 0)
			{
				continue;
			}
			light.add(SharedLight.Part.WORN_HEAD, at, headCorners[0][face], headCorners[1][face], headCorners[2][face]);
			for (int i = 0; i < headCorners.length && (headBase3[face] == -2 || neck.contains(face)); i++)
			{
				light.addNeck(at, headCorners[i][face]);
			}
		}
		HeadFaces.Ranges ranges = followed.getRanges();
		int[][] corners = HeadBuilder.corners(player);
		int[][] colours = HeadBuilder.colours(player);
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

		int[][] facing = HeadBuilder.facing(headModel);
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
				headColours[i][face] = textured ? lightness(bright) : headUnlit[face] & 0xFF80 | lightness((headUnlit[face] & 127) * bright >> 7);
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
			for (int i = 0; i < corners.length && colours[2][face] >= 0 && (!ranges.contains(face) || isShown(face, colours[2])); i++)
			{
				int point = corners[i][face];
				int[] was = ownPoints.get(point) ? light.facing(SharedLight.Part.OWN_HEAD, ownAt, point) : null;
				int[] now = was == null ? null : meets.containsKey(point) ? light.facing(SharedLight.Part.WORN_HEAD, at, meets.get(point))
					: light.facing(SharedLight.Part.WORN_HEAD, ownAt, point);
				if (now == null || Arrays.equals(was, now))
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
				relit.add(new int[]{face, i, shade & ~127 | lightness(lightness), point, now[0], now[1], now[2]});
			}
		}
	}

	/** Whether a face of the player's own head shows, not counting the kept ones. */
	private boolean isShown(int face, int[] shown)
	{
		return followed.getRanges().contains(face) && shown[face] >= 0 && !keptFaces.contains(face);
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
		float[] restX = followed.getRestX();
		float[] restY = followed.getRestY();
		float[] restZ = followed.getRestZ();
		// The neck follows the body, not the head.
		int[] points = below(player, followed.getRanges()::contains, restY, -Float.MAX_VALUE).stream()
			.mapToInt(point -> point).filter(point -> restY[point] < neckBottom() - JAW_BOTTOM).toArray();
		int[] same = keptPlace == null ? new int[0] : Arrays.stream(keptPlace).flatMapToInt(place -> Arrays.stream(points)
			.filter(point -> restX[point] == place[0] && restY[point] == place[1] && restZ[point] == place[2]).limit(1)).toArray();
		if (same.length == 3)
		{
			keptPoints = same;
			return;
		}
		float[][] at = restWithNeck();
		int[] c3 = headModel.getFaceColors3();
		int[] best = new InsideHead(headModel, face -> c3[face] != -2 && headAlpha[face] == 0, at[0], at[1], at[2]).find(points, restX, restY, restZ);
		if (best != null)
		{
			keptPoints = best;
			keptPlace = Arrays.stream(best).mapToObj(point -> new float[]{restX[point], restY[point], restZ[point]}).toArray(float[][]::new);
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

	/** Gives the head the player's tint, mixed in like graphics plugins do. */
	private void copyTint(Model player)
	{
		int amount = player.getOverrideAmount();
		int hue = player.getOverrideHue();
		int saturation = player.getOverrideSaturation();
		int lightness = player.getOverrideLuminance();
		int tint = amount <= 0 ? 0 : amount << 24 | (hue & 0xFF) << 16 | (saturation & 0xFF) << 8 | lightness & 0xFF;
		if (tint == headTint)
		{
			return;
		}
		int[][] colours = HeadBuilder.colours(headModel);
		if (headTint == 0)
		{
			headShades = new int[][]{colours[0].clone(), colours[1].clone(), colours[2].clone()};
		}
		headTint = tint;
		short[] textures = headModel.getFaceTextures();
		for (int i = 0; i < colours.length; i++)
		{
			for (int face = 0; face < colours[i].length; face++)
			{
				int shade = headShades[i][face];
				// Negative values are marks, such as for hidden faces.
				boolean plain = tint == 0 || shade < 0 || textures != null && textures[face] != -1;
				colours[i][face] = plain ? shade : mixed(shade >> 10 & 63, hue, amount) << 10
					| mixed(shade >> 7 & 7, saturation, amount) << 7 | mixed(shade & 127, lightness, amount);
			}
		}
	}

	/** A shade with a player's tint. */
	static int tinted(int shade, Model player)
	{
		int amount = player.getOverrideAmount();
		return amount <= 0 ? shade : mixed(shade >> 10 & 63, player.getOverrideHue(), amount) << 10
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
		}
		Beard beard = config.beardBodyTypeA();
		ready &= beard.getNpcId() == -1 || loaded(beard.getNpcId(), beard.getPiece());
		Glasses glasses = config.glasses();
		ready &= glasses == Glasses.NONE || loaded(glasses.getNpcId(), glasses.getPiece());
		Earring earring = config.earring();
		ready &= earring == Earring.NONE || loaded(earring.getNpcId(), earring.getPiece());
		Pipe pipe = config.pipe();
		ready &= pipe == Pipe.NONE || loaded(pipe.getNpcId(), pipe.getPiece());
		// The elf ears' models.
		ready &= loaded(HeadBuilder.ELF, 0);
		if (ready)
		{
			preloaded = wanted;
		}
	}

	/** Whether an NPC's model piece and the standing pose are loaded. Asking starts loading them. */
	private boolean loaded(int npcId, int piece)
	{
		ModelData part = headBuilder.loadPiece(npcId, piece);
		Model lit = part == null ? null : part.light();
		return lit != null && PlayerBody.standingLoaded(client, lit);
	}

	/** The hair's main colour and shade packed into one int, or -1 if the player's aren't known. */
	private int hairColours(PlayerComposition composition, HairColour from)
	{
		if (from == HairColour.CUSTOM)
		{
			short main = gameColour(config.customHairColour());
			short shade = JagexColor.packHSL(JagexColor.unpackHue(main),
				Math.max(0, JagexColor.unpackSaturation(main) + SHADE_SATURATION),
				Math.min(JagexColor.LUMINANCE_MAX, JagexColor.unpackLuminance(main) + SHADE_LUMINANCE));
			return packHair(main, shade);
		}
		int setting = playerHair(composition);
		return setting == -1 ? -1 : packHair(HAIR_TONES[setting], HAIR_SHADES[setting]);
	}

	/**
	 * The game colour closest to a picked one, with hue and saturation rounded to the middle of the game's steps. The
	 * game shades by lightness alone, so the saturation is the one at HALF_SHADE.
	 */
	private static short gameColour(Color colour)
	{
		float[] hsb = Color.RGBtoHSB(colour.getRed(), colour.getGreen(), colour.getBlue(), null);
		float lightness = hsb[2] * (1 - hsb[1] / 2);
		float shaded = lightness * HALF_SHADE;
		float saturation = shaded == 0 ? 0 : (hsb[2] * HALF_SHADE - shaded) / Math.min(shaded, 1 - shaded);
		return JagexColor.packHSL(Math.min(JagexColor.HUE_MAX, (int) (hsb[0] * (JagexColor.HUE_MAX + 1))),
			Math.min(JagexColor.SATURATION_MAX, (int) (saturation * (JagexColor.SATURATION_MAX + 1))),
			Math.min(JagexColor.LUMINANCE_MAX, Math.round(lightness * (JagexColor.LUMINANCE_MAX + 1))));
	}

	private static int packHair(short main, short shade)
	{
		return (main & 0xFFFF) << 16 | shade & 0xFFFF;
	}

	/** The player's hair colour setting, or -1 if it isn't in the game's list. */
	private static int playerHair(PlayerComposition composition)
	{
		int[] colours = composition.getColors();
		int setting = colours == null || colours.length <= HAIR_SLOT ? -1 : colours[HAIR_SLOT];
		return setting >= 0 && setting < HAIR_TONES.length && setting < HAIR_SHADES.length ? setting : -1;
	}

	/** The player's skin colour, or -1 if it isn't in the game's list. */
	private static int playerSkin(PlayerComposition composition)
	{
		int[] colours = composition.getColors();
		int tone = colours == null || colours.length <= SKIN_SLOT ? -1 : colours[SKIN_SLOT];
		return tone >= 0 && tone < SKIN_TONES.length ? SKIN_TONES[tone] & 0xFFFF : -1;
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
		headRestX = Arrays.copyOf(model.getVerticesX(), count);
		headRestY = Arrays.copyOf(model.getVerticesY(), count);
		for (int i = 0; i < count; i++)
		{
			headRestY[i] += HEAD_DROP;
		}
		headRestZ = Arrays.copyOf(model.getVerticesZ(), count);
		headAlpha = model.getFaceTransparencies().clone();
		headFade = 0;
		headModel = model;
		headBase1 = model.getFaceColors1().clone();
		headBase2 = model.getFaceColors2().clone();
		headBase3 = model.getFaceColors3().clone();
		neckJoined = false;
		cutAt = NO_NECK_CUT.contains(look.getHead().getNpcId()) ? 0 : NECK_CUT;
		if (headObject == null)
		{
			headObject = new RuneLiteObject(client)
			{
				@Override
				public Model getModel()
				{
					if (this == headObject)
					{
						faceCamera();
					}
					return super.getModel();
				}
			};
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
		if (cutAt > 0 && !gap && !client.isGpu())
		{
			return;
		}
		float[] restX = followed.getRestX();
		float[] restY = followed.getRestY();
		float[] restZ = followed.getRestZ();
		int[][] corners = HeadBuilder.corners(player);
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
			for (int[] corner : corners)
			{
				float up = neckBottom() - restY[corner[face]];
				if (up > JAW_BOTTOM && up < JAW_TOP && restZ[corner[face]] > JAW_FRONT)
				{
					points.add(corner[face]);
				}
			}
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
					float area = (restX[b] - restX[a]) * (restZ[c] - restZ[a]) - (restX[c] - restX[a]) * (restZ[b] - restZ[a])
						+ (restX[a] + restX[b] + restX[c]) / 100;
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
		if (cutAt > 0 && !gap)
		{
			return;
		}
		// Hair can hang near the bottom of the neck, so this is only for corners that some hairstyles leave out.
		Set<Integer> neck = below(player, ownNeck::contains, followed.getRestY(), neckBottom() - NECK_END);
		Set<Integer> bottom = below(player, followed.getRanges()::contains, followed.getRestY(), neckBottom() - NECK_END);
		Set<Integer> neckCorners = gap ? points(headModel, headNeck()) : new HashSet<>();
		for (int point : below(headModel, face -> face < headExtras, headRestY, neckBottom() - SCARF_BOTTOM))
		{
			int own = nearest(point, neck, SCARF_JOIN);
			own = own == -1 ? nearest(point, bottom, SCARF_JOIN) : own;
			if (own != -1)
			{
				neckPairs.add(new int[]{point, own, -1});
				neckOffsets.add(!gap ? new float[3] : new float[]{headRestX[point] - followed.getRestX()[own],
					headRestY[point] - followed.getRestY()[own], headRestZ[point] - followed.getRestZ()[own]});
			}
			else if (neckCorners.contains(point))
			{
				attachToTop(player, point);
			}
		}
	}

	/** Attaches a bottom corner of a head's own neck to the player's top, for a hairstyle without that corner. */
	private void attachToTop(Model player, int point)
	{
		float[][] body = followed.getBody();
		float[] offset = null;
		int nearest = -1;
		double least = NECK_JOIN * NECK_JOIN;
		for (int corner = 0; corner < body[0].length; corner++)
		{
			float x = headRestX[point] - body[0][corner];
			float y = headRestY[point] - body[1][corner];
			float z = headRestZ[point] - body[2][corner];
			if (x * x + y * y + z * z <= least)
			{
				least = x * x + y * y + z * z;
				nearest = corner;
				offset = new float[]{x, y, z};
			}
		}
		int own = nearest == -1 ? -1 : followed.bodyPoint(player, nearest);
		if (own != -1)
		{
			neckPairs.add(new int[]{point, own, -1});
			neckOffsets.add(offset);
		}
	}

	/** The points of a model's wanted faces below a height while standing (y points down). */
	private static Set<Integer> below(Model model, IntPredicate wanted, float[] restY, float height)
	{
		Set<Integer> points = new HashSet<>();
		int[][] corners = HeadBuilder.corners(model);
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			for (int i = 0; i < corners.length && wanted.test(face); i++)
			{
				if (restY[corners[i][face]] > height)
				{
					points.add(corners[i][face]);
				}
			}
		}
		return points;
	}

	/** The nearest of the player's points to a point of the head while standing, or -1 if none is close enough. */
	private int nearest(int point, Set<Integer> others, float most)
	{
		int nearest = -1;
		double least = most * most;
		for (int other : others)
		{
			double away = away(point, other);
			if (away <= least)
			{
				least = away;
				nearest = other;
			}
		}
		return nearest;
	}

	/** The squared distance between a point of the head and one of the player's while standing. */
	private double away(int point, int other)
	{
		double x = headRestX[point] - followed.getRestX()[other];
		double y = headRestY[point] - followed.getRestY()[other];
		double z = headRestZ[point] - followed.getRestZ()[other];
		return x * x + y * y + z * z;
	}

	/** Whether a skin face with corners at these heights (y points down) is part of the neck, not the chin. */
	private static boolean isNeck(float a, float b, float c, float line, float end)
	{
		return Math.min(a, Math.min(b, c)) > line && Math.max(a, Math.max(b, c)) > end;
	}

	/** The bottom of the head's skin. */
	private float headBottom()
	{
		float bottom = -Float.MAX_VALUE;
		for (int face = 0; face < headBase3.length; face++)
		{
			if (headBase3[face] != -2 && headSkin[face])
			{
				bottom = Math.max(bottom, Math.max(headRestY[headModel.getFaceIndices1()[face]],
					Math.max(headRestY[headModel.getFaceIndices2()[face]], headRestY[headModel.getFaceIndices3()[face]])));
			}
		}
		return bottom;
	}

	/** Whether the head's chin has an underside of its own. */
	private boolean hasChin()
	{
		float line = neckLine();
		float end = headBottom() - NECK_END;
		double size = 0;
		for (int face = 0; face < headBase3.length; face++)
		{
			int a = headModel.getFaceIndices1()[face];
			int b = headModel.getFaceIndices2()[face];
			int c = headModel.getFaceIndices3()[face];
			if (headBase3[face] == -2 || !headSkin[face] || Math.min(headRestY[a], Math.min(headRestY[b], headRestY[c])) <= line
				|| isNeck(headRestY[a], headRestY[b], headRestY[c], line, end))
			{
				continue;
			}
			// The area seen from below.
			size += Math.abs((headRestX[b] - headRestX[a]) * (headRestZ[c] - headRestZ[a])
				- (headRestX[c] - headRestX[a]) * (headRestZ[b] - headRestZ[a])) / 2;
		}
		return size >= CHIN_SIZE;
	}

	/** Below this height (y points down) the player's own neck shows instead of the head's. */
	private float neckLine()
	{
		return neckBottom() - cutAt;
	}

	private int neckBottom()
	{
		return built.getHead().isBodyTypeB() ? NECK_BOTTOM_B : NECK_BOTTOM_A;
	}

	/** Puts an object where a player is. */
	static void place(RuneLiteObject object, Player player)
	{
		WorldView view = player.getWorldView();
		LocalPoint location = player.getLocalLocation();
		if (view == null || location == null)
		{
			// Removed at the start of the next frame, as the scene may be drawing now.
			return;
		}
		object.setLocation(location, view.getPlane());
		// setLocation doesn't set the height. Actors stand at their footprint's height plus any animation offset.
		object.setZ(footprintHeight(view, location, player.getFootprintSize()) - player.getAnimationHeightOffset());
		object.setOrientation(player.getCurrentOrientation());
	}

	/**
	 * The highest ground under an actor's footprint, moving up a level only at points on a bridge tile, unlike
	 * Perspective.getFootprintTileHeight.
	 */
	private static int footprintHeight(WorldView view, LocalPoint location, int size)
	{
		int x = location.getX();
		int y = location.getY();
		int plane = view.getPlane();
		int height = groundHeight(view, x, y, plane);
		if (size == 0)
		{
			return height;
		}
		int half = size / 2;
		int startX = (x - half >> Perspective.LOCAL_COORD_BITS) + 1;
		int startY = (y - half >> Perspective.LOCAL_COORD_BITS) + 1;
		int endX = x + half >> Perspective.LOCAL_COORD_BITS;
		int endY = y + half >> Perspective.LOCAL_COORD_BITS;
		for (int tileX = startX; tileX <= endX; tileX++)
		{
			for (int tileY = startY; tileY <= endY; tileY++)
			{
				height = Math.min(height, groundHeight(view, tileX << Perspective.LOCAL_COORD_BITS, tileY << Perspective.LOCAL_COORD_BITS, plane));
			}
		}
		height = Math.min(height, groundHeight(view, x - half, y - half, plane));
		height = Math.min(height, groundHeight(view, x - half, y + half, plane));
		height = Math.min(height, groundHeight(view, x + half, y - half, plane));
		height = Math.min(height, groundHeight(view, x + half, y + half, plane));
		return height;
	}

	/** The ground height at one point. A bridge's surface is stored one level above the level it's walked on. */
	private static int groundHeight(WorldView view, int x, int y, int plane)
	{
		int tileX = x >> Perspective.LOCAL_COORD_BITS;
		int tileY = y >> Perspective.LOCAL_COORD_BITS;
		boolean inScene = tileX >= 0 && tileY >= 0 && tileX < view.getSizeX() && tileY < view.getSizeY();
		if (inScene && plane < Constants.MAX_Z - 1
			&& (view.getTileSettings()[1][tileX][tileY] & Constants.TILE_FLAG_BRIDGE) != 0)
		{
			plane++;
		}
		return view.getTileHeight(x, y, plane);
	}

	/** Whether a model is the worn head. */
	boolean isHead(Model model)
	{
		return model == headModel;
	}

	private void hideObject()
	{
		if (headObject != null && client.isRuneLiteObjectRegistered(headObject))
		{
			client.removeRuneLiteObject(headObject);
		}
		headView = null;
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

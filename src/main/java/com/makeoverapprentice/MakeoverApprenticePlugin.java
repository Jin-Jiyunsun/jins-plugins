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
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Hides the player's own head and draws an NPC's head that copies its every move: the game
 * still animates the real head with the real body and gear, and each frame the NPC head is
 * moved the way the hidden head moved. Without one chosen it's a copy of the player's own head.
 */
@PluginDescriptor(
	name = "Makeover Apprentice",
	description = "Wear NPC hairstyles, beards, glasses, earrings and pipes that only you can see",
	tags = {"hair", "hairstyle", "head", "beard", "glasses", "earring", "pipe", "elf", "cosmetic", "transmog", "npc", "fashion"}
)
public class MakeoverApprenticePlugin extends Plugin
{
	// The standing pose puts the player's head this far below where it's modelled, so NPC heads go down too.
	private static final int HEAD_DROP = 2;

	// The game's skin tones, in the order of the player's skin colour setting (from the client).
	private static final short[] SKIN_TONES = {
		4550, 4537, 5681, 5673, 5790, 6806, 8076, 4574, 17050, 0, 127, -31821, -17991, 918
	};
	// Which of the player's colour settings is skin.
	private static final int SKIN_SLOT = 4;

	// What the game turns the two colours hair is modelled in into (main colour and shade, see HeadBuilder), in
	// the order of the player's hair colour setting (from the client's two player colour tables).
	private static final short[] HAIR_TONES = {
		6798, 107, 10283, 16, 4797, 7744, 5799, 4634, -31839, 22433, 2983, -11343, 8, 5281, 10438, 3650,
		-27322, -21845, 200, 571, 908, 21830, 28946, -15701, -14010, -22122, 937, 8130, -13422, 30385
	};
	private static final short[] HAIR_SHADES = {
		6554, 115, 10304, 28, 5702, 7756, 5681, 4510, -31835, 22437, 2859, -11339, 16, 5157, 10446, 3658,
		-27314, -21965, 472, 580, 784, 21966, 28950, -15697, -14002, -22116, 945, 8144, -13414, 30389
	};
	// Which of the player's colour settings is hair.
	private static final int HAIR_SLOT = 0;
	// How the second hair shade differs from the main colour, as in nearly all of the game's own pairs.
	private static final int SHADE_SATURATION = -1;
	private static final int SHADE_LUMINANCE = 10;
	// How light picked colours are taken to be drawn, see gameColour.
	private static final float HALF_SHADE = 0.75f;

	// How long the last hat stays on while another is loading, in client cycles of 20 ms. Also how many frames the player's own
	// hair gets to load.
	private static final int HAT_LOADING = 50;

	// How far down the player's neck goes in the standing pose on each body type, whatever their hair and beard.
	private static final int NECK_BOTTOM_A = -162;
	private static final int NECK_BOTTOM_B = -159;
	// How far above that the head's skin starts being hidden.
	private static final int NECK_CUT = 10;
	// The neck's faces all reach down to within this of the bottom of the skin. The chin's underside stays above it.
	private static final float NECK_END = 4.5f;
	// How far above the bottom of the neck the back of the jaw is, up to the ears, and how far to the front (less is further).
	private static final float JAW_BOTTOM = 7;
	private static final float JAW_TOP = 15.5f;
	private static final float JAW_FRONT = -12;
	// How many faces of the player's own head are kept at most, so they outweigh those of the neck.
	private static final int KEPT = 12;
	// How far behind the player's neck its copy is.
	private static final double NECK_BEHIND = 0.5;
	// How large the underside of a head's chin is at least. Some beards have hardly any, and the player's own stays there.
	private static final int CHIN_SIZE = 20;
	// How far apart points of the head and the player's neck can be and still be where the two meet.
	private static final float NECK_JOIN = 2;
	// How far apart those can be without a slit where the two can't be joined.
	private static final float NECK_GAP = 0.5f;
	// How far above the bottom of the player's neck the bottom corners of a neck that a head keeps are at most, and how far
	// from its corners. Some of the players' hairstyles have those a little lower at the back.
	private static final float SCARF_BOTTOM = 2;
	private static final float SCARF_JOIN = 3;
	// Heads with a neck of their own to keep, such as with a scarf on, so the player's stays hidden: by NPC id.
	private static final Set<Integer> NO_NECK_CUT = new HashSet<>(Arrays.asList(
		NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP
	));

	// How long the game hasn't put the player in the scene before they count as hidden, in client cycles of 20 ms: once it has
	// since the last loading, and before that, as 117 HD draws them without telling for about a second after logging in.
	private static final int GONE = 5;
	private static final int GONE_LOADING = 150;

	// Where interfaces show the player's own model.
	private static final int[] PLAYER_MODELS = {
		InterfaceID.Equipment.CONTENTS_MODEL2,
		InterfaceID.Bankmain.WORNITEMS_CONTAINER_MODEL0,
		InterfaceID.Makeover.PLAYER_MODEL,
		InterfaceID.PlayerDesign.PLAYER,
		InterfaceID.LeagueSummary.PLAYER_MODEL_GRAPHIC,
		InterfaceID.HcSummary.PLAYER_MODEL_GRAPHIC
	};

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
	private HeadBuilder headBuilder;

	@Inject
	private DialogueHead dialogueHead;

	@Inject
	private PlayerBody body;

	// Whether the head is set up and shown this frame, so the draw hook may move it.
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
					place(player);
				}
			}
			return true;
		}
	};

	// What the head was last built to look like, or null if the game's own shows.
	private Look built;
	// The neck cut for that head, or 0 if it keeps its own neck.
	private int cutAt;
	// Whether it uses its own neck anyway, as the player's has a gap where their hair covers it.
	private boolean gap;
	// Which faces of the player's model are the skin of their own head, and which their neck; and for how many frames it has
	// gone by colour, as the models that tell for sure are still loading, or 0 once it's known.
	private BitSet ownSkin = new BitSet();
	private int skinTries;
	private List<Integer> ownNeck = new ArrayList<>();
	// Points of the head's neck, each with the point of the player's own neck it goes along with, and the one of the head it's
	// joined to instead, or -1.
	private final List<int[]> neckPairs = new ArrayList<>();
	// How far from that point each of them is, for a neck that's used in place of the player's.
	private final List<float[]> neckOffsets = new ArrayList<>();
	// The faces of the player's own neck that are drawn with the head instead.
	private final List<Integer> neckFaces = new ArrayList<>();
	// The points of that copy, if the player's own still shows in front of it.
	private int[] neckCopy = new int[0];
	// Corners of the player's faces that are lit again: the face, which corner, its shade, the point there and which way that faces.
	private final List<int[]> relit = new ArrayList<>();
	// Some of their head's that stay, turned to go where the worn head covers them, and the points they go to. See findKept.
	private final List<Integer> keptFaces = new ArrayList<>();
	private int[] keptPoints;
	// Where that is while standing, for as long as the same head is worn; null if it hasn't been looked for yet.
	private float[][] keptPlace;
	// The head's colours as it was lit, before the neck is joined to it, and whether that's done.
	// What colour each of its faces has without light.
	private short[] headUnlit;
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
	// The points of the player's hat on it.
	private int[] hatPoints = new int[0];
	// Or its layers if it's on their own hair.
	private HatLayers hatLayers;
	// The worn head: a still copy moved every frame, its unmoved positions kept apart.
	private RuneLiteObject headObject;
	// The world it was put in: the main one, or a boat's own.
	private WorldView headView;
	private Model headModel;
	private float[] headRestX;
	private float[] headRestY;
	private float[] headRestZ;
	// The head's own see-through values, and the fade last copied from the player's head on top.
	private byte[] headAlpha;
	private int headFade;

	// Which of the game's models of the player it follows.
	private PlayerBody.Found followed;
	// The graphics plugin that drew the last frame, or null.
	private DrawCallbacks renderer;
	// The tint on the head, as the four numbers of the game's, and its colours without.
	private int headTint;
	private int[][] headShades;
	// Whether the game has put the player in the scene in the last frame, and since the last loading; and when it last had.
	private boolean added;
	private boolean everAdded;
	private int lastAdded;
	private boolean gone;
	// Whether there's an NPC that's a copy of the player.
	private boolean copied;
	// The choices for which everything has been loaded ahead of time, see preload.
	private List<Object> preloaded;

	// Whether an interface shows the player as well, and whether the last scene was drawn.
	private boolean inInterface;
	private boolean sceneDrawn;
	private final Overlay afterScene = new AfterScene(this::showPlayer);
	// The colours another plugin or the server has given the headgear, and the equipment id of what they're for.
	private ColorTextureOverride headgearColours;
	private int colouredHeadgear;

	@Override
	protected void startUp()
	{
		renderCallbackManager.register(drawCallback);
		overlayManager.add(dialogueHead);
		overlayManager.add(afterScene);
	}

	@Override
	protected void shutDown()
	{
		renderCallbackManager.unregister(drawCallback);
		overlayManager.remove(dialogueHead);
		overlayManager.remove(afterScene);
		clientThread.invoke(() ->
		{
			dialogueHead.show(null);
			clear();
			headBuilder.forget();
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// A scene load drops the drawn head, so it's added again afterwards; the player's own head stays
		// hidden meanwhile, as the scene is still drawn while loading. That can be some frames after loading
		// starts, so it's added again at the end too. Hopping and logging out start over.
		GameState state = event.getGameState();
		added = false;
		everAdded = false;
		lastAdded = client.getGameCycle();
		gone = false;
		if (state == GameState.LOADING || state == GameState.LOGGED_IN)
		{
			hideObject();
		}
		else if (state == GameState.HOPPING || state == GameState.LOGIN_SCREEN)
		{
			clear();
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

	/** Whether there's an NPC in a world, or on a boat there, that has the player's own model, as in some cutscenes. */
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
	 * Takes note of whether the game puts the player in the scene. It doesn't while the server hides them, but the worn head
	 * is an object of its own.
	 *
	 * @param drawn whether the last scene was drawn at all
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
		dialogueHead.show(transformed() ? null : built == null || isBare(built) ? ownEyes() : built);
	}

	/** Whether a look is the player's own head with nothing added. In dialogue the game's then stays, but for its eyes. */
	private static boolean isBare(Look look)
	{
		return look.getHead().isNone() && look.getGlasses() == Glasses.NONE && look.getEarring() == Earring.NONE
			&& look.getPipe() == Pipe.NONE && !look.isElfEars();
	}

	/** Whether the player has been turned into something else, such as a monkey, whose head dialogue shows then. */
	private boolean transformed()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		return composition != null && composition.getTransformedNpcId() != -1;
	}

	/**
	 * Once the scene is drawn, puts the headgear back, so other plugins never find it gone. If an interface shows the player,
	 * it gets their own head too.
	 */
	private void showPlayer()
	{
		sceneDrawn = true;
		body.putGearBack();
		if (inInterface)
		{
			body.showHead();
		}
	}

	/** Whether an interface shows the player's own model, such as the one with their equipment bonuses. */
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
		lookForPlayer(drawn);
		inInterface = isInInterface();
		tracking = false;
		// If the last scene hasn't been drawn, such as while it's loading.
		body.putGearBack();

		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (composition == null)
		{
			clear();
			preload();
			return;
		}
		rememberColours(composition);
		// A copy has the player's own model, so without a head too if that's hidden.
		Look look = gone || copied ? null : wantedLook(composition);
		if (look == null || renderer != client.getDrawCallbacks()
			|| built != null && built.getHead().isBodyTypeB() != look.getHead().isBodyTypeB())
		{
			// Between the two body types it starts over, and for another graphics plugin, as 117 HD lights models by what
			// the game only keeps of those made while it's on.
			clear();
		}
		renderer = client.getDrawCallbacks();
		// The last one stays on while another is still loading.
		if (look == null || !look.equals(built) && !build(look) && built == null)
		{
			return;
		}

		if (inInterface && !drawn)
		{
			// It covers the scene, so there's nothing to hide.
			body.showHead();
			return;
		}
		PlayerBody.Found found = inInterface ? body.dressFully(player, composition) : body.dress(player, composition);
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
			// The neck is copied as the game has it.
			found.restore();
			findSkin(model, composition);
			gap = cutAt > 0 && hasGap(model);
			findKept(model);
			hideOwnHead(model, composition);
			attachNeck(model);
			neckJoined = false;
		}
		else if (!found.isHidden())
		{
			hideOwnHead(model, composition);
			neckFaces.forEach(found::hide);
		}
		joinNeck(model);
		found.relight(model, relit);
		for (int i = 0; i < keptFaces.size(); i++)
		{
			// Every other one faces the other way.
			found.turn(model, keptFaces.get(i), keptPoints[0], keptPoints[1 + i % 2], keptPoints[2 - i % 2]);
		}
		track(player, model);
		if (view != headView)
		{
			// Still registered then, but in the old world.
			hideObject();
		}
		if (!client.isRuneLiteObjectRegistered(headObject))
		{
			client.registerRuneLiteObject(headObject);
			headView = view;
		}
		tracking = true;
	}

	/**
	 * What the player's head is to look like: a chosen one, or a copy of their own. Null leaves the game's.
	 */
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
			// Such headgear covers most of the head, and without a body there's nothing to put one on, so it stays as the
			// game shows it.
			return null;
		}
		boolean elfEars = config.ears() == Ears.ELVEN;
		if (own)
		{
			// A copy of it can only be made with known hair and colours. A transmog plugin can hide a helmet that hides
			// the hair, and then there's none.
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
			// Its models can't be told, such as after a game update, so all stays as the game shows it.
			return null;
		}
		int ownBeard = PlayerBody.worn(composition, KitType.JAW);
		ownBeard = headBuilder.beardFaces(ownBeard, composition.getGender() == 1) == 0 ? 0 : ownBeard;
		// Masks and the like leave no beard, as in the game.
		boolean covered = ownBeard == 0 && PlayerBody.headgear(composition) != 0;
		Beard beard = covered ? Beard.NONE : own || head.isBodyTypeB() ? Beard.OWN : config.beardBodyTypeA();
		// A chosen head always takes the player's skin colour, or the NPC's own if the player's isn't a known tone.
		return new Look(head, playerSkin(composition), hairColours(composition, own ? HairColour.OWN : config.hairColour()),
			beard, beard == Beard.OWN ? ownBeard : 0,
			glasses, gameColour(config.glassesColour()) & 0xFFFF,
			earring, config.earringSide(), gameColour(config.earringColour()) & 0xFFFF,
			pipe, gameColour(config.pipeColour()) & 0xFFFF,
			gameColour(config.eyeColour()) & 0xFFFF, elfEars, hat);
	}

	/**
	 * The player's own head with only its eyes in another colour, for dialogue while nothing is worn. Headgear that
	 * hides the hair can still show the eyes. Null if there's nothing to change.
	 */
	@Nullable
	private Look ownEyes()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		short colour = gameColour(config.eyeColour());
		if (composition == null || colour == HeadBuilder.BASE_EYES
			|| !chosenHead(composition).isNone() && !PlayerBody.hidesHair(composition))
		{
			return null;
		}
		return new Look(ownHead(composition), playerSkin(composition), hairColours(composition, HairColour.OWN),
			Beard.NONE, 0, Glasses.NONE, 0, Earring.NONE, EarringSide.BOTH, 0, Pipe.NONE, 0, colour & 0xFFFF, false, null);
	}

	/** The head chosen for the player's body type. Each has its own list, as heads made for the other one don't fit. */
	private Head chosenHead(PlayerComposition composition)
	{
		return composition.getGender() == 0 ? config.headBodyTypeA() : config.headBodyTypeB();
	}

	/**
	 * The headgear the player has on, or null. While it's still loading the last one stays
	 * on for a moment, as in the game.
	 */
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

	/** The colours that what's in a slot has instead of its own, or null. */
	@Nullable
	private short[] colours(PlayerComposition composition, KitType slot)
	{
		ColorTextureOverride override = composition.getColorTextureOverride(slot);
		short[] colours = override == null ? null : override.getColorToReplaceWith();
		boolean another = slot == KitType.HEAD && PlayerBody.headgear(composition) != colouredHeadgear;
		return colours == null || another ? null : colours.clone();
	}

	/**
	 * Remembers which headgear the colours in its place are for, which is what was there when they came. A transmog
	 * plugin can swap it for another, and one that colours items then leaves them there for a while.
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

	/** The player's own head, with all that shows on it in dialogue in the game's order: headgear, hair and beard. */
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
		return new OwnHead(composition.getGender() == 1, worn, colours);
	}

	/**
	 * Moves the head to match the player's own and puts it where the player stands. Done at the
	 * start of the frame. The draw hook then only places it again, as the player's position can still
	 * move in between (smoothed movement while walking) but their pose can't.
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
		place(player);
		if ((hatPoints.length > 0 || hatLayers != null || neckCopy.length > 0) && client.isGpu())
		{
			double[] camera = Viewpoint.camera(client, player.getWorldView(), headObject);
			Viewpoint.bringForward(headModel, neckCopy, camera, -NECK_BEHIND);
			if (hatLayers != null)
			{
				hatLayers.place(headModel, camera);
			}
			else
			{
				Viewpoint.bringForward(headModel, hatPoints, camera, Viewpoint.HAT_NEARER);
			}
		}
		// A measured model keeps its bounds until it's moved this way, so they'd stay as on the first frame.
		headModel.translate(0, 0, 0);
		headModel.calculateBoundsCylinder();
	}

	/** Makes the worn head and the player's own neck pass for one. */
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
		headTint = 0;
		neckJoined = true;
	}

	/**
	 * Hides the skin faces of the head's neck, below the neck line, where the player's own neck shows
	 * instead. NPC necks face mostly down, away from the light, and come out a flat dark colour.
	 */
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

	/** Finds out which faces of the player's own head are skin, and which of those their neck. */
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

	/** Whether the player's own neck leaves a gap that the head's own doesn't, as some hairstyles leave out what they cover. */
	private boolean hasGap(Model player)
	{
		List<Integer> other = headNeck();
		int[][] corners = HeadBuilder.corners(player);
		int[][] headCorners = HeadBuilder.corners(headModel);
		// Without a graphics plugin, the head's own would be drawn over hair that hangs round it, which covers the gap anyway.
		if (other.isEmpty() || !client.isGpu() && (hangsLow() || !isWhole(other, headCorners, headRestY)))
		{
			return false;
		}
		// It can also end too low to reach the head, or have another shape there.
		float middle = neckBottom() - NECK_END;
		float most = client.isGpu() ? NECK_JOIN : NECK_GAP;
		Set<Integer> points = points(player, ownNeck);
		return !isWhole(ownNeck, corners, followed.getRestY()) || !meetsAllRound(player, other, most)
			|| points(headModel, other).stream().anyMatch(point -> headRestY[point] < middle && nearest(point, points, most) == -1);
	}

	/** Whether each edge that the head's neck shares with the rest of it is one of the player's own neck too. */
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

	/** Two points as one number, whichever comes first. */
	private static long edge(int one, int other)
	{
		return (long) Math.min(one, other) << 32 | Math.max(one, other);
	}

	/** The faces of the head, hair and all, that have a point in common with its neck. */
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

	/** The faces of the player's own head that show with the worn one: their neck, and what's under their chin if the head has nothing there. */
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

	/** Whether the head has hair that hangs down to the bottom of the neck. */
	private boolean hangsLow()
	{
		return !below(headModel, face -> face < headExtras && headBase3[face] != -2 && !headSkin[face], headRestY, neckBottom() - NECK_END).isEmpty();
	}

	/** Whether these faces of a neck go all the way round: each edge from its top to its bottom is in two of them. */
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
	 * Has the player's own neck drawn with the head: its faces are copied into ones of the head that never show. With a collar
	 * on it's hidden on the player, so graphics plugins fit the copy into that. Else it stays, and the game paints it over
	 * strings and capes. Without a graphics plugin there's no copy, as the head is drawn over all of the player.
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
			// Theirs stays, so the game paints it over strings and capes, and the copy goes right behind it to close the seam.
			neckFaces.clear();
			neckCopy = points.values().stream().mapToInt(point -> point).toArray();
		}
		neckFaces.forEach(followed::hide);
	}

	/** Whether the player has something on that the game draws as late as the head, such as a skillcape's collar. */
	private boolean hasCollar(Model player)
	{
		byte[] orders = player.getFaceRenderPriorities();
		int[] shown = player.getFaceColors3();
		return orders != null && IntStream.range(0, player.getFaceCount()).anyMatch(face -> orders[face] >= HeadBuilder.HEAD_PRIORITY
			&& orders[face] < HatLayers.BY_DISTANCE && shown[face] != -2 && !followed.getRanges().contains(face));
	}

	/** The points of the player's neck that meet the head, no further off than this, with the head's own there. */
	private Map<Integer, Integer> neckTop(Model player, List<Integer> headNeck, float most)
	{
		Set<Integer> edge = points(headModel, headNeck);
		edge.retainAll(points(headModel, roundNeck(headNeck)));
		Set<Integer> neck = points(player, shownNeck(player));
		Map<Integer, Integer> joined = new HashMap<>();
		for (int point : edge)
		{
			// The bottom goes along with the body.
			int own = nearest(point, neck, headRestY[point] < neckBottom() - NECK_END ? most : NECK_GAP);
			if (own != -1)
			{
				joined.merge(own, point, (one, other) -> away(one, own) <= away(other, own) ? one : other);
			}
		}
		return joined;
	}

	/** Where the head's points are at rest along each axis, those of the neck included. */
	private float[][] restWithNeck()
	{
		float[][] head = {headRestX, headRestY, headRestZ};
		float[][] body = {followed.getRestX(), followed.getRestY(), followed.getRestZ()};
		float[][] at = {headRestX.clone(), headRestY.clone(), headRestZ.clone()};
		for (int i = 0; i < neckPairs.size(); i++)
		{
			int[] pair = neckPairs.get(i);
			for (int axis = 0; axis < at.length; axis++)
			{
				at[axis][pair[0]] = pair[2] != -1 ? head[axis][pair[2]] : body[axis][pair[1]] + neckOffsets.get(i)[axis];
			}
		}
		return at;
	}

	/**
	 * Has the head lit along with the body where the two meet, and the neck, as in the game, where they're one model. The body
	 * is lit again there as well, as it has the light of the player's own hair.
	 */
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
				// Their neck, if there's no copy of it.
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
				// For faces with a texture the game has the light only.
				boolean textured = textures != null && textures[face] != -1;
				int bright = SharedLight.brightness(way);
				headColours[i][face] = textured ? lightness(bright) : headUnlit[face] & 0xFF80 | lightness((headUnlit[face] & 127) * bright >> 7);
				for (int axis = 0; axis < facing.length && facing[0] != null; axis++)
				{
					facing[axis][point] = way[axis];
				}
			}
		}
		// Where the player's own neck meets the head, it gets the light that has there.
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
				// What colour it has without light is only known for skin. Else it's told from the light it had.
				boolean isSkin = shade >> 7 == skin >> 7 && (shade & 127) == lightness((skin & 127) * before >> 7);
				int lightness = isSkin ? (skin & 127) * bright >> 7 : Math.round((shade & 127) * (float) bright / Math.max(1, before));
				relit.add(new int[]{face, i, shade & ~127 | lightness(lightness), point, now[0], now[1], now[2]});
			}
		}
	}

	/** Whether a face of the player's own head shows, not counting the two that are kept. */
	private boolean isShown(int face, int[] shown)
	{
		return followed.getRanges().contains(face) && shown[face] >= 0 && !keptFaces.contains(face);
	}

	/** What the game makes of a lightness. */
	private static int lightness(int lightness)
	{
		return Math.max(2, Math.min(126, lightness));
	}

	/** Moves the faces that are kept to where the worn head covers them best, if it does anywhere. */
	private void coverKept(Model player)
	{
		if (keptFaces.isEmpty() || !client.isGpu())
		{
			return;
		}
		float[] restX = followed.getRestX();
		float[] restY = followed.getRestY();
		float[] restZ = followed.getRestZ();
		// The neck goes along with the body, not with the head.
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
		int[] best = new InsideHead(headModel, face -> c3[face] != -2, at[0], at[1], at[2]).find(points, restX, restY, restZ);
		if (best != null)
		{
			keptPoints = best;
			keptPlace = Arrays.stream(best).mapToObj(point -> new float[]{restX[point], restY[point], restZ[point]}).toArray(float[][]::new);
		}
	}

	/**
	 * Fades the NPC head as the player's hidden head is faded: some animations, such as teleports,
	 * fade the player out by making their faces see-through rather than by moving them. The game can also have all of the
	 * player see-through.
	 */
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

	/** How see-through two such values are together, where 255 is fully. */
	private static int stack(int a, int b)
	{
		return 255 - (255 - a) * (255 - b) / 255;
	}

	/** Gives the head the tint that the game has put over the player, mixed in as graphics plugins do. */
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
				// Numbers below 0 are marks, such as for faces that aren't drawn.
				boolean plain = tint == 0 || shade < 0 || textures != null && textures[face] != -1;
				colours[i][face] = plain ? shade : mixed(shade >> 10 & 63, hue, amount) << 10
					| mixed(shade >> 7 & 7, saturation, amount) << 7 | mixed(shade & 127, lightness, amount);
			}
		}
	}

	/** Part of the way from one to another, in 128ths; -1 for the other leaves it. */
	private static int mixed(int from, int to, int part)
	{
		return to == -1 ? from : from + (part * (to - from) >> 7);
	}

	/**
	 * Asks for the chosen heads' and add-ons' models and the standing pose before the player appears, such
	 * as on the login screen. loadModelData gives nothing while a model is still loading, so a head first
	 * built at login would otherwise leave the player's own head showing for a moment.
	 */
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
		// For elf ears.
		ready &= loaded(HeadBuilder.ELF, 0);
		if (ready)
		{
			preloaded = wanted;
		}
	}

	/** Whether an NPC's model piece is there, and the standing pose to put it in; asking makes them load. */
	private boolean loaded(int npcId, int piece)
	{
		ModelData part = headBuilder.loadPiece(npcId, piece);
		Model lit = part == null ? null : part.light();
		return lit != null && PlayerBody.standingLoaded(client, lit);
	}

	/**
	 * The hair colours to give the head, main colour and shade packed into one int, or -1 if the player's
	 * aren't known.
	 */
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
	 * The game's colour that looks most like a picked one. JagexColor.rgbToHSL rounds up, which turns each hue by a step.
	 * The game shades by lightness alone, which makes pale colours garish, so the saturation is the one in half shade.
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

	/** The player's hair colour setting, or -1 for one outside the game's hair colour lists. */
	private static int playerHair(PlayerComposition composition)
	{
		int[] colours = composition.getColors();
		int setting = colours == null || colours.length <= HAIR_SLOT ? -1 : colours[HAIR_SLOT];
		return setting >= 0 && setting < HAIR_TONES.length && setting < HAIR_SHADES.length ? setting : -1;
	}

	/** The player's skin colour, or -1 for one outside the game's skin tone list. */
	private static int playerSkin(PlayerComposition composition)
	{
		int[] colours = composition.getColors();
		int tone = colours == null || colours.length <= SKIN_SLOT ? -1 : colours[SKIN_SLOT];
		return tone >= 0 && tone < SKIN_TONES.length ? SKIN_TONES[tone] & 0xFFFF : -1;
	}

	/** Builds the head and takes its unmoved positions and colours. Returns false if it isn't available (yet). */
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
		hatPoints = worn.getHat();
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
			headObject = client.createRuneLiteObject();
		}
		headObject.setModel(model);
		built = look;
		keptPlace = null;
		return true;
	}

	/**
	 * Finds some faces of the player's own head to keep, half of them facing each way, and where to have them: across the back of the
	 * jaw, inside it, unless coverKept finds a better place. The game and graphics plugins draw arms and what's held before or
	 * after a cape by how far away the faces of the head are, and with none of those, capes would cover them.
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
		// The largest triangle there is between those points, seen from above; of two mirrored ones always the same.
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

	/**
	 * Hides the player's own head, except their neck: its skin faces below the neck line stay, as the
	 * game shades them and keeps them on the body; the new head's skin is hidden there instead.
	 */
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
		// If headgear is left on, the model starts with it.
		int hat = headBuilder.hatFaces(PlayerBody.headgear(composition), built.getHead().isBodyTypeB());
		for (int face = 0; face < hat && face < ranges.getHairStart(); face++)
		{
			followed.hide(face);
		}
	}

	/**
	 * Has the bottom of a neck that the head keeps go along with the player's own, which is in the same place while
	 * standing. That stays on the body, while the head turns and nods.
	 */
	private void attachNeck(Model player)
	{
		neckPairs.clear();
		neckOffsets.clear();
		if (cutAt > 0 && !gap)
		{
			return;
		}
		// Hair can hang near the bottom of the neck, so that's only for corners that some hairstyles leave out.
		Set<Integer> neck = below(player, ownNeck::contains, followed.getRestY(), neckBottom() - NECK_END);
		Set<Integer> bottom = below(player, followed.getRanges()::contains, followed.getRestY(), neckBottom() - NECK_END);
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
		}
	}

	/** The points of a model's wanted faces that are below a height while standing (y points down). */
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

	/** Which of these points of the player's is nearest to a point of the head while standing, or -1 if none is this near. */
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

	/** The square of how far a point of the head is from one of the player's while standing. */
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

	/** How far down the head's skin goes. */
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

	/** Whether the head's chin has an underside of its own among the skin below the neck line. */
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
			// Seen from below.
			size += Math.abs((headRestX[b] - headRestX[a]) * (headRestZ[c] - headRestZ[a])
				- (headRestX[c] - headRestX[a]) * (headRestZ[b] - headRestZ[a])) / 2;
		}
		return size >= CHIN_SIZE;
	}

	/** Below this height (y points down) the player's own neck shows instead of the new head's. */
	private float neckLine()
	{
		return neckBottom() - cutAt;
	}

	private int neckBottom()
	{
		return built.getHead().isBodyTypeB() ? NECK_BOTTOM_B : NECK_BOTTOM_A;
	}

	private void place(Player player)
	{
		WorldView view = player.getWorldView();
		LocalPoint location = player.getLocalLocation();
		if (view == null || location == null)
		{
			// Taken out of the scene at the start of the next frame; not here, as this may run while it's drawn.
			return;
		}
		headObject.setLocation(location, view.getPlane());
		// setLocation leaves the height alone. Actors stand at their footprint's height, lifted by any
		// animation height offset, as RuneLite's own model outlines place them.
		headObject.setZ(footprintHeight(view, location, player.getFootprintSize()) - player.getAnimationHeightOffset());
		headObject.setOrientation(player.getCurrentOrientation());
	}

	/**
	 * The highest ground under an actor's footprint, as Perspective.getFootprintTileHeight works it out,
	 * but moving up a level only at the points that are on a bridge tile themselves, as the game does.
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

	/**
	 * The ground height at one point. A bridge's surface is stored one level above the level it's walked on.
	 */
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

package com.makeoverapprentice;

import com.google.inject.Provides;
import java.awt.Color;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.ColorTextureOverride;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Renderable;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.kit.KitType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Hides the player's own head and draws an NPC's head that copies its every move: the game
 * still animates the real head with the real body and gear, and each frame the NPC head is
 * moved the way the hidden head moved. Glasses and an earring can also go on the player's own
 * head, which then stays, and they follow it the same way.
 */
@PluginDescriptor(
	name = "Makeover Apprentice",
	description = "Wear the head and hair of a non-player character",
	tags = {"hair", "hairstyle", "head", "cosmetic", "transmog", "npc", "fashion"}
)
public class MakeoverApprenticePlugin extends Plugin
{
	// The standing pose puts the player's head this far below where it's modelled, so NPC heads go down too.
	private static final int HEAD_DROP = 2;
	// In that pose, points of the player's own head below this height (y points down) can belong to the neck, which
	// bends with the body.
	private static final int NECK_TOP = -174;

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

	// How far above the player's chin the head's skin starts being hidden.
	private static final int NECK_CUT = 10;
	// Heads whose own neck looks right, so they keep it and the player's stays hidden: by NPC id.
	private static final Set<Integer> NO_NECK_CUT = new HashSet<>(Arrays.asList(
		NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP
	));

	// Stand-in hairstyles (kit ids) per body type, used when headgear has emptied the hair slot.
	private static final int STAND_IN_HAIR_A = 0;
	private static final int STAND_IN_HAIR_B = 45;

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

	// Whether the head is set up and shown this frame, so the draw hook may move it.
	private boolean tracking;
	private final RenderCallback drawCallback = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			if (tracking && !ui)
			{
				Player player = client.getLocalPlayer();
				if (renderable == player)
				{
					place(player);
				}
			}
			return true;
		}
	};

	// What the head was last built to look like, or null if nothing is worn.
	private Look built;
	// The neck cut for that head, or 0 if it keeps its own neck.
	private int cutAt;
	// The head's baked colours before any brightness match, and whether the match is done.
	private int[] headBase1;
	private int[] headBase2;
	private int[] headBase3;
	private boolean skinMatched;
	// Which of the head's faces are skin.
	private boolean[] headSkin;
	private int headExtras;
	// Which faces of the player's own hair and beard are drawn with it instead, see WornHead.
	private boolean[] replaced;
	// The points of those faces that are where the player's own are, and which of the player's model those are.
	private int[] seam = new int[0];
	private int[] ownSeam = new int[0];
	// The NPC head, or what the player's own wears: a still copy moved every frame, its unmoved positions kept apart.
	private RuneLiteObject headObject;
	// The world it was put in: the main one, or a boat's own.
	private WorldView headView;
	private Model headModel;
	// For the debug plugin: the NPC head as last built, and the player's own head faces.
	static Model debugHeadModel;
	static HeadFaces.Ranges debugRanges;
	private float[] headRestX;
	private float[] headRestY;
	private float[] headRestZ;
	// The head's own see-through values, and the fade last copied from the player's head on top.
	private byte[] headAlpha;
	private int headFade;

	// How far from the player it stands, see Occlusion.
	private int offsetX;
	private int offsetY;

	// The player's own head, hidden unless it's worn, and how it is followed.
	private int appearance;
	// The game tick a search for the player's own head last failed on, to try again on the next one.
	private int failedTick = -1;
	private HeadFaces.Ranges ranges;
	private HeadFit fit;
	// The colours of the model the head was last found in, which are others once the game has rebuilt it, and
	// what they were before the head was hidden, or null if it isn't.
	private int[] ownColours;
	private int[] savedColours;
	// Whether a graphics plugin drew the last frame.
	private boolean gpu;
	// How far out and how high the points of the player's own head are while standing, by vertex of their animated
	// model, and the lowest of them, for the neck line.
	private float[] ownRestX;
	private float[] ownRestY;
	private float ownBottom;

	// The choices for which everything has been loaded ahead of time, see preload.
	private String preloaded;

	// Headgear taken off, and a stand-in hairstyle put on when headgear had hidden the hair.
	private int removedHeadgear;
	private int addedHair;

	@Override
	protected void startUp()
	{
		renderCallbackManager.register(drawCallback);
		overlayManager.add(dialogueHead);
	}

	@Override
	protected void shutDown()
	{
		renderCallbackManager.unregister(drawCallback);
		overlayManager.remove(dialogueHead);
		clientThread.invoke(() ->
		{
			dialogueHead.show(null);
			clear();
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (MakeoverApprenticeConfig.GROUP.equals(event.getGroup()))
		{
			clientThread.invoke(this::clear);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// A scene load drops the drawn head, so it's added again afterwards; the player's own head stays
		// hidden meanwhile, as the scene is still drawn while loading. That can be some frames after loading
		// starts, so it's added again at the end too. Hopping and logging out start over.
		GameState state = event.getGameState();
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
	public void onBeforeRender(BeforeRender event)
	{
		wearHead();
		dialogueHead.show(transformed() ? null : built);
	}

	/** Whether the player has been turned into something else, such as a monkey, whose head dialogue shows then. */
	private boolean transformed()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		return composition != null && composition.getTransformedNpcId() != -1;
	}

	/** Shows the chosen head on the player for this frame, or what their own head wears. */
	private void wearHead()
	{
		tracking = false;

		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (composition == null)
		{
			clear();
			preload();
			return;
		}
		Look look = wantedLook(composition);
		if (look == null || gpu != client.isGpu() || built != null && built.getHead().isNone() != look.getHead().isNone())
		{
			// Between a chosen head and their own, such as by changing body type, it starts over.
			clear();
		}
		gpu = client.isGpu();
		if (look == null)
		{
			return;
		}
		if (!look.equals(built) && !build(look))
		{
			return;
		}

		boolean own = look.getHead().isNone();
		if (!own)
		{
			dressHead(composition);
		}
		int now = Arrays.hashCode(composition.getEquipmentIds()) * 31 + Arrays.hashCode(composition.getColors());
		Model model = player.getModel();
		if (model == null)
		{
			hideObject();
			return;
		}
		boolean retry = fit == null && failedTick != client.getTickCount();
		if (now != appearance || retry || ownColours != null && model.getFaceColors3() != ownColours)
		{
			// New look, the game rebuilt the model, or the last try failed: find the head again.
			showOwnHead();
			ownColours = null;
			appearance = now;
			fit = null;
			if (!standingLoaded(model))
			{
				// Tried again next frame.
				hideObject();
				return;
			}
			if (!follow(player))
			{
				failedTick = client.getTickCount();
				hideObject();
				return;
			}
			model = player.getModel();
			if (model == null || model.getFaceCount() != ranges.getFaceCount())
			{
				fit = null;
				failedTick = client.getTickCount();
				hideObject();
				return;
			}
			// These are shared with the game's stored model, so they last until it's rebuilt.
			ownColours = model.getFaceColors3();
			if (!own)
			{
				hideOwnHead(model);
			}
			else
			{
				joinEars(model);
			}
			skinMatched = false;
		}
		if (fit == null)
		{
			hideObject();
			return;
		}

		if (!own)
		{
			joinNeck(model);
		}
		WorldView view = player.getWorldView();
		if (view == null || player.getLocalLocation() == null)
		{
			hideObject();
			return;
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
	 * What the player's head is to look like: a chosen one, or their own if it's to wear something. Null leaves
	 * their own as it is.
	 */
	@Nullable
	private Look wantedLook(PlayerComposition composition)
	{
		// Each body type has its own list, as heads made for the other one don't fit.
		Head head = composition.getGender() == 0 ? config.headBodyTypeA() : config.headBodyTypeB();
		Glasses glasses = config.glasses();
		Earring earring = config.earring();
		boolean own = head.isNone();
		// On their own head the ears have to be in a known skin colour.
		boolean elfEars = config.elfEars() && (!own || playerSkin(composition) != -1);
		if (own)
		{
			// Headgear that hides the hair covers the ears and much of the face too.
			if (glasses == Glasses.NONE && earring == Earring.NONE && !elfEars
				|| hidesHair(composition) || composition.getTransformedNpcId() != -1)
			{
				return null;
			}
			head = ownHead(composition);
		}
		else if (config.keepHelmets() && hidesHair(composition))
		{
			return null;
		}
		// A chosen head always takes the player's skin colour, or the NPC's own if the player's isn't a known tone.
		return new Look(head, playerSkin(composition), hairColours(composition, own ? HairColour.OWN : config.hairColour()),
			glasses, gameColour(config.glassesColour()),
			earring, config.earringSide(), gameColour(config.earringColour()),
			elfEars);
	}

	/** The player's own head, with all that shows on it in dialogue in the game's order: headgear, hair and beard. */
	private static OwnHead ownHead(PlayerComposition composition)
	{
		KitType[] slots = {KitType.HEAD, KitType.HAIR, KitType.JAW};
		int[] worn = new int[slots.length];
		short[][] colours = new short[slots.length][];
		for (int i = 0; i < slots.length; i++)
		{
			worn[i] = composition.getEquipmentIds()[slots[i].getIndex()];
			ColorTextureOverride override = composition.getColorTextureOverride(slots[i]);
			short[] replaced = override == null ? null : override.getColorToReplaceWith();
			colours[i] = replaced == null ? null : replaced.clone();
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
		fit.fit(model.getVerticesX(), model.getVerticesY(), model.getVerticesZ());
		fit.apply(headRestX, headRestY, headRestZ,
			headModel.getVerticesX(), headModel.getVerticesY(), headModel.getVerticesZ(), headRestX.length);
		for (int i = 0; i < seam.length; i++)
		{
			// To the last decimal, or the ground shows through between them.
			headModel.getVerticesX()[seam[i]] = model.getVerticesX()[ownSeam[i]];
			headModel.getVerticesY()[seam[i]] = model.getVerticesY()[ownSeam[i]];
			headModel.getVerticesZ()[seam[i]] = model.getVerticesZ()[ownSeam[i]];
		}
		copyFade(model);
		offsetX = 0;
		offsetY = 0;
		place(player);
		if (built.getHead().isNone())
		{
			// Shows what was hidden on the last frame.
			System.arraycopy(headBase3, 0, headModel.getFaceColors3(), 0, headBase3.length);
			if (!client.isGpu())
			{
				Occlusion occlusion = new Occlusion(client, player.getWorldView(), headObject);
				occlusion.hide(headModel, model);
				int[] offset = occlusion.bringNearer(headModel);
				offsetX = offset[0];
				offsetY = offset[1];
				place(player);
			}
		}
		// A measured model keeps its bounds until it's moved this way, so they'd stay as on the first frame.
		headModel.translate(0, 0, 0);
		headModel.calculateBoundsCylinder();
	}

	/** Makes the worn head and the player's own neck pass for one. */
	private void joinNeck(Model model)
	{
		if (skinMatched)
		{
			return;
		}
		matchSkinBrightness(model);
		hideNeckStub();
		skinMatched = true;
	}

	/**
	 * Shifts the brightness of the head's skin faces so their average matches the skin on the
	 * player's body (neck, arms, hands) as the game baked it, which is what the head is seen against.
	 */
	private void matchSkinBrightness(Model player)
	{
		int[] c1 = headModel.getFaceColors1();
		int[] c2 = headModel.getFaceColors2();
		int[] c3 = headModel.getFaceColors3();
		System.arraycopy(headBase1, 0, c1, 0, c1.length);
		System.arraycopy(headBase2, 0, c2, 0, c2.length);
		System.arraycopy(headBase3, 0, c3, 0, c3.length);
		if (built.getSkin() == -1)
		{
			return;
		}
		// Only by its colour can the skin on the player's own model be told apart.
		int hueSat = built.getSkin() >> 7;
		int[] playerColours = player.getFaceColors1();
		int own = averageLightness(player, face -> !ranges.contains(face) && playerColours[face] >> 7 == hueSat);
		int head = averageLightness(headModel, face -> headSkin[face] && face < headExtras);
		if (own < 0 || head < 0 || own == head)
		{
			return;
		}
		int shift = own - head;
		for (int face = 0; face < c1.length; face++)
		{
			if (c3[face] == -2 || !headSkin[face])
			{
				continue;
			}
			c1[face] = brighten(c1[face], shift);
			if (c3[face] != -1)
			{
				c2[face] = brighten(c2[face], shift);
				c3[face] = brighten(c3[face], shift);
			}
		}
	}

	/**
	 * Hides the head's skin faces that sit wholly below the neck line, where the player's own neck shows
	 * instead. NPC necks face mostly down, away from the light, and come out a flat dark colour.
	 */
	private void hideNeckStub()
	{
		if (cutAt <= 0)
		{
			return;
		}
		float chin = neckLine();
		int[] a = headModel.getFaceIndices1();
		int[] b = headModel.getFaceIndices2();
		int[] c = headModel.getFaceIndices3();
		int[] c3 = headModel.getFaceColors3();
		for (int face = 0; face < c3.length; face++)
		{
			if (c3[face] != -2 && headSkin[face]
				&& headRestY[a[face]] > chin && headRestY[b[face]] > chin && headRestY[c[face]] > chin)
			{
				c3[face] = -2;
			}
		}
	}

	/** Average lightness of those of a model's drawn faces that are wanted, from their first two corners; -1 if none. */
	private static int averageLightness(Model model, IntPredicate wanted)
	{
		int[] c1 = model.getFaceColors1();
		int[] c2 = model.getFaceColors2();
		int[] c3 = model.getFaceColors3();
		long total = 0;
		int count = 0;
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			if (c3[face] == -2 || !wanted.test(face))
			{
				continue;
			}
			total += c1[face] & 127;
			count++;
			// A face in a single flat colour only has the first.
			if (c3[face] != -1)
			{
				total += c2[face] & 127;
				count++;
			}
		}
		return count == 0 ? -1 : (int) Math.round((double) total / count);
	}

	private static int brighten(int colour, int shift)
	{
		return colour & ~127 | Math.max(0, Math.min(127, (colour & 127) + shift));
	}

	/**
	 * Fades the NPC head as the player's hidden head is faded: some animations, such as teleports,
	 * fade the player out by making their faces see-through rather than by moving them.
	 */
	private void copyFade(Model player)
	{
		byte[] target = headModel.getFaceTransparencies();
		if (headAlpha == null || target == null)
		{
			return;
		}
		int fade = 0;
		byte[] playerAlpha = player.getFaceTransparencies();
		if (playerAlpha != null)
		{
			int total = 0;
			int count = 0;
			for (int face = 0; face < ranges.getFaceCount() && face < playerAlpha.length; face++)
			{
				if (ranges.contains(face))
				{
					total += playerAlpha[face] & 0xFF;
					count++;
				}
			}
			fade = count == 0 ? 0 : total / count;
		}
		if (fade == headFade)
		{
			return;
		}
		headFade = fade;
		for (int face = 0; face < target.length && face < headAlpha.length; face++)
		{
			// 255 is fully see-through; stack the fade on the face's own see-through value.
			int own = headAlpha[face] & 0xFF;
			target[face] = (byte) (255 - (255 - own) * (255 - fade) / 255);
		}
	}

	/**
	 * Asks for the chosen heads' and add-ons' models and the standing pose before the player appears, such
	 * as on the login screen. loadModelData gives nothing while a model is still loading, so a head first
	 * built at login would otherwise leave the player's own head showing for a moment.
	 */
	private void preload()
	{
		String wanted = config.headBodyTypeA() + "/" + config.headBodyTypeB() + "/" + config.glasses() + "/" + config.earring();
		if (wanted.equals(preloaded))
		{
			return;
		}
		boolean ready = headBuilder.loadFaces();
		for (Head head : new Head[]{config.headBodyTypeA(), config.headBodyTypeB()})
		{
			for (int piece : head.getPieces())
			{
				ready &= loaded(head.getNpcId(), piece);
			}
		}
		Glasses glasses = config.glasses();
		ready &= glasses == Glasses.NONE || loaded(glasses.getNpcId(), glasses.getPiece());
		Earring earring = config.earring();
		ready &= earring == Earring.NONE || loaded(earring.getNpcId(), earring.getPiece());
		// For elf ears, and without a graphics plugin for anything the player's own head wears.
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
		return lit != null && standingLoaded(lit);
	}

	/**
	 * The hair colours to give the head, main colour and shade packed into one int, or -1 if the player's
	 * aren't known.
	 */
	private int hairColours(PlayerComposition composition, HairColour from)
	{
		if (from == HairColour.CUSTOM)
		{
			short main = JagexColor.rgbToHSL(config.customHairColour().getRGB(), 1.0);
			short shade = JagexColor.packHSL(JagexColor.unpackHue(main),
				Math.max(0, JagexColor.unpackSaturation(main) + SHADE_SATURATION),
				Math.min(JagexColor.LUMINANCE_MAX, JagexColor.unpackLuminance(main) + SHADE_LUMINANCE));
			return packHair(main, shade);
		}
		int setting = playerHair(composition);
		return setting == -1 ? -1 : packHair(HAIR_TONES[setting], HAIR_SHADES[setting]);
	}

	/** The game's version of a colour setting. */
	private static int gameColour(Color colour)
	{
		return JagexColor.rgbToHSL(colour.getRGB(), 1.0) & 0xFFFF;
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
	static int playerSkin(PlayerComposition composition)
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
		headExtras = worn.getExtras();
		// What of their own it replaces has to be found again.
		appearance = 0;
		replaced = worn.getReplaced();
		int count = model.getVerticesCount();
		headRestX = Arrays.copyOf(model.getVerticesX(), count);
		headRestY = Arrays.copyOf(model.getVerticesY(), count);
		for (int i = 0; i < count; i++)
		{
			headRestY[i] += HEAD_DROP;
		}
		headRestZ = Arrays.copyOf(model.getVerticesZ(), count);
		byte[] alpha = model.getFaceTransparencies();
		headAlpha = alpha == null ? null : alpha.clone();
		headFade = 0;
		headModel = model;
		debugHeadModel = model;
		headBase1 = model.getFaceColors1().clone();
		headBase2 = model.getFaceColors2().clone();
		headBase3 = model.getFaceColors3().clone();
		skinMatched = false;
		cutAt = NO_NECK_CUT.contains(look.getHead().getNpcId()) ? 0 : NECK_CUT;
		if (headObject == null)
		{
			headObject = client.createRuneLiteObject();
		}
		headObject.setModel(model);
		built = look;
		return true;
	}

	/**
	 * Whether the game has loaded the standing pose; asking makes it load. Until then it quietly poses
	 * the player in their weapon's stance instead.
	 */
	private boolean standingLoaded(Model model)
	{
		int count = model.getVerticesCount();
		float[] before = Arrays.copyOf(model.getVerticesY(), count);
		Model posed = client.applyTransformations(model, client.loadAnimation(AnimationID.HUMAN_READY), 0, null, 0);
		return !Arrays.equals(before, 0, count, posed.getVerticesY(), 0, count);
	}

	/**
	 * Finds the player's own head faces and takes their positions in the standing pose, by briefly
	 * putting the player in it. Returns false if there's no head to follow, such as under a helmet
	 * that hides it.
	 */
	private boolean follow(Player player)
	{
		ranges = HeadFaces.find(player);
		Model model = player.getModel();
		// Without hair there's no head to follow; dressHead normally makes sure there is some.
		if (ranges == null || ranges.getHairEnd() == ranges.getHairStart()
			|| model == null || model.getFaceCount() != ranges.getFaceCount())
		{
			return false;
		}
		int[] corners = ranges.corners(model);
		int vertices = model.getVerticesCount();

		int animation = player.getAnimation();
		int animationFrame = player.getAnimationFrame();
		int pose = player.getPoseAnimation();
		int poseFrame = player.getPoseAnimationFrame();
		IntPredicate smoothing = client.getAnimationInterpolationFilter();
		HeadFaces.Ranges restRanges;
		Model rest;
		try
		{
			// Not the weapon's own stance, as some hold the head to one side.
			player.setAnimation(-1);
			player.setPoseAnimation(AnimationID.HUMAN_READY);
			player.setPoseAnimationFrame(0);
			// Animation smoothing would mix in some of the next frame.
			client.setAnimationInterpolationFilter(null);
			// Many animations take held items out of the model or show others, which moves the head's faces
			// to another place in it, so they're found again without the animation.
			restRanges = HeadFaces.find(player);
			rest = player.getModel();
		}
		finally
		{
			client.setAnimationInterpolationFilter(smoothing);
			player.setAnimation(animation);
			player.setAnimationFrame(animationFrame);
			player.setPoseAnimation(pose);
			player.setPoseAnimationFrame(poseFrame);
		}
		if (restRanges == null || rest == null || rest.getFaceCount() != restRanges.getFaceCount())
		{
			return false;
		}
		int[] restCorners = restRanges.corners(rest);
		if (restCorners.length != corners.length)
		{
			return false;
		}

		// The head itself is the same in both, so its corners pair up in order.
		float[] restX = new float[vertices];
		float[] restY = new float[vertices];
		float[] restZ = new float[vertices];
		for (int i = 0; i < corners.length; i++)
		{
			restX[corners[i]] = rest.getVerticesX()[restCorners[i]];
			restY[corners[i]] = rest.getVerticesY()[restCorners[i]];
			restZ[corners[i]] = rest.getVerticesZ()[restCorners[i]];
		}
		ownRestX = restX;
		ownRestY = restY;
		ownBottom = (float) Arrays.stream(corners).mapToDouble(point -> restY[point]).max().orElse(0);
		// Only what's above the neck tells how the head itself moves.
		fit = HeadFit.of(Arrays.stream(corners).distinct().filter(point -> restY[point] < NECK_TOP).toArray(), restX, restY, restZ);
		return fit != null;
	}

	/**
	 * Whether the player wears headgear that hides their hair: the game then sends their look with the
	 * hair slot empty. Also true once dressHead has swapped such headgear for a stand-in hairstyle.
	 */
	private boolean hidesHair(PlayerComposition composition)
	{
		int[] ids = composition.getEquipmentIds();
		return addedHair != 0
			|| ids[KitType.HEAD.getIndex()] >= PlayerComposition.ITEM_OFFSET && ids[KitType.HAIR.getIndex()] == 0;
	}

	/**
	 * Takes headgear off, as it clips through the new head. Headgear that hid the hair leaves the
	 * hair slot empty, so a stand-in hairstyle goes on to give the head something to follow;
	 * it's hidden with the rest of the player's own head.
	 */
	private void dressHead(PlayerComposition composition)
	{
		int[] ids = composition.getEquipmentIds();
		int headSlot = KitType.HEAD.getIndex();
		int hairSlot = KitType.HAIR.getIndex();
		boolean changed = false;
		if (ids[headSlot] != 0)
		{
			removedHeadgear = ids[headSlot];
			ids[headSlot] = 0;
			changed = true;
		}
		if (ids[hairSlot] == 0)
		{
			addedHair = PlayerComposition.KIT_OFFSET + (composition.getGender() == 0 ? STAND_IN_HAIR_A : STAND_IN_HAIR_B);
			ids[hairSlot] = addedHair;
			changed = true;
		}
		if (changed)
		{
			composition.setHash();
		}
	}

	/** Puts back what dressHead changed, unless the game has already sent a fresh look. */
	private void undressHead()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (composition != null && (removedHeadgear != 0 || addedHair != 0))
		{
			int[] ids = composition.getEquipmentIds();
			boolean changed = false;
			if (removedHeadgear != 0 && ids[KitType.HEAD.getIndex()] == 0)
			{
				ids[KitType.HEAD.getIndex()] = removedHeadgear;
				changed = true;
			}
			if (addedHair != 0 && ids[KitType.HAIR.getIndex()] == addedHair)
			{
				ids[KitType.HAIR.getIndex()] = 0;
				changed = true;
			}
			if (changed)
			{
				composition.setHash();
			}
		}
		removedHeadgear = 0;
		addedHair = 0;
	}

	/**
	 * Hides the player's own head, except their neck: skin faces wholly below the neck line stay, as the
	 * game shades them and keeps them on the body; the new head's skin is hidden there instead.
	 */
	private void hideOwnHead(Model model)
	{
		debugRanges = ranges;
		int skinHueSat = built.getSkin() == -1 ? -1 : built.getSkin() >> 7;
		float line = neckLine();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int[] c1 = model.getFaceColors1();
		int[] colours = model.getFaceColors3();
		savedColours = colours.clone();
		for (int face = 0; face < ranges.getFaceCount(); face++)
		{
			if (!ranges.contains(face))
			{
				continue;
			}
			boolean neck = skinHueSat >= 0 && cutAt > 0 && (c1[face] >> 7) == skinHueSat
				&& ownRestY[a[face]] > line && ownRestY[b[face]] > line && ownRestY[c[face]] > line;
			if (!neck)
			{
				// The game's mark for a face that isn't drawn.
				colours[face] = -2;
			}
		}
	}

	/**
	 * Makes elf ears one with the player's own head: hides their own ears, which are drawn flat with the elf ears
	 * instead. Without a graphics plugin the flat ones would be painted over all that's in front of them, so then their
	 * own stay.
	 */
	private void joinEars(Model model)
	{
		seam = new int[0];
		ownSeam = new int[0];
		int hair = ranges.getHairEnd() - ranges.getHairStart();
		if (replaced == null || hair + ranges.getJawEnd() - ranges.getJawStart() != replaced.length)
		{
			return;
		}
		savedColours = ownColours.clone();
		int[][] corners = {headModel.getFaceIndices1(), headModel.getFaceIndices2(), headModel.getFaceIndices3()};
		int[][] ownCorners = {model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
		Map<Integer, Integer> meeting = new HashMap<>();
		for (int face = 0; face < replaced.length; face++)
		{
			if (!replaced[face])
			{
				continue;
			}
			int ownFace = face < hair ? ranges.getHairStart() + face : ranges.getJawStart() + face - hair;
			if (headSkin[face])
			{
				// Hair on their ears stays, as it would come loose from the rest. The flat copy goes under it.
				ownColours[ownFace] = -2;
			}
			for (int i = 0; i < corners.length; i++)
			{
				int point = corners[i][face];
				int ownPoint = ownCorners[i][ownFace];
				// Not those that have been pressed in.
				if (Math.abs(headRestX[point] - ownRestX[ownPoint]) < 0.1f)
				{
					meeting.put(point, ownPoint);
				}
			}
		}
		seam = meeting.keySet().stream().mapToInt(point -> point).toArray();
		ownSeam = Arrays.stream(seam).map(meeting::get).toArray();
	}

	/** Below this height (y points down) the player's own neck shows instead of the new head's. */
	private float neckLine()
	{
		return ownBottom - cutAt;
	}

	private void showOwnHead()
	{
		if (savedColours != null)
		{
			System.arraycopy(savedColours, 0, ownColours, 0, savedColours.length);
			savedColours = null;
		}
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
		headObject.setLocation(location.plus(offsetX, offsetY), view.getPlane());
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
		seam = new int[0];
		ownSeam = new int[0];
		if (headObject == null && savedColours == null && removedHeadgear == 0 && addedHair == 0)
		{
			return;
		}
		hideObject();
		showOwnHead();
		undressHead();
		tracking = false;
		headObject = null;
		headModel = null;
		built = null;
		fit = null;
		ranges = null;
		ownColours = null;
		appearance = 0;
		failedTick = -1;
	}

	@Provides
	MakeoverApprenticeConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(MakeoverApprenticeConfig.class);
	}
}

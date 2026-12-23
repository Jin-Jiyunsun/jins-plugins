package com.barbershop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPCComposition;
import net.runelite.api.gameval.NpcID;

/** Puts a head's model together from its NPC's pieces, with everything its look changes. */
@Slf4j
class HeadBuilder
{
	// The game's lighting for players and NPCs.
	private static final int AMBIENT = 64;
	private static final int CONTRAST = 850;
	private static final int LIGHT_X = -30;
	private static final int LIGHT_Y = -50;
	private static final int LIGHT_Z = -30;

	// The colour skin is modelled in; the game swaps it for a skin tone.
	static final short BASE_SKIN = 4550;
	// The two colours hair (and beards) are modelled in.
	static final short BASE_HAIR = 6798;
	static final short BASE_HAIR_SHADE = -10304;

	// Hair and beards that are in the base hair colour in the world but not in dialogue: NPC id to the colour they're
	// in there.
	private static final Map<Integer, Short> OTHER_HAIR = new HashMap<>();
	static
	{
		// Angus's moustache.
		OTHER_HAIR.put(NpcID.WYRMSCRAIG_VILLAGER_2, (short) 6674);
	}

	// Heads with hair modelled under a hat that is its own piece: NPC id to the hat's piece, always left out,
	// as hats don't belong in a hairstyle.
	private static final Map<Integer, Integer> HAT_PIECES = new HashMap<>();
	static
	{
		HAT_PIECES.put(NpcID.SAILING_CREW_GENERIC_2_WORLD, 6);
		HAT_PIECES.put(NpcID.RED_ROCK_CAPTAIN, 1);
	}

	// Earrings built into heads that aren't offered in the Earring setting (it has a look-alike), still hidden so
	// heads come without earrings: NPC id, piece, the earring's colours. Teicuh's pair is the same as Gem.
	private static final Object[][] OTHER_EARRINGS = {
		{NpcID.TAL_TEKLAN_RUNE_TRADER, 0, new short[]{2733}},
	};

	// Heads that always keep their own glasses, in the world and in dialogue: NPC id to which they are. The Glasses
	// setting doesn't change them, as their chathead has the glasses built in.
	static final Map<Integer, Glasses> OWN_GLASSES = new HashMap<>();
	static
	{
		OWN_GLASSES.put(NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP, Glasses.ROUND);
	}

	// Elf ears come from Gwyna's head, in the world and in dialogue: they're all of her skin that reaches further out
	// to the side than this, in the world's units.
	static final int ELF = NpcID.SAILING_BT_TRIAL_MASTER_3_1OP;
	private static final int ELF_EAR_REACH = 10;
	// How far out the side of her head is, where the ears start.
	private static final int EAR_ROOT = 8;
	// The ears of body type A's heads in the world are this much further out, down and back than those of type B's,
	// which hers and all earrings are made for.
	private static final int EARS_OUT_A = 2;
	private static final int EARS_DOWN_A = -3;
	private static final int EARS_BACK_A = -5;
	// Heads that elf ears aren't added to: two elves with their own, and a hood they'd stick out through.
	private static final Set<Integer> NO_ELF_EARS = new HashSet<>(Arrays.asList(
		NpcID.PORT_TASK_MASTER_PRIFDDINAS,
		NpcID.SAILING_BT_TRIAL_MASTER_3_1OP,
		NpcID._100_PIRATE
	));

	// Chathead models of the glasses and hats the heads are worn without, left out in dialogue too.
	private static final Set<Integer> CHATHEAD_EXTRAS = new HashSet<>(Arrays.asList(
		69, // Romeo's Santa hat, at Christmas
		78, // Reldo's glasses, also Fortunato's
		59025, // Crew Registrar's monocle
		59023, // Eleanor's glasses
		59990, // Receptionist (Red Rock)'s glasses
		59009, // Adventurer Ada's hat
		59984, // Captain Maclean's hat
		59822 // Mercenary (Port Roberts)'s hat
	));

	// Other earrings and headgear built into chathead models that the heads are worn without, hidden in dialogue
	// too: model id to the colours only their faces use.
	private static final Map<Integer, short[]> BUILT_INTO_CHATHEADS = new HashMap<>();
	static
	{
		// Auburn citizen (rich woman)'s earrings
		BUILT_INTO_CHATHEADS.put(56373, new short[]{2993});
		// Auburn, Kastori and Tal Teklan rich men's earrings
		BUILT_INTO_CHATHEADS.put(56381, new short[]{2993});
		// Litlihui's fan of feathers and its frame
		BUILT_INTO_CHATHEADS.put(56374, new short[]{-26073, -26063, -25049, -25039, 3870, 4527, 4535, 4787, 5648, 5815});
	}

	// The draw order most faces of heads in the world have; hats and glasses come after.
	private static final byte HEAD_PRIORITY = 6;

	// Chatheads are modelled this many times larger than heads in the world, round a point further down and back.
	private static final int CHATHEAD_SIZE = 5;
	private static final int CHATHEAD_DOWN = 877;
	private static final int CHATHEAD_BACK = 8;
	// The draw order most chathead faces have; that of heads in the world would put them on top of everything.
	private static final byte CHATHEAD_PRIORITY = 1;
	// ModelData.scale's value for the size a model already has.
	private static final int SAME_SIZE = 128;

	// Moves the glasses down and back on top of their own offsets; set by the debug plugin while measuring.
	static int glassesNudgeDown;
	static int glassesNudgeBack;

	private final Client client;

	@Inject
	HeadBuilder(Client client)
	{
		this.client = client;
	}

	/**
	 * The head as worn in the world, or if it's the player's own only what's put on it, which has to be something.
	 *
	 * @return null if one of its models isn't available (yet)
	 */
	@Nullable
	WornHead build(Look look)
	{
		Head head = look.getHead();
		Glasses glasses = look.getGlasses();
		Earring earring = look.getEarring();
		int[] models = head.isNone() ? new int[0] : pieceModels(head);
		ModelData[] parts = load(models);
		ModelData[] worn = load(
			pieceModel(glasses.getNpcId(), glasses.getPiece()),
			pieceModel(earring.getNpcId(), earring.getPiece()),
			addsElfEars(look) ? pieceModel(ELF, 0) : -1);
		if (parts == null || worn == null)
		{
			return null;
		}
		Map<Integer, short[]> builtIn = new HashMap<>();
		for (Object[] other : OTHER_EARRINGS)
		{
			builtIn.put(pieceModel((int) other[0], (int) other[1]), (short[]) other[2]);
		}
		for (Earring other : Earring.values())
		{
			builtIn.put(pieceModel(other.getNpcId(), other.getPiece()), other.getColours());
		}
		boolean bodyB = head.isBodyTypeB();
		ModelData fitted = moved(worn[0],
			(bodyB ? glasses.getDownB() : glasses.getDownA()) + glassesNudgeDown,
			(bodyB ? glasses.getBackB() : glasses.getBackA()) + glassesNudgeBack);
		ModelData joined = parts.length == 0 ? null : client.mergeModels(parts);
		boolean[] hidden = earringFaces(models, parts, builtIn);
		if (worn[2] != null)
		{
			boolean[] ears = elfEars(worn[2], ELF_EAR_REACH);
			ModelData elf = bodyB ? worn[2].shallowCopy().cloneVertices() : toEarsA(worn[2]);
			joined = swapEars(joined, elf, ears, bodyB ? EAR_ROOT : EAR_ROOT + EARS_OUT_A);
			hidden = join(hidden, ears);
		}
		Unlit unlit = join(look, joined, hidden, fitted, bodyB || worn[1] == null ? worn[1] : toEarsA(worn[1]));
		// Lit as the game lights characters, not as items on the ground or icons.
		Model model = hide(unlit.data.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z), unlit.hidden);
		// Some NPCs have hair that's drawn before the rest, so it falls behind their body. On just a head, that would
		// only make its far side and what it wears show through the hair.
		byte[] priorities = model.getFaceRenderPriorities();
		for (int face = 0; priorities != null && face < model.getFaceCount(); face++)
		{
			priorities[face] = (byte) Math.max(HEAD_PRIORITY, priorities[face]);
		}
		return new WornHead(model, unlit.skin);
	}

	/** The head as shown in dialogue, or null if one of its models isn't available (yet). */
	@Nullable
	Chathead buildChathead(Look look)
	{
		Head head = look.getHead();
		NPCComposition npc = client.getNpcDefinition(head.getNpcId());
		int[] models = npc == null ? null : npc.getChatheadModels();
		if (models != null && !OWN_GLASSES.containsKey(head.getNpcId()))
		{
			models = Arrays.stream(models).filter(model -> !CHATHEAD_EXTRAS.contains(model)).toArray();
		}
		Glasses glasses = look.getGlasses();
		Earring earring = look.getEarring();
		boolean fromWorld = earring.getChatPiece() == -1;
		ModelData[] parts = load(models);
		ModelData[] worn = load(
			chatheadModel(glasses.getNpcId(), glasses.getChatPiece()),
			fromWorld ? pieceModel(earring.getNpcId(), earring.getPiece()) : chatheadModel(earring.getNpcId(), earring.getChatPiece()),
			addsElfEars(look) ? chatheadModel(ELF, 0) : -1);
		if (parts == null || worn == null)
		{
			return null;
		}
		Map<Integer, short[]> builtIn = new HashMap<>(BUILT_INTO_CHATHEADS);
		for (Earring other : Earring.values())
		{
			builtIn.put(chatheadModel(other.getNpcId(), other.getChatPiece()), other.getColours());
		}
		// Chathead faces are all shaped alike, so glasses fit any of them where they are.
		ModelData joined = client.mergeModels(parts);
		boolean[] hidden = earringFaces(models, parts, builtIn);
		if (worn[2] != null)
		{
			boolean[] ears = elfEars(worn[2], ELF_EAR_REACH * CHATHEAD_SIZE);
			joined = swapEars(joined, worn[2].shallowCopy().cloneVertices(), ears, EAR_ROOT * CHATHEAD_SIZE);
			hidden = join(hidden, ears);
			// The ears have points the jaw turns about as well.
			models = IntStream.concat(Arrays.stream(models), IntStream.of(chatheadModel(ELF, 0))).toArray();
			parts = Stream.concat(Arrays.stream(parts), Stream.of(worn[2])).toArray(ModelData[]::new);
		}
		Unlit unlit = join(look, joined, hidden, worn[0], fromWorld ? enlarged(worn[1]) : worn[1]);
		Mouth mouth = Mouth.find(client, models, parts, unlit.data, unlit.hidden);
		// Lit as the game lights chatheads, which is the default.
		Model model = hide(unlit.data.light(), unlit.hidden);
		byte[] priorities = model.getFaceRenderPriorities();
		if (fromWorld && priorities != null)
		{
			Arrays.fill(priorities, unlit.earringStart, model.getFaceCount(), CHATHEAD_PRIORITY);
		}
		return new Chathead(model, mouth);
	}

	/** A piece modelled for the world, brought to the size and place of chatheads. */
	@Nullable
	private static ModelData enlarged(@Nullable ModelData piece)
	{
		int size = CHATHEAD_SIZE * SAME_SIZE;
		return piece == null ? null
			: piece.shallowCopy().cloneVertices().scale(size, size, size).translate(0, CHATHEAD_DOWN, CHATHEAD_BACK);
	}

	/**
	 * Joins a head and what it wears, in the colours of its look.
	 *
	 * @param head the head, or null for only what it wears
	 * @param hideFaces which faces of the head to hide
	 * @param glasses the glasses, or null for none
	 * @param earring the piece the earring comes with, or null for none
	 */
	private Unlit join(Look look, @Nullable ModelData head, boolean[] hideFaces, @Nullable ModelData glasses, @Nullable ModelData earring)
	{
		List<ModelData> parts = new ArrayList<>();
		boolean[] skin = new boolean[0];
		boolean[] hidden = hideFaces;
		if (head != null)
		{
			ModelData coloured = head.cloneColors();
			skin = recolour(coloured, client.getNpcDefinition(look.getHead().getNpcId()), look);
			parts.add(coloured);
		}
		// Added after the head's colour swaps so they can't change the glasses.
		if (glasses != null)
		{
			parts.add(inColour(glasses, look));
			hidden = Arrays.copyOf(hidden, hidden.length + glasses.getFaceCount());
		}
		int earringStart = hidden.length;
		int mirroredStart = Integer.MAX_VALUE;
		if (earring != null)
		{
			// The earring comes with the rest of its NPC's head, so all but its own faces are hidden.
			boolean[] own = facesIn(earring, look.getEarring().getColours());
			EarringSide side = look.getSide();
			boolean pair = look.getEarring().isPair();
			if (pair && side != EarringSide.BOTH)
			{
				// One of the pair per side, by which side of the face each face is on.
				own = onSide(earring, own, side == EarringSide.RIGHT);
			}
			if (pair || side != EarringSide.LEFT)
			{
				parts.add(earringCopy(earring, own, look, false));
				hidden = join(hidden, own);
			}
			if (!pair && side != EarringSide.RIGHT)
			{
				// A left one is a copy mirrored across the face.
				mirroredStart = hidden.length;
				parts.add(earringCopy(earring, own, look, true));
				hidden = join(hidden, own);
			}
		}
		// With a see-through value per face, made if the pieces have none, so animations can fade it.
		ModelData data = client.mergeModels(parts.toArray(new ModelData[0])).cloneTransparencies(true);
		// Mirroring turns faces inside out, so their corners are put back in drawing order, in the merged model's own
		// face lists (the copy's are shared with the game's cached model).
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		for (int face = mirroredStart; face < hidden.length; face++)
		{
			int corner = b[face];
			b[face] = c[face];
			c[face] = corner;
		}
		// Faces to be hidden are first shrunk to a point: a hidden face still counts towards the shading of
		// the vertices it shares, which darkened or flattened the visible faces around it.
		shrinkFaces(data, hidden);
		return new Unlit(data, hidden, Arrays.copyOf(skin, hidden.length), earringStart);
	}

	private static boolean addsElfEars(Look look)
	{
		return look.isElfEars() && !NO_ELF_EARS.contains(look.getHead().getNpcId());
	}

	/**
	 * Adds an elf's ears to a head, before its colour swaps so they'll be in its skin colour too. The head's own ears
	 * are pressed flat, as they'd stick out of the elf's: they're all of its skin that's further out than its side, up
	 * to the height of the elf ears' tips.
	 *
	 * @param elf a copy of the elf's head, moved to fit
	 * @param ears which of its faces are the ears
	 * @param side how far out the side of the head is
	 */
	private ModelData swapEars(ModelData head, ModelData elf, boolean[] ears, int side)
	{
		gatherOthers(elf, ears);
		float tips = 0;
		for (int point : corners(elf, ears))
		{
			tips = Math.min(tips, elf.getVerticesY()[point]);
		}
		ModelData flat = head.cloneVertices();
		float[] x = flat.getVerticesX();
		for (int point : corners(flat, facesIn(flat, BASE_SKIN)))
		{
			if (Math.abs(x[point]) > side && flat.getVerticesY()[point] > tips)
			{
				x[point] = Math.signum(x[point]) * side;
			}
		}
		return client.mergeModels(flat, elf);
	}

	/** The points at the corners of the given faces. */
	private static int[] corners(ModelData data, boolean[] faces)
	{
		int[] a = data.getFaceIndices1();
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		return IntStream.range(0, faces.length).filter(face -> faces[face])
			.flatMap(face -> IntStream.of(a[face], b[face], c[face])).distinct().toArray();
	}

	/** Which faces of an elf's head are the ears: those in skin colour that reach further out to the side than given. */
	private static boolean[] elfEars(ModelData elf, int reach)
	{
		float[] x = elf.getVerticesX();
		int[] a = elf.getFaceIndices1();
		int[] b = elf.getFaceIndices2();
		int[] c = elf.getFaceIndices3();
		boolean[] ears = facesIn(elf, BASE_SKIN);
		for (int face = 0; face < ears.length; face++)
		{
			ears[face] &= Math.max(Math.abs(x[a[face]]), Math.max(Math.abs(x[b[face]]), Math.abs(x[c[face]]))) > reach;
		}
		return ears;
	}

	/** A copy of a piece for the ears, moved from body type B's to where type A's are in the world. */
	private static ModelData toEarsA(ModelData piece)
	{
		ModelData copy = piece.shallowCopy().cloneVertices();
		float[] x = copy.getVerticesX();
		for (int point = 0; point < copy.getVerticesCount(); point++)
		{
			x[point] += Math.signum(x[point]) * EARS_OUT_A;
		}
		return copy.translate(0, EARS_DOWN_A, EARS_BACK_A);
	}

	/** Adds a piece's faces to those to hide: all that aren't kept. */
	private static boolean[] join(boolean[] hidden, boolean[] keep)
	{
		boolean[] all = Arrays.copyOf(hidden, hidden.length + keep.length);
		for (int face = 0; face < keep.length; face++)
		{
			all[hidden.length + face] = !keep[face];
		}
		return all;
	}

	/** Marks faces of a lit model as not drawn. */
	private static Model hide(Model model, boolean[] hidden)
	{
		int[] c3 = model.getFaceColors3();
		for (int face = 0; face < hidden.length; face++)
		{
			if (hidden[face])
			{
				c3[face] = -2;
			}
		}
		return model;
	}

	/** The models of a head's pieces, without glasses and a hat; null if they aren't available. */
	@Nullable
	private int[] pieceModels(Head head)
	{
		NPCComposition npc = client.getNpcDefinition(head.getNpcId());
		int[] models = npc == null ? null : npc.getModels();
		if (models == null || Arrays.stream(head.getPieces()).anyMatch(piece -> piece >= models.length))
		{
			return null;
		}
		// Only the Glasses setting adds glasses.
		Set<Integer> leftOut = new HashSet<>();
		for (Glasses glasses : Glasses.values())
		{
			if (!OWN_GLASSES.containsKey(head.getNpcId()))
			{
				leftOut.add(pieceModel(glasses.getNpcId(), glasses.getPiece()));
			}
		}
		if (HAT_PIECES.containsKey(head.getNpcId()))
		{
			leftOut.add(pick(models, HAT_PIECES.get(head.getNpcId())));
		}
		return Arrays.stream(head.getPieces()).map(piece -> models[piece]).filter(model -> !leftOut.contains(model)).toArray();
	}

	/** Loads models, or gives null if one isn't available (yet). An id of -1 is for no model and stays null. */
	@Nullable
	private ModelData[] load(@Nullable int... models)
	{
		if (models == null)
		{
			return null;
		}
		ModelData[] loaded = new ModelData[models.length];
		for (int i = 0; i < models.length; i++)
		{
			loaded[i] = models[i] == -1 ? null : client.loadModelData(models[i]);
			if (loaded[i] == null && models[i] != -1)
			{
				log.debug("Barber Shop: model {} not loaded", models[i]);
				return null;
			}
		}
		return loaded;
	}

	/** A model moved down and back, on a copy that leaves the game's cached one alone. */
	@Nullable
	private static ModelData moved(@Nullable ModelData data, int down, int back)
	{
		return data == null || down == 0 && back == 0 ? data : data.shallowCopy().cloneVertices().translate(0, down, back);
	}

	/**
	 * Gives a head's pieces their NPC's colours, and its skin, hair and own glasses those of the look.
	 *
	 * @return which faces are skin
	 */
	private static boolean[] recolour(ModelData data, NPCComposition npc, Look look)
	{
		short[] find = npc.getColorToReplace();
		short[] replace = npc.getColorToReplaceWith();
		int swaps = find == null || replace == null ? 0 : Math.min(find.length, replace.length);
		// Some NPCs have other parts in their skin or hair colour as well, such as a collar that passes for a neck.
		// Those get the base colours first, so they go along with the rest.
		for (short base : new short[]{BASE_SKIN, BASE_HAIR, BASE_HAIR_SHADE})
		{
			int own = npcColour(find, replace, base);
			for (int i = 0; i < swaps; i++)
			{
				if ((replace[i] & 0xFFFF) == own && find[i] != BASE_SKIN && find[i] != BASE_HAIR && find[i] != BASE_HAIR_SHADE)
				{
					data.recolor(find[i], base);
				}
			}
		}
		// Told apart before the swaps, as hats and the like may end up in the same colours.
		boolean[] skin = facesIn(data, BASE_SKIN);
		boolean[] hair = facesIn(data, BASE_HAIR, OTHER_HAIR.getOrDefault(look.getHead().getNpcId(), BASE_HAIR));
		boolean[] hairShade = facesIn(data, BASE_HAIR_SHADE);
		Glasses glasses = OWN_GLASSES.get(look.getHead().getNpcId());
		boolean[] frame = glasses == null ? new boolean[0] : facesIn(data, (short) glasses.getFrameColour());
		for (int i = 0; i < swaps; i++)
		{
			data.recolor(find[i], replace[i]);
		}
		if (look.getHair() != -1)
		{
			paint(data, hair, look.getHair() >>> 16);
			paint(data, hairShade, look.getHair());
		}
		if (look.getSkin() != -1)
		{
			paint(data, skin, look.getSkin());
		}
		if (look.getGlassesColour() != -1)
		{
			paint(data, frame, look.getGlassesColour());
		}
		return skin;
	}

	/** Gives some faces of a model with its own copy of the colours another one. */
	private static void paint(ModelData data, boolean[] faces, int colour)
	{
		short[] colours = data.getFaceColors();
		for (int face = 0; face < faces.length; face++)
		{
			if (faces[face])
			{
				colours[face] = (short) colour;
			}
		}
	}

	/** The colour an NPC gives one of the base colours, or the base colour if it keeps it. */
	private static int npcColour(short[] find, short[] replace, short base)
	{
		if (find != null && replace != null)
		{
			for (int i = 0; i < find.length && i < replace.length; i++)
			{
				if (find[i] == base)
				{
					return replace[i] & 0xFFFF;
				}
			}
		}
		return base & 0xFFFF;
	}

	/** Which faces of a model piece are in the given colours. */
	private static boolean[] facesIn(ModelData piece, short... wanted)
	{
		short[] colours = piece.getFaceColors();
		boolean[] faces = new boolean[piece.getFaceCount()];
		for (int face = 0; face < faces.length; face++)
		{
			for (short colour : wanted)
			{
				faces[face] |= colours[face] == colour;
			}
		}
		return faces;
	}

	/** Of the given faces, only those on the right (positive x) or left side of the face. */
	private static boolean[] onSide(ModelData piece, boolean[] faces, boolean right)
	{
		float[] x = piece.getVerticesX();
		int[] a = piece.getFaceIndices1();
		int[] b = piece.getFaceIndices2();
		int[] c = piece.getFaceIndices3();
		boolean[] kept = faces.clone();
		for (int face = 0; face < kept.length; face++)
		{
			kept[face] &= (x[a[face]] + x[b[face]] + x[c[face]] > 0) == right;
		}
		return kept;
	}

	/** The glasses, or a copy of them with the frame in the custom colour. */
	private static ModelData inColour(ModelData source, Look look)
	{
		return look.getGlassesColour() == -1 ? source
			: source.shallowCopy().cloneColors().recolor((short) look.getGlasses().getFrameColour(), (short) look.getGlassesColour());
	}

	/**
	 * A copy of the earring's piece, in its NPC's colours or recoloured to the custom colour (each shade
	 * keeping its lightness relative to the others), mirrored across the face if asked.
	 *
	 * @param own which of the piece's faces are the earring's
	 */
	private ModelData earringCopy(ModelData source, boolean[] own, Look look, boolean mirror)
	{
		Earring earring = look.getEarring();
		ModelData copy = source.shallowCopy().cloneColors().cloneVertices();
		gatherOthers(copy, own);
		float[] x = copy.getVerticesX();
		NPCComposition npc = client.getNpcDefinition(earring.getNpcId());
		short[] find = npc == null ? null : npc.getColorToReplace();
		short[] replace = npc == null ? null : npc.getColorToReplaceWith();
		short[] worn = earring.getColours().clone();
		for (int i = 0; i < worn.length; i++)
		{
			for (int k = 0; find != null && replace != null && k < find.length && k < replace.length; k++)
			{
				if (find[k] == worn[i])
				{
					worn[i] = replace[k];
				}
			}
			copy.recolor(earring.getColours()[i], worn[i]);
		}
		if (look.getEarringColour() != -1)
		{
			short pick = (short) look.getEarringColour();
			int total = 0;
			for (short colour : worn)
			{
				total += JagexColor.unpackLuminance(colour);
			}
			int shift = JagexColor.unpackLuminance(pick) - total / Math.max(1, worn.length);
			for (short colour : worn)
			{
				int luminance = Math.max(0, Math.min(JagexColor.LUMINANCE_MAX, JagexColor.unpackLuminance(colour) + shift));
				copy.recolor(colour, JagexColor.packHSL(JagexColor.unpackHue(pick), JagexColor.unpackSaturation(pick), luminance));
			}
		}
		if (mirror)
		{
			for (int i = 0; i < copy.getVerticesCount(); i++)
			{
				x[i] = -x[i];
			}
		}
		return copy;
	}

	/**
	 * Moves all points of a piece that none of the given faces use to one place, as merging turns points in the same
	 * place into one. Animations turn a head's features about the middle of their points, which a second head's
	 * worth of them would throw off.
	 */
	private static void gatherOthers(ModelData piece, boolean[] faces)
	{
		int[][] corners = {piece.getFaceIndices1(), piece.getFaceIndices2(), piece.getFaceIndices3()};
		boolean[] used = new boolean[piece.getVerticesCount()];
		for (int face = 0; face < faces.length; face++)
		{
			for (int[] corner : corners)
			{
				used[corner[face]] |= faces[face];
			}
		}
		int[] others = IntStream.range(0, used.length).filter(point -> !used[point]).toArray();
		for (float[] place : new float[][]{piece.getVerticesX(), piece.getVerticesY(), piece.getVerticesZ()})
		{
			// Half a unit off, where models have no points, so it stays apart from the head's own.
			float middle = others.length == 0 ? 0 : place[others[0]] + 0.5f;
			for (int point : others)
			{
				place[point] = middle;
			}
		}
	}

	/** Which faces, across all of a head's pieces, are earrings built into them: by model id, their colours. */
	private static boolean[] earringFaces(int[] models, ModelData[] parts, Map<Integer, short[]> builtIn)
	{
		boolean[] all = new boolean[0];
		for (int i = 0; i < parts.length; i++)
		{
			boolean[] faces = facesIn(parts[i], builtIn.getOrDefault(models[i], new short[0]));
			int start = all.length;
			all = Arrays.copyOf(all, start + faces.length);
			System.arraycopy(faces, 0, all, start, faces.length);
		}
		return all;
	}

	/**
	 * Shrinks the marked faces to a single point. The point is a vertex no shown face uses: each face still
	 * counts towards the shading of its corners, even with no size, which flattened shown faces sharing them.
	 */
	private static void shrinkFaces(ModelData data, boolean[] hidden)
	{
		int[] a = data.getFaceIndices1();
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		int faces = Math.min(hidden.length, Math.min(a.length, data.getFaceCount()));
		boolean[] used = new boolean[data.getVerticesCount()];
		for (int face = 0; face < faces; face++)
		{
			if (!hidden[face])
			{
				used[a[face]] = true;
				used[b[face]] = true;
				used[c[face]] = true;
			}
		}
		int spare = 0;
		while (spare < used.length && used[spare])
		{
			spare++;
		}
		for (int face = 0; face < faces; face++)
		{
			if (hidden[face])
			{
				int point = spare < used.length ? spare : a[face];
				a[face] = point;
				b[face] = point;
				c[face] = point;
			}
		}
	}

	/** The model id of one of an NPC's pieces, or -1 if it isn't available. */
	private int pieceModel(int npcId, int piece)
	{
		NPCComposition npc = npcId == -1 ? null : client.getNpcDefinition(npcId);
		return pick(npc == null ? null : npc.getModels(), piece);
	}

	/** The model id of one of the pieces of an NPC's chathead, or -1 if it isn't available. */
	private int chatheadModel(int npcId, int piece)
	{
		NPCComposition npc = npcId == -1 ? null : client.getNpcDefinition(npcId);
		return pick(npc == null ? null : npc.getChatheadModels(), piece);
	}

	private static int pick(@Nullable int[] models, int piece)
	{
		return models == null || piece < 0 || piece >= models.length ? -1 : models[piece];
	}

	/** One model piece of an NPC, as the NPC wears it, or null if it isn't available. */
	@Nullable
	ModelData loadPiece(int npcId, int piece)
	{
		int model = pieceModel(npcId, piece);
		return model == -1 ? null : client.loadModelData(model);
	}

	/** A head's unlit model, which of its faces aren't shown or are skin, and the first that came with its earring. */
	@RequiredArgsConstructor
	private static class Unlit
	{
		private final ModelData data;
		private final boolean[] hidden;
		private final boolean[] skin;
		private final int earringStart;
	}
}

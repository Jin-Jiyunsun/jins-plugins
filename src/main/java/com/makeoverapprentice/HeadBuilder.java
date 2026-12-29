package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.Mesh;
import net.runelite.api.ModelData;
import net.runelite.api.NPCComposition;
import net.runelite.api.PlayerComposition;
import net.runelite.api.gameval.NpcID;

/** Builds a head's model from its NPC's pieces, with everything its look changes. */
@Slf4j
@Singleton
class HeadBuilder
{
	// The game's lighting for players and NPCs.
	static final int AMBIENT = 64;
	static final int CONTRAST = 850;
	static final int LIGHT_X = -30;
	static final int LIGHT_Y = -50;
	static final int LIGHT_Z = -30;

	// The colour skin is modelled in, which the game swaps for a skin tone.
	static final short BASE_SKIN = 4550;
	// The two colours hair and beards are modelled in.
	static final short BASE_HAIR = 6798;
	static final short BASE_HAIR_SHADE = -10304;
	// The colour of players' eyes in the world.
	private static final short BLACK = 0;
	// The colour of all players' eyes in dialogue.
	static final short BASE_EYES = -22233;
	// The colours eyes are modelled in on chatheads, including headgear with a face.
	private static final short[] IRISES = {BASE_EYES, 3470, 3604, 4506, -25146, 11160, 28077};
	// World models of headgear glasses don't go with, as it covers the eyes. And of patches over the right eye.
	private static final Set<Integer> NO_GLASSES = Set.of(
		// Glasses, goggles and monocles.
		28507, 28518, 28588, 51411, 51415, 28506, 28505, 28576, 44180, 20830, 31791, 31861, 25875, 25876, 40890, 40892,
		55212, 55213, 55072, 55073,
		// Patches over the left eye.
		31792, 31863,
		// Masks: beret, bird, black, cavalier, highwayman, jaguar, mime, ram, snake, tribal and wolf.
		26414, 26428, 55268, 55130, 15935, 15946, 26415, 26429, 243, 416, 55266, 55129, 3598, 3674, 55264, 55131,
		55265, 55125, 8923, 8938, 55263, 55126,
		// Greenman masks, and those of Balance and Ranul.
		57295, 57296, 57297, 57298, 57299, 57300, 57301, 57222, 57223, 57224, 57225, 57226, 57227, 57228, 6234, 37282, 37283,
		// Blacksmith's helm, Guild hunter headwear and Raging echoes hat (t3).
		31790, 31862, 50872, 51074, 55801, 55773,
		// Headgear that hides the hair and part of the face: hoods of the houses of Great Kourend, Statius's full helm,
		// 25th anniversary helmet, V's helm, demonic hoods, Rock-shell helm, and Morrigan's coif and Witch hat (type B).
		31751, 31826, 35943, 47962, 60071, 60075, 54126, 60306, 60256, 60302, 60257, 60303, 8747, 8753, 35956, 47981, 46644
	);
	// Headgear that neither glasses nor a pipe go on: camel masks, as their snout is in the skin's colour, Koriff's cowl
	// (type A), part of which moves differently from the face, and Void helms.
	private static final Set<Integer> NOTHING_ON = Set.of(
		10836, 10840, 44942, 19820, 162, 43254, 43285, 27150, 27138, 43267, 43298, 27151, 27137, 43268, 43299
	);
	// Headgear that hides the hair but not the jaw and keeps the player's own beard (type A): Koriff's cowl, as above, and
	// Saika's hood and veil, which are see-through.
	private static final Set<Integer> NO_BEARD = Set.of(44942, 44938, 44941);
	private static final Set<Integer> RIGHT_PATCH = Set.of(236, 410);
	// The bounds of the eyes on chatheads (y points down).
	private static final int EYE_IN = 6;
	private static final int EYE_OUT = 22;
	private static final int EYE_TOP = -36;
	private static final int EYE_BOTTOM = -7;
	private static final int EYE_FRONT = -56;
	private static final int EYE_BACK = -36;

	// Other colours that NPCs' beards are modelled in.
	private static final short[] BEARD_HAIR = {6674, 5662};

	// Rian, whose head is modelled in that NPC's own skin and hair colour.
	private static final int COLOURED = NpcID.WYRMSCRAIG_VILLAGER_3;
	private static final short COLOURED_SKIN = 4442;
	private static final short COLOURED_HAIR = 8534;

	// Catriona, whose hair has a band round it, and its colour.
	private static final int BANDED = NpcID.WYRMSCRAIG_NOBLE_1;
	private static final short BAND = 8121;

	// Baldwin, whose hair is shaved at the sides, their colour, and how it's between those of the skin and the hair.
	private static final int SHAVED = NpcID.WYRMSCRAIG_NOBLE_2;
	private static final short STUBBLE = 5301;
	private static final int STUBBLE_SATURATION = -2;
	private static final double STUBBLE_HAIR = 0.3;

	// Hidden parts that are built into head models, as their unique colours by model id.
	private static final Map<Integer, short[]> BUILT_INTO_HEADS = Map.of(
		20461, new short[]{33, -32653}, // Ava's goggles
		57190, new short[]{2733}, // Auburn citizen (rich woman)'s earrings, the same as Gem
		57187, new short[]{14775, 15907, 16819, 16916, 16929} // Aub's hat of leaves
	);

	// The colour of the face paint on Duradel's and Kuradal's heads, in the world and in dialogue, by model id. Kuradal's
	// beads have it too, but hang lower than this (y points down).
	private static final Map<Integer, Short> FACE_PAINT = Map.of(
		231, (short) 926, 64, (short) 926,
		54077, (short) 929, 53223, (short) 929
	);
	private static final int PAINT_BOTTOM = -170;
	private static final int CHATHEAD_PAINT_BOTTOM = 30;
	// The heads with the paint for body type A, then B, and how far from it a head's skin can be to get it.
	private static final int[] PAINTED = {231, 54077};
	private static final int[] PAINTED_CHATHEADS = {64, 53223};
	private static final int PAINT_DEPTH = 5;
	// Spare points and faces for the paint: a model whose points have a label that dialogue animations don't use.
	private static final int PAINT_SPARES = 515;

	// The NPC with a loose ponytail behind the hair, and how far it moves in to close the gap.
	private static final int LOOSE_TAIL = NpcID.FARMING_GARDENER_TREE_7;
	private static final int TAIL_IN = 3;
	// Points that cause gaps in heads and beards, by NPC: where they are, and where they go, as on the left side.
	private static final Map<Integer, int[][]> GAP_POINTS = Map.of(
		// The corners below the ears go onto the jaw's. Those halfway along the bottom of the neck, which nothing on the
		// body holds in place, go onto its corners.
		NpcID.TRR_RED_ROCK_RECEPTIONIST, new int[][]{{6, -174, -2, 7, -174, -2}, {0, -162, 5, 5, -162, 5}, {0, -161, -3, 4, -161, -3}},
		// Points around the built-in jaw that are as close to the wrong corner of others.
		NpcID.SLAYER_MASTER_5_KURADAL, new int[][]{{0, -168, -5, 1, -168, -5}, {8, -174, -3, 7, -174, -3}},
		// The top of the forehead goes out to the roots of the fringe, and those down onto it.
		NpcID.GENERAL_MONTOYA, new int[][]{{3, -186, -17, 8, -187, -15}, {3, -187, -19, 3, -186, -18}},
		// The chin under Baldwin's moustache is so low that it counts as neck.
		NpcID.WYRMSCRAIG_NOBLE_2, new int[][]{{2, -168, -15, 2, -169, -15}},
		// Elves' hair around the face, which is a little too far out for a player's.
		NpcID.PORT_TASK_MASTER_PRIFDDINAS, new int[][]{{4, -187, -13, 3, -187, -12}, {7, -182, -11, 6, -183, -13}, {7, -176, -10, 6, -176, -10}},
		NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, new int[][]{{3, -187, -13, 3, -187, -12}, {7, -183, -13, 6, -183, -13}, {8, -180, -9, 7, -180, -9}}
	);
	// Ava, whose face in dialogue is narrower than players', and how much larger that hair gets to go on theirs, and how
	// far up and forward it moves.
	private static final int NARROW_FACE = NpcID.ANMA_ASSISTANT;
	private static final float HAIR_WIDER = 1.25f;
	private static final float HAIR_LARGER = 1.08f;
	private static final int HAIR_UP = 1;
	private static final int HAIR_FORWARD = 6;
	// The dialogue model of the Hairdresser's ponytail, which that NPC's chathead lacks. It's one of Reldo's.
	private static final int HAIRDRESSER_TAIL = 77;

	// The NPCs elf ears come from, in the world and in dialogue, and how far out to the side the skin of the ears
	// starts.
	static final int ELF = NpcID.PORT_TASK_MASTER_PRIFDDINAS;
	private static final int ELF_CHATHEAD = NpcID.SAILING_BT_TRIAL_MASTER_3_1OP;
	private static final int ELF_EAR_REACH = 10;
	// The same for chatheads, in their own units, with the earlobes included.
	private static final int CHATHEAD_EAR_REACH = 42;
	// How far a chathead's ears can be from the face's points to be joined to them.
	private static final int EAR_GAP = 15;
	// How far out the side of the head is, where the ears start.
	private static final int EAR_ROOT = 8;
	// How much further out only the tips of elf ears reach.
	private static final int EAR_TIPS = 2;
	// How far the points at the ears' roots can be moved to join the head's.
	private static final float ROOT_GAP = 1.5f;
	// How much further in the player's own ears are pressed, to stay under hair.
	private static final float UNDER_HAIR = 0.25f;
	// The most skin can be away from the elf ears on it, on average. With hair in between it's further.
	private static final double ON_SKIN = 2.25;
	// How much further out, down and back ears are on body type A than on B, in the world.
	private static final int EARS_OUT_A = 2;
	private static final int EARS_DOWN_A = -3;
	private static final int EARS_BACK_A = -5;
	// Where hanging earrings attach on body type B and on chatheads, with the height for body type A.
	private static final float LOBE_OUT = 9;
	private static final float LOBE_DOWN = -176.5f;
	private static final float LOBE_DOWN_A = -178.25f;
	private static final float LOBE_BACK = -1;
	// How much further down elf ears reach there.
	private static final float ELF_LOBE = 1.5f;
	// The Crystal and Corrupted helms' models for body type B, which leave the ears bare, the middle of those ears, and
	// where it goes to make them an elf's: out, down and back.
	private static final Set<Integer> BARE_EARS = Set.of(38157, 38158, 38159, 38160, 38161, 38162, 38163, 38164, 59949, 59950);
	private static final int[] BARE_EAR = {9, -176, 2};
	private static final int[] BARE_EAR_TIP = {17, -182, 13};
	// How far down hanging earrings are while they're joined to a head, to keep their points apart.
	private static final int EARRINGS_APART = 2000;
	// How many hidden copies of the plain jaw a head has, as spare faces for the player's neck, and how far apart they
	// are while they're joined.
	private static final int NECK_COPIES = 2;
	private static final int NECK_APART = 3000;

	// Chathead models of players that come with some hats in dialogue.
	private static final int[] HAT_HEADS = {63, 53, 120, 114};

	// Elves whose hair goes on a player's face instead of their own.
	private static final Set<Integer> ELVES = new HashSet<>(Arrays.asList(
		NpcID.PORT_TASK_MASTER_PRIFDDINAS,
		NpcID.SAILING_BT_TRIAL_MASTER_3_1OP
	));
	// The colours of their skin, eyes, mouth and collar, which are left out.
	private static final short[] ELF_FACE = {BASE_SKIN, 0, 127, 2454, 2469, 2489, 30922, -22464};
	// The same for Aub's chathead.
	private static final short[] AUB_FACE = {BASE_SKIN, 0, 127, 1944, 4661, 5648, -22233};
	// The same for Ava's chathead.
	private static final short[] AVA_FACE = {BASE_SKIN, 0, 8, 127, 1944, 4661, 28077};
	// The hat band on Aub's chathead that's used as hair at the temples: how high up those faces reach at least, how
	// far out they go, and how far out at the top.
	private static final short AUB_BAND = 14775;
	private static final int TEMPLE_TOP = -50;
	private static final int TEMPLE_OUT = 46;
	private static final int TEMPLE_TOP_OUT = 39;
	// The world models of the bald hairstyle and plain jaw for body type B, then A.
	private static final int PLAIN_JAW_A = 246;
	private static final int PLAIN_JAW_B = 437;
	private static final int[] PLAYER_FACE = {403, PLAIN_JAW_B};
	private static final int[] PLAYER_FACE_A = {230, PLAIN_JAW_A};
	// The back corners of the underside of the nose, which the heads lack: how far out, down and back for each body
	// type. The tip is one higher and further forward.
	private static final int[] NOSE_A = {2, -177, -17};
	private static final int[] NOSE_B = {1, -174, -13};
	// The nose's underside is this light compared to the nose around it.
	private static final float NOSE_SHADE = 0.85f;
	// How far up it is while the head is lit, so it doesn't darken the nose and cheeks.
	private static final int NOSE_APART = 1500;
	// World models of headgear with a part right in front of the nose, which its underside would show through: group
	// ironman helms, Hueycoatl hide coif, 20th anniversary hat, Void mage helm, Zombie helmet (type A), Sleeping cap and
	// the hoods of the houses of Great Kourend.
	private static final Set<Integer> NOSE_COVERED = Set.of(
		42946, 42947, 55175, 55036, 41521, 41530, 27137, 55499, 20185, 31751
	);
	// The skin of the Zombie helmet for type B, one step off all others.
	private static final short ZOMBIE_SKIN = 4544;
	// The neck and all else that can move differently from the face is below this height.
	private static final float FACE_BOTTOM = -174;
	// How far back the front of glasses goes, before the arms.
	private static final int GLASSES_FRONT = 3;
	// How far apart the copies in room are.
	private static final int COPIES_APART = 1000;
	// All world models of player jaws and beards, by body type.
	private static final int[] PLAYER_BEARDS_A = {
		246, 247, 248, 249, 250, 251, 252, 253, 28327, 28328, 28329, 28330, 28331, 28332, 28333
	};
	private static final int[] PLAYER_BEARDS_B = {
		346, 348, 351, 419, 421, 428, 431, 437, 438, 456, 460, 469, 470, 471, 474
	};
	// The colour of Prince Itzla Arkan's scar, which is partly on his jaw.
	private static final short SCAR = 4430;
	private static final int[] PLAYER_CHATHEAD = {120};
	// How far the crown of the player's face is brought in for an elf's hair, and where it starts: above this height (y
	// points down) and behind the forehead, in world units.
	private static final float CROWN_IN = 0.35f;
	private static final float CROWN_BOTTOM = -183.5f;
	private static final float FOREHEAD = -9;
	// The area between and behind the ears that's brought in too, and the point it all moves towards.
	private static final float EARS_BOTTOM = -177.5f;
	private static final float EARS_FRONT = -3;
	private static final float EARS_OUT = 8.5f;
	private static final float CROWN_MIDDLE_Y = -179;
	private static final float CROWN_MIDDLE_Z = -3;

	// Chathead models of the glasses, hats, pipe and beards that the heads are worn without.
	private static final Set<Integer> CHATHEAD_EXTRAS = new HashSet<>(Arrays.asList(
		25637, // Record Keeper's glasses
		59025, // Crew Registrar's monocle
		59023, // Eleanor's glasses
		59024, // Ros's glasses
		59990, // Receptionist (Red Rock)'s glasses
		59984, // Captain Maclean's hat
		59822, // Mercenary (Port Roberts)'s hat
		58937, // Captain Campbell's hat
		58969, // Captain Campbell's pipe
		53247, // Captain Campbell's beard
		54418, // Antos's beard
		58970, // Worker (Port Roberts)'s beard
		61783, // Angus's beard
		62498, // Record Keeper's beard
		62499, // General Montoya's beard
		61781, // Cormac's beard
		61784 // Baldwin's moustache
	));

	// The same as BUILT_INTO_HEADS for chatheads.
	private static final Map<Integer, short[]> BUILT_INTO_CHATHEADS = Map.of(
		20459, new short[]{33, -32653}, // Ava's goggles
		56373, new short[]{2993}, // Auburn citizen (rich woman)'s earrings
		59018, new short[]{5404}, // Ros's glasses, which she has a second time as a model of their own
		56367, new short[]{14775, 15907, 16916, 16929}, // Aub's hat of leaves
		// Litlihui's fan of feathers and its frame
		56374, new short[]{-26073, -26063, -25049, -25039, 3870, 4527, 4535, 4787, 5648, 5815}
	);

	// The draw order of most head faces in the world. Hats and glasses come after.
	static final byte HEAD_PRIORITY = 6;

	// The size of chatheads relative to world heads, and how far down and back they are.
	static final int CHATHEAD_SIZE = 5;
	static final int CHATHEAD_DOWN = 877;
	static final int CHATHEAD_BACK = 8;
	// The draw order of most chathead faces.
	static final byte CHATHEAD_PRIORITY = 1;
	// The draw order of beards in the world. The game paints headgear above it over them.
	private static final byte BEARD_PRIORITY = 6;
	// How far a beard can come out of headgear and still be covered by it, and for some by world model: Easter egg helm,
	// Hood of Ruin and Trailblazer hood (t3).
	private static final float BEARD_REACH = 6;
	private static final Map<Integer, Float> BEARD_REACHES = Map.of(6695, 20f, 46579, 3f, 40911, 0f);
	private static final FaceExtras NOTHING = new FaceExtras(null, new int[0], new double[0], new int[0], new float[0][],
		new int[0], new int[0], 0, 0, new int[0], new int[0], new int[3][0]);
	// ModelData.scale's value for the size a model already has.
	private static final int SAME_SIZE = 128;

	private final Client client;
	private final OwnChathead ownChathead;
	// The client only remembers 16 models, fewer than a head with everything on uses. Each takes about 5 KB.
	private final Map<Integer, ModelData> loaded = new Recent<>(50);
	// The room on the face in headgear, by equipment id and body type.
	private final Map<List<Object>, FaceRoom> rooms = new Recent<>(20);
	// A sorted key for each face of the heads that come with some hats.
	private long[] hatHeadFaces;
	private final Mouth.Labels labels;

	@Inject
	HeadBuilder(Client client)
	{
		this.client = client;
		ownChathead = new OwnChathead(client);
		labels = new Mouth.Labels(client);
	}

	/**
	 * The head as worn in the world. The player's own is a copy, which needs known colours.
	 *
	 * @return null if a model isn't available (yet)
	 */
	@Nullable
	WornHead build(Look look)
	{
		Head head = look.getHead();
		Glasses glasses = look.getGlasses();
		Earring earring = look.getEarring();
		Pipe pipe = look.getPipe();
		// The player's own hair is put together like the rest, from its own models.
		boolean own = head instanceof OwnHead;
		int[] models = own ? ownChathead.worldModels(((OwnHead) head).getWorn()[1], head.isBodyTypeB()) : pieceModels(head);
		boolean elf = ELVES.contains(head.getNpcId());
		if (elf)
		{
			models = withFace(new int[]{PLAYER_FACE[0]}, models);
		}
		int beardAt = models == null ? 0 : models.length;
		models = withFace(models, beardModels(look));
		ModelData[] parts = load(models);
		ModelData[] plainJaw = load(new int[]{plainJaw(head)});
		ModelData[] worn = load(
			pieceModel(glasses.getNpcId(), glasses.getPiece()),
			pieceModel(earring.getNpcId(), earring.getPiece()),
			look.isElfEars() ? pieceModel(ELF, 0) : -1,
			pieceModel(pipe.getNpcId(), pipe.getPiece()));
		ModelData[] bald = load(worn == null || worn[2] == null ? new int[0] : head.isBodyTypeB() ? PLAYER_FACE : PLAYER_FACE_A);
		ItemModels hatModels = hatModels(look);
		ModelData[] hat = load(hatModels == null ? new int[0] : hatModels.getWorld());
		ModelData[] paintModels = paintModels(look, false);
		if (parts == null || plainJaw == null || worn == null || bald == null || hat == null || paintModels == null)
		{
			return null;
		}
		inHairColour(parts, beardAt);
		if (head.getNpcId() == COLOURED)
		{
			parts[0] = parts[0].shallowCopy().cloneColors().recolor(COLOURED_SKIN, BASE_SKIN).recolor(COLOURED_HAIR, BASE_HAIR);
		}
		withoutPaint(models, parts, PAINT_BOTTOM);
		withoutBand(look, parts, hatModels);
		int[][] gapPoints = GAP_POINTS.get(head.getNpcId());
		if (gapPoints != null)
		{
			// An elf's hair comes after the face.
			int hairAt = elf ? 1 : 0;
			parts[hairAt] = withoutGaps(parts[hairAt], gapPoints);
		}
		int[][] beardPoints = GAP_POINTS.get(look.getBeard().getNpcId());
		if (beardPoints != null && beardAt < parts.length)
		{
			parts[beardAt] = withoutGaps(parts[beardAt], beardPoints);
		}
		boolean[] ownJaw = own ? null : BuiltInJaw.find(parts[0], facesIn(parts[0], BASE_SKIN, SCAR), plainJaw[0]);
		if (ownJaw != null && models[beardAt] == plainJaw(head))
		{
			// The player's own jaw is the plain one.
			ownJaw = null;
			models = Arrays.copyOf(models, beardAt);
			parts = Arrays.copyOf(parts, beardAt);
		}
		boolean bodyB = head.isBodyTypeB();
		ModelData fitted = moved(worn[0],
			bodyB ? glasses.getDownB() : glasses.getDownA(),
			bodyB ? glasses.getBackB() : glasses.getBackA());
		ModelData fittedPipe = moved(worn[3],
			bodyB ? pipe.getDownB() : pipe.getDownA(),
			bodyB ? pipe.getBackB() : pipe.getBackA());
		boolean[] hidden = builtIn(models, parts, false);
		boolean[] hiddenBefore = null;
		ModelData before = null;
		if (elf)
		{
			hideFace(parts, 1, beardAt, ELF_FACE, hidden);
			parts[0] = smallerCrown(parts[0], 1, 0, 0);
		}
		if (head.getNpcId() == LOOSE_TAIL)
		{
			parts[0] = tailIn(parts[0], hidden, 1);
		}
		if (ownJaw != null)
		{
			parts[0] = BuiltInJaw.cut(parts[0], ownJaw, plainJaw[0]);
			for (int face = 0; face < ownJaw.length; face++)
			{
				hidden[face] |= ownJaw[face];
			}
		}
		ModelData nose = noseBottom(parts[0], Arrays.copyOfRange(parts, beardAt, parts.length), plainJaw[0], bodyB ? NOSE_B : NOSE_A);
		int noseAt = hidden.length;
		if (nose != null)
		{
			nose.translate(0, -NOSE_APART, 0);
			parts = Stream.concat(Arrays.stream(parts), Stream.of(nose)).toArray(ModelData[]::new);
			hidden = join(hidden, firstTwo(nose));
		}
		for (int copy = 1; copy <= NECK_COPIES; copy++)
		{
			ModelData spare = plainJaw[0].shallowCopy().cloneVertices().translate(0, -copy * NECK_APART, 0);
			parts = Stream.concat(Arrays.stream(parts), Stream.of(spare)).toArray(ModelData[]::new);
			hidden = join(hidden, facesIn(spare));
		}
		ModelData joined = client.mergeModels(parts);
		FacePaint paint = findPaint(look, paintModels, joined, hidden, false);
		if (paint != null)
		{
			ModelData[] spares = paint.spares(paintModels[1], hidden.length);
			joined = client.mergeModels(with(joined, spares));
			hidden = join(hidden, new boolean[joined.getFaceCount() - hidden.length]);
		}
		if (worn[2] != null)
		{
			boolean[] ears = elfEars(worn[2], ELF_EAR_REACH);
			ModelData earsFrom = bodyB ? worn[2].shallowCopy().cloneVertices() : toEarsA(worn[2]);
			int side = bodyB ? EAR_ROOT : EAR_ROOT + EARS_OUT_A;
			float flat = own ? side - UNDER_HAIR : side;
			// Pressing the ears moves the points of the given model.
			before = joined.shallowCopy();
			hiddenBefore = hidden;
			joined = pressEars(joined, hidden, earsFrom, ears, side, flat);
			hidden = join(hidden, ears);
		}
		Unlit unlit = join(look, joined, hidden, hat.length == 0 ? null : hat(look, hat, hatModels.getWorldDown()),
			fittedPipe, fitted, bodyB || worn[1] == null ? worn[1] : toEarsA(worn[1]));
		Model model = lit(unlit);
		hang(model, unlit.earringStart, look, !bodyB, false);
		if (paint != null)
		{
			paint.gather(model);
		}
		gatherSpare(model);
		if (before != null)
		{
			Unlit baldHead = join(look, client.mergeModels(bald), new boolean[bald[0].getFaceCount() + bald[1].getFaceCount()], null, null, null, null);
			Unlit earless = join(look, before, hiddenBefore, null, null, null, null);
			followSkin(model, lit(earless), unlit.skin, before.getFaceCount(),
				joined.getFaceCount(), bodyB ? ELF_EAR_REACH : ELF_EAR_REACH + EARS_OUT_A, lit(baldHead), baldHead.skin);
		}
		if (nose != null)
		{
			closeNose(model, noseAt, unlit.skin);
		}
		// Hair that's drawn before the rest would show the head's far side through it. HatFit goes by a hat's own
		// order.
		byte[] priorities = model.getFaceRenderPriorities();
		for (int face = 0; priorities != null && face < model.getFaceCount(); face++)
		{
			if (face < unlit.hatStart || face >= unlit.hatEnd)
			{
				priorities[face] = (byte) Math.max(HEAD_PRIORITY, priorities[face]);
			}
		}
		// Done after lighting, so the hair keeps its shades.
		HatInFront inFront = hat.length == 0 || own ? null
			: HatFit.putOn(model, before == null ? unlit.hatStart : before.getFaceCount(), unlit.hatStart, unlit.hatEnd, false, unlit.skin, unlit.hair, false);
		HatLayers layers = hat.length == 0 || !own ? null : HatLayers.find(model, unlit.hatStart, unlit.hatEnd,
			Arrays.stream(hat).mapToInt(ModelData::getFaceCount).sum());
		if (paint != null)
		{
			paint.putOn(model, unlit.skin, unlit.hair, unlit.data.getFaceColors(), look.getFacePaint());
		}
		int extras = joined.getFaceCount() - (worn[2] == null ? 0 : worn[2].getFaceCount());
		return new WornHead(model, unlit.skin, unlit.data.getFaceColors().clone(), extras, inFront, layers);
	}

	/** A model with at least this many points and faces, to copy others into, or null while it's loading. */
	@Nullable
	Model room(int points, int faces)
	{
		ModelData piece = load(PLAYER_FACE_A[0]);
		if (piece == null)
		{
			return null;
		}
		ModelData[] copies = new ModelData[1 + Math.max(points / piece.getVerticesCount(), faces / piece.getFaceCount())];
		for (int i = 0; i < copies.length; i++)
		{
			// Points in the same place would be joined.
			copies[i] = piece.shallowCopy().cloneVertices().translate(0, i * COPIES_APART, 0);
		}
		return client.mergeModels(copies).light();
	}

	/** Forgets the loaded models. */
	void forget()
	{
		loaded.clear();
		rooms.clear();
		labels.forget();
		hatHeadFaces = null;
	}

	/** Whether a hat's models are available. Asking starts loading them. */
	boolean loadHat(Hat hat, boolean bodyB)
	{
		ItemModels models = ownChathead.itemModels(hat.getEquipmentId(), bodyB);
		return models != null && load(models.getWorld()) != null;
	}

	/** The models of a look's hat, or null if it has none or they're unknown. */
	@Nullable
	private ItemModels hatModels(Look look)
	{
		return look.getHat() == null ? null
			: ownChathead.itemModels(look.getHat().getEquipmentId(), look.getHead().isBodyTypeB());
	}

	/**
	 * A hat's models as one, moved down to keep it apart from the head, with any skin and hair on it in the look's
	 * colours.
	 */
	private ModelData hat(Look look, ModelData[] models, int down)
	{
		ItemComposition item = client.getItemDefinition(look.getHat().getEquipmentId() - PlayerComposition.ITEM_OFFSET);
		ModelData hat = client.mergeModels(Arrays.stream(models)
			.map(model -> itemCopy(model, item, look.getHat().getColours())).toArray(ModelData[]::new))
			.translate(0, down + HatFit.APART, 0);
		if (look.getHair() != -1)
		{
			hat.recolor(BASE_HAIR, (short) (look.getHair() >>> 16)).recolor(BASE_HAIR_SHADE, (short) look.getHair());
		}
		return look.getSkin() == -1 ? hat : hat.recolor(BASE_SKIN, (short) look.getSkin());
	}

	/** The glasses that go with headgear: none over masks and other eyewear, and the monocle with a patch over the right eye. */
	Glasses glassesWith(Hat hat, boolean bodyB, Glasses glasses)
	{
		ItemModels models = glasses == Glasses.NONE ? null : ownChathead.itemModels(hat.getEquipmentId(), bodyB);
		if (models == null || Arrays.stream(models.getWorld()).anyMatch(NO_GLASSES::contains))
		{
			return Glasses.NONE;
		}
		return Arrays.stream(models.getWorld()).anyMatch(RIGHT_PATCH::contains) ? Glasses.MONOCLE : glasses;
	}

	/** Reads the faces of the heads that come with some hats. Returns false if they aren't available (yet). */
	private boolean loadHatHeads()
	{
		ModelData[] heads = hatHeadFaces == null ? load(HAT_HEADS) : null;
		if (heads != null)
		{
			hatHeadFaces = Arrays.stream(heads)
				.flatMapToLong(head -> IntStream.range(0, head.getFaceCount()).mapToLong(face -> placeAndColour(head, face)))
				.sorted().toArray();
		}
		return hatHeadFaces != null;
	}

	/**
	 * Hides the faces of a hat's models that belong to such a head. If the heads differ slightly, all skin and hair on
	 * them is hidden.
	 */
	private void hideHeads(Unlit unlit, ModelData[] hat)
	{
		int joinedFace = unlit.hatStart;
		boolean changed = false;
		for (ModelData part : hat)
		{
			boolean[] same = new boolean[part.getFaceCount()];
			boolean any = false;
			for (int face = 0; face < same.length; face++)
			{
				same[face] = Arrays.binarySearch(hatHeadFaces, placeAndColour(part, face)) >= 0;
				any |= same[face];
			}
			boolean[] skinAndHair = facesIn(part, BASE_SKIN, BASE_HAIR, BASE_HAIR_SHADE);
			for (int face = 0; face < same.length; face++)
			{
				unlit.hidden[joinedFace++] |= same[face] || any && skinAndHair[face];
			}
			changed |= any;
		}
		if (changed)
		{
			shrinkFaces(unlit.data, unlit.hidden);
		}
	}

	/** A key for a face's position and colour. */
	private static long placeAndColour(ModelData model, int face)
	{
		long number = model.getFaceColors()[face];
		for (int[] corners : new int[][]{model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()})
		{
			for (float[] axis : new float[][]{model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()})
			{
				// Spreads each value over all bits, so they don't cancel each other out.
				number = (number ^ Float.floatToIntBits(axis[corners[face]])) * 0x9E3779B97F4A7C15L;
				number ^= number >>> 32;
			}
		}
		return number;
	}

	/** Lit like the game's characters. */
	private static Model lit(Unlit unlit)
	{
		return hide(unlit.data.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z), unlit.hidden);
	}

	/** Moves points that no shown face uses onto one that's used, so they don't count towards the model's size. */
	private static void gatherSpare(Model model)
	{
		BitSet used = usedPoints(model);
		int to = Math.max(0, used.nextSetBit(0));
		for (int point = used.nextClearBit(0); point < model.getVerticesCount(); point = used.nextClearBit(point + 1))
		{
			model.getVerticesX()[point] = model.getVerticesX()[to];
			model.getVerticesY()[point] = model.getVerticesY()[to];
			model.getVerticesZ()[point] = model.getVerticesZ()[to];
		}
	}

	/** The points of a model's shown faces. */
	static BitSet usedPoints(Model model)
	{
		int[] shown = model.getFaceColors3();
		BitSet used = new BitSet();
		for (int[] corner : corners(model))
		{
			for (int face = 0; face < shown.length; face++)
			{
				if (shown[face] != -2)
				{
					used.set(corner[face]);
				}
			}
		}
		return used;
	}

	/**
	 * Hangs earrings from the ears at their own size. Done after lighting, as joining models only keeps whole units.
	 *
	 * @param start the first earring face, with nothing else after them
	 * @param earsA whether the ears are where body type A has them in the world
	 */
	private static void hang(Model model, int start, Look look, boolean earsA, boolean chathead)
	{
		Earring earring = look.getEarring();
		if (!earring.isHanging())
		{
			return;
		}
		float out = earsA ? LOBE_OUT + EARS_OUT_A : LOBE_OUT;
		float down = (earsA ? LOBE_DOWN_A : LOBE_DOWN) + (look.isElfEars() ? ELF_LOBE : 0);
		float back = earsA ? LOBE_BACK + EARS_BACK_A : LOBE_BACK;
		float size = earring.getSize();
		if (chathead)
		{
			out *= CHATHEAD_SIZE;
			down = down * CHATHEAD_SIZE + CHATHEAD_DOWN;
			back = back * CHATHEAD_SIZE + CHATHEAD_BACK;
		}
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		boolean[] theirs = new boolean[model.getVerticesCount()];
		boolean[] shown = new boolean[theirs.length];
		for (int[] corner : new int[][]{model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()})
		{
			for (int face = start; face < model.getFaceCount(); face++)
			{
				theirs[corner[face]] = true;
				shown[corner[face]] |= model.getFaceColors3()[face] != -2;
			}
		}
		for (int point = 0; point < theirs.length; point++)
		{
			y[point] -= theirs[point] ? EARRINGS_APART : 0;
		}
		for (int side = -1; side <= 1; side += 2)
		{
			int sign = side;
			int[] points = IntStream.range(0, shown.length).filter(point -> shown[point] && x[point] * sign > 0).toArray();
			if (points.length == 0)
			{
				continue;
			}
			// The middle of its top, which can be several points.
			float top = Float.MAX_VALUE;
			for (int point : points)
			{
				top = Math.min(top, y[point]);
			}
			float topX = 0;
			float topZ = 0;
			int count = 0;
			for (int point : points)
			{
				if (y[point] == top)
				{
					topX += x[point];
					topZ += z[point];
					count++;
				}
			}
			topX /= count;
			topZ /= count;
			for (int point : points)
			{
				x[point] = out * side + (x[point] - topX) * size;
				y[point] = down + (y[point] - top) * size;
				z[point] = back + (z[point] - topZ) * size;
			}
		}
	}

	/** The dialogue models of a head and what it wears. */
	@RequiredArgsConstructor
	private static class ChatheadParts
	{
		private final int[] models;
		private final ModelData[] parts;
		// The index of the beard's first model.
		private final int beardAt;
		// Glasses, earring, elf ears and pipe, each null if there's none.
		private final ModelData[] worn;
		private final int[] hatModels;
		private final ModelData[] hat;
		private final ModelData[] paint;
	}

	/** Starts loading everything a look's dialogue head is made of. */
	void loadChathead(Look look)
	{
		chatheadParts(look);
	}

	/** What a look's dialogue head is made of, or null if a model isn't available (yet). */
	@Nullable
	private ChatheadParts chatheadParts(Look look)
	{
		OwnHead own = look.getHead() instanceof OwnHead ? (OwnHead) look.getHead() : null;
		if (own != null && (look.getSkin() == -1 || look.getHair() == -1))
		{
			// Its colours are unknown.
			return null;
		}
		boolean ownBeard = own != null && look.getBeard() == Beard.OWN;
		OwnHead without = own == null || ownBeard ? own : own.shaven();
		int[] models = own == null ? chatheadModels(look.getHead()) : ownModels(without);
		if (onPlayerFace(look.getHead()))
		{
			models = withFace(PLAYER_CHATHEAD, models);
		}
		int beardAt = models == null ? 0 : models.length;
		if (!ownBeard)
		{
			models = withFace(models, beardChatheads(look));
		}
		Glasses glasses = look.getGlasses();
		Earring earring = look.getEarring();
		ModelData[] parts = own == null ? load(models) : loadOwn(without, ownBeard ? new int[0] : beardChatheads(look));
		ModelData[] worn = load(
			chatheadModel(glasses.getNpcId(), glasses.getChatPiece()),
			earring.getChatPiece() == -1 ? pieceModel(earring.getNpcId(), earring.getPiece())
				: chatheadModel(earring.getNpcId(), earring.getChatPiece()),
			look.isElfEars() ? chatheadModel(ELF_CHATHEAD, 0) : -1,
			chatheadModel(look.getPipe().getNpcId(), look.getPipe().getChatPiece()));
		// The player's own head already has its headgear.
		ItemModels hatModels = own == null ? hatModels(look) : null;
		int[] hats = hatModels == null ? new int[0] : hatModels.getChathead();
		ModelData[] hat = load(hats);
		ModelData[] paint = paintModels(look, true);
		// The mouth needs the points' labels.
		labels.load(models);
		labels.load(hats);
		labels.load(chatheadModel(ELF_CHATHEAD, 0), chatheadModel(look.getPipe().getNpcId(), look.getPipe().getChatPiece()));
		boolean ready = hats.length == 0 || loadHatHeads();
		if (!ready || parts == null || worn == null || hat == null || paint == null || parts.length == 0)
		{
			return null;
		}
		if (!ownBeard)
		{
			inHairColour(parts, beardAt);
		}
		if (own == null)
		{
			withoutPaint(models, parts, CHATHEAD_PAINT_BOTTOM);
			if (!withoutBand(look, parts, hatModels))
			{
				return null;
			}
		}
		return new ChatheadParts(models, parts, beardAt, worn, hats, hat, paint);
	}

	/**
	 * The head as shown in dialogue, or null if a model isn't available (yet). It has no model if it would look the
	 * same as the game's.
	 */
	@Nullable
	Chathead buildChathead(Look look)
	{
		ChatheadParts from = chatheadParts(look);
		if (from == null)
		{
			return null;
		}
		int[] models = from.models;
		ModelData[] parts = from.parts;
		ModelData[] worn = from.worn;
		ModelData[] hat = from.hat;
		boolean own = look.getHead() instanceof OwnHead;
		boolean fromWorld = look.getEarring().getChatPiece() == -1;
		if (look.getHead().getNpcId() == LOOSE_TAIL)
		{
			parts[PLAYER_CHATHEAD.length] = withTemples(parts[PLAYER_CHATHEAD.length]);
		}
		// All chathead faces have the same shape, so glasses and pipes need no moving.
		boolean[] hidden = builtIn(models, parts, true);
		if (onPlayerFace(look.getHead()))
		{
			hideFace(parts, PLAYER_CHATHEAD.length, from.beardAt,
				look.getHead().getNpcId() == LOOSE_TAIL ? AUB_FACE
					: look.getHead().getNpcId() == NARROW_FACE ? AVA_FACE : ELF_FACE, hidden);
			parts[0] = smallerCrown(parts[0], CHATHEAD_SIZE, CHATHEAD_DOWN, CHATHEAD_BACK);
		}
		if (look.getHead().getNpcId() == NARROW_FACE)
		{
			parts[PLAYER_CHATHEAD.length] = widerHair(parts[PLAYER_CHATHEAD.length]);
		}
		if (look.getHead().getNpcId() == LOOSE_TAIL)
		{
			int hair = PLAYER_CHATHEAD.length;
			boolean[] without = Arrays.copyOfRange(hidden, parts[0].getFaceCount(), parts[0].getFaceCount() + parts[hair].getFaceCount());
			parts[hair] = tailIn(parts[hair], without, CHATHEAD_SIZE);
		}
		ModelData joined = client.mergeModels(parts);
		FacePaint paint = findPaint(look, from.paint, joined, hidden, true);
		if (paint != null)
		{
			ModelData[] spares = paint.spares(from.paint[1], hidden.length);
			joined = client.mergeModels(with(joined, spares));
			hidden = join(hidden, new boolean[joined.getFaceCount() - hidden.length]);
			int modelCount = models.length;
			models = Arrays.copyOf(models, modelCount + spares.length);
			Arrays.fill(models, modelCount, models.length, PAINT_SPARES);
			parts = Stream.concat(Arrays.stream(parts), Arrays.stream(spares)).toArray(ModelData[]::new);
		}
		int earsStart = joined.getFaceCount();
		if (worn[2] != null)
		{
			boolean[] ears = elfEars(worn[2], CHATHEAD_EAR_REACH);
			joined = joinEars(joined, hidden, worn[2].shallowCopy().cloneVertices(), ears);
			hidden = join(hidden, ears);
			// Some of the ears' points turn with the jaw.
			models = IntStream.concat(Arrays.stream(models), IntStream.of(chatheadModel(ELF_CHATHEAD, 0))).toArray();
			parts = Stream.concat(Arrays.stream(parts), Stream.of(worn[2])).toArray(ModelData[]::new);
		}
		boolean[] irises = irises(joined);
		if (own && look.getBeard() == Beard.OWN && look.getHair() == ((OwnHead) look.getHead()).getHair()
			&& paint == null && Arrays.stream(worn).allMatch(Objects::isNull) && corners(joined, irises).length == 0)
		{
			return new Chathead(null, null, null);
		}
		Unlit unlit = join(look, joined, hidden, hat.length == 0 ? null : hat(look, hat, 0),
			worn[3], worn[0], fromWorld ? enlarged(worn[1]) : worn[1]);
		paint(unlit.data, irises, look.getEyeColour());
		if (hat.length > 0)
		{
			hideHeads(unlit, hat);
			// Some of a mask's points turn with the jaw.
			models = IntStream.concat(Arrays.stream(models), Arrays.stream(from.hatModels)).toArray();
			parts = Stream.concat(Arrays.stream(parts), Arrays.stream(hat)).toArray(ModelData[]::new);
		}
		if (worn[3] != null)
		{
			// The pipe turns with the jaw.
			models = IntStream.concat(Arrays.stream(models),
				IntStream.of(chatheadModel(look.getPipe().getNpcId(), look.getPipe().getChatPiece()))).toArray();
			parts = Stream.concat(Arrays.stream(parts), Stream.of(worn[3])).toArray(ModelData[]::new);
		}
		Mouth mouth = Mouth.find(labels, models, parts, unlit.data, unlit.hidden);
		// Chatheads use the default light.
		Model model = hide(unlit.data.light(), unlit.hidden);
		hang(model, unlit.earringStart, look, false, true);
		if (paint != null)
		{
			paint.gather(model);
		}
		if (hat.length > 0)
		{
			HatFit.putOn(model, earsStart, unlit.hatStart, unlit.hatEnd, true, unlit.skin, unlit.hair,
				look.getHead().getNpcId() == NARROW_FACE);
		}
		if (paint != null)
		{
			paint.putOn(model, unlit.skin, unlit.hair, unlit.data.getFaceColors(), look.getFacePaint());
		}
		byte[] priorities = model.getFaceRenderPriorities();
		if (fromWorld && priorities != null)
		{
			Arrays.fill(priorities, unlit.earringStart, model.getFaceCount(), CHATHEAD_PRIORITY);
		}
		return new Chathead(model, mouth, paint);
	}

	/** The model of the plain jaw for a head's body type. */
	private static int plainJaw(Head head)
	{
		return head.isBodyTypeB() ? PLAIN_JAW_B : PLAIN_JAW_A;
	}

	/**
	 * The most faces in the jaw slot that can be the player's own beard, by equipment id. Team icons go there too, with
	 * the beard as their first model.
	 *
	 * @return -1 if unknown (yet)
	 */
	int beardFaces(int equipmentId, boolean bodyB)
	{
		if (equipmentId < PlayerComposition.ITEM_OFFSET)
		{
			return equipmentId == 0 ? 0 : Integer.MAX_VALUE;
		}
		ItemModels icon = ownChathead.itemModels(equipmentId, bodyB);
		if (icon == null)
		{
			return -1;
		}
		ModelData[] beard = load(Arrays.copyOf(icon.getWorld(), Math.min(1, icon.getWorld().length)));
		return beard == null ? -1 : Arrays.stream(beard).mapToInt(ModelData::getFaceCount).sum();
	}

	/**
	 * Which faces of the player's model are the skin of their own head, by the unlit colours of their hair and beard
	 * models, as lit skin and hair can look alike.
	 *
	 * @param hair the equipment id in the hair slot
	 * @param jaw the equipment id in the jaw slot
	 * @return null if a model isn't available (yet)
	 */
	@Nullable
	BitSet ownSkin(HeadFaces.Ranges ranges, int hair, int jaw, boolean bodyB)
	{
		BitSet skin = new BitSet();
		int[][] places = {{hair, ranges.getHairStart(), ranges.getHairEnd()}, {jaw, ranges.getJawStart(), ranges.getJawEnd()}};
		for (int[] place : places)
		{
			int[] models = place[0] == 0 ? new int[0] : ownChathead.worldModels(place[0], bodyB);
			ModelData[] parts = models == null ? null : load(models);
			if (parts == null)
			{
				return null;
			}
			int face = place[1];
			for (ModelData part : parts)
			{
				for (short colour : part.getFaceColors())
				{
					skin.set(face, colour == BASE_SKIN && face < place[2]);
					face++;
				}
			}
		}
		return skin;
	}

	/** The number of faces of headgear in the world, by equipment id, or 0 if unknown (yet). */
	int hatFaces(int equipmentId, boolean bodyB)
	{
		ItemModels models = equipmentId == 0 ? null : ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] parts = models == null ? null : load(models.getWorld());
		return parts == null ? 0 : Arrays.stream(parts).mapToInt(ModelData::getFaceCount).sum();
	}

	/** The world models of a look's beard and jaw, or null if they aren't available. */
	@Nullable
	private int[] beardModels(Look look)
	{
		return beardModels(look.getBeard(), look.getOwnBeard(), look.getHead().isBodyTypeB());
	}

	/** The same, with the player's own by equipment id. */
	@Nullable
	private int[] beardModels(Beard beard, int ownBeard, boolean bodyB)
	{
		int[] plain = {bodyB ? PLAIN_JAW_B : PLAIN_JAW_A};
		if (beard == Beard.NONE)
		{
			return plain;
		}
		if (beard == Beard.OWN)
		{
			int[] own = ownChathead.worldModels(ownBeard, bodyB);
			return own == null || own.length == 0 ? plain : own;
		}
		int model = pieceModel(beard.getNpcId(), beard.getPiece());
		return model == -1 ? null : new int[]{model};
	}

	/** The dialogue models of a look's beard, which goes over a whole face, or null if they aren't available. */
	@Nullable
	private int[] beardChatheads(Look look)
	{
		Beard beard = look.getBeard();
		if (beard == Beard.NONE)
		{
			return new int[0];
		}
		if (beard == Beard.OWN)
		{
			int[] own = ownChathead.models(look.getOwnBeard(), false);
			return own == null ? new int[0] : own;
		}
		int model = chatheadModel(beard.getNpcId(), beard.getChatPiece());
		return model == -1 ? null : new int[]{model};
	}

	/** Recolours beards that aren't modelled in hair colour, from this part on. */
	private static void inHairColour(ModelData[] parts, int from)
	{
		for (int i = from; i < parts.length; i++)
		{
			ModelData copy = parts[i].shallowCopy().cloneColors();
			for (short colour : BEARD_HAIR)
			{
				copy.recolor(colour, BASE_HAIR);
			}
			parts[i] = copy;
		}
	}

	/**
	 * Gives a band round the hair the hair's colour under a hat, as parts of it would stick out. It goes by the hat as
	 * worn in the world. Returns false if a model isn't available (yet).
	 */
	private boolean withoutBand(Look look, ModelData[] parts, @Nullable ItemModels hatModels)
	{
		if (hatModels == null || look.getHead().getNpcId() != BANDED)
		{
			return true;
		}
		ModelData[] head = load(pieceModels(look.getHead()));
		ModelData[] hat = load(hatModels.getWorld());
		if (head == null || hat == null)
		{
			return false;
		}
		if (HatFit.covers(head[0], facesIn(head[0], BAND), hat, hatModels.getWorldDown()))
		{
			parts[0] = parts[0].shallowCopy().cloneColors().recolor(BAND, BASE_HAIR);
		}
		return true;
	}

	/** Makes face paint that's part of a head into skin, down to this height. */
	private static void withoutPaint(int[] models, ModelData[] parts, int bottom)
	{
		for (int i = 0; i < models.length; i++)
		{
			Short paint = FACE_PAINT.get(models[i]);
			if (paint == null)
			{
				continue;
			}
			parts[i] = parts[i].shallowCopy().cloneColors();
			paint(parts[i], paintFaces(parts[i], paint, bottom), BASE_SKIN);
		}
	}

	/** Which faces of a head are its face paint. */
	private static boolean[] paintFaces(ModelData head, short paint, int bottom)
	{
		boolean[] faces = facesIn(head, paint);
		float[] y = head.getVerticesY();
		int[] a = head.getFaceIndices1();
		int[] b = head.getFaceIndices2();
		int[] c = head.getFaceIndices3();
		for (int face = 0; face < faces.length; face++)
		{
			faces[face] &= Math.max(y[a[face]], Math.max(y[b[face]], y[c[face]])) <= bottom;
		}
		return faces;
	}

	/** The model of the head that a look's face paint is from. */
	private static int painted(Look look, boolean chathead)
	{
		return (chathead ? PAINTED_CHATHEADS : PAINTED)[look.getHead().isBodyTypeB() ? 1 : 0];
	}

	/** That head and the spares for its paint, neither without face paint, or null if they aren't available (yet). */
	@Nullable
	private ModelData[] paintModels(Look look, boolean chathead)
	{
		return load(look.getFacePaint() == -1 ? new int[0] : new int[]{painted(look, chathead), PAINT_SPARES});
	}

	/** Works out where a look's face paint goes on a head, or null if there's none. */
	@Nullable
	private static FacePaint findPaint(Look look, ModelData[] models, ModelData head, boolean[] hidden, boolean chathead)
	{
		if (models.length == 0)
		{
			return null;
		}
		boolean[] shown = new boolean[hidden.length];
		boolean[] skin = facesIn(head, BASE_SKIN);
		for (int face = 0; face < skin.length; face++)
		{
			shown[face] = !hidden[face];
			skin[face] &= shown[face];
		}
		boolean[] paint = paintFaces(models[0], FACE_PAINT.get(painted(look, chathead)), chathead ? CHATHEAD_PAINT_BOTTOM : PAINT_BOTTOM);
		return FacePaint.find(head, shown, skin, models[0], paint, chathead ? PAINT_DEPTH * CHATHEAD_SIZE : PAINT_DEPTH);
	}

	private static ModelData[] with(ModelData head, ModelData[] others)
	{
		return Stream.concat(Stream.of(head), Arrays.stream(others)).toArray(ModelData[]::new);
	}

	/** Ava's hair from dialogue, enlarged to fit a player's face. */
	private static ModelData widerHair(ModelData hair)
	{
		ModelData copy = hair.shallowCopy().cloneVertices();
		float[] x = copy.getVerticesX();
		float[] y = copy.getVerticesY();
		float[] z = copy.getVerticesZ();
		for (int point = 0; point < copy.getVerticesCount(); point++)
		{
			x[point] *= HAIR_WIDER;
			y[point] = y[point] * HAIR_LARGER - HAIR_UP;
			z[point] = z[point] * HAIR_LARGER - HAIR_FORWARD;
		}
		return copy;
	}

	/** Whether a head's chathead only provides hair, for a player's bald face. */
	private static boolean onPlayerFace(Head head)
	{
		return ELVES.contains(head.getNpcId()) || head.getNpcId() == LOOSE_TAIL || head.getNpcId() == NARROW_FACE;
	}

	/** A face followed by the models that go on it, or null if one isn't available. */
	@Nullable
	private static int[] withFace(@Nullable int[] face, @Nullable int[] models)
	{
		return face == null || models == null ? null : IntStream.concat(Arrays.stream(face), Arrays.stream(models)).toArray();
	}

	/** Hides everything but the hair of a head's models, which are between the replacement face and the beard. */
	private static void hideFace(ModelData[] parts, int from, int to, short[] colours, boolean[] hidden)
	{
		int start = 0;
		for (int i = 0; i < to; i++)
		{
			if (i >= from)
			{
				boolean[] hair = facesIn(parts[i], colours);
				for (int face = 0; face < hair.length; face++)
				{
					hidden[start + face] |= hair[face];
					hair[face] = !hidden[start + face];
				}
				parts[i] = parts[i].shallowCopy().cloneVertices();
				gatherOthers(parts[i], hair);
			}
			start += parts[i].getFaceCount();
		}
	}

	/** A copy of Aub's chathead with the hat band at the temples made into hair. */
	private static ModelData withTemples(ModelData head)
	{
		ModelData copy = head.shallowCopy().cloneColors().cloneVertices();
		short[] colours = copy.getFaceColors();
		float[] x = copy.getVerticesX();
		float[] y = copy.getVerticesY();
		int[] a = copy.getFaceIndices1();
		int[] b = copy.getFaceIndices2();
		int[] c = copy.getFaceIndices3();
		for (int face = 0; face < copy.getFaceCount(); face++)
		{
			if (colours[face] == AUB_BAND && Math.min(y[a[face]], Math.min(y[b[face]], y[c[face]])) < TEMPLE_TOP)
			{
				colours[face] = BASE_HAIR;
				for (int point : new int[]{a[face], b[face], c[face]})
				{
					int out = y[point] < TEMPLE_TOP ? TEMPLE_TOP_OUT : TEMPLE_OUT;
					x[point] = Math.max(-out, Math.min(out, x[point]));
				}
			}
		}
		return copy;
	}

	/**
	 * A copy of a head with its loose ponytail moved up against it.
	 *
	 * @param hidden which of its faces aren't shown
	 * @param size its size relative to the world's
	 */
	private static ModelData tailIn(ModelData head, boolean[] hidden, int size)
	{
		ModelData copy = head.shallowCopy().cloneVertices();
		float[] z = copy.getVerticesZ();
		int[] shown = IntStream.range(0, copy.getFaceCount()).filter(face -> !hidden[face]).toArray();
		int[][] corners = Stream.of(copy.getFaceIndices1(), copy.getFaceIndices2(), copy.getFaceIndices3())
			.map(corner -> Arrays.stream(shown).map(face -> corner[face]).toArray()).toArray(int[][]::new);
		int[] group = HatFit.groups(corners, new boolean[z.length]);
		int end = corners[0][0];
		for (int point : Arrays.stream(corners).flatMapToInt(Arrays::stream).toArray())
		{
			end = z[point] > z[end] ? point : end;
		}
		for (int point = 0; point < z.length; point++)
		{
			z[point] -= group[point] == group[end] ? TAIL_IN * size : 0;
		}
		return copy;
	}

	/** A copy of a head with the points that cause its gaps moved. */
	private static ModelData withoutGaps(ModelData head, int[][] gapPoints)
	{
		ModelData copy = head.shallowCopy().cloneVertices();
		float[] x = copy.getVerticesX();
		float[] y = copy.getVerticesY();
		float[] z = copy.getVerticesZ();
		for (int point = 0; point < x.length; point++)
		{
			for (int[] gap : gapPoints)
			{
				if (Math.abs(x[point]) == gap[0] && y[point] == gap[1] && z[point] == gap[2])
				{
					x[point] = x[point] < 0 ? -gap[3] : gap[3];
					y[point] = gap[4];
					z[point] = gap[5];
					break;
				}
			}
		}
		return copy;
	}

	/**
	 * A copy of a player's face with the top and back of the head brought in, to fit under an elf's hair.
	 *
	 * @param size its size relative to the world's
	 * @param down how far down it is
	 * @param back how far back it is
	 */
	private static ModelData smallerCrown(ModelData face, int size, int down, int back)
	{
		ModelData copy = face.shallowCopy().cloneVertices();
		float[] x = copy.getVerticesX();
		float[] y = copy.getVerticesY();
		float[] z = copy.getVerticesZ();
		for (int point = 0; point < copy.getVerticesCount(); point++)
		{
			boolean top = y[point] < CROWN_BOTTOM * size + down && z[point] > FOREHEAD * size + back;
			boolean behindEars = y[point] < EARS_BOTTOM * size + down && z[point] > EARS_FRONT * size + back
				&& Math.abs(x[point]) < EARS_OUT * size;
			if (top || behindEars)
			{
				x[point] -= x[point] * CROWN_IN;
				y[point] -= (y[point] - (CROWN_MIDDLE_Y * size + down)) * CROWN_IN;
				z[point] -= (z[point] - (CROWN_MIDDLE_Z * size + back)) * CROWN_IN;
			}
		}
		return copy;
	}

	/**
	 * Loads the bald faces and all beards the player can have with heads for these body types. Returns whether they're
	 * available.
	 */
	boolean loadFaces(boolean beardsA, boolean beardsB)
	{
		ModelData[] faceA = load(PLAYER_FACE_A);
		ModelData[] forA = load(beardsA ? PLAYER_BEARDS_A : new int[0]);
		ModelData[] forB = load(beardsB ? PLAYER_BEARDS_B : new int[0]);
		return load(PLAYER_FACE) != null && faceA != null && forA != null && forB != null;
	}

	/** The chathead models of a head, without glasses and hats, or null if they aren't available. */
	@Nullable
	private int[] chatheadModels(Head head)
	{
		NPCComposition npc = client.getNpcDefinition(head.getNpcId());
		int[] models = npc == null ? null : npc.getChatheadModels();
		if (models == null)
		{
			return null;
		}
		IntStream own = Arrays.stream(models).filter(model -> !CHATHEAD_EXTRAS.contains(model));
		return (head.getNpcId() == NpcID.HAIRDRESSER ? IntStream.concat(own, IntStream.of(HAIRDRESSER_TAIL)) : own).toArray();
	}

	/** The chathead models of the player's own headgear, hair and beard, or null if one is unknown. */
	@Nullable
	private int[] ownModels(OwnHead own)
	{
		IntStream all = IntStream.empty();
		for (int id : own.getWorn())
		{
			int[] models = ownChathead.models(id, own.isBodyTypeB());
			if (models == null)
			{
				return null;
			}
			all = IntStream.concat(all, Arrays.stream(models));
		}
		return all.toArray();
	}

	/** Loads those models, with items in their colours, then a beard's, or null if one isn't available (yet). */
	@Nullable
	private ModelData[] loadOwn(OwnHead own, @Nullable int[] beard)
	{
		List<ModelData> all = new ArrayList<>();
		boolean ready = true;
		for (int i = 0; i < own.getWorn().length; i++)
		{
			int id = own.getWorn()[i];
			ModelData[] parts = load(ownChathead.models(id, own.isBodyTypeB()));
			ready &= parts != null;
			for (ModelData part : parts == null ? new ModelData[0] : parts)
			{
				all.add(id < PlayerComposition.ITEM_OFFSET ? part
					: itemCopy(part, client.getItemDefinition(id - PlayerComposition.ITEM_OFFSET), own.getColours()[i]));
			}
		}
		ModelData[] chosen = load(beard);
		return !ready || chosen == null ? null : Stream.concat(all.stream(), Arrays.stream(chosen)).toArray(ModelData[]::new);
	}

	/** A copy of an item's model in the item's colours, or in the given ones. */
	private static ModelData itemCopy(ModelData part, ItemComposition item, @Nullable short[] colours)
	{
		ModelData copy = part.shallowCopy().cloneColors();
		short[] find = item.getColorToReplace();
		short[] replace = item.getColorToReplaceWith();
		if (colours != null && replace != null && colours.length == replace.length)
		{
			// Colours for another item don't count.
			replace = colours;
		}
		for (int i = 0; find != null && replace != null && i < find.length && i < replace.length; i++)
		{
			copy.recolor(find[i], replace[i]);
		}
		return copy;
	}

	/** A world piece at the size and place of chatheads. */
	@Nullable
	private static ModelData enlarged(@Nullable ModelData piece)
	{
		int size = CHATHEAD_SIZE * SAME_SIZE;
		return piece == null ? null
			: piece.shallowCopy().cloneVertices().scale(size, size, size).translate(0, CHATHEAD_DOWN, CHATHEAD_BACK);
	}

	/**
	 * Joins a head and what it wears, in the look's colours.
	 *
	 * @param hideFaces which faces of the head to hide
	 * @param hat the player's hat in its colours, or null
	 * @param pipe the pipe, or null
	 * @param glasses the glasses, or null
	 * @param earring the piece the earring is part of, or null
	 */
	private Unlit join(Look look, ModelData head, boolean[] hideFaces, @Nullable ModelData hat,
		@Nullable ModelData pipe, @Nullable ModelData glasses, @Nullable ModelData earring)
	{
		List<ModelData> parts = new ArrayList<>();
		boolean[] hidden = hideFaces;
		ModelData coloured = head.cloneColors();
		boolean[] hair = new boolean[hidden.length];
		boolean[] skin = recolour(coloured, look.getHead().isNone() ? null : client.getNpcDefinition(look.getHead().getNpcId()), look, hair);
		parts.add(coloured);
		// Added after the head's colour swaps, so those don't change the hat or glasses.
		int hatStart = hidden.length;
		if (hat != null)
		{
			// A hat on the player's own hair has a copy for each layer.
			int copies = look.getHead() instanceof OwnHead ? HatLayers.count(hat) : 1;
			for (int copy = 0; copy < copies; copy++)
			{
				parts.add(hat.shallowCopy().cloneVertices().translate(0, copy * HatLayers.APART, 0));
			}
			hidden = Arrays.copyOf(hidden, hidden.length + copies * hat.getFaceCount());
		}
		int hatEnd = hidden.length;
		if (pipe != null)
		{
			parts.add(inShades(pipe.shallowCopy().cloneColors(), look.getPipe().getColours(), look.getPipeColour()));
			hidden = Arrays.copyOf(hidden, hidden.length + pipe.getFaceCount());
		}
		if (glasses != null)
		{
			parts.add(inColour(glasses, look.getGlasses(), look.getGlassesColour()));
			hidden = Arrays.copyOf(hidden, hidden.length + glasses.getFaceCount());
		}
		int earringStart = hidden.length;
		int mirroredStart = Integer.MAX_VALUE;
		if (earring != null)
		{
			// The earring is part of its NPC's head, so all other faces are hidden.
			boolean[] own = facesIn(earring, look.getEarring().getColours());
			EarringSide side = look.getSide();
			boolean pair = look.getEarring().isPair();
			if (pair && side != EarringSide.BOTH)
			{
				// One of the pair, by side of the face.
				own = onSide(earring, own, side == EarringSide.RIGHT);
			}
			if (pair || side != EarringSide.LEFT)
			{
				parts.add(earringCopy(earring, own, look, false));
				hidden = join(hidden, own);
			}
			if (!pair && side != EarringSide.RIGHT)
			{
				// The left one is a mirrored copy.
				mirroredStart = hidden.length;
				parts.add(earringCopy(earring, own, look, true));
				hidden = join(hidden, own);
			}
		}
		// With a transparency value for each face, so animations can fade it.
		ModelData data = client.mergeModels(parts.toArray(new ModelData[0])).cloneTransparencies(true);
		// Mirroring turns faces inside out, so their corners are swapped, in the merged model's own lists.
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		for (int face = mirroredStart; face < hidden.length; face++)
		{
			int corner = b[face];
			b[face] = c[face];
			c[face] = corner;
		}
		// Hidden faces still count towards the shading of points they share, so they're shrunk to a point first.
		shrinkFaces(data, hidden);
		return new Unlit(data, hidden, Arrays.copyOf(skin, hidden.length), hair, hatStart, hatEnd, earringStart);
	}

	/**
	 * Adds an elf's ears to a head, before its colour swaps, and presses the head's own ears flat.
	 *
	 * @param hidden the head's faces that aren't shown
	 * @param elf a copy of the elf's head, moved to fit
	 * @param ears which of its faces are the ears
	 * @param side how far out the side of the head is
	 * @param flat how far out its own ears end up
	 */
	private ModelData pressEars(ModelData head, boolean[] hidden, ModelData elf, boolean[] ears, int side, float flat)
	{
		gatherOthers(elf, ears);
		boolean[] skin = facesIn(head, BASE_SKIN);
		for (int face = 0; face < skin.length; face++)
		{
			skin[face] &= !hidden[face];
		}
		float[] x = head.getVerticesX();
		int[] onSide = Arrays.stream(corners(head, skin)).filter(point -> Math.abs(x[point]) <= side).toArray();
		ModelData pressed = pressed(head, elf, ears, side, flat);
		int[] all = corners(pressed, skin);
		for (int way : new int[]{-1, 1})
		{
			int[] roots = roots(elf, ears, way, side + EAR_TIPS);
			// Only if there's no hair in between.
			if (Arrays.stream(roots).mapToDouble(root -> Arrays.stream(all).mapToDouble(point -> distance(elf, root, pressed, point))
				.min().orElse(Double.MAX_VALUE)).average().orElse(Double.MAX_VALUE) <= ON_SKIN)
			{
				ontoHead(elf, roots, pressed, onSide);
			}
		}
		return client.mergeModels(pressed, elf);
	}

	/**
	 * Moves the points at the roots of elf ears onto the head's nearest ones, only away from the middle of the ear, to
	 * close gaps.
	 *
	 * @param roots the points at the root of one ear
	 * @param others the head's points they can go to
	 */
	private static void ontoHead(ModelData elf, int[] roots, ModelData head, int[] others)
	{
		double middleY = Arrays.stream(roots).mapToDouble(root -> elf.getVerticesY()[root]).average().orElse(0);
		double middleZ = Arrays.stream(roots).mapToDouble(root -> elf.getVerticesZ()[root]).average().orElse(0);
		for (int root : roots)
		{
			double out = Math.hypot(elf.getVerticesY()[root] - middleY, elf.getVerticesZ()[root] - middleZ);
			Arrays.stream(others).boxed()
				.filter(other -> distance(elf, root, head, other) < ROOT_GAP
					&& Math.hypot(head.getVerticesY()[other] - middleY, head.getVerticesZ()[other] - middleZ) >= out)
				.min(Comparator.comparingDouble(other -> distance(elf, root, head, other)))
				.ifPresent(other ->
				{
					elf.getVerticesX()[root] = head.getVerticesX()[other];
					elf.getVerticesY()[root] = head.getVerticesY()[other];
					elf.getVerticesZ()[root] = head.getVerticesZ()[other];
				});
		}
	}

	/** The points of elf ears on one side that are less than this far out. */
	private static int[] roots(ModelData elf, boolean[] ears, int side, float reach)
	{
		float[] x = elf.getVerticesX();
		return Arrays.stream(corners(elf, ears)).filter(point -> x[point] * side > 0 && x[point] * side < reach).toArray();
	}

	/** A copy of a head with its own ears pressed flat, see pressEars. */
	private static ModelData pressed(ModelData head, ModelData elf, boolean[] ears, int side, float to)
	{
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
				x[point] = Math.signum(x[point]) * to;
			}
		}
		return flat;
	}

	/**
	 * Does the same for a chathead, and moves the elf ears' edge points onto the head's, so they're shaded as one.
	 *
	 * @param hidden the head's faces that aren't shown; own ear faces that end up turned inwards are added
	 * @param elf a copy of the elf's head
	 * @param ears which of its faces are the ears
	 */
	private ModelData joinEars(ModelData head, boolean[] hidden, ModelData elf, boolean[] ears)
	{
		gatherOthers(elf, ears);
		ModelData flat = pressed(head, elf, ears, EAR_ROOT * CHATHEAD_SIZE, EAR_ROOT * CHATHEAD_SIZE);
		float[] before = head.getVerticesX();
		float[] x = flat.getVerticesX();
		float[] y = flat.getVerticesY();
		float[] z = flat.getVerticesZ();
		int[] a = flat.getFaceIndices1();
		int[] b = flat.getFaceIndices2();
		int[] c = flat.getFaceIndices3();
		boolean[] skin = facesIn(flat, BASE_SKIN);
		for (int face = 0; face < skin.length; face++)
		{
			if (before[a[face]] != x[a[face]] || before[b[face]] != x[b[face]] || before[c[face]] != x[c[face]])
			{
				// Has the sign of x if it faces outwards.
				float turned = (y[b[face]] - y[a[face]]) * (z[c[face]] - z[a[face]]) - (z[b[face]] - z[a[face]]) * (y[c[face]] - y[a[face]]);
				hidden[face] |= turned * (x[a[face]] + x[b[face]] + x[c[face]]) <= 0;
			}
			skin[face] &= !hidden[face];
		}
		int[] others = corners(flat, skin);
		float[] elfX = elf.getVerticesX();
		float[] elfY = elf.getVerticesY();
		float[] elfZ = elf.getVerticesZ();
		for (int point : corners(elf, ears))
		{
			if (Math.abs(elfX[point]) >= CHATHEAD_EAR_REACH)
			{
				continue;
			}
			int nearest = -1;
			float least = EAR_GAP * EAR_GAP;
			for (int other : others)
			{
				float across = x[other] - elfX[point];
				float down = y[other] - elfY[point];
				float back = z[other] - elfZ[point];
				float gap = across * across + down * down + back * back;
				if (gap < least)
				{
					least = gap;
					nearest = other;
				}
			}
			if (nearest != -1)
			{
				elfX[point] = x[nearest];
				elfY[point] = y[nearest];
				elfZ[point] = z[nearest];
			}
		}
		return client.mergeModels(flat, elf);
	}

	/**
	 * Gives a head the shades and normals it had without elf ears, and the ears those of the skin they're on.
	 *
	 * @param before the head without them, with the same faces first
	 * @param start the first ear face
	 * @param end the face after the last ear face
	 * @param tips how far out only the ears' tips reach
	 * @param bald a bald head, for ears that are on hair
	 */
	private static void followSkin(Model model, Model before, boolean[] skin, int start, int end, int tips, Model bald, boolean[] baldSkin)
	{
		int[][] corners = corners(model);
		int[][] colours = colours(model);
		int[][] cornersBefore = corners(before);
		int[][] coloursBefore = colours(before);
		int[][] facing = facing(model);
		int[][] facingBefore = facing(before);
		boolean known = facing[0] != null && facingBefore[0] != null && facing(bald)[0] != null;
		Map<Integer, Integer> shades = new HashMap<>();
		boolean[] stayed = new boolean[model.getVerticesCount()];
		for (int face = 0; face < start; face++)
		{
			for (int i = 0; i < corners.length && colours[2][face] != -2; i++)
			{
				int point = corners[i][face];
				int pointBefore = cornersBefore[i][face];
				colours[i][face] = coloursBefore[i][face];
				// Pressing the ears can join several points, which then go by the one that was there.
				boolean stays = model.getVerticesX()[point] == before.getVerticesX()[pointBefore];
				for (int axis = 0; axis < facing.length && known && (stays || !stayed[point]); axis++)
				{
					facing[axis][point] = facingBefore[axis][pointBefore];
				}
				stayed[point] |= stays;
				if (skin[face] && coloursBefore[2][face] >= 0 && (stays || !shades.containsKey(point)))
				{
					shades.put(point, coloursBefore[i][face]);
				}
			}
		}
		int[][] baldCorners = corners(bald);
		int[][] baldColours = colours(bald);
		Map<Integer, Integer> baldShades = new HashMap<>();
		for (int face = 0; face < bald.getFaceCount(); face++)
		{
			for (int i = 0; i < corners.length && baldSkin[face] && baldColours[2][face] >= 0; i++)
			{
				baldShades.put(baldCorners[i][face], baldColours[i][face]);
			}
		}

		for (int side : new int[]{-1, 1})
		{
			Set<Integer> roots = new HashSet<>();
			Set<Integer> tip = new HashSet<>();
			for (int face = start; face < end; face++)
			{
				for (int i = 0; i < corners.length && colours[2][face] != -2; i++)
				{
					float out = model.getVerticesX()[corners[i][face]] * side;
					if (out > 0)
					{
						(out > tips ? tip : roots).add(corners[i][face]);
					}
				}
			}
			// The skin point each root of the ear is on.
			Map<Integer, Integer> on = nearest(model, roots, model, shades.keySet());
			boolean onHair = on.entrySet().stream().mapToDouble(pair -> distance(model, pair.getKey(), model, pair.getValue()))
				.average().orElse(Double.MAX_VALUE) > ON_SKIN;
			Map<Integer, Integer> from = onHair ? baldShades : shades;
			if (onHair)
			{
				on = nearest(model, roots, bald, baldShades.keySet());
			}
			if (on.isEmpty())
			{
				continue;
			}
			int colour = from.get(on.values().iterator().next()) & ~127
				| (int) on.values().stream().mapToInt(point -> from.get(point) & 127).average().orElse(0);
			for (int face = start; face < end; face++)
			{
				for (int i = 0; i < corners.length && colours[2][face] != -2; i++)
				{
					int point = corners[i][face];
					if (tip.contains(point) || on.containsKey(point))
					{
						colours[i][face] = tip.contains(point) ? colour : from.get(on.get(point));
					}
				}
			}
			for (int axis = 0; axis < facing.length && known; axis++)
			{
				int[] facings = facing[axis];
				int[] skinFacings = onHair ? facing(bald)[axis] : facings;
				int all = on.values().stream().mapToInt(point -> skinFacings[point]).sum();
				on.forEach((point, other) -> facings[point] = stayed[point] ? facings[point] : skinFacings[other]);
				tip.forEach(point -> facings[point] = all);
			}
		}
	}

	/** The nearest of the other points for each of the given ones. The others can be another model's. */
	private static Map<Integer, Integer> nearest(Model model, Set<Integer> points, Model other, Set<Integer> others)
	{
		Map<Integer, Integer> nearest = new HashMap<>();
		for (int point : points)
		{
			others.stream().min(Comparator.comparingDouble(candidate -> distance(model, point, other, candidate)))
				.ifPresent(candidate -> nearest.put(point, candidate));
		}
		return nearest;
	}

	private static double distance(Mesh<?> model, int point, Mesh<?> other, int otherPoint)
	{
		double x = model.getVerticesX()[point] - other.getVerticesX()[otherPoint];
		double y = model.getVerticesY()[point] - other.getVerticesY()[otherPoint];
		double z = model.getVerticesZ()[point] - other.getVerticesZ()[otherPoint];
		return Math.sqrt(x * x + y * y + z * z);
	}

	static float[][] places(Model model)
	{
		return new float[][]{model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
	}

	static int[][] corners(Model model)
	{
		return new int[][]{model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
	}

	static int[][] colours(Model model)
	{
		return new int[][]{model.getFaceColors1(), model.getFaceColors2(), model.getFaceColors3()};
	}

	/** The normal of each point, by axis. */
	static int[][] facing(Model model)
	{
		return new int[][]{model.getVertexNormalsX(), model.getVertexNormalsY(), model.getVertexNormalsZ()};
	}

	/** The corner points of the given faces. */
	private static int[] corners(ModelData data, boolean[] faces)
	{
		int[] a = data.getFaceIndices1();
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		return IntStream.range(0, faces.length).filter(face -> faces[face])
			.flatMap(face -> IntStream.of(a[face], b[face], c[face])).distinct().toArray();
	}

	/** Which faces of an elf's head are the ears: skin that reaches further out than given. */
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

	/** A copy of an ear piece, moved from body type B's ears to where A's are in the world. */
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

	/** Extends the hidden faces with a piece's: all that aren't kept. */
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

	/** The models of a head's pieces, or null if they aren't available. */
	@Nullable
	private int[] pieceModels(Head head)
	{
		NPCComposition npc = client.getNpcDefinition(head.getNpcId());
		int[] models = npc == null ? null : npc.getModels();
		if (models == null || Arrays.stream(head.getPieces()).anyMatch(piece -> piece >= models.length))
		{
			return null;
		}
		return Arrays.stream(head.getPieces()).map(piece -> models[piece]).toArray();
	}

	/** Loads models, or returns null if one isn't available (yet). An id of -1 stays null. */
	@Nullable
	private ModelData[] load(@Nullable int... models)
	{
		if (models == null)
		{
			return null;
		}
		// Asks for all of them, so they load at the same time.
		ModelData[] parts = new ModelData[models.length];
		boolean ready = true;
		for (int i = 0; i < models.length; i++)
		{
			parts[i] = models[i] == -1 ? null : load(models[i]);
			ready &= parts[i] != null || models[i] == -1;
		}
		return ready ? parts : null;
	}

	/** Loads one model, or returns null if it isn't available (yet). */
	@Nullable
	private ModelData load(int model)
	{
		ModelData data = loaded.get(model);
		if (data == null)
		{
			data = client.loadModelData(model);
			if (data == null)
			{
				log.debug("Makeover Apprentice: model {} not loaded", model);
				return null;
			}
			loaded.put(model, data);
		}
		// A copy, as the remembered model must stay unchanged.
		return data.shallowCopy();
	}

	/** A copy of a model, moved down and back. */
	@Nullable
	private static ModelData moved(@Nullable ModelData data, int down, int back)
	{
		return data == null || down == 0 && back == 0 ? data : data.shallowCopy().cloneVertices().translate(0, down, back);
	}

	/**
	 * Gives a head's pieces their NPC's colours, and its skin and hair those of the look.
	 *
	 * @param npc null for the player's own head
	 * @param isHair gets which faces are hair
	 * @return which faces are skin
	 */
	private static boolean[] recolour(ModelData data, @Nullable NPCComposition npc, Look look, boolean[] isHair)
	{
		short[] find = npc == null ? null : npc.getColorToReplace();
		short[] replace = npc == null ? null : npc.getColorToReplaceWith();
		int swaps = find == null || replace == null ? 0 : Math.min(find.length, replace.length);
		// Other parts in the NPC's skin or hair colour, such as a collar, get the base colours to go along with the
		// rest.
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
		// Found before the swaps, as other parts can end up in the same colours.
		boolean[] skin = facesIn(data, BASE_SKIN);
		boolean[] hair = facesIn(data, BASE_HAIR);
		boolean[] hairShade = facesIn(data, BASE_HAIR_SHADE);
		for (int face = 0; face < isHair.length; face++)
		{
			isHair[face] = hair[face] || hairShade[face];
		}
		for (int i = 0; i < swaps; i++)
		{
			data.recolor(find[i], replace[i]);
		}
		if (look.getHair() != -1)
		{
			paint(data, hair, look.getHair() >>> 16);
			paint(data, hairShade, look.getHair());
		}
		else if (npcColour(find, replace, BASE_HAIR_SHADE) == (BASE_HAIR_SHADE & 0xFFFF))
		{
			// The player's beard can have the second shade while the NPC has no colour for it.
			paint(data, hairShade, npcColour(find, replace, BASE_HAIR));
		}
		if (look.getSkin() != -1)
		{
			paint(data, skin, look.getSkin());
		}
		if (npc != null && look.getHead().getNpcId() == SHAVED && look.getSkin() != -1 && look.getHair() != -1)
		{
			data.recolor(STUBBLE, stubble((short) look.getSkin(), (short) (look.getHair() >>> 16)));
		}
		return skin;
	}

	/** The colour of shaved hair, between the skin's and the hair's. */
	private static short stubble(short skin, short hair)
	{
		int from = JagexColor.unpackLuminance(skin);
		return JagexColor.packHSL(JagexColor.unpackHue(skin),
			Math.max(0, JagexColor.unpackSaturation(skin) + STUBBLE_SATURATION),
			(int) Math.round(from + (JagexColor.unpackLuminance(hair) - from) * STUBBLE_HAIR));
	}

	/** Gives some faces another colour, on a model with its own colour list. */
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

	/** The colour an NPC gives a base colour, or the base colour if it has no swap. */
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

	/** Which faces of a chathead are its irises, before its colours are changed. */
	private static boolean[] irises(ModelData head)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		int[] a = head.getFaceIndices1();
		int[] b = head.getFaceIndices2();
		int[] c = head.getFaceIndices3();
		boolean[] faces = facesIn(head, IRISES);
		for (int face = 0; face < faces.length; face++)
		{
			// Some hats have the same colours elsewhere.
			faces[face] &= inEye(x[a[face]], y[a[face]], z[a[face]]) && inEye(x[b[face]], y[b[face]], z[b[face]])
				&& inEye(x[c[face]], y[c[face]], z[c[face]]);
		}
		return faces;
	}

	/** Whether a point of a chathead is within one of the eyes. */
	private static boolean inEye(float x, float y, float z)
	{
		return Math.abs(x) > EYE_IN && Math.abs(x) < EYE_OUT && y > EYE_TOP && y < EYE_BOTTOM && z > EYE_FRONT && z < EYE_BACK;
	}

	/** Only those of the given faces on the right (positive x) or left side of the face. */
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

	/** A copy of the glasses with the frame in the chosen colour. */
	private static ModelData inColour(ModelData source, Glasses glasses, int colour)
	{
		return source.shallowCopy().cloneColors().recolor((short) glasses.getFrameColour(), (short) colour);
	}

	/**
	 * Replaces a piece's given colours with a chosen one, keeping their relative lightness. The piece needs its own
	 * colour list.
	 */
	private static ModelData inShades(ModelData piece, short[] colours, int chosen)
	{
		short pick = (short) chosen;
		int total = 0;
		for (short colour : colours)
		{
			total += JagexColor.unpackLuminance(colour);
		}
		int shift = JagexColor.unpackLuminance(pick) - total / Math.max(1, colours.length);
		for (short colour : colours)
		{
			int luminance = Math.max(0, Math.min(JagexColor.LUMINANCE_MAX, JagexColor.unpackLuminance(colour) + shift));
			piece.recolor(colour, JagexColor.packHSL(JagexColor.unpackHue(pick), JagexColor.unpackSaturation(pick), luminance));
		}
		return piece;
	}

	/**
	 * A copy of the earring's piece in the chosen colour, mirrored if asked.
	 *
	 * @param own which of the piece's faces are the earring's
	 */
	private static ModelData earringCopy(ModelData source, boolean[] own, Look look, boolean mirror)
	{
		Earring earring = look.getEarring();
		ModelData copy = source.shallowCopy().cloneColors().cloneVertices();
		gatherOthers(copy, own);
		float[] x = copy.getVerticesX();
		inShades(copy, earring.getColours(), look.getEarringColour());
		if (mirror)
		{
			for (int i = 0; i < copy.getVerticesCount(); i++)
			{
				x[i] = -x[i];
			}
		}
		return earring.isHanging() ? copy.translate(0, EARRINGS_APART, 0) : copy;
	}

	/**
	 * Moves all points of a piece that none of the given faces use to one place, so merging makes them one. Otherwise
	 * they'd throw off the points that animations turn about.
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
			// Half a unit off, to stay apart from the head's own points.
			float middle = others.length == 0 ? 0 : place[others[0]] + 0.5f;
			for (int point : others)
			{
				place[point] = middle;
			}
		}
	}

	/** Only a piece's first two faces. */
	private static boolean[] firstTwo(ModelData piece)
	{
		boolean[] faces = new boolean[piece.getFaceCount()];
		Arrays.fill(faces, 0, 2, true);
		return faces;
	}

	/**
	 * The underside of a head's nose: the first two faces of a copy of a plain jaw, meeting in the middle of a
	 * moustache's top edge. Null if the nose isn't in its usual place.
	 *
	 * @param beard the jaw or beard that's on the head
	 * @param corner where one of the nose's back corners usually is
	 */
	@Nullable
	private static ModelData noseBottom(ModelData head, ModelData[] beard, ModelData jaw, int[] corner)
	{
		float[][] open = openNose(head, corner);
		if (open == null)
		{
			return null;
		}
		float out = open[0][0];
		int down = (int) open[0][1];
		float back = open[0][2];
		float moustache = 0;
		for (ModelData part : beard)
		{
			moustache = Math.min(moustache, front(part, 0, down));
		}
		ModelData bottom = jaw.shallowCopy().cloneVertices();
		gatherOthers(bottom, firstTwo(bottom));
		// The two faces share the second and third of these points.
		place(bottom, bottom.getFaceIndices1()[0], out, down, back);
		place(bottom, bottom.getFaceIndices2()[0], 0, open[1][1], open[1][2]);
		place(bottom, bottom.getFaceIndices3()[0], moustache == 0 ? -out : 0, down, moustache == 0 ? back : moustache);
		place(bottom, bottom.getFaceIndices3()[1], -out, down, back);
		return bottom;
	}

	/**
	 * Where the three corners of a head's nose are, left, tip and right, or null if it's closed or not in its usual
	 * place.
	 *
	 * @param corner where one of the back corners usually is
	 */
	@Nullable
	private static float[][] openNose(ModelData head, int[] corner)
	{
		int out = corner[0];
		int back = corner[2];
		// The nose can be one lower.
		int down = front(head, out, corner[1]) == back ? corner[1] : corner[1] + 1;
		int tipDown = front(head, 0, corner[1] - 1) < back ? corner[1] - 1 : corner[1];
		float tip = front(head, 0, tipDown);
		if (tip >= back || front(head, out, down) != back || front(head, -out, down) != back || hasFace(head, out, down, tipDown, back))
		{
			return null;
		}
		return new float[][]{{out, down, back}, {0, tipDown, tip}, {-out, down, back}};
	}

	/**
	 * The three corners of the open nose of headgear that hides the hair, each as three times one of its faces, counted
	 * over all its models as in the player's, plus which corner of that. Empty if there's none, null while it's loading.
	 */
	@Nullable
	int[] noseCorners(int equipmentId, boolean bodyB)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] parts = models == null ? null : load(models.getWorld());
		if (parts == null)
		{
			return null;
		}
		if (Arrays.stream(models.getWorld()).anyMatch(NOSE_COVERED::contains))
		{
			return new int[0];
		}
		int[] usual = (bodyB ? NOSE_B : NOSE_A).clone();
		usual[1] -= models.getWorldDown();
		int before = 0;
		for (ModelData part : parts)
		{
			float[][] open = openNose(part, usual);
			int[] found = open == null ? new int[0] : Arrays.stream(open).mapToInt(place -> skinCorner(part, place)).filter(corner -> corner != -1).toArray();
			if (found.length == usual.length)
			{
				int first = before * found.length;
				return Arrays.stream(found).map(corner -> first + corner).toArray();
			}
			before += part.getFaceCount();
		}
		return new int[0];
	}

	/** Three times a skin face with a corner at this place, plus which corner, or -1. */
	private static int skinCorner(ModelData part, float[] place)
	{
		int[][] corners = {part.getFaceIndices1(), part.getFaceIndices2(), part.getFaceIndices3()};
		boolean[] skin = facesIn(part, BASE_SKIN, ZOMBIE_SKIN);
		for (int i = 0; i < skin.length * corners.length; i++)
		{
			int point = corners[i % corners.length][i / corners.length];
			if (skin[i / corners.length] && part.getVerticesX()[point] == place[0] && part.getVerticesY()[point] == place[1]
				&& part.getVerticesZ()[point] == place[2])
			{
				return i;
			}
		}
		return -1;
	}

	/** A model of which only the first face shows, for the underside of a nose, or null while it's loading. */
	@Nullable
	Model noseCover()
	{
		ModelData piece = load(PLAIN_JAW_A);
		if (piece == null)
		{
			return null;
		}
		boolean[] hidden = new boolean[piece.getFaceCount()];
		Arrays.fill(hidden, 1, hidden.length, true);
		return hide(piece.cloneVertices().cloneColors().cloneTransparencies(true).light(), hidden);
	}

	/** The glasses for the player's own face in headgear that hides the hair, if they have room there. None while it loads. */
	Glasses glassesOnFace(int equipmentId, boolean bodyB, Glasses glasses)
	{
		FaceRoom room = glasses == Glasses.NONE ? null : room(equipmentId, bodyB);
		return room == null || !room.isGlasses() ? Glasses.NONE : glassesWith(new Hat(equipmentId, null), bodyB, glasses);
	}

	/** The same for a pipe. */
	Pipe pipeOnFace(int equipmentId, boolean bodyB, Pipe pipe)
	{
		FaceRoom room = pipe == Pipe.NONE ? null : room(equipmentId, bodyB);
		return room == null || !room.isPipe() ? Pipe.NONE : pipe;
	}

	/** The room on the face in headgear that hides the hair, or null while models load. */
	@Nullable
	private FaceRoom room(int equipmentId, boolean bodyB)
	{
		List<Object> key = List.of(equipmentId, bodyB);
		FaceRoom known = rooms.get(key);
		if (known != null)
		{
			return known;
		}
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] headgear = models == null ? null : load(models.getWorld());
		ModelData jaw = load(bodyB ? PLAIN_JAW_B : PLAIN_JAW_A);
		if (headgear == null || jaw == null)
		{
			return null;
		}
		FaceRoom room;
		if (Arrays.stream(models.getWorld()).anyMatch(NOTHING_ON::contains))
		{
			room = new FaceRoom(false, false);
		}
		else
		{
			ModelData[] face = with(moved(jaw, -models.getWorldDown(), 0), headgear);
			boolean[][] bare = Arrays.stream(face).map(part -> facesIn(part, BASE_SKIN, ZOMBIE_SKIN, BLACK)).toArray(boolean[][]::new);
			room = FaceRoom.find(face, bare, models.getWorldDown(), bodyB);
			if (Arrays.stream(models.getWorld()).anyMatch(RIGHT_PATCH::contains))
			{
				// The monocle goes on the other eye.
				room = new FaceRoom(true, room.isPipe());
			}
		}
		rooms.put(key, room);
		return room;
	}

	/**
	 * Glasses and a pipe for the player's own face in headgear that hides the hair, those that have room there.
	 *
	 * @return null while models load
	 */
	@Nullable
	FaceExtras faceExtras(int equipmentId, boolean bodyB, Glasses glasses, int glassesColour, Pipe pipe, int pipeColour)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] headgear = models == null ? null : load(models.getWorld());
		ModelData jaw = load(bodyB ? PLAIN_JAW_B : PLAIN_JAW_A);
		Glasses fitting = glassesOnFace(equipmentId, bodyB, glasses);
		Pipe fittingPipe = pipeOnFace(equipmentId, bodyB, pipe);
		ModelData[] worn = load(pieceModel(fitting.getNpcId(), fitting.getPiece()), pieceModel(fittingPipe.getNpcId(), fittingPipe.getPiece()));
		if (headgear == null || jaw == null || worn == null)
		{
			return null;
		}
		int down = models.getWorldDown();
		// Its faces are hidden, for points that aren't used.
		ModelData joined = jaw;
		int glassesEnd = 0;
		if (worn[0] != null)
		{
			glassesEnd = jaw.getFaceCount() + worn[0].getFaceCount();
			joined = client.mergeModels(joined, moved(inColour(worn[0], fitting, glassesColour),
				(bodyB ? fitting.getDownB() : fitting.getDownA()) - down, bodyB ? fitting.getBackB() : fitting.getBackA()));
		}
		if (worn[1] != null)
		{
			joined = client.mergeModels(joined, moved(inShades(worn[1].shallowCopy().cloneColors(), pipe.getColours(), pipeColour),
				(bodyB ? pipe.getDownB() : pipe.getDownA()) - down, bodyB ? pipe.getBackB() : pipe.getBackA()));
		}
		if (joined == jaw)
		{
			return NOTHING;
		}
		ModelData data = joined.cloneTransparencies(true);
		boolean[] hidden = new boolean[data.getFaceCount()];
		Arrays.fill(hidden, 0, jaw.getFaceCount(), true);
		int[] front = glassesFront(data, jaw.getFaceCount(), glassesEnd);
		// The monocle has a cord, which can hang over headgear.
		if (fitting != Glasses.MONOCLE)
		{
			hideArms(data, jaw.getFaceCount(), glassesEnd, front, headgear, hidden);
		}
		shrinkFaces(data, hidden);
		Model model = hide(data.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z), hidden);
		gatherSpare(model);
		FaceCorners face = new FaceCorners();
		face.addHeadgear(headgear, FACE_BOTTOM - down);
		double[] nearer = new double[front.length];
		Arrays.fill(nearer, FaceWear.GLASSES_NEARER);
		return new FaceExtras(model, front, nearer, face.corners(), face.places(),
			new int[0], new int[0], 0, 0, new int[0], new int[0], new int[3][0]);
	}

	/** The beard for the player's own face in headgear that hides the hair, or their own if another doesn't fit in it. */
	Beard beardWith(int equipmentId, boolean bodyB, Beard beard)
	{
		ItemModels models = bodyB || beard == Beard.OWN ? null : ownChathead.itemModels(equipmentId, false);
		return models == null || Arrays.stream(models.getWorld()).anyMatch(NO_BEARD::contains) ? Beard.OWN : beard;
	}

	/** Whether headgear that hides the hair leaves the ears bare, so they can be an elf's. */
	boolean hasBareEars(int equipmentId, boolean bodyB)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		return models != null && Arrays.stream(models.getWorld()).anyMatch(BARE_EARS::contains);
	}

	/** Whether any hair or beard shows with headgear that hides the player's own hair. */
	boolean showsHair(int equipmentId, boolean bodyB, Beard beard, int ownBeard)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] headgear = models == null ? null : load(models.getWorld());
		ModelData[] own = load(ownChathead.worldModels(ownBeard, bodyB));
		return headgear != null && own != null && (hasHair(headgear) || beard != Beard.OWN || hasHair(own));
	}

	private static boolean hasHair(ModelData[] parts)
	{
		return Arrays.stream(parts).anyMatch(HeadBuilder::hasHair);
	}

	private static boolean hasHair(ModelData part)
	{
		for (short colour : part.getFaceColors())
		{
			if (colour == BASE_HAIR || colour == BASE_HAIR_SHADE)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * A beard in place of the player's own in headgear that hides the hair but not the jaw, or their own in another colour,
	 * and that colour for hair that's part of the headgear, which can also hide the jaw.
	 *
	 * @param ownBeard the player's own by equipment id
	 * @param hair the colour for both, as in Look, and the player's own
	 * @param elfEars whether the headgear's own ears become an elf's, see hasBareEars
	 * @return null while models load
	 */
	@Nullable
	FaceExtras beardOnFace(int equipmentId, boolean bodyB, Beard beard, int ownBeard, int skin, int hair, int ownHair, boolean elfEars)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] headgear = models == null ? null : load(models.getWorld());
		int[] ownModels = ownChathead.worldModels(ownBeard, bodyB);
		// Without a jaw of their own, the headgear hides it.
		int[] beardModels = ownBeard == 0 ? ownModels : beardModels(beard, ownBeard, bodyB);
		ModelData[] own = load(ownModels);
		ModelData[] parts = load(beardModels);
		// A team icon in the same slot comes after the beard.
		int jawStart = ownBeard < PlayerComposition.ITEM_OFFSET ? own == null ? 0 : faces(own) : hatFaces(ownBeard, bodyB);
		if (headgear == null || own == null || parts == null || own.length > 0 && jawStart == 0)
		{
			return null;
		}
		boolean same = Arrays.equals(ownModels, beardModels);
		if (own.length > 0 && faces(own) == 0 || skin == -1 || hair == -1 || same && !elfEars && (hair == ownHair || !hasHair(own) && !hasHair(headgear)))
		{
			return NOTHING;
		}
		inHairColour(parts, 0);
		int down = models.getWorldDown();
		int start = faces(headgear);
		// The headgear is there for the light where they meet, and to cover the beard as in the game.
		ModelData data = client.mergeModels(Stream.concat(Arrays.stream(headgear), Arrays.stream(parts)
			.map(part -> moved(part, -down, 0))).toArray(ModelData[]::new)).cloneColors().cloneTransparencies(true);
		data.recolor(BASE_SKIN, (short) skin).recolor(BASE_HAIR, (short) (hair >>> 16)).recolor(BASE_HAIR_SHADE, (short) hair);
		boolean[] hidden = new boolean[data.getFaceCount()];
		Model lit = data.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z);
		boolean[] bare = new boolean[start];
		boolean[] isHair = new boolean[start];
		int before = 0;
		for (ModelData part : headgear)
		{
			System.arraycopy(facesIn(part, BASE_SKIN, ZOMBIE_SKIN), 0, bare, before, part.getFaceCount());
			System.arraycopy(facesIn(part, BASE_HAIR, BASE_HAIR_SHADE), 0, isHair, before, part.getFaceCount());
			before += part.getFaceCount();
		}
		float reach = Arrays.stream(models.getWorld()).filter(BEARD_REACHES::containsKey).mapToObj(BEARD_REACHES::get)
			.findFirst().orElse(BEARD_REACH);
		float[] nearer = BeardCover.find(lit, bare, BEARD_PRIORITY, reach);
		int[] covers = IntStream.range(0, start).filter(i -> nearer[i] > 0).toArray();
		BitSet earTips = elfEars ? stretchEars(lit) : new BitSet();
		int[][] corners = corners(lit);
		int[] ears = IntStream.range(0, start).filter(i -> Arrays.stream(corners).anyMatch(corner -> earTips.get(corner[i]))).toArray();
		int[] hairFaces = IntStream.concat(IntStream.range(0, hair == ownHair ? 0 : start).filter(i -> isHair[i]), Arrays.stream(ears)).toArray();
		int[][] hairShades = Arrays.stream(colours(lit)).map(shades -> Arrays.stream(hairFaces).map(i -> shades[i]).toArray()).toArray(int[][]::new);
		Arrays.fill(hairShades[2], hairFaces.length - ears.length, hairFaces.length, PlayerBody.HIDDEN);
		Arrays.fill(hidden, 0, start, true);
		int[] copied = IntStream.concat(Arrays.stream(covers), Arrays.stream(ears)).toArray();
		Arrays.stream(copied).forEach(i -> hidden[i] = false);
		Model model = hide(lit, hidden);
		gatherSpare(model);
		FaceCorners face = new FaceCorners();
		face.addHeadgear(headgear, FACE_BOTTOM - down);
		face.addJaw(own, -jawStart, FACE_BOTTOM, down);
		// Which corner of the player's model each point stays on, and how much nearer it goes.
		Map<Integer, Integer> pinned = new TreeMap<>();
		Map<Integer, Float> front = new TreeMap<>();
		for (int i = 0; i < copied.length * corners.length; i++)
		{
			int side = i % corners.length;
			int from = copied[i / corners.length];
			pinned.put(corners[side][from], from * corners.length + side);
			if (nearer[from] > 0)
			{
				front.merge(corners[side][from], nearer[from], Math::max);
			}
		}
		pinned.keySet().removeIf(earTips::get);
		usedPoints(model).stream().filter(point -> !pinned.containsKey(point)).forEach(point ->
		{
			int corner = cornerAt(own, -jawStart, model, point, down);
			if (corner != 0)
			{
				pinned.put(point, corner);
			}
		});
		return new FaceExtras(model, front.keySet().stream().mapToInt(Integer::intValue).toArray(),
			front.values().stream().mapToDouble(Float::doubleValue).toArray(), face.corners(), face.places(),
			pinned.keySet().stream().mapToInt(Integer::intValue).toArray(),
			pinned.values().stream().mapToInt(Integer::intValue).toArray(), jawStart, faces(own), covers, hairFaces, hairShades);
	}

	/** Moves the middle of a helm's bare ears out to where the tips of an elf's are. Returns those points. */
	private static BitSet stretchEars(Model model)
	{
		BitSet tips = new BitSet();
		float[][] places = places(model);
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			if (Math.abs(places[0][point]) == BARE_EAR[0] && places[1][point] == BARE_EAR[1] && places[2][point] == BARE_EAR[2])
			{
				tips.set(point);
				places[0][point] = Math.signum(places[0][point]) * BARE_EAR_TIP[0];
				places[1][point] = BARE_EAR_TIP[1];
				places[2][point] = BARE_EAR_TIP[2];
			}
		}
		return tips;
	}

	private static int faces(ModelData[] parts)
	{
		return Arrays.stream(parts).mapToInt(ModelData::getFaceCount).sum();
	}

	/**
	 * The corner of the player's own jaw where a beard's point is, or 0 if there's none.
	 *
	 * @param first where the jaw's faces start, counted from the end of the player's model
	 * @param down how much lower the jaw is than the beard's model
	 */
	private static int cornerAt(ModelData[] jaw, int first, Model beard, int point, int down)
	{
		int before = first;
		for (ModelData part : jaw)
		{
			int[][] corners = {part.getFaceIndices1(), part.getFaceIndices2(), part.getFaceIndices3()};
			for (int i = 0; i < part.getFaceCount() * corners.length; i++)
			{
				int other = corners[i % corners.length][i / corners.length];
				if (part.getVerticesX()[other] == beard.getVerticesX()[point] && part.getVerticesY()[other] == beard.getVerticesY()[point] + down
					&& part.getVerticesZ()[other] == beard.getVerticesZ()[point])
				{
					return before * corners.length + i;
				}
			}
			before += part.getFaceCount();
		}
		return 0;
	}

	/** The points of the front of glasses, without the arms behind it. */
	private static int[] glassesFront(ModelData data, int start, int end)
	{
		int[][] corners = {data.getFaceIndices1(), data.getFaceIndices2(), data.getFaceIndices3()};
		float[] z = data.getVerticesZ();
		int[] points = IntStream.range(start, end).flatMap(face -> Arrays.stream(corners).mapToInt(corner -> corner[face])).distinct().toArray();
		double back = Arrays.stream(points).mapToDouble(point -> z[point]).min().orElse(0) + GLASSES_FRONT;
		return Arrays.stream(points).filter(point -> z[point] < back).toArray();
	}

	/** Hides the arms of glasses if they'd go over the outside of headgear. */
	private static void hideArms(ModelData data, int start, int end, int[] front, ModelData[] headgear, boolean[] hidden)
	{
		BitSet points = new BitSet();
		Arrays.stream(front).forEach(points::set);
		boolean[][] bare = Arrays.stream(headgear)
			.map(part -> facesIn(part, BASE_SKIN, ZOMBIE_SKIN, BLACK, BASE_HAIR, BASE_HAIR_SHADE)).toArray(boolean[][]::new);
		if (!FaceRoom.armsGoOver(data, start, end, points, FaceWear.GLASSES_NEARER, headgear, bare))
		{
			return;
		}
		for (int face = start; face < end; face++)
		{
			hidden[face] = !points.get(data.getFaceIndices1()[face]) || !points.get(data.getFaceIndices2()[face])
				|| !points.get(data.getFaceIndices3()[face]);
		}
	}

	/** Collects corners of the player's face in their model, with their places in the headgear's models. */
	private static class FaceCorners
	{
		private final List<Integer> corners = new ArrayList<>();
		private final List<float[]> places = new ArrayList<>();

		/** Adds the skin at the front of headgear, above this height. Its faces come first in the player's model. */
		void addHeadgear(ModelData[] headgear, float bottom)
		{
			int before = 0;
			for (ModelData part : headgear)
			{
				add(part, facesIn(part, BASE_SKIN, ZOMBIE_SKIN), before, bottom, 0);
				before += part.getFaceCount();
			}
		}

		/** Adds the player's own jaw, whose faces start here, as far down as that is from the headgear's models. */
		void addJaw(ModelData[] jaw, int first, float bottom, int down)
		{
			int before = first;
			for (ModelData part : jaw)
			{
				boolean[] all = new boolean[part.getFaceCount()];
				Arrays.fill(all, true);
				add(part, all, before, bottom, down);
				before += part.getFaceCount();
			}
		}

		private void add(ModelData part, boolean[] wanted, int before, float bottom, int down)
		{
			int[][] points = {part.getFaceIndices1(), part.getFaceIndices2(), part.getFaceIndices3()};
			for (int i = 0; i < wanted.length * points.length; i++)
			{
				int point = points[i % points.length][i / points.length];
				if (wanted[i / points.length] && part.getVerticesZ()[point] < 0 && part.getVerticesY()[point] < bottom)
				{
					corners.add(before * points.length + i);
					places.add(new float[]{part.getVerticesX()[point], part.getVerticesY()[point] - down, part.getVerticesZ()[point]});
				}
			}
		}

		int[] corners()
		{
			return corners.stream().mapToInt(Integer::intValue).toArray();
		}

		float[][] places()
		{
			float[][] byAxis = new float[3][places.size()];
			for (int i = 0; i < places.size(); i++)
			{
				for (int axis = 0; axis < byAxis.length; axis++)
				{
					byAxis[axis][i] = places.get(i)[axis];
				}
			}
			return byAxis;
		}
	}

	/** How wide the back of a nose is. */
	int noseWidth(boolean bodyB)
	{
		return 2 * (bodyB ? NOSE_B : NOSE_A)[0];
	}

	/** The shade of a nose's underside next to this shade. */
	static int noseShade(int shade)
	{
		return shade & ~127 | Math.round((shade & 127) * NOSE_SHADE);
	}

	/**
	 * Whether the nose is closed already: a face with all corners at these two heights, no further out or back than
	 * given and not all at the tip's.
	 */
	private static boolean hasFace(ModelData head, int out, int down, int tipDown, int back)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		int[] a = head.getFaceIndices1();
		int[] b = head.getFaceIndices2();
		int[] c = head.getFaceIndices3();
		for (int face = 0; face < head.getFaceCount(); face++)
		{
			boolean all = true;
			boolean low = false;
			for (int point : new int[]{a[face], b[face], c[face]})
			{
				all &= Math.abs(x[point]) <= out && z[point] <= back && (y[point] == down || y[point] == tipDown);
				low |= y[point] == down;
			}
			if (all && low)
			{
				return true;
			}
		}
		return false;
	}

	/** Moves the nose's underside into place, two faces from this one on, in darker shades of the nose around it. */
	private static void closeNose(Model model, int start, boolean[] skin)
	{
		int[][] corners = corners(model);
		int[][] colours = colours(model);
		int[][] facing = facing(model);
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		// Its points, with the matching head point and shade of each.
		int[] points = IntStream.range(start, start + 2).flatMap(face -> Arrays.stream(corners).mapToInt(corner -> corner[face]))
			.distinct().toArray();
		int[] others = new int[points.length];
		int[] shades = new int[points.length];
		for (int point : points)
		{
			y[point] += NOSE_APART;
		}
		for (int face = 0; face < start; face++)
		{
			for (int i = 0; i < corners.length && skin[face] && colours[2][face] >= 0; i++)
			{
				int point = corners[i][face];
				for (int k = 0; k < points.length; k++)
				{
					if (x[points[k]] == x[point] && y[points[k]] == y[point] && z[points[k]] == z[point])
					{
						others[k] = point;
						shades[k] = colours[i][face];
					}
				}
			}
		}
		// The middle of a moustache has no skin shade.
		int[] known = Arrays.stream(shades).filter(shade -> shade != 0).toArray();
		if (known.length == 0)
		{
			return;
		}
		int average = known[0] & ~127 | (int) Arrays.stream(known).map(shade -> shade & 127).average().orElse(0);
		for (int k = 0; k < points.length; k++)
		{
			int shade = shades[k] == 0 ? average : shades[k];
			for (int face = start; face < start + 2; face++)
			{
				for (int i = 0; i < corners.length; i++)
				{
					colours[i][face] = corners[i][face] == points[k] ? noseShade(shade) : colours[i][face];
				}
			}
			for (int axis = 0; axis < facing.length && facing[0] != null && shades[k] != 0; axis++)
			{
				facing[axis][points[k]] = facing[axis][others[k]];
			}
		}
	}

	/** How far back the front one of a piece's points at this place is, or 0 for none. */
	private static float front(ModelData piece, int x, int y)
	{
		float front = 0;
		for (int point = 0; point < piece.getVerticesCount(); point++)
		{
			if (piece.getVerticesX()[point] == x && piece.getVerticesY()[point] == y)
			{
				front = Math.min(front, piece.getVerticesZ()[point]);
			}
		}
		return front;
	}

	/** Moves a point of a piece that has its own list of points. */
	private static void place(ModelData piece, int point, float x, float y, float z)
	{
		piece.getVerticesX()[point] = x;
		piece.getVerticesY()[point] = y;
		piece.getVerticesZ()[point] = z;
	}

	/** Which faces of a head's pieces are built-in earrings and the like, which it's worn without. */
	private boolean[] builtIn(int[] models, ModelData[] parts, boolean chathead)
	{
		Map<Integer, short[]> builtIn = new HashMap<>(chathead ? BUILT_INTO_CHATHEADS : BUILT_INTO_HEADS);
		for (Earring earring : Earring.values())
		{
			builtIn.put(chathead ? chatheadModel(earring.getNpcId(), earring.getChatPiece())
				: pieceModel(earring.getNpcId(), earring.getPiece()), earring.getColours());
		}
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

	/** Shrinks the marked faces to a point that no shown face uses, so they don't affect the shading of the others. */
	private static void shrinkFaces(ModelData data, boolean[] hidden)
	{
		int[] a = data.getFaceIndices1();
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		boolean[] used = new boolean[data.getVerticesCount()];
		for (int face = 0; face < hidden.length; face++)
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
		for (int face = 0; face < hidden.length; face++)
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

	/** One model piece of an NPC in the NPC's colours, or null if it isn't available. */
	@Nullable
	ModelData loadPiece(int npcId, int piece)
	{
		int model = pieceModel(npcId, piece);
		return model == -1 ? null : load(model);
	}

	/**
	 * A head's unlit model, with its hidden, skin and hair faces, the hat's face range and the first face of the
	 * earring's piece.
	 */
	@RequiredArgsConstructor
	private static class Unlit
	{
		private final ModelData data;
		private final boolean[] hidden;
		private final boolean[] skin;
		private final boolean[] hair;
		private final int hatStart;
		private final int hatEnd;
		private final int earringStart;
	}
}

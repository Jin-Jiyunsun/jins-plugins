package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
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
	// Both eyes as the game has them, as in Look.
	static final int PLAIN_EYES = BASE_EYES << 16 | BASE_EYES & 0xFFFF;
	// The same in the world.
	static final int BLACK_EYES = 0;
	// The colours eyes are modelled in on chatheads, including headgear with a face.
	private static final short[] IRISES = {BASE_EYES, 3365, 3470, 3604, 4506, 4510, 6682, 6689, -25146, 11160, 28077};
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
		// 25th anniversary helmet, V's helm, Rock-shell helm, and Morrigan's coif and Witch hat (type B).
		31751, 31826, 35943, 47962, 60071, 60075, 54126, 60306, 8747, 8753, 35956, 47981, 46644
	);
	// Headgear that neither glasses nor a pipe go on: camel masks, as their snout is in the skin's colour, Koriff's
	// cowl (type A), part of which moves differently from the face, and Void helms.
	private static final Set<Integer> NOTHING_ON = Set.of(
		10836, 10840, 44942, 19820, 162, 43254, 43285, 27150, 27138, 43267, 43298, 27151, 27137, 43268, 43299
	);
	// Headgear that hides the hair but not the jaw and keeps the player's own beard (type A): Koriff's cowl, as above,
	// and Saika's hood and veil, which are see-through.
	private static final Set<Integer> NO_BEARD = Set.of(44942, 44938, 44941);
	// Graceful hoods' world models. Their mask covers the jaw, so only glasses go on.
	private static final Set<Integer> ONLY_GLASSES = Set.of(
		28875, 28882, 31004, 31011, 39758, 39780, 40909, 40931, 46603, 46609, 55191, 55053, 63038, 63044
	);
	private static final Set<Integer> RIGHT_PATCH = Set.of(236, 410);
	// The bounds of the eyes on chatheads (y points down).
	private static final int EYE_IN = 6;
	private static final int EYE_OUT = 22;
	private static final int EYE_TOP = -36;
	private static final int EYE_BOTTOM = -7;
	private static final int EYE_FRONT = -56;
	private static final int EYE_BACK = -36;

	// Other colours that NPCs' beards are modelled in.
	private static final short[] BEARD_HAIR = {6674, 5662, 127, 6036, 7343};

	// Heads that aren't modelled in the base colours, by NPC: those of their skin and hair.
	private static final Map<Integer, short[]> COLOURED = Map.of(
		NpcID.WYRMSCRAIG_VILLAGER_3, new short[]{4442, 8534},
		NpcID.SWAN_FRANKLIN, new short[]{4544, BASE_HAIR},
		NpcID.PMOON_BUILDER2_CHATHEAD_SPOOF, new short[]{BASE_SKIN, 4},
		NpcID.VARLAMORE_WORKER_F_1, new short[]{BASE_SKIN, 4},
		// Ros's scarf, which is a setting instead.
		NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP, new short[]{3350, BASE_HAIR}
	);

	// Heads whose face differs a little from the players' in the world, and gets its shape.
	private static final Set<Integer> OTHER_FACE = Set.of(
		NpcID.VARLAMORE_CITIZEN_POOR_M_4, NpcID.PMOON_BUILDER2_CHATHEAD_SPOOF, NpcID.VARLAMORE_CITIZEN_RICH_M_5,
		NpcID.VARLAMORE_CITIZEN_RICH_M_2, NpcID.SWAN_FRANKLIN, NpcID.PENG_LARRY_ZOO, NpcID.WGS_THAERISK_CEMPHIER,
		NpcID.AVIUM_SAVANNAH_WORKER_F_1, NpcID.VARLAMORE_WORKER_F_1, NpcID.DOTI_XOCOTLA, NpcID.DOTI_NAIATLI,
		NpcID.SUNSET_COAST_HELMET_SHOP, NpcID.ANMA_ASSISTANT
	);
	// Which of their points that goes for: those in front of this, below the forehead and above the neck (y points
	// down). And how far each can be from its place on a player's face.
	private static final int FACE_BACK = -8;
	private static final int FACE_TOP = -184;
	private static final int FACE_LOW = -167;
	private static final double FACE_REACH = 3;
	// Where the eyes are in the world, by body type: their top, bottom, front and back. They're flat and next to the nose.
	private static final float[] WORLD_EYES_A = {-184, -181, -18, -12};
	private static final float[] WORLD_EYES_B = {-182, -177, -14, -12};
	private static final float WORLD_EYE_IN = 3;
	private static final float WORLD_EYE_LEAST_OUT = 3;
	private static final float WORLD_EYE_OUT = 8;
	private static final float WORLD_EYE_DEEP = 2;
	// The corners of the eyes on the bald face for body type A, and where most of the players' hairstyles have them.
	private static final int[][] WIDER_EYES = {{4, -182, -17, 5, -182, -17}, {4, -181, -17, 5, -181, -17}, {6, -183, -17, 8, -183, -17}};

	// Franklin Caranos, whose beard is part of the head's model. It's the hair below this height, in front of this and
	// no further out to the side (y points down).
	private static final int BEARDED = NpcID.SWAN_FRANKLIN;
	private static final int BEARD_TOP = -178;
	private static final int BEARD_BACK = -2;
	private static final int BEARD_OUT = 10;
	// The Elite Dark Mage's beard isn't in the middle: how far it moves to the side and back.
	private static final int OFF_CENTRE = NpcID.ELITE_DARK_MAGE_1;
	private static final int TO_CENTRE = 1;
	private static final int TO_CENTRE_BACK = -2;
	// Beards that stick out, which are made to hang straighter, by NPC, in the world and in dialogue: how far back
	// the points from each height down go, until the next one (y points down).
	private static final Map<Integer, int[][]> HANGING = Map.of(
		NpcID.RAG_ODD_OLD_MAN_VIS, new int[][]{{-153, 4}, {-139, 7}, {-117, 8}, {-98, 7}, {-69, 5}},
		NpcID.WISE_OLD_MAN, new int[][]{{-160, 1}, {-153, 3}, {-148, 5}}
	);
	private static final Map<Integer, int[][]> HANGING_CHATHEADS = Map.of(
		NpcID.RAG_ODD_OLD_MAN_VIS, new int[][]{{108, 9}, {183, 14}, {248, 9}, {348, 0}}
	);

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

	// The colour of the face paint on Duradel's and Kuradal's heads, in the world and in dialogue, by model id.
	// Kuradal's beads have it too, but hang lower than this (y points down).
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
		// The corners below the ears go onto the jaw's. Those halfway along the bottom of the neck, which nothing on
		// the body holds in place, go onto its corners.
		NpcID.TRR_RED_ROCK_RECEPTIONIST, new int[][]{{6, -174, -2, 7, -174, -2}, {0, -162, 5, 5, -162, 5}, {0, -161, -3, 4, -161, -3}},
		// Points around the built-in jaw that are as close to the wrong corner of others.
		NpcID.SLAYER_MASTER_5_KURADAL, new int[][]{{0, -168, -5, 1, -168, -5}, {8, -174, -3, 7, -174, -3}},
		// The top of the forehead goes out to the roots of the fringe, and those down onto it.
		NpcID.GENERAL_MONTOYA, new int[][]{{3, -186, -17, 8, -187, -15}, {3, -187, -19, 3, -186, -18}},
		// The chin under Baldwin's moustache is so low that it counts as neck.
		NpcID.WYRMSCRAIG_NOBLE_2, new int[][]{{2, -168, -15, 2, -169, -15}},
		// Elves' hair around the face, which is a little too far out for a player's, and its edge above and behind the ears.
		NpcID.PORT_TASK_MASTER_PRIFDDINAS, new int[][]{{4, -187, -13, 3, -187, -12}, {7, -182, -11, 6, -183, -13}, {7, -176, -10, 6, -176, -10},
			{6, -172, -1, 7, -174, -2}, {8, -180, 0, 8, -179, 0}},
		NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, new int[][]{{3, -187, -13, 3, -187, -12}, {7, -183, -13, 6, -183, -13}, {8, -180, -9, 7, -180, -9},
			{6, -175, -10, 6, -176, -10}, {8, -177, -4, 8, -177, -5}, {5, -183, -13, 6, -183, -13}, {5, -172, 1, 7, -174, -2}, {8, -180, 0, 9, -180, 0}},
		// The corners of the builder's jaw, after the rest of the face.
		NpcID.PMOON_BUILDER2_CHATHEAD_SPOOF, new int[][]{{8, -177, -12, 10, -178, -9}},
		// Apatura's hair goes onto a player's jaw.
		NpcID.HG_APATURA, new int[][]{{5, -170, -5, 4, -169, -8}}
	);
	// The same in dialogue: the edge of elves' hair at the temples and forehead.
	private static final Map<Integer, int[][]> CHATHEAD_GAP_POINTS = Map.of(
		NpcID.PORT_TASK_MASTER_PRIFDDINAS, new int[][]{{29, -51, -42, 27, -49, -40}, {19, -55, -46, 19, -54, -46}},
		NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, new int[][]{{27, -52, -43, 26, -51, -41}, {15, -55, -47, 15, -53, -47},
			{28, -40, -45, 27, -40, -43}, {19, -52, -49, 18, -51, -48}}
	);
	// As in the world, for the forehead, ears and top of a player's head under Apatura's hair, which they'd come out of.
	private static final int[][] UNDER_FRINGE = {
		{0, -189, -11, 0, -187, -9}, {0, -186, -13, 0, -185, -11}, {5, -186, -13, 5, -184, -9}, {6, -183, -13, 6, -183, -9},
		{2, -184, -14, 2, -184, -12}, {3, -192, 0, 3, -189, 0}, {0, -189, 5, 0, -187, 5}, {8, -186, -1, 6, -184, -1},
		{6, -184, 6, 5, -183, 4}, {9, -179, -4, 8, -179, -4}, {9, -180, 0, 7, -180, 0}, {9, -178, 1, 7, -178, 1}
	};
	// The same for body type A and the Port Roberts worker's hair: the forehead meets its edge and the top stays under it.
	private static final int[][] UNDER_MANE = {
		{7, -190, -17, 6, -190, -16}, {8, -186, -17, 8, -187, -16}, {10, -184, -12, 9, -183, -12}, {10, -180, -10, 10, -180, -9},
		{0, -192, -16, 0, -191, -14}, {10, -191, -6, 8, -189, -6}, {5, -196, -4, 4, -193, -4}, {0, -192, 2, 0, -190, 1},
		{8, -187, 4, 5, -185, 3}
	};
	// Ava, whose face in dialogue is narrower than players', and how much larger that hair gets to go on theirs, and
	// how far up and forward it moves.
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
	private static final float EAR_GAP = 14.99f;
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
	// How much further in and forward earrings hang with cat ears, when the human ones are flat.
	private static final int FLAT_LOBE_IN = 1;
	private static final int FLAT_LOBE_FORWARD = 3;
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

	// Rian, whose face in dialogue is narrow and flat, and how far forward that hair goes to fit a player's face.
	private static final int FLAT_FACE = NpcID.WYRMSCRAIG_VILLAGER_3;
	private static final int CURTAIN_FORWARD = 3;
	// Where its eyebrows are, which have the hair's colour: between these heights and in front of this.
	private static final int BROWS_TOP = -40;
	private static final int BROWS_BOTTOM = -35;
	private static final int BROWS_BACK = -39;
	// What goes in under that hair: the ears, behind this and up to how far out, the back of the head above the neck,
	// and the crown, above this and by how much.
	private static final int EARS_FROM = -20;
	private static final int EARS_UNDER = 30;
	private static final int NAPE = 10;
	private static final int BACK_UNDER = 30;
	private static final int CROWN_ABOVE = -58;
	private static final float CROWN_NARROWER = 0.9f;
	private static final int CROWN_DOWN = 4;
	private static final int CROWN_BACK = 2;

	// The NPC whose head in dialogue is lower than the others, and how far.
	private static final int LOW_HEAD = NpcID.AUBURN_CITIZEN_NORMAL_F_3;
	private static final int LOW_HEAD_UP = 10;

	// Guildmaster Apatura, whose mask is part of the face.
	private static final int MASKED = NpcID.HG_APATURA;
	// The Port Roberts worker with an eyepatch, which has no eye under it.
	private static final int PATCHED = NpcID.PORT_ROBERTS_WORKER_M1;
	// Elves and others whose hair goes on a player's face instead of their own.
	private static final Set<Integer> ONLY_HAIR = new HashSet<>(Arrays.asList(
		NpcID.PORT_TASK_MASTER_PRIFDDINAS,
		NpcID.SAILING_BT_TRIAL_MASTER_3_1OP,
		MASKED,
		PATCHED
	));
	// The colours of the elves' skin, eyes, mouth and collar, which are left out.
	private static final short[] ELF_FACE = {BASE_SKIN, 0, 127, 2454, 2469, 2489, 30922, -22464};
	// The same for Aub's chathead.
	private static final short[] AUB_FACE = {BASE_SKIN, 0, 127, 1944, 4661, 5648, -22233};
	// The same for Ava's chathead.
	private static final short[] AVA_FACE = {BASE_SKIN, 0, 8, 127, 1944, 4661, 28077};
	// The same for Guildmaster Apatura, in the world and in dialogue, with the mask.
	private static final short[] MASKED_FACE = {BASE_SKIN, 0, 127, 1944, 4661, 5388, 5392, 6806};
	// The same for the worker, with the patch.
	private static final short[] PATCHED_FACE = {BASE_SKIN, 0, -915, 1944, 3470, 3980, 4659};
	// How far out a player's face can be to stay under that hair, which leaves no room for ears, and the same for the
	// temples, above this height (y points down).
	private static final int UNDER_LONG_HAIR = 27;
	private static final int TEMPLES_UNDER_HAIR = 20;
	private static final int TEMPLES_BOTTOM = -20;
	// The top of the forehead: above this height, in front of this, and how much smaller it gets.
	private static final int FOREHEAD_BOTTOM = -45;
	private static final int FOREHEAD_FRONT = -36;
	private static final float FOREHEAD_NARROWER = 0.7f;
	private static final float FOREHEAD_LOWER = 0.85f;
	private static final int FOREHEAD_BACK = 6;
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
	// ironman helms, Hueycoatl hide coif, 20th anniversary hat, Void mage helm, Zombie helmet (type A), Sleeping cap
	// and the hoods of the houses of Great Kourend.
	private static final Set<Integer> NOSE_COVERED = Set.of(
		42946, 42947, 55175, 55036, 41521, 41530, 27137, 55499, 20185, 31751
	);
	// The skin of the Zombie helmet for type B, one step off all others.
	private static final short ZOMBIE_SKIN = 4544;
	// The neck and all else that can move differently from the face is below this height.
	private static final float FACE_BOTTOM = -174;
	// How far back the front of glasses goes, before the arms.
	private static final int GLASSES_FRONT = 3;
	private static final int CHATHEAD_GLASSES_FRONT = 12;
	// How much further down glasses go over masks on body type B.
	private static final int MASK_DOWN_B = 1;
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
	private static final int[] PLAYER_CHATHEAD_A = {63};
	// How far down a chathead's neck starts, and how far each of its faces reaches at least.
	private static final int CHATHEAD_NECK_TOP = 12;
	private static final int CHATHEAD_NECK_BOTTOM = 48;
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

	// Chathead models of the glasses, hats, headband, pipe and beards that the heads are worn without.
	private static final Set<Integer> CHATHEAD_EXTRAS = new HashSet<>(Arrays.asList(
		101, // Leela's headband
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
		61784, // Baldwin's moustache
		53244, // Thaerisk's beard
		81 // Larry's beard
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
	// How far a beard can come out of headgear and still be covered by it, and for some by world model: Easter egg
	// helm, Hood of Ruin and Trailblazer hood (t3).
	private static final float BEARD_REACH = 6;
	private static final Map<Integer, Float> BEARD_REACHES = Map.of(6695, 20f, 46579, 3f, 40911, 0f);
	private static final FaceExtras NOTHING = FaceExtras.builder().build();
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
		boolean onlyHair = ONLY_HAIR.contains(head.getNpcId());
		if (onlyHair)
		{
			models = withFace(new int[]{(head.isBodyTypeB() ? PLAYER_FACE : PLAYER_FACE_A)[0]}, models);
		}
		int beardAt = models == null ? 0 : models.length;
		boolean bodyB = head.isBodyTypeB();
		models = withFace(models, beardModels(look.getBeard(), look.getOwnBeard(), bodyB));
		ModelData[] parts = load(models);
		ModelData[] plainJaw = load(new int[]{plainJaw(bodyB)});
		ModelData[] worn = load(
			pieceModel(glasses.getNpcId(), glasses.getPiece()),
			pieceModel(earring.getNpcId(), earring.getPiece()),
			look.isElfEars() ? pieceModel(ELF, 0) : -1,
			pieceModel(pipe.getNpcId(), pipe.getPiece()));
		boolean otherFace = OTHER_FACE.contains(head.getNpcId());
		ModelData[] bald = load(!otherFace && (worn == null || worn[2] == null) ? new int[0] : bodyB ? PLAYER_FACE : PLAYER_FACE_A);
		ItemModels hatModels = hatModels(look);
		ModelData[] hat = load(hatModels == null ? new int[0] : hatModels.getWorld());
		ModelData[] catEars = catEars(look, false);
		ModelData[] paintModels = paintModels(look, false);
		if (catEars == null || parts == null || plainJaw == null || worn == null || bald == null || hat == null || paintModels == null)
		{
			return null;
		}
		inHairColour(parts, beardAt);
		inBaseColours(head, parts);
		if (otherFace)
		{
			parts[0] = withPlayerFace(parts[0], new ModelData[]{bodyB ? bald[0] : withoutGaps(bald[0], WIDER_EYES), bald[1]});
		}
		withoutPaint(models, parts, PAINT_BOTTOM);
		withoutBand(look, parts, hatModels);
		int[][] gapPoints = GAP_POINTS.get(head.getNpcId());
		if (gapPoints != null)
		{
			// Hair on a player's face comes after it.
			int hairAt = onlyHair ? 1 : 0;
			parts[hairAt] = withoutGaps(parts[hairAt], gapPoints);
		}
		centre(look.getBeard(), parts, beardAt);
		hang(HANGING, look.getBeard(), parts, beardAt);
		int[][] beardPoints = GAP_POINTS.get(look.getBeard().getNpcId());
		if (beardPoints != null && beardAt < parts.length)
		{
			parts[beardAt] = withoutGaps(parts[beardAt], beardPoints);
		}
		boolean[] ownJaw = own ? null : BuiltInJaw.find(parts[0], facesIn(parts[0], BASE_SKIN, SCAR), plainJaw[0]);
		if (ownJaw != null && models[beardAt] == plainJaw(bodyB))
		{
			// The player's own jaw is the plain one.
			ownJaw = null;
			models = Arrays.copyOf(models, beardAt);
			parts = Arrays.copyOf(parts, beardAt);
		}
		ModelData fitted = moved(worn[0],
			bodyB ? glasses.getDownB() : glasses.getDownA(),
			bodyB ? glasses.getBackB() : glasses.getBackA());
		ModelData fittedPipe = moved(worn[3],
			bodyB ? pipe.getDownB() : pipe.getDownA(),
			bodyB ? pipe.getBackB() : pipe.getBackA());
		boolean[] hidden = builtIn(models, parts, false);
		hideBeard(head, parts[0], 1, 0, 0, hidden);
		boolean[] hiddenBefore = null;
		ModelData before = null;
		if (onlyHair)
		{
			hideFace(parts, 1, beardAt, faceColours(head), hidden);
			parts[0] = head.getNpcId() == MASKED ? withoutGaps(parts[0], UNDER_FRINGE)
				: head.getNpcId() == PATCHED ? withoutGaps(withoutGaps(parts[0], UNDER_MANE), WIDER_EYES) : smallerCrown(parts[0], 1, 0, 0);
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
			parts = with(parts, nose);
			hidden = join(hidden, firstTwo(nose));
		}
		for (int copy = 1; copy <= NECK_COPIES; copy++)
		{
			ModelData spare = plainJaw[0].shallowCopy().cloneVertices().translate(0, -copy * NECK_APART, 0);
			parts = with(parts, spare);
			hidden = join(hidden, new boolean[spare.getFaceCount()]);
		}
		ModelData joined = client.mergeModels(parts);
		BitSet filled = new BitSet();
		FacePaint paint = findPaint(look, paintModels, joined, hidden, false);
		if (paint != null)
		{
			joined = client.mergeModels(with(new ModelData[]{joined}, paint.spares(paintModels[1], hidden.length)));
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
		else if (look.hasCatEars())
		{
			joined = withoutHumanEars(joined, hidden, bodyB, false, filled);
		}
		// Found before the colour swaps, as skin can be black too.
		boolean[] eyes = look.getWorldEyes() == BLACK_EYES ? new boolean[0] : worldEyes(joined, hidden, bodyB);
		Unlit unlit = join(look, joined, hidden, catEars.length == 0 ? null : itemCopy(look.getCatEars(), catEars, catEarModels(look).getWorldDown()),
			hat.length == 0 ? null : hat(look, hat, hatModels.getWorldDown()),
			fittedPipe, fitted, bodyB || worn[1] == null ? worn[1] : toEarsA(worn[1]));
		paintWorldEyes(unlit.data, eyes, look.getWorldEyes());
		Model model = lit(unlit);
		hang(model, unlit.earringStart, look, !bodyB, false);
		if (paint != null)
		{
			paint.gather(model);
		}
		gatherSpare(model);
		if (before != null)
		{
			Unlit baldHead = join(look, client.mergeModels(bald), new boolean[bald[0].getFaceCount() + bald[1].getFaceCount()], null, null, null, null, null);
			Unlit earless = join(look, before, hiddenBefore, null, null, null, null, null);
			paintWorldEyes(earless.data, Arrays.copyOf(eyes, before.getFaceCount()), look.getWorldEyes());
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
			if (face < unlit.catStart || face >= unlit.hatEnd)
			{
				priorities[face] = (byte) Math.max(HEAD_PRIORITY, priorities[face]);
			}
		}
		// Done after lighting, so the hair keeps its shades.
		HatInFront inFront = catEars.length == 0 ? null
			: HatFit.putOn(model, unlit.catStart, unlit.catStart, unlit.hatStart, false, unlit.skin, unlit.hair, false, true);
		if (hat.length > 0 && !own)
		{
			inFront = HatInFront.join(inFront, HatFit.putOn(model, before == null ? unlit.catStart : before.getFaceCount(),
				unlit.hatStart, unlit.hatEnd, false, unlit.skin, unlit.hair, false, false));
		}
		HatLayers layers = hat.length == 0 || !own ? null : HatLayers.find(model, unlit.hatStart, unlit.hatEnd,
			faces(hat));
		if (look.hasCatEars())
		{
			CatEars.blend(model, unlit.catStart, unlit.hatStart, filled, unlit.hair, unlit.data.getFaceColors(), look.getCatEars().getColours()[0], false);
		}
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
		return worldModels(models) != null;
	}

	/** Loads the world models of something the player has on, or returns null if they aren't available (yet). */
	@Nullable
	private ModelData[] worldModels(@Nullable ItemModels models)
	{
		return load(models == null ? null : models.getWorld());
	}

	/** The models of a look's hat, or null if it has none or they're unknown. */
	@Nullable
	private ItemModels hatModels(Look look)
	{
		return look.getHat() == null ? null
			: ownChathead.itemModels(look.getHat().getEquipmentId(), look.getHead().isBodyTypeB());
	}

	@Nullable
	private ItemModels catEarModels(Look look)
	{
		return look.hasCatEars() ? ownChathead.itemModels(look.getCatEars().getEquipmentId(), look.getHead().isBodyTypeB()) : null;
	}

	/** The parts of a look's cat ears, none if headgear covers them, or null if they aren't available (yet). */
	@Nullable
	private ModelData[] catEars(Look look, boolean chathead)
	{
		ItemModels ears = catEarModels(look);
		ItemModels hat = hatModels(look);
		ModelData[] world = ears == null ? new ModelData[0] : worldModels(ears);
		ModelData[] cover = ears == null || hat == null ? new ModelData[0] : worldModels(hat);
		if (world == null || cover == null)
		{
			return null;
		}
		if (world.length == 0 || cover.length > 0 && (look.getHat().isFlowerCrown() || HatFit.coversEars(world[0], ears.getWorldDown(), cover, hat.getWorldDown())))
		{
			return new ModelData[0];
		}
		return chathead ? load(ears.getChathead()) : world;
	}

	/**
	 * A hat's models as one, moved down to keep it apart from the head, with any skin and hair on it in the look's
	 * colours.
	 */
	private ModelData hat(Look look, ModelData[] models, int down)
	{
		ModelData hat = itemCopy(look.getHat(), models, down);
		if (look.getHair() != -1)
		{
			hat.recolor(BASE_HAIR, (short) (look.getHair() >>> 16)).recolor(BASE_HAIR_SHADE, (short) look.getHair());
		}
		return look.getSkin() == -1 ? hat : hat.recolor(BASE_SKIN, (short) look.getSkin());
	}

	/** Something worn on the head in its colours, as one model that's moved down to keep it apart. */
	private ModelData itemCopy(Hat hat, ModelData[] models, int down)
	{
		ItemComposition item = client.getItemDefinition(hat.getEquipmentId() - PlayerComposition.ITEM_OFFSET);
		return client.mergeModels(Arrays.stream(models).map(model -> itemCopy(model, item, hat.getColours())).toArray(ModelData[]::new))
			.translate(0, down + HatFit.APART, 0);
	}

	/** The glasses that go with headgear: none over masks and other eyewear, and the monocle with a right eye patch. */
	Glasses glassesWith(Hat hat, boolean bodyB, Glasses glasses)
	{
		ItemModels models = glasses == Glasses.NONE ? null : ownChathead.itemModels(hat.getEquipmentId(), bodyB);
		if (models == null || models.isAny(NO_GLASSES))
		{
			return Glasses.NONE;
		}
		return models.isAny(RIGHT_PATCH) ? Glasses.MONOCLE : glasses;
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
		for (int[] corners : Meshes.corners(model))
		{
			for (float[] axis : Meshes.places(model))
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
		BitSet used = Meshes.usedPoints(model);
		float[][] places = Meshes.places(model);
		int to = Math.max(0, used.nextSetBit(0));
		for (int point = used.nextClearBit(0); point < model.getVerticesCount(); point = used.nextClearBit(point + 1))
		{
			Meshes.put(places, point, places, to);
		}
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
			if (look.hasCatEars())
			{
				float[] studs = model.getVerticesX();
				for (int point : Meshes.points(Meshes.corners(model), IntStream.range(start, model.getFaceCount())))
				{
					studs[point] -= Math.signum(studs[point]) * FLAT_LOBE_IN * (chathead ? CHATHEAD_SIZE : 1);
				}
			}
			return;
		}
		float out = earsA ? LOBE_OUT + EARS_OUT_A : LOBE_OUT;
		float down = (earsA ? LOBE_DOWN_A : LOBE_DOWN) + (look.isElfEars() ? ELF_LOBE : 0);
		float back = earsA ? LOBE_BACK + EARS_BACK_A : LOBE_BACK;
		float size = earring.getSize();
		if (look.hasCatEars())
		{
			out -= FLAT_LOBE_IN;
			back -= FLAT_LOBE_FORWARD;
		}
		if (chathead)
		{
			out *= CHATHEAD_SIZE;
			down = down * CHATHEAD_SIZE + CHATHEAD_DOWN;
			back = back * CHATHEAD_SIZE + CHATHEAD_BACK;
		}
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[][] corners = Meshes.corners(model);
		for (int point : Meshes.points(corners, IntStream.range(start, model.getFaceCount())))
		{
			y[point] -= EARRINGS_APART;
		}
		int[] shown = Meshes.points(corners, IntStream.range(start, model.getFaceCount())
			.filter(face -> model.getFaceColors3()[face] != Meshes.HIDDEN));
		for (int side : new int[]{-1, 1})
		{
			int[] points = Arrays.stream(shown).filter(point -> x[point] * side > 0).toArray();
			// The middle of its top, which can be several points.
			float top = (float) Arrays.stream(points).mapToDouble(point -> y[point]).min().orElse(0);
			int[] highest = Arrays.stream(points).filter(point -> y[point] == top).toArray();
			float topX = average(highest, x);
			float topZ = average(highest, z);
			for (int point : points)
			{
				x[point] = out * side + (x[point] - topX) * size;
				y[point] = down + (y[point] - top) * size;
				z[point] = back + (z[point] - topZ) * size;
			}
		}
	}

	/** The average of some points along an axis. */
	private static float average(int[] points, float[] along)
	{
		return (float) Arrays.stream(points).mapToDouble(point -> along[point]).average().orElse(0);
	}

	/** The dialogue models of a head and what it wears. */
	@AllArgsConstructor
	private static class ChatheadParts
	{
		private int[] models;
		private ModelData[] parts;
		// The index of the beard's first model.
		private final int beardAt;
		// How many of the first ones are headgear.
		private final int headgear;
		// Glasses, earring, elf ears and pipe, each null if there's none.
		private final ModelData[] worn;
		private final int[] earModels;
		private final ModelData[] catEars;
		private final int[] hatModels;
		private final ModelData[] hat;
		private final ModelData[] paint;

		/** How many faces the headgear on the player's own head has. */
		private int headgearFaces()
		{
			return Arrays.stream(parts, 0, headgear).mapToInt(ModelData::getFaceCount).sum();
		}

		/** Adds models whose points can move with the head's or turn with the jaw. */
		private void add(int[] more, ModelData... their)
		{
			models = withFace(models, more);
			parts = with(parts, their);
		}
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
			models = withFace(look.getHead().isBodyTypeB() ? PLAYER_CHATHEAD : PLAYER_CHATHEAD_A, models);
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
		ModelData[] catEars = catEars(look, true);
		int[] ears = catEars == null || catEars.length == 0 ? new int[0] : catEarModels(look).getChathead();
		ModelData[] paint = paintModels(look, true);
		// The mouth needs the points' labels.
		labels.load(models);
		labels.load(hats);
		labels.load(ears);
		labels.load(chatheadModel(ELF_CHATHEAD, 0), chatheadModel(look.getPipe().getNpcId(), look.getPipe().getChatPiece()));
		boolean ready = hats.length == 0 || loadHatHeads();
		if (!ready || parts == null || worn == null || hat == null || catEars == null || paint == null || parts.length == 0)
		{
			return null;
		}
		if (look.getHead().getNpcId() == LOW_HEAD)
		{
			parts[0] = parts[0].shallowCopy().cloneVertices().translate(0, -LOW_HEAD_UP, 0);
		}
		if (!ownBeard)
		{
			inHairColour(parts, beardAt);
			hang(HANGING_CHATHEADS, look.getBeard(), parts, beardAt);
		}
		if (own == null)
		{
			inBaseColours(look.getHead(), parts);
			withoutPaint(models, parts, CHATHEAD_PAINT_BOTTOM);
			if (!withoutBand(look, parts, hatModels))
			{
				return null;
			}
		}
		return new ChatheadParts(models, parts, beardAt,
			own == null ? 0 : ownChathead.models(own.getWorn()[0], own.isBodyTypeB()).length, worn, ears, catEars, hats, hat, paint);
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
		ModelData[] parts = from.parts;
		ModelData[] worn = from.worn;
		ModelData[] hat = from.hat;
		boolean own = look.getHead() instanceof OwnHead;
		boolean fromWorld = look.getEarring().getChatPiece() == -1;
		int hair = PLAYER_CHATHEAD.length;
		if (look.getHead().getNpcId() == LOOSE_TAIL)
		{
			parts[hair] = withTemples(parts[hair]);
		}
		// All chathead faces have the same shape, so glasses and pipes need no moving.
		boolean[] hidden = builtIn(from.models, parts, true);
		hideBeard(look.getHead(), parts[0], CHATHEAD_SIZE, CHATHEAD_DOWN, CHATHEAD_BACK, hidden);
		if (onPlayerFace(look.getHead()))
		{
			boolean curtain = look.getHead().getNpcId() == FLAT_FACE;
			if (curtain)
			{
				parts[hair] = withoutBrows(parts[hair]);
			}
			hideFace(parts, hair, from.beardAt, faceColours(look.getHead()), hidden);
			parts[0] = curtain ? underCurtain(parts[0]) : smallerCrown(parts[0], CHATHEAD_SIZE, CHATHEAD_DOWN, CHATHEAD_BACK);
		}
		int[][] gapPoints = CHATHEAD_GAP_POINTS.get(look.getHead().getNpcId());
		if (gapPoints != null)
		{
			parts[hair] = withoutGaps(parts[hair], gapPoints);
		}
		if (look.getHead().getNpcId() == MASKED)
		{
			parts[0] = underLongHair(parts[0]);
		}
		if (look.getHead().getNpcId() == NARROW_FACE)
		{
			parts[hair] = widerHair(parts[hair]);
		}
		if (look.getHead().getNpcId() == LOOSE_TAIL)
		{
			boolean[] without = Arrays.copyOfRange(hidden, parts[0].getFaceCount(), parts[0].getFaceCount() + parts[hair].getFaceCount());
			parts[hair] = tailIn(parts[hair], without, CHATHEAD_SIZE);
		}
		ModelData joined = client.mergeModels(parts);
		BitSet filled = new BitSet();
		FacePaint paint = findPaint(look, from.paint, joined, hidden, true);
		if (paint != null)
		{
			ModelData[] spares = paint.spares(from.paint[1], hidden.length);
			joined = client.mergeModels(with(new ModelData[]{joined}, spares));
			hidden = join(hidden, new boolean[joined.getFaceCount() - hidden.length]);
			from.add(Arrays.stream(spares).mapToInt(spare -> PAINT_SPARES).toArray(), spares);
		}
		int earsStart = joined.getFaceCount();
		if (worn[2] != null)
		{
			boolean[] ears = elfEars(worn[2], CHATHEAD_EAR_REACH);
			joined = joinEars(joined, hidden, worn[2].shallowCopy().cloneVertices(), ears);
			hidden = join(hidden, ears);
			from.add(new int[]{chatheadModel(ELF_CHATHEAD, 0)}, worn[2]);
		}
		else if (look.hasCatEars())
		{
			joined = withoutHumanEars(joined, hidden, look.getHead().isBodyTypeB(), true, filled);
		}
		boolean[] irises = irises(joined);
		if (own && look.getBeard() == Beard.OWN && look.getHair() == ((OwnHead) look.getHead()).getHair()
			&& paint == null && look.getScarf() == -1 && !look.hasCatEars() && Arrays.stream(worn).allMatch(Objects::isNull) && corners(joined, irises).length == 0)
		{
			return new Chathead(null, null, null, null);
		}
		Unlit unlit = join(look, joined, hidden, from.catEars.length == 0 ? null : itemCopy(look.getCatEars(), from.catEars, 0),
			hat.length == 0 ? null : hat(look, hat, 0),
			worn[3], worn[0], fromWorld ? enlarged(worn[1]) : worn[1]);
		paint(unlit.data, onSide(unlit.data, irises, false), look.getEyeColour() >>> 16);
		paint(unlit.data, onSide(unlit.data, irises, true), look.getEyeColour());
		if (look.getScarf() != -1)
		{
			paint(unlit.data, chatheadNeck(unlit), look.getScarf());
		}
		if (own && worn[0] != null && look.getGlasses() != Glasses.MONOCLE
			&& isOnlyForGlasses(((OwnHead) look.getHead()).getWorn()[0], look.getHead().isBodyTypeB()))
		{
			int glassesStart = unlit.earringStart - worn[0].getFaceCount();
			hideArms(unlit.data, glassesStart, unlit.earringStart,
				glassesFront(unlit.data, glassesStart, unlit.earringStart, CHATHEAD_GLASSES_FRONT), unlit.hidden);
		}
		if (from.catEars.length > 0)
		{
			from.add(from.earModels, from.catEars);
		}
		if (hat.length > 0)
		{
			hideHeads(unlit, hat);
			from.add(from.hatModels, hat);
		}
		if (worn[3] != null)
		{
			from.add(new int[]{chatheadModel(look.getPipe().getNpcId(), look.getPipe().getChatPiece())}, worn[3]);
		}
		Mouth mouth = Mouth.find(labels, from.models, from.parts, unlit.data, unlit.hidden);
		// Chatheads use the default light.
		Model model = hide(unlit.data.light(), unlit.hidden);
		hang(model, unlit.earringStart, look, false, true);
		if (paint != null)
		{
			paint.gather(model);
		}
		if (from.catEars.length > 0)
		{
			HatFit.putOn(model, unlit.catStart, unlit.catStart, unlit.hatStart, true, unlit.skin, unlit.hair,
				look.getHead().getNpcId() == NARROW_FACE, true);
			CatEars.enlarge(model, unlit.catStart, unlit.hatStart);
		}
		HatInFront inFront = hat.length == 0 ? null : HatFit.putOn(model, earsStart, unlit.hatStart, unlit.hatEnd, true, unlit.skin, unlit.hair,
			look.getHead().getNpcId() == NARROW_FACE, false);
		if (look.hasCatEars())
		{
			// The player's own headgear comes first on their own head.
			CatEars.behindHair(model, unlit.catStart, unlit.hatStart, own ? 0 : unlit.hatStart, own ? from.headgearFaces() : unlit.hatEnd);
			CatEars.blend(model, unlit.catStart, unlit.hatStart, filled, unlit.hair, unlit.data.getFaceColors(), look.getCatEars().getColours()[0], true);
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
		return new Chathead(model, mouth, paint, inFront);
	}

	/** The model of the plain jaw for a body type. */
	private static int plainJaw(boolean bodyB)
	{
		return bodyB ? PLAIN_JAW_B : PLAIN_JAW_A;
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
		ModelData[] beard = load(ownChathead.worldModels(equipmentId, bodyB));
		return beard == null ? -1 : faces(beard);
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
			ModelData[] parts = load(ownChathead.worldModels(place[0], bodyB));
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
		ModelData[] parts = equipmentId == 0 ? null : worldModels(ownChathead.itemModels(equipmentId, bodyB));
		return parts == null ? 0 : faces(parts);
	}

	/** The world models of a beard and jaw, the player's own by equipment id, or null if they aren't available. */
	@Nullable
	private int[] beardModels(Beard beard, int ownBeard, boolean bodyB)
	{
		int[] plain = {plainJaw(bodyB)};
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

	/** Recolours a head that isn't modelled in the base colours, which is the first part. */
	private static void inBaseColours(Head head, ModelData[] parts)
	{
		short[] colours = COLOURED.get(head.getNpcId());
		if (colours != null)
		{
			parts[0] = parts[0].shallowCopy().cloneColors().recolor(colours[0], BASE_SKIN).recolor(colours[1], BASE_HAIR);
		}
	}

	/** A copy of a head with the points of its face where they are on a player's. Hair joined to them goes along. */
	private static ModelData withPlayerFace(ModelData head, ModelData[] face)
	{
		float[][] from = Meshes.places(head);
		int[] points = Arrays.stream(corners(head, facesIn(head, BASE_SKIN, BLACK)))
			.filter(point -> from[2][point] <= FACE_BACK && from[1][point] >= FACE_TOP && from[1][point] <= FACE_LOW).toArray();
		Map<List<Float>, float[]> moves = new HashMap<>();
		Map<List<Float>, Double> reach = new HashMap<>();
		// Each corner of the player's face goes to the point nearest to it. Heads can have more points, which go to the
		// nearest place on its surface.
		for (ModelData part : face)
		{
			float[][] to = Meshes.places(part);
			for (int corner : corners(part, facesIn(part, BASE_SKIN, BLACK)))
			{
				int point = Meshes.nearest(to, corner, from, points, FACE_REACH);
				if (point != -1)
				{
					putNearer(moves, reach, place(from, point), Meshes.away(to, corner, from, point), Meshes.place(to, corner));
				}
			}
		}
		Set<List<Float>> onCorners = new HashSet<>(moves.keySet());
		for (ModelData part : face)
		{
			float[][] on = BuiltInJaw.placesOn(part);
			int[] all = IntStream.range(0, on[0].length).toArray();
			for (int point : points)
			{
				int nearest = onCorners.contains(place(from, point)) ? -1 : Meshes.nearest(from, point, on, all, FACE_REACH);
				if (nearest != -1)
				{
					// Joining models only keeps whole units.
					putNearer(moves, reach, place(from, point), Meshes.away(from, point, on, nearest),
						Math.round(on[0][nearest]), Math.round(on[1][nearest]), Math.round(on[2][nearest]));
				}
			}
		}
		return reshaped(head, at ->
		{
			float[] to = moves.get(List.of(at[0], at[1], at[2]));
			if (to != null)
			{
				System.arraycopy(to, 0, at, 0, at.length);
			}
		});
	}

	/** Notes where the points at a place go, unless something nearer is known. */
	private static void putNearer(Map<List<Float>, float[]> moves, Map<List<Float>, Double> reach, List<Float> place, double away, float... to)
	{
		if (away < reach.getOrDefault(place, Double.MAX_VALUE))
		{
			reach.put(place, away);
			moves.put(place, to);
		}
	}

	private static List<Float> place(float[][] places, int point)
	{
		return List.of(places[0][point], places[1][point], places[2][point]);
	}

	/** Makes a beard that sticks out hang straighter. */
	private static void hang(Map<Integer, int[][]> hanging, Beard beard, ModelData[] parts, int beardAt)
	{
		int[][] heights = hanging.get(beard.getNpcId());
		if (heights != null && beardAt < parts.length)
		{
			parts[beardAt] = reshaped(parts[beardAt], at ->
			{
				int back = 0;
				for (int[] height : heights)
				{
					back = at[1] >= height[0] ? height[1] : back;
				}
				at[2] += back;
			});
		}
	}

	/** Moves a beard that isn't in the middle onto the face in the world. */
	private static void centre(Beard beard, ModelData[] parts, int beardAt)
	{
		if (beard.getNpcId() == OFF_CENTRE && beardAt < parts.length)
		{
			parts[beardAt] = parts[beardAt].shallowCopy().cloneVertices().translate(TO_CENTRE, 0, TO_CENTRE_BACK);
		}
	}

	/**
	 * Hides a beard that's part of a head's model.
	 *
	 * @param size its size relative to the world's
	 * @param down how far down it is
	 * @param back how far back it is
	 */
	private static void hideBeard(Head head, ModelData model, int size, int down, int back, boolean[] hidden)
	{
		if (head.getNpcId() != BEARDED)
		{
			return;
		}
		float[][] places = Meshes.places(model);
		int[][] corners = Meshes.corners(model);
		boolean[] hair = facesIn(model, BASE_HAIR);
		for (int face = 0; face < hair.length; face++)
		{
			hidden[face] |= hair[face] && Meshes.points(corners, face).allMatch(point ->
				Math.abs(places[0][point]) <= BEARD_OUT * size
					&& places[1][point] >= BEARD_TOP * size + down
					&& places[2][point] <= BEARD_BACK * size + back);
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
		ModelData[] hat = worldModels(hatModels);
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
		int[][] corners = Meshes.corners(head);
		return only(facesIn(head, paint), face -> Meshes.most(head.getVerticesY(), corners, face) <= bottom);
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
		// Joining turns them round.
		boolean[] shown = join(new boolean[0], hidden);
		boolean[] skin = only(facesIn(head, BASE_SKIN), face -> shown[face]);
		boolean[] paint = paintFaces(models[0], FACE_PAINT.get(painted(look, chathead)), chathead ? CHATHEAD_PAINT_BOTTOM : PAINT_BOTTOM);
		return FacePaint.find(head, shown, skin, models[0], paint, chathead ? PAINT_DEPTH * CHATHEAD_SIZE : PAINT_DEPTH);
	}

	private static ModelData[] with(ModelData[] parts, ModelData... others)
	{
		return Stream.concat(Arrays.stream(parts), Arrays.stream(others)).toArray(ModelData[]::new);
	}

	/** Only those of some faces that pass. */
	private static boolean[] only(boolean[] faces, IntPredicate wanted)
	{
		boolean[] kept = new boolean[faces.length];
		for (int face = 0; face < faces.length; face++)
		{
			kept[face] = faces[face] && wanted.test(face);
		}
		return kept;
	}

	/** A copy of a model with each point moved, by changing its x, y and z. */
	private static ModelData reshaped(ModelData model, Consumer<float[]> change)
	{
		ModelData copy = model.shallowCopy().cloneVertices();
		Meshes.move(copy, change);
		return copy;
	}

	/** Ava's hair from dialogue, enlarged to fit a player's face. */
	private static ModelData widerHair(ModelData hair)
	{
		return reshaped(hair, at ->
		{
			at[0] *= HAIR_WIDER;
			at[1] = at[1] * HAIR_LARGER - HAIR_UP;
			at[2] = at[2] * HAIR_LARGER - HAIR_FORWARD;
		});
	}

	/** Rian's hair from dialogue, moved to fit a player's face, with the eyebrows in the skin's colour. */
	private static ModelData withoutBrows(ModelData head)
	{
		ModelData copy = head.shallowCopy().cloneColors();
		float[] y = copy.getVerticesY();
		float[] z = copy.getVerticesZ();
		int[][] corners = Meshes.corners(copy);
		for (int face = 0; face < copy.getFaceCount(); face++)
		{
			if (Meshes.least(y, corners, face) > BROWS_TOP && Meshes.most(y, corners, face) < BROWS_BOTTOM
				&& Meshes.most(z, corners, face) < BROWS_BACK)
			{
				copy.getFaceColors()[face] = BASE_SKIN;
			}
		}
		return reshaped(copy, at -> at[2] -= CURTAIN_FORWARD);
	}

	/** A copy of a player's face from dialogue with the ears, back and crown brought in, to stay under Rian's hair. */
	private static ModelData underCurtain(ModelData face)
	{
		return reshaped(face, at ->
		{
			if (at[2] > EARS_FROM)
			{
				at[0] = Math.max(-EARS_UNDER, Math.min(EARS_UNDER, at[0]));
			}
			if (at[1] < NAPE)
			{
				at[2] = Math.min(BACK_UNDER, at[2]);
			}
			if (at[1] < CROWN_ABOVE)
			{
				at[0] *= CROWN_NARROWER;
				at[1] += CROWN_DOWN;
				at[2] += CROWN_BACK;
			}
		});
	}

	/** A copy of a player's face from dialogue with the ears and forehead brought in, to stay under Apatura's hair. */
	private static ModelData underLongHair(ModelData face)
	{
		return reshaped(face, at ->
		{
			if (at[2] > FOREHEAD_FRONT)
			{
				int out = at[1] < TEMPLES_BOTTOM ? TEMPLES_UNDER_HAIR : UNDER_LONG_HAIR;
				at[0] = Math.max(-out, Math.min(out, at[0]));
			}
			else if (at[1] < FOREHEAD_BOTTOM)
			{
				at[0] *= FOREHEAD_NARROWER;
				at[1] *= FOREHEAD_LOWER;
				at[2] += FOREHEAD_BACK;
			}
		});
	}

	/** Whether a head's chathead only provides hair, for a player's bald face. */
	private static boolean onPlayerFace(Head head)
	{
		return ONLY_HAIR.contains(head.getNpcId()) || head.getNpcId() == LOOSE_TAIL || head.getNpcId() == NARROW_FACE
			|| head.getNpcId() == FLAT_FACE;
	}

	/** The colours of the face of such a head, which are left out. */
	private static short[] faceColours(Head head)
	{
		switch (head.getNpcId())
		{
			case LOOSE_TAIL:
			case FLAT_FACE:
				return AUB_FACE;
			case NARROW_FACE:
				return AVA_FACE;
			case MASKED:
				return MASKED_FACE;
			case PATCHED:
				return PATCHED_FACE;
			default:
				return ELF_FACE;
		}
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
		int[][] corners = Meshes.corners(copy);
		for (int face = 0; face < copy.getFaceCount(); face++)
		{
			if (colours[face] == AUB_BAND && Meshes.least(y, corners, face) < TEMPLE_TOP)
			{
				colours[face] = BASE_HAIR;
				Meshes.points(corners, face).forEach(point ->
				{
					int out = y[point] < TEMPLE_TOP ? TEMPLE_TOP_OUT : TEMPLE_OUT;
					x[point] = Math.max(-out, Math.min(out, x[point]));
				});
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
		int[][] corners = Meshes.some(Meshes.corners(copy), shown);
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
		return reshaped(head, at -> Arrays.stream(gapPoints)
			.filter(gap -> Math.abs(at[0]) == gap[0] && at[1] == gap[1] && at[2] == gap[2]).findFirst().ifPresent(gap ->
			{
				at[0] = at[0] < 0 ? -gap[3] : gap[3];
				at[1] = gap[4];
				at[2] = gap[5];
			}));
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
		return reshaped(face, at ->
		{
			boolean top = at[1] < CROWN_BOTTOM * size + down && at[2] > FOREHEAD * size + back;
			boolean behindEars = at[1] < EARS_BOTTOM * size + down && at[2] > EARS_FRONT * size + back
				&& Math.abs(at[0]) < EARS_OUT * size;
			if (top || behindEars)
			{
				at[0] -= at[0] * CROWN_IN;
				at[1] -= (at[1] - (CROWN_MIDDLE_Y * size + down)) * CROWN_IN;
				at[2] -= (at[2] - (CROWN_MIDDLE_Z * size + back)) * CROWN_IN;
			}
		});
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
		int[] models = npcModels(head.getNpcId(), true);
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
	 * @param catEars cat ears in their colours, or null
	 * @param hat the player's hat in its colours, or null
	 * @param pipe the pipe, or null
	 * @param glasses the glasses, or null
	 * @param earring the piece the earring is part of, or null
	 */
	private Unlit join(Look look, ModelData head, boolean[] hideFaces, @Nullable ModelData catEars, @Nullable ModelData hat,
		@Nullable ModelData pipe, @Nullable ModelData glasses, @Nullable ModelData earring)
	{
		List<ModelData> parts = new ArrayList<>();
		boolean[] hidden = hideFaces;
		ModelData coloured = head.cloneColors();
		boolean[] hair = new boolean[hidden.length];
		boolean[] skin = recolour(coloured, look.getHead().isNone() ? null : client.getNpcDefinition(look.getHead().getNpcId()), look, hair);
		parts.add(coloured);
		// Added after the head's colour swaps, so those don't change the hat or glasses.
		int catStart = hidden.length;
		if (catEars != null)
		{
			parts.add(catEars);
			hidden = Arrays.copyOf(hidden, hidden.length + catEars.getFaceCount());
		}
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
		return new Unlit(data, hidden, Arrays.copyOf(skin, hidden.length), hair, catStart, hatStart, hatEnd, earringStart);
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
		boolean[] skin = only(facesIn(head, BASE_SKIN), face -> !hidden[face]);
		float[] x = head.getVerticesX();
		int[] onSide = Arrays.stream(corners(head, skin)).filter(point -> Math.abs(x[point]) <= side).toArray();
		ModelData pressed = pressed(head, elf, ears, side, flat);
		int[] all = corners(pressed, skin);
		float[][] places = Meshes.places(pressed);
		float[][] elfPlaces = Meshes.places(elf);
		for (int way : new int[]{-1, 1})
		{
			int[] roots = roots(elf, ears, way, side + EAR_TIPS);
			// Only if there's no hair in between.
			if (Arrays.stream(roots).mapToDouble(root -> Arrays.stream(all).mapToDouble(point -> Meshes.away(elfPlaces, root, places, point))
				.map(Math::sqrt).min().orElse(Double.MAX_VALUE)).average().orElse(Double.MAX_VALUE) <= ON_SKIN)
			{
				ontoHead(elfPlaces, roots, places, onSide);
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
	private static void ontoHead(float[][] elf, int[] roots, float[][] head, int[] others)
	{
		double middleY = Arrays.stream(roots).mapToDouble(root -> elf[1][root]).average().orElse(0);
		double middleZ = Arrays.stream(roots).mapToDouble(root -> elf[2][root]).average().orElse(0);
		for (int root : roots)
		{
			double out = Math.hypot(elf[1][root] - middleY, elf[2][root] - middleZ);
			int other = Meshes.nearest(elf, root, head, Arrays.stream(others)
				.filter(point -> Math.hypot(head[1][point] - middleY, head[2][point] - middleZ) >= out).toArray(), ROOT_GAP);
			if (other != -1)
			{
				Meshes.put(elf, root, head, other);
			}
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
		double tips = Arrays.stream(corners(elf, ears)).mapToDouble(point -> elf.getVerticesY()[point]).min().orElse(0);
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
		float[][] places = Meshes.places(flat);
		int[][] corners = Meshes.corners(flat);
		boolean[] skin = facesIn(flat, BASE_SKIN);
		for (int face = 0; face < skin.length; face++)
		{
			if (Meshes.points(corners, face).anyMatch(point -> before[point] != places[0][point]))
			{
				hidden[face] |= !facesOut(places, corners[0][face], corners[1][face], corners[2][face]);
			}
		}
		int[] others = corners(flat, only(skin, face -> !hidden[face]));
		float[][] elfPlaces = Meshes.places(elf);
		for (int point : corners(elf, ears))
		{
			int nearest = Math.abs(elfPlaces[0][point]) >= CHATHEAD_EAR_REACH ? -1 : Meshes.nearest(elfPlaces, point, places, others, EAR_GAP);
			if (nearest != -1)
			{
				Meshes.put(elfPlaces, point, places, nearest);
			}
		}
		return client.mergeModels(flat, elf);
	}

	/**
	 * A copy of a head for cat ears: without the human ones sticking out, and with hair in their place
	 * if it's all around, whose faces are added to the filled ones.
	 */
	private static ModelData withoutHumanEars(ModelData head, boolean[] hidden, boolean bodyB, boolean chathead, BitSet filled)
	{
		boolean[] skin = only(facesIn(head, BASE_SKIN), face -> !hidden[face]);
		ModelData flat = CatEars.withoutHumanEars(head, skin, bodyB, chathead).cloneColors();
		filled.or(CatEars.fill(head, flat, skin, hidden, chathead, BASE_HAIR, BASE_HAIR_SHADE));
		return flat;
	}

	/** Whether a face at the side of a head is turned away from its middle. */
	private static boolean facesOut(float[][] at, int a, int b, int c)
	{
		// Has the sign of x if it does.
		float turned = (at[1][b] - at[1][a]) * (at[2][c] - at[2][a]) - (at[2][b] - at[2][a]) * (at[1][c] - at[1][a]);
		return turned * (at[0][a] + at[0][b] + at[0][c]) > 0;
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
		int[][] corners = Meshes.corners(model);
		int[][] colours = Meshes.colours(model);
		int[][] cornersBefore = Meshes.corners(before);
		int[][] coloursBefore = Meshes.colours(before);
		int[][] facing = Meshes.facing(model);
		int[][] facingBefore = Meshes.facing(before);
		int[][] facingBald = Meshes.facing(bald);
		boolean known = facing[0] != null && facingBefore[0] != null && facingBald[0] != null;
		Map<Integer, Integer> shades = new HashMap<>();
		boolean[] stayed = new boolean[model.getVerticesCount()];
		for (int face = 0; face < start; face++)
		{
			for (int i = 0; i < corners.length && colours[2][face] != Meshes.HIDDEN; i++)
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
		int[][] baldCorners = Meshes.corners(bald);
		int[][] baldColours = Meshes.colours(bald);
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
			for (int point : Meshes.points(corners, IntStream.range(start, end).filter(face -> colours[2][face] != Meshes.HIDDEN)))
			{
				float out = model.getVerticesX()[point] * side;
				if (out > 0)
				{
					(out > tips ? tip : roots).add(point);
				}
			}
			// The skin point each root of the ear is on.
			Map<Integer, Integer> on = nearest(model, roots, model, shades.keySet());
			boolean onHair = on.entrySet().stream()
				.mapToDouble(pair -> Math.sqrt(Meshes.away(Meshes.places(model), pair.getKey(), Meshes.places(model), pair.getValue()))).average().orElse(Double.MAX_VALUE) > ON_SKIN;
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
				for (int i = 0; i < corners.length && colours[2][face] != Meshes.HIDDEN; i++)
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
				int[] skinFacings = onHair ? facingBald[axis] : facings;
				int all = on.values().stream().mapToInt(point -> skinFacings[point]).sum();
				on.forEach((point, other) -> facings[point] = stayed[point] ? facings[point] : skinFacings[other]);
				tip.forEach(point -> facings[point] = all);
			}
		}
	}

	/** The nearest of the other points for each of the given ones. The others can be another model's. */
	private static Map<Integer, Integer> nearest(Model model, Set<Integer> points, Model other, Set<Integer> others)
	{
		float[][] places = Meshes.places(model);
		float[][] otherPlaces = Meshes.places(other);
		Map<Integer, Integer> nearest = new HashMap<>();
		for (int point : points)
		{
			others.stream().min(Comparator.comparingDouble(candidate -> Meshes.away(places, point, otherPlaces, candidate)))
				.ifPresent(candidate -> nearest.put(point, candidate));
		}
		return nearest;
	}

	/** The corner points of the given faces. */
	private static int[] corners(ModelData data, boolean[] faces)
	{
		return Meshes.points(Meshes.corners(data), IntStream.range(0, faces.length).filter(face -> faces[face]));
	}

	/** Which faces of an elf's head are the ears: skin that reaches further out than given. */
	private static boolean[] elfEars(ModelData elf, int reach)
	{
		int[][] corners = Meshes.corners(elf);
		return only(facesIn(elf, BASE_SKIN), face -> Meshes.points(corners, face).anyMatch(point -> Math.abs(elf.getVerticesX()[point]) > reach));
	}

	/** A copy of an ear piece, moved from body type B's ears to where A's are in the world. */
	private static ModelData toEarsA(ModelData piece)
	{
		return reshaped(piece, at -> at[0] += Math.signum(at[0]) * EARS_OUT_A).translate(0, EARS_DOWN_A, EARS_BACK_A);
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
				c3[face] = Meshes.HIDDEN;
			}
		}
		return model;
	}

	/** The models of a head's pieces, or null if they aren't available. */
	@Nullable
	private int[] pieceModels(Head head)
	{
		int[] models = npcModels(head.getNpcId(), false);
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
		// Other parts in those colours, such as a collar, get the base colours to change along.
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
		short[][] extras = npc == null ? null : HairExtras.of(look.getHead().getNpcId());
		boolean[][] extraFaces = extras == null ? new boolean[0][] : new boolean[][]{
			look.getBands() == -1 ? null : facesOf(data, extras[HairExtras.BANDS]),
			look.getDecorations() == -1 ? null : facesOf(data, extras[HairExtras.DECORATIONS]),
			look.getDyed() == -1 ? null : facesOf(data, extras[HairExtras.DYED])};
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
		int[] chosen = {look.getBands(), look.getDecorations(), look.getDyed()};
		for (int group = 0; group < extraFaces.length; group++)
		{
			if (extraFaces[group] != null)
			{
				paintShades(data, extraFaces[group], chosen[group]);
			}
		}
		return skin;
	}

	/** Like facesIn, but none without colours. */
	private static boolean[] facesOf(ModelData piece, short[] colours)
	{
		return colours.length == 0 ? new boolean[piece.getFaceCount()] : facesIn(piece, colours);
	}

	/** Gives some faces a chosen colour, keeping the relative lightness of their own, on a model with its own colour list. */
	private static void paintShades(ModelData data, boolean[] faces, int chosen)
	{
		short[] colours = data.getFaceColors();
		Map<Short, Short> shades = shades(IntStream.range(0, faces.length).filter(face -> faces[face])
			.mapToObj(face -> colours[face]).distinct().collect(Collectors.toList()), (short) chosen);
		for (int face = 0; face < faces.length; face++)
		{
			colours[face] = faces[face] ? shades.get(colours[face]) : colours[face];
		}
	}

	/** The colour of shaved hair, between the skin's and the hair's. */
	static short stubble(short skin, short hair)
	{
		int from = JagexColor.unpackLuminance(skin);
		return JagexColor.packHSL(JagexColor.unpackHue(skin),
			Math.max(0, JagexColor.unpackSaturation(skin) + STUBBLE_SATURATION),
			(int) Math.round(from + (JagexColor.unpackLuminance(hair) - from) * STUBBLE_HAIR));
	}

	/** Which faces of a chathead are the neck: skin from the chin to the bottom. */
	private static boolean[] chatheadNeck(Unlit chathead)
	{
		int[][] corners = Meshes.corners(chathead.data);
		float[] down = chathead.data.getVerticesY();
		return only(chathead.skin, face -> Meshes.least(down, corners, face) >= CHATHEAD_NECK_TOP
			&& Meshes.most(down, corners, face) >= CHATHEAD_NECK_BOTTOM);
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

	/** Which faces of a model piece are in the given colours, or all if none are. */
	private static boolean[] facesIn(ModelData piece, short... wanted)
	{
		short[] colours = piece.getFaceColors();
		boolean[] faces = new boolean[piece.getFaceCount()];
		for (int face = 0; face < faces.length; face++)
		{
			faces[face] = wanted.length == 0;
			for (short colour : wanted)
			{
				faces[face] |= colours[face] == colour;
			}
		}
		return faces;
	}

	/** Which shown faces of a head or headgear in the world are the player's eyes, before its colours are changed. */
	private static boolean[] worldEyes(ModelData head, boolean[] hidden, boolean bodyB)
	{
		float[] within = bodyB ? WORLD_EYES_B : WORLD_EYES_A;
		float[][] places = Meshes.places(head);
		int[][] corners = Meshes.corners(head);
		boolean[] black = only(facesIn(head, BLACK), face -> !hidden[face]);
		boolean[] eyes = only(black, face ->
		{
			float[] x = at(places[0], corners, face);
			float[] y = at(places[1], corners, face);
			float[] z = at(places[2], corners, face);
			float in = Math.min(Math.abs(x[0]), Math.abs(x[2]));
			float out = Math.max(Math.abs(x[0]), Math.abs(x[2]));
			return in <= WORLD_EYE_IN && out >= WORLD_EYE_LEAST_OUT && out <= WORLD_EYE_OUT && y[0] >= within[0] && y[2] <= within[1] && z[0] >= within[2] && z[2] <= within[3] && z[2] - z[0] <= WORLD_EYE_DEEP;
		});
		// Visors and marks on masks can be partly in the same place.
		Set<Integer> others = Arrays.stream(corners(head, only(black, face -> !eyes[face]))).boxed().collect(Collectors.toSet());
		return only(eyes, face -> Meshes.points(corners, face).noneMatch(others::contains));
	}

	/** Gives the eyes in the world their colours. */
	private static void paintWorldEyes(ModelData data, boolean[] eyes, int colours)
	{
		for (boolean left : new boolean[]{true, false})
		{
			paint(data, onSide(data, eyes, left), left ? colours : colours >>> 16);
		}
	}

	/** Where a face's corners are along an axis, in order. */
	private static float[] at(float[] along, int[][] corners, int face)
	{
		float[] places = {along[corners[0][face]], along[corners[1][face]], along[corners[2][face]]};
		Arrays.sort(places);
		return places;
	}

	/** Which faces of a chathead are its irises, before its colours are changed. */
	private static boolean[] irises(ModelData head)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		int[][] corners = Meshes.corners(head);
		// Some hats have the same colours elsewhere, not within one of the eyes.
		return only(facesIn(head, IRISES), face -> Meshes.points(corners, face)
			.allMatch(point -> Math.abs(x[point]) > EYE_IN && Math.abs(x[point]) < EYE_OUT
				&& y[point] > EYE_TOP && y[point] < EYE_BOTTOM && z[point] > EYE_FRONT && z[point] < EYE_BACK));
	}

	/** Only those of the given faces on the character's left (positive x) or right side. */
	private static boolean[] onSide(ModelData piece, boolean[] faces, boolean left)
	{
		int[][] corners = Meshes.corners(piece);
		return only(faces, face -> Meshes.points(corners, face).mapToDouble(point -> piece.getVerticesX()[point]).sum() > 0 == left);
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
		List<Short> own = new ArrayList<>();
		for (short colour : colours)
		{
			own.add(colour);
		}
		shades(own, (short) chosen).forEach(piece::recolor);
		return piece;
	}

	/** For each colour, the shade of a chosen one that keeps their relative lightness. */
	private static Map<Short, Short> shades(List<Short> colours, short chosen)
	{
		int total = colours.stream().mapToInt(JagexColor::unpackLuminance).sum();
		int shift = JagexColor.unpackLuminance(chosen) - total / Math.max(1, colours.size());
		Map<Short, Short> shades = new LinkedHashMap<>();
		for (short colour : colours)
		{
			int luminance = Math.max(0, Math.min(JagexColor.LUMINANCE_MAX, JagexColor.unpackLuminance(colour) + shift));
			shades.put(colour, JagexColor.packHSL(JagexColor.unpackHue(chosen), JagexColor.unpackSaturation(chosen), luminance));
		}
		return shades;
	}

	/**
	 * A copy of the earring's piece in the chosen colour, mirrored if asked.
	 *
	 * @param own which of the piece's faces are the earring's
	 */
	private static ModelData earringCopy(ModelData source, boolean[] own, Look look, boolean mirror)
	{
		Earring earring = look.getEarring();
		ModelData copy = reshaped(source, at -> at[0] *= mirror ? -1 : 1).cloneColors();
		gatherOthers(copy, own);
		inShades(copy, earring.getColours(), look.getEarringColour());
		return earring.isHanging() ? copy.translate(0, EARRINGS_APART, 0) : copy;
	}

	/**
	 * Moves all points of a piece that none of the given faces use to one place, so merging makes them one. Otherwise
	 * they'd throw off the points that animations turn about.
	 */
	private static void gatherOthers(ModelData piece, boolean[] faces)
	{
		BitSet used = new BitSet();
		Arrays.stream(corners(piece, faces)).forEach(used::set);
		int[] others = IntStream.range(0, piece.getVerticesCount()).filter(point -> !used.get(point)).toArray();
		for (float[] place : Meshes.places(piece))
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
		float[][] nose = nosePlace(head, corner);
		if (nose == null)
		{
			return null;
		}
		float out = nose[0][0];
		int down = (int) nose[0][1];
		float back = nose[0][2];
		float moustache = moustache(beard, down);
		// A nose that's closed already still leaves a slit in front of a moustache.
		if (moustache == 0 && openNose(head, corner) == null)
		{
			return null;
		}
		ModelData bottom = jaw.shallowCopy().cloneVertices();
		gatherOthers(bottom, firstTwo(bottom));
		// The two faces share the second and third of these points.
		float[][] places = Meshes.places(bottom);
		Meshes.put(places, bottom.getFaceIndices1()[0], nose[0]);
		Meshes.put(places, bottom.getFaceIndices2()[0], nose[1]);
		Meshes.put(places, bottom.getFaceIndices3()[0], moustache == 0 ? -out : 0, down, moustache == 0 ? back : moustache);
		Meshes.put(places, bottom.getFaceIndices3()[1], nose[2]);
		return bottom;
	}

	/** The corners of a head's nose, or null if it's closed or not in its usual place. */
	@Nullable
	private static float[][] openNose(ModelData head, int[] corner)
	{
		float[][] nose = nosePlace(head, corner);
		return nose == null || hasFace(head, (int) nose[0][0], (int) nose[0][1], (int) nose[1][1], (int) nose[0][2]) ? null : nose;
	}

	/**
	 * Where the three corners of a head's nose are, left, tip and right, or null if it's not in its usual place.
	 *
	 * @param corner where one of the back corners usually is
	 */
	@Nullable
	private static float[][] nosePlace(ModelData head, int[] corner)
	{
		int out = corner[0];
		int back = corner[2];
		// The nose can be one lower.
		int down = front(head, out, corner[1]) == back ? corner[1] : corner[1] + 1;
		int tipDown = front(head, 0, corner[1] - 1) < back ? corner[1] - 1 : corner[1];
		float tip = front(head, 0, tipDown);
		if (tip >= back || front(head, out, down) != back || front(head, -out, down) != back)
		{
			return null;
		}
		return new float[][]{{out, down, back}, {0, tipDown, tip}, {-out, down, back}};
	}

	/** Where the underside of the nose goes in headgear that hides the hair. */
	@Value
	private static class NoseGap
	{
		/**
		 * The nose's three corners, each as three times one of its faces, counted over all the headgear's models as in
		 * the player's, plus which corner of that. Empty if there's nothing to close.
		 */
		int[] corners;
		/** Where the middle of a moustache's top edge is from the nose, see FaceExtras.noseFold. Null for none. */
		float[] fold;
	}

	/**
	 * Finds the nose of headgear that hides the hair, if there's a gap under it.
	 *
	 * @param beard the jaw or beard that's worn with it
	 */
	private static NoseGap noseGap(ItemModels models, ModelData[] headgear, ModelData[] beard, boolean bodyB)
	{
		int[] usual = (bodyB ? NOSE_B : NOSE_A).clone();
		usual[1] -= models.getWorldDown();
		int before = 0;
		for (ModelData part : models.isAny(NOSE_COVERED) || models.isAny(ONLY_GLASSES) ? new ModelData[0] : headgear)
		{
			float[][] nose = nosePlace(part, usual);
			float moustache = nose == null ? 0 : moustache(beard, (int) nose[0][1] + models.getWorldDown());
			float[][] open = moustache == 0 ? openNose(part, usual) : nose;
			int[] found = open == null ? new int[0] : Arrays.stream(open)
				.mapToInt(place -> cornerAt(part, facesIn(part, BASE_SKIN, ZOMBIE_SKIN), place[0], place[1], place[2]))
				.filter(corner -> corner != -1).toArray();
			if (found.length == usual.length)
			{
				int first = before * found.length;
				return new NoseGap(Arrays.stream(found).map(corner -> first + corner).toArray(),
					moustache == 0 ? null : FaceExtras.foldFrom(open, new float[]{0, open[0][1], moustache}));
			}
			before += part.getFaceCount();
		}
		return new NoseGap(new int[0], null);
	}

	/** How far back the middle of a moustache's top edge is at this height, or 0 for none. */
	private static float moustache(ModelData[] beard, int down)
	{
		float moustache = 0;
		for (ModelData part : beard)
		{
			moustache = Math.min(moustache, front(part, 0, down));
		}
		return moustache;
	}

	/** Three times one of these faces with a corner at this place, plus which corner, or -1. */
	private static int cornerAt(ModelData part, boolean[] faces, float x, float y, float z)
	{
		int[][] corners = Meshes.corners(part);
		float[][] places = Meshes.places(part);
		return IntStream.range(0, faces.length * corners.length).filter(i ->
		{
			int point = corners[i % corners.length][i / corners.length];
			return faces[i / corners.length] && places[0][point] == x && places[1][point] == y && places[2][point] == z;
		}).findFirst().orElse(-1);
	}

	/** The glasses that fit on the player's own face in headgear that hides the hair. None while models load. */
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
		ModelData[] headgear = worldModels(models);
		ModelData jaw = load(plainJaw(bodyB));
		if (headgear == null || jaw == null)
		{
			return null;
		}
		boolean onlyGlasses = models.isAny(ONLY_GLASSES);
		FaceRoom room = new FaceRoom(onlyGlasses, false);
		if (!onlyGlasses && !models.isAny(NOTHING_ON))
		{
			ModelData[] face = with(new ModelData[]{moved(jaw, -models.getWorldDown(), 0)}, headgear);
			boolean[][] bare = Arrays.stream(face).map(part -> facesIn(part, BASE_SKIN, ZOMBIE_SKIN, BLACK)).toArray(boolean[][]::new);
			room = FaceRoom.find(face, bare, models.getWorldDown(), bodyB);
			// The monocle goes on the other eye than a patch.
			room = new FaceRoom(room.isGlasses() || models.isAny(RIGHT_PATCH), room.isPipe());
		}
		rooms.put(key, room);
		return room;
	}

	/**
	 * What's always added to the player's own face in headgear that hides the hair: the underside of an open nose, and
	 * glasses and a pipe that have room there.
	 *
	 * @param beard the beard that's worn with it, as in beardOnFace
	 * @param ownBeard the player's own by equipment id
	 * @return null while models load
	 */
	@Nullable
	FaceExtras faceExtras(int equipmentId, boolean bodyB, Glasses glasses, int glassesColour, Pipe pipe, int pipeColour, Beard beard, int ownBeard)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] headgear = worldModels(models);
		ModelData jaw = load(plainJaw(bodyB));
		ModelData[] beardParts = load(ownBeard == 0 ? new int[0] : beardModels(beard, ownBeard, bodyB));
		Glasses fitting = glassesOnFace(equipmentId, bodyB, glasses);
		Pipe fittingPipe = pipeOnFace(equipmentId, bodyB, pipe);
		ModelData[] worn = load(pieceModel(fitting.getNpcId(), fitting.getPiece()), pieceModel(fittingPipe.getNpcId(), fittingPipe.getPiece()));
		if (headgear == null || jaw == null || beardParts == null || worn == null)
		{
			return null;
		}
		NoseGap gap = noseGap(models, headgear, beardParts, bodyB);
		int[] nose = gap.getCorners();
		if (nose.length == 0 && worn[0] == null && worn[1] == null)
		{
			return NOTHING;
		}
		int down = models.getWorldDown();
		// Its first face goes under the nose, or its first two if they meet at a moustache, away from the rest while
		// they're joined. The others are hidden, for points that aren't used.
		boolean[] hidden = new boolean[jaw.getFaceCount()];
		Arrays.fill(hidden, nose.length == 0 ? 0 : gap.getFold() == null ? 1 : 2, hidden.length, true);
		ModelData[] parts = {jaw.cloneVertices().translate(0, -NOSE_APART, 0)};
		boolean masked = models.isAny(ONLY_GLASSES);
		int glassesStart = hidden.length;
		int glassesEnd = glassesStart + (worn[0] == null ? 0 : worn[0].getFaceCount());
		if (worn[0] != null)
		{
			parts = with(parts, moved(inColour(worn[0], fitting, glassesColour),
				(bodyB ? fitting.getDownB() + (masked ? MASK_DOWN_B : 0) : fitting.getDownA()) - down, bodyB ? fitting.getBackB() : fitting.getBackA()));
		}
		if (worn[1] != null)
		{
			parts = with(parts, moved(inShades(worn[1].shallowCopy().cloneColors(), pipe.getColours(), pipeColour),
				(bodyB ? pipe.getDownB() : pipe.getDownA()) - down, bodyB ? pipe.getBackB() : pipe.getBackA()));
		}
		ModelData data = client.mergeModels(parts).cloneTransparencies(true);
		hidden = Arrays.copyOf(hidden, data.getFaceCount());
		int[] front = glassesFront(data, glassesStart, glassesEnd, GLASSES_FRONT);
		// The monocle has a cord, which can hang over headgear.
		if (fitting != Glasses.MONOCLE && (masked || armsGoOver(data, glassesStart, glassesEnd, front, headgear)))
		{
			hideArms(data, glassesStart, glassesEnd, front, hidden);
		}
		shrinkFaces(data, hidden);
		Model model = hide(data.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z), hidden);
		int[] under = nose.length == 0 ? nose : Meshes.points(Meshes.corners(model), 0).toArray();
		int foldPoint = -1;
		if (gap.getFold() != null)
		{
			// The two faces share the second and third of these points.
			foldPoint = under[2];
			under[2] = model.getFaceIndices3()[1];
			model.getVerticesY()[foldPoint] += NOSE_APART;
		}
		for (int point : under)
		{
			model.getVerticesY()[point] += NOSE_APART;
		}
		gatherSpare(model);
		double[] nearer = new double[front.length];
		Arrays.fill(nearer, FaceWear.GLASSES_NEARER);
		FaceCorners face = new FaceCorners();
		// The nose needs only its own corners.
		if (worn[0] != null || worn[1] != null)
		{
			face.add(headgear, 0, FACE_BOTTOM - down, 0, BASE_SKIN, ZOMBIE_SKIN);
		}
		return FaceExtras.builder().model(model).front(front).nearer(nearer).corners(face.corners()).places(face.places())
			.pinned(under).pinnedTo(nose).nose(nose).noseFold(gap.getFold()).foldPoint(foldPoint).build();
	}

	/** The beard for the player's own face in headgear that hides the hair, or their own if it doesn't fit. */
	Beard beardWith(int equipmentId, boolean bodyB, Beard beard)
	{
		ItemModels models = bodyB || beard == Beard.OWN ? null : ownChathead.itemModels(equipmentId, false);
		return models == null || models.isAny(NO_BEARD) ? Beard.OWN : beard;
	}

	/** Whether glasses go on headgear that covers the jaw. */
	boolean isOnlyForGlasses(int equipmentId, boolean bodyB)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		return models != null && models.isAny(ONLY_GLASSES);
	}

	/** Whether headgear that hides the hair leaves the ears bare, so they can be an elf's. */
	boolean hasBareEars(int equipmentId, boolean bodyB)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		return models != null && models.isAny(BARE_EARS);
	}

	/** Whether any hair or beard shows with headgear that hides the player's own hair. */
	boolean showsHair(int equipmentId, boolean bodyB, Beard beard, int ownBeard)
	{
		ModelData[] headgear = worldModels(ownChathead.itemModels(equipmentId, bodyB));
		ModelData[] own = load(ownChathead.worldModels(ownBeard, bodyB));
		return headgear != null && own != null && (hasHair(headgear) || beard != Beard.OWN || hasHair(own));
	}

	private static boolean hasHair(ModelData[] parts)
	{
		return Arrays.stream(parts).anyMatch(part -> corners(part, facesIn(part, BASE_HAIR, BASE_HAIR_SHADE)).length > 0);
	}

	/**
	 * A beard in place of the player's own in headgear that hides the hair but not the jaw, or their own in another
	 * colour. Hair that's part of the headgear gets that colour too, also if it hides the jaw, and so do the eyes.
	 *
	 * @param ownBeard the player's own by equipment id
	 * @param hair the colour for both, as in Look, and the player's own
	 * @param elfEars whether the headgear's own ears become an elf's, see hasBareEars
	 * @param eyes the colours of the eyes in the world, as in Look
	 * @return null while models load
	 */
	@Nullable
	FaceExtras beardOnFace(int equipmentId, boolean bodyB, Beard beard, int ownBeard, int skin, int hair, int ownHair, boolean elfEars, int eyes)
	{
		ItemModels models = ownChathead.itemModels(equipmentId, bodyB);
		ModelData[] headgear = worldModels(models);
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
		if (own.length > 0 && faces(own) == 0 || skin == -1 || hair == -1)
		{
			return NOTHING;
		}
		boolean[] eyeFaces = new boolean[faces(headgear)];
		int partStart = 0;
		for (ModelData part : headgear)
		{
			if (eyes != BLACK_EYES)
			{
				System.arraycopy(worldEyes(part, new boolean[part.getFaceCount()], bodyB), 0, eyeFaces, partStart, part.getFaceCount());
			}
			partStart += part.getFaceCount();
		}
		if (same && !elfEars && (hair == ownHair || !hasHair(own) && !hasHair(headgear)))
		{
			if (IntStream.range(0, eyeFaces.length).noneMatch(i -> eyeFaces[i]))
			{
				return NOTHING;
			}
			// Only the eyes change, so the player's own jaw stays.
			own = new ModelData[0];
			parts = own;
			jawStart = 0;
		}
		inHairColour(parts, 0);
		if (!same)
		{
			centre(beard, parts, 0);
			hang(HANGING, beard, parts, 0);
		}
		int down = models.getWorldDown();
		int start = faces(headgear);
		// The headgear is there for the light where they meet, and to cover the beard as in the game.
		ModelData data = client.mergeModels(with(headgear, Arrays.stream(parts).map(part -> moved(part, -down, 0))
			.toArray(ModelData[]::new))).cloneColors().cloneTransparencies(true);
		data.recolor(BASE_SKIN, (short) skin).recolor(BASE_HAIR, (short) (hair >>> 16)).recolor(BASE_HAIR_SHADE, (short) hair);
		paintWorldEyes(data, eyeFaces, eyes);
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
		int[][] corners = Meshes.corners(lit);
		int[] ears = IntStream.range(0, start).filter(i -> Meshes.points(corners, i).anyMatch(earTips::get)).toArray();
		int[] hairFaces = IntStream.concat(IntStream.range(0, hair == ownHair ? 0 : start).filter(i -> isHair[i]),
			IntStream.concat(IntStream.range(0, start).filter(i -> eyeFaces[i]), Arrays.stream(ears))).toArray();
		int[][] hairShades = Meshes.some(Meshes.colours(lit), hairFaces);
		Arrays.fill(hairShades[2], hairFaces.length - ears.length, hairFaces.length, Meshes.HIDDEN);
		Arrays.fill(hidden, 0, start, true);
		int[] copied = IntStream.concat(Arrays.stream(covers), Arrays.stream(ears)).toArray();
		Arrays.stream(copied).forEach(i -> hidden[i] = false);
		Model model = hide(lit, hidden);
		gatherSpare(model);
		FaceCorners face = new FaceCorners();
		face.add(headgear, 0, FACE_BOTTOM - down, 0, BASE_SKIN, ZOMBIE_SKIN);
		face.add(own, -jawStart, FACE_BOTTOM, down);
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
		int first = -jawStart * corners.length;
		for (ModelData part : own)
		{
			boolean[] all = facesIn(part);
			for (int point : Meshes.usedPoints(model).stream().filter(point -> !pinned.containsKey(point)).toArray())
			{
				int corner = cornerAt(part, all, model.getVerticesX()[point], model.getVerticesY()[point] + down, model.getVerticesZ()[point]);
				if (corner != -1)
				{
					pinned.put(point, first + corner);
				}
			}
			first += part.getFaceCount() * corners.length;
		}
		return FaceExtras.builder().model(model).front(ints(front.keySet())).nearer(front.values().stream().mapToDouble(Float::doubleValue).toArray())
			.corners(face.corners()).places(face.places()).pinned(ints(pinned.keySet())).pinnedTo(ints(pinned.values()))
			.jawStart(jawStart).jawFaces(faces(own)).covers(covers).hair(hairFaces).hairShades(hairShades).build();
	}

	private static int[] ints(Collection<Integer> numbers)
	{
		return numbers.stream().mapToInt(Integer::intValue).toArray();
	}

	/** Moves the middle of a helm's bare ears out to where the tips of an elf's are. Returns those points. */
	private static BitSet stretchEars(Model model)
	{
		BitSet tips = new BitSet();
		float[][] places = Meshes.places(model);
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			if (Math.abs(places[0][point]) == BARE_EAR[0] && places[1][point] == BARE_EAR[1] && places[2][point] == BARE_EAR[2])
			{
				tips.set(point);
				Meshes.put(places, point, Math.signum(places[0][point]) * BARE_EAR_TIP[0], BARE_EAR_TIP[1], BARE_EAR_TIP[2]);
			}
		}
		return tips;
	}

	private static int faces(ModelData[] parts)
	{
		return Arrays.stream(parts).mapToInt(ModelData::getFaceCount).sum();
	}

	/** The points of the front of glasses, without the arms behind it. */
	private static int[] glassesFront(ModelData data, int start, int end, int deep)
	{
		float[] z = data.getVerticesZ();
		int[] points = Meshes.points(Meshes.corners(data), IntStream.range(start, end));
		double back = Arrays.stream(points).mapToDouble(point -> z[point]).min().orElse(0) + deep;
		return Arrays.stream(points).filter(point -> z[point] < back).toArray();
	}

	/** Whether the arms of glasses would go over the outside of headgear. */
	private static boolean armsGoOver(ModelData data, int start, int end, int[] front, ModelData[] headgear)
	{
		BitSet points = new BitSet();
		Arrays.stream(front).forEach(points::set);
		boolean[][] bare = Arrays.stream(headgear)
			.map(part -> facesIn(part, BASE_SKIN, ZOMBIE_SKIN, BLACK, BASE_HAIR, BASE_HAIR_SHADE)).toArray(boolean[][]::new);
		return FaceRoom.armsGoOver(data, start, end, points, FaceWear.GLASSES_NEARER, headgear, bare);
	}

	/** Hides the arms of glasses, all that isn't between points of their front. */
	private static void hideArms(ModelData data, int start, int end, int[] front, boolean[] hidden)
	{
		BitSet points = new BitSet();
		Arrays.stream(front).forEach(points::set);
		int[][] corners = Meshes.corners(data);
		for (int face = start; face < end; face++)
		{
			hidden[face] = !Meshes.points(corners, face).allMatch(points::get);
		}
	}

	/** Collects corners of the player's face in their model, with their places in the headgear's models. */
	private static class FaceCorners
	{
		private final List<Integer> corners = new ArrayList<>();
		private final List<float[]> places = new ArrayList<>();

		/**
		 * Adds those at the front of some parts, above a height.
		 *
		 * @param first where their faces start in the player's model, negative if counted from the end
		 * @param down how much further down they are than the headgear's models
		 * @param colours the colours of the faces that count, or none for all
		 */
		void add(ModelData[] parts, int first, float bottom, int down, short... colours)
		{
			int before = first;
			for (ModelData part : parts)
			{
				int[][] points = Meshes.corners(part);
				float[][] at = Meshes.places(part);
				boolean[] wanted = facesIn(part, colours);
				for (int i = 0; i < wanted.length * points.length; i++)
				{
					int point = points[i % points.length][i / points.length];
					if (wanted[i / points.length] && at[2][point] < 0 && at[1][point] < bottom)
					{
						corners.add(before * points.length + i);
						places.add(new float[]{at[0][point], at[1][point] - down, at[2][point]});
					}
				}
				before += part.getFaceCount();
			}
		}

		int[] corners()
		{
			return ints(corners);
		}

		float[][] places()
		{
			float[][] byAxis = new float[3][places.size()];
			for (int i = 0; i < places.size(); i++)
			{
				Meshes.put(byAxis, i, places.get(i));
			}
			return byAxis;
		}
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
		float[][] at = Meshes.places(head);
		int[][] corners = Meshes.corners(head);
		return IntStream.range(0, head.getFaceCount()).anyMatch(face -> Meshes.points(corners, face).anyMatch(point -> at[1][point] == down)
			&& Meshes.points(corners, face).allMatch(point -> Math.abs(at[0][point]) <= out && at[2][point] <= back
				&& (at[1][point] == down || at[1][point] == tipDown)));
	}

	/** Moves the nose's underside into place, two faces from this one on, in darker shades of the nose around it. */
	private static void closeNose(Model model, int start, boolean[] skin)
	{
		int[][] corners = Meshes.corners(model);
		int[][] colours = Meshes.colours(model);
		int[][] facing = Meshes.facing(model);
		float[][] places = Meshes.places(model);
		// Its points, with the matching head point and shade of each.
		int[] points = Meshes.points(corners, IntStream.range(start, start + 2));
		int[] others = new int[points.length];
		int[] shades = new int[points.length];
		for (int point : points)
		{
			places[1][point] += NOSE_APART;
		}
		for (int face = 0; face < start; face++)
		{
			for (int i = 0; i < corners.length && skin[face] && colours[2][face] >= 0; i++)
			{
				int point = corners[i][face];
				for (int k = 0; k < points.length; k++)
				{
					if (Meshes.away(places, points[k], places, point) == 0)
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
		float[][] places = Meshes.places(piece);
		return (float) IntStream.range(0, piece.getVerticesCount()).filter(point -> places[0][point] == x && places[1][point] == y)
			.mapToDouble(point -> Math.min(0, places[2][point])).min().orElse(0);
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
			short[] colours = builtIn.get(models[i]);
			boolean[] faces = colours == null ? new boolean[parts[i].getFaceCount()] : facesIn(parts[i], colours);
			int start = all.length;
			all = Arrays.copyOf(all, start + faces.length);
			System.arraycopy(faces, 0, all, start, faces.length);
		}
		return all;
	}

	/** Shrinks the marked faces to a point that no shown face uses, so they don't affect the shading of the others. */
	private static void shrinkFaces(ModelData data, boolean[] hidden)
	{
		int[][] corners = Meshes.corners(data);
		BitSet used = new BitSet();
		IntStream.range(0, hidden.length).filter(face -> !hidden[face]).flatMap(face -> Meshes.points(corners, face)).forEach(used::set);
		int spare = used.nextClearBit(0);
		for (int face = 0; face < hidden.length; face++)
		{
			if (hidden[face])
			{
				int point = spare < data.getVerticesCount() ? spare : corners[0][face];
				corners[0][face] = corners[1][face] = corners[2][face] = point;
			}
		}
	}

	/** The models of an NPC or of its chathead, or null if they aren't available. */
	@Nullable
	private int[] npcModels(int npcId, boolean chathead)
	{
		NPCComposition npc = npcId == -1 ? null : client.getNpcDefinition(npcId);
		return npc == null ? null : chathead ? npc.getChatheadModels() : npc.getModels();
	}

	/** The model id of one of an NPC's pieces, or -1 if it isn't available. */
	private int pieceModel(int npcId, int piece)
	{
		return pick(npcModels(npcId, false), piece);
	}

	/** The model id of one of the pieces of an NPC's chathead, or -1 if it isn't available. */
	private int chatheadModel(int npcId, int piece)
	{
		return pick(npcModels(npcId, true), piece);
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
		// Cat ears come right before the hat.
		private final int catStart;
		private final int hatStart;
		private final int hatEnd;
		private final int earringStart;
	}
}

package com.barbershop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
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

	// Heads that always keep their own glasses, in the world and in dialogue; the Glasses setting doesn't
	// change them, as their chathead has the glasses built in.
	static final Set<Integer> OWN_GLASSES = new HashSet<>(Arrays.asList(
		NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP
	));

	// Moves the glasses down and back on top of their own offsets; set by the debug plugin while measuring.
	static int glassesNudgeDown;
	static int glassesNudgeBack;

	private final Client client;

	@Inject
	HeadBuilder(Client client)
	{
		this.client = client;
	}

	/** The head as worn in the world, or null if one of its pieces isn't available. */
	Model build(Look look)
	{
		Head head = look.getHead();
		NPCComposition npc = client.getNpcDefinition(head.getNpcId());
		int[] models = npc == null ? null : npc.getModels();
		if (models == null)
		{
			return null;
		}
		// A head's own glasses and hat are left out and its own earring hidden; only the Glasses and
		// Earring settings add glasses and earrings.
		Set<Integer> glassesModels = new HashSet<>();
		for (Glasses pair : Glasses.values())
		{
			if (pair != Glasses.NONE)
			{
				glassesModels.add(pieceModel(pair.getNpcId(), pair.getPiece()));
			}
		}
		List<ModelData> loaded = new ArrayList<>();
		List<Integer> loadedModels = new ArrayList<>();
		for (int piece : head.getPieces())
		{
			if (piece >= models.length)
			{
				return null;
			}
			Integer hat = HAT_PIECES.get(head.getNpcId());
			if (glassesModels.contains(models[piece]) && !OWN_GLASSES.contains(head.getNpcId()) || hat != null && hat == piece)
			{
				continue;
			}
			ModelData part = client.loadModelData(models[piece]);
			if (part == null)
			{
				log.debug("Barber Shop: model piece {} of {} not loaded", piece, head);
				return null;
			}
			loaded.add(part);
			loadedModels.add(models[piece]);
		}
		ModelData[] parts = loaded.toArray(new ModelData[0]);
		int[] partModels = loadedModels.stream().mapToInt(Integer::intValue).toArray();
		// hideFaces marks faces to hide, which keep their place at the start of the merged model.
		boolean[] hideFaces = ownEarringFaces(partModels, parts);
		// With a see-through value per face, made if the pieces have none, so animations can fade it.
		ModelData data = client.mergeModels(parts).cloneColors().cloneTransparencies(true);
		recolour(data, npc, look);
		// Added after the head's colour swaps so they can't change the glasses.
		Glasses glasses = look.getGlasses();
		if (glasses != Glasses.NONE)
		{
			ModelData worn = loadPiece(glasses.getNpcId(), glasses.getPiece());
			if (worn != null)
			{
				// Moved on a copy, leaving the game's cached model alone.
				boolean bodyB = head instanceof BodyTypeBHead;
				int down = (bodyB ? glasses.getDownB() : glasses.getDownA()) + glassesNudgeDown;
				int back = (bodyB ? glasses.getBackB() : glasses.getBackA()) + glassesNudgeBack;
				if (down != 0 || back != 0)
				{
					worn = worn.shallowCopy().cloneVertices().translate(0, down, back);
				}
				data = client.mergeModels(data, worn).cloneTransparencies(true);
			}
		}
		// The earring comes with the rest of its NPC's head, so it goes on last and all but its own faces are
		// hidden once lit; keepEarring marks them, in the order they end the merged model. A left single
		// earring is a copy mirrored across the face; mirrorFaces marks its faces, whose corners are put
		// back in drawing order before lighting, as mirroring turns faces inside out.
		boolean[] keepEarring = null;
		boolean[] mirrorFaces = null;
		Earring earring = look.getEarring();
		EarringSide side = look.getSide();
		ModelData source = earring != Earring.NONE ? loadPiece(earring.getNpcId(), earring.getPiece()) : null;
		if (source != null)
		{
			boolean[] own = earringFaces(source, earring.getColours());
			List<ModelData> copies = new ArrayList<>();
			List<boolean[]> keeps = new ArrayList<>();
			List<Boolean> mirrored = new ArrayList<>();
			if (earring.isPair())
			{
				// One of the pair per side, by which side of the face each face is on.
				if (side != EarringSide.BOTH)
				{
					own = onSide(source, own, side == EarringSide.RIGHT);
				}
				copies.add(earringCopy(source, earring, look.getEarringColour(), false));
				keeps.add(own);
				mirrored.add(false);
			}
			else
			{
				if (side != EarringSide.LEFT)
				{
					copies.add(earringCopy(source, earring, look.getEarringColour(), false));
					keeps.add(own);
					mirrored.add(false);
				}
				if (side != EarringSide.RIGHT)
				{
					copies.add(earringCopy(source, earring, look.getEarringColour(), true));
					keeps.add(own);
					mirrored.add(true);
				}
			}
			int count = 0;
			for (boolean[] keep : keeps)
			{
				count += keep.length;
			}
			keepEarring = new boolean[count];
			mirrorFaces = new boolean[count];
			int at = 0;
			for (int i = 0; i < copies.size(); i++)
			{
				boolean[] keep = keeps.get(i);
				System.arraycopy(keep, 0, keepEarring, at, keep.length);
				if (mirrored.get(i))
				{
					Arrays.fill(mirrorFaces, at, at + keep.length, true);
				}
				at += keep.length;
				data = client.mergeModels(data, copies.get(i)).cloneTransparencies(true);
			}
			// Mirrored faces are turned the right way out before lighting, in the merged model's own face
			// lists (the copy's are shared with the game's cached model), or they'd be shaded inside out.
			int[] b = data.getFaceIndices2();
			int[] c = data.getFaceIndices3();
			int start = data.getFaceCount() - mirrorFaces.length;
			for (int face = 0; face < mirrorFaces.length && start >= 0; face++)
			{
				if (mirrorFaces[face])
				{
					int corner = b[start + face];
					b[start + face] = c[start + face];
					c[start + face] = corner;
				}
			}
		}
		// Faces to be hidden are first shrunk to a point: a hidden face still counts towards the shading of
		// the vertices it shares, which darkened or flattened the visible faces around it.
		boolean[] hidden = new boolean[data.getFaceCount()];
		for (int face = 0; hideFaces != null && face < hideFaces.length && face < hidden.length; face++)
		{
			hidden[face] = hideFaces[face];
		}
		if (keepEarring != null)
		{
			int start = hidden.length - keepEarring.length;
			for (int face = 0; face < keepEarring.length && start >= 0; face++)
			{
				hidden[start + face] |= !keepEarring[face];
			}
		}
		shrinkFaces(data, hidden);
		// Lit as the game lights characters, not as items on the ground or icons.
		Model model = data.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z);
		if (model == null)
		{
			return null;
		}
		int[] c3 = model.getFaceColors3();
		for (int face = 0; face < hidden.length && face < c3.length; face++)
		{
			if (hidden[face])
			{
				c3[face] = -2;
			}
		}
		return model;
	}

	/** Gives the NPC's pieces its own colours, except where the look puts others on instead. */
	private static void recolour(ModelData data, NPCComposition npc, Look look)
	{
		int skin = look.getSkin();
		int hair = look.getHair();
		short[] find = npc.getColorToReplace();
		short[] replace = npc.getColorToReplaceWith();
		if (find != null && replace != null)
		{
			for (int i = 0; i < find.length && i < replace.length; i++)
			{
				// The NPC's own skin and hair colours are left out when others go on instead.
				boolean playerSkin = skin != -1 && find[i] == BASE_SKIN;
				boolean playerHair = hair != -1 && (find[i] == BASE_HAIR || find[i] == BASE_HAIR_SHADE);
				if (!playerSkin && !playerHair)
				{
					data.recolor(find[i], replace[i]);
				}
			}
		}
		if (hair != -1)
		{
			// Faces still on the base hair colours are hair or beard.
			data.recolor(BASE_HAIR, (short) (hair >>> 16));
			data.recolor(BASE_HAIR_SHADE, (short) hair);
		}
		if (skin != -1)
		{
			// Faces still on the base skin colour are skin, including any an NPC swaps onto it.
			data.recolor(BASE_SKIN, (short) skin);
		}
	}

	/** The colour the head's skin is in. */
	int skinColour(Look look)
	{
		if (look.getSkin() != -1)
		{
			return look.getSkin();
		}
		NPCComposition npc = client.getNpcDefinition(look.getHead().getNpcId());
		return npc == null ? BASE_SKIN : npcSkin(npc.getColorToReplace(), npc.getColorToReplaceWith());
	}

	/** The colour an NPC gives the base skin colour, or the base colour if it keeps it. */
	private static int npcSkin(short[] find, short[] replace)
	{
		if (find != null && replace != null)
		{
			for (int i = 0; i < find.length && i < replace.length; i++)
			{
				if (find[i] == BASE_SKIN)
				{
					return replace[i] & 0xFFFF;
				}
			}
		}
		return BASE_SKIN;
	}

	/** Which faces of a model piece are in the given colours. */
	private static boolean[] earringFaces(ModelData piece, short[] wanted)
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

	/**
	 * A copy of the earring's piece, in its NPC's colours or recoloured to the custom colour (each shade
	 * keeping its lightness relative to the others), mirrored across the face if asked.
	 *
	 * @param custom the custom colour, or -1 for the NPC's own
	 */
	private ModelData earringCopy(ModelData source, Earring earring, int custom, boolean mirror)
	{
		ModelData copy = source.shallowCopy().cloneColors().cloneVertices();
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
		if (custom != -1)
		{
			short pick = (short) custom;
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
	 * The faces of any earring built into the head's pieces, found by model, across its merged pieces;
	 * null if it has none.
	 */
	private boolean[] ownEarringFaces(int[] partModels, ModelData[] parts)
	{
		boolean[] hide = null;
		int start = 0;
		for (int i = 0; i < parts.length; i++)
		{
			int count = parts[i].getFaceCount();
			List<Object[]> earrings = new ArrayList<>(Arrays.asList(OTHER_EARRINGS));
			for (Earring earring : Earring.values())
			{
				if (earring != Earring.NONE)
				{
					earrings.add(new Object[]{earring.getNpcId(), earring.getPiece(), earring.getColours()});
				}
			}
			for (Object[] earring : earrings)
			{
				if (pieceModel((int) earring[0], (int) earring[1]) != partModels[i])
				{
					continue;
				}
				if (hide == null || hide.length < start + count)
				{
					hide = hide == null ? new boolean[start + count] : Arrays.copyOf(hide, start + count);
				}
				boolean[] faces = earringFaces(parts[i], (short[]) earring[2]);
				for (int face = 0; face < count; face++)
				{
					hide[start + face] |= faces[face];
				}
			}
			start += count;
		}
		return hide;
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
		NPCComposition npc = client.getNpcDefinition(npcId);
		int[] models = npc == null ? null : npc.getModels();
		return models == null || models.length <= piece ? -1 : models[piece];
	}

	/** One model piece of an NPC, as the NPC wears it, or null if it isn't available. */
	ModelData loadPiece(int npcId, int piece)
	{
		NPCComposition npc = client.getNpcDefinition(npcId);
		int[] models = npc == null ? null : npc.getModels();
		return models == null || models.length <= piece ? null : client.loadModelData(models[piece]);
	}
}

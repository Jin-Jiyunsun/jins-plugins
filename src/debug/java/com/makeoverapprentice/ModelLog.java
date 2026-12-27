package com.makeoverapprentice;

import java.util.Arrays;
import java.util.stream.IntStream;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.kit.KitType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs what the player's own model has on it, each time that changes: while the scene is drawn, and between frames, when
 * other plugins such as RuneProfile take it.
 */
class ModelLog
{
	private static final Logger log = LoggerFactory.getLogger(ModelLog.class);
	private static final int HIDDEN = -2;

	private final Client client;
	private final HeadBuilder headBuilder;
	private String scene = "not drawn yet";
	private String last;

	@Inject
	ModelLog(Client client, HeadBuilder headBuilder)
	{
		this.client = client;
		this.headBuilder = headBuilder;
	}

	/** Runs once the scene is drawn, before anything is put back. */
	void duringScene()
	{
		scene = describe();
	}

	/** Runs right after requests from other plugins. */
	void betweenFrames()
	{
		String now = "drawn: " + scene + " | between frames: " + describe();
		if (!now.equals(last))
		{
			last = now;
			log.debug("[Makeover Apprentice debug] {}, {}", now, places());
		}
	}

	/** Runs when RuneProfile says it has uploaded the model. */
	void uploaded()
	{
		log.debug("[Makeover Apprentice debug] UPLOADED {}, {}", describe(), places());
	}

	/** Where the headgear and the whole model are, from left to right, top to bottom and front to back. */
	private String places()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		Model model = composition == null ? null : player.getModel();
		if (model == null)
		{
			return "nowhere";
		}
		int hat = headBuilder.hatFaces(PlayerBody.headgear(composition), composition.getGender() == 1);
		return "hat at " + box(model, Math.min(hat, model.getFaceCount())) + ", all at " + box(model, model.getFaceCount());
	}

	private static String box(Model model, int faces)
	{
		StringBuilder box = new StringBuilder();
		for (float[] axis : new float[][]{model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()})
		{
			float least = Float.MAX_VALUE;
			float most = -Float.MAX_VALUE;
			for (int[] corner : HeadBuilder.corners(model))
			{
				for (int face = 0; face < faces; face++)
				{
					least = Math.min(least, axis[corner[face]]);
					most = Math.max(most, axis[corner[face]]);
				}
			}
			box.append(faces == 0 ? "-" : Math.round(least) + " to " + Math.round(most)).append("; ");
		}
		return box.toString();
	}

	/** A number for everything other plugins can read from the first faces of a model, but for where its points are. */
	private static String print(Model model, int faces)
	{
		int print = faces;
		for (int[] list : new int[][]{model.getFaceColors1(), model.getFaceColors2(), model.getFaceColors3(),
			model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()})
		{
			print = print * 31 + Arrays.hashCode(Arrays.copyOf(list, faces));
		}
		for (byte[] list : new byte[][]{model.getFaceTransparencies(), model.getFaceRenderPriorities(), model.getTextureFaces()})
		{
			print = print * 31 + (list == null ? 0 : Arrays.hashCode(Arrays.copyOf(list, faces)));
		}
		short[] textures = model.getFaceTextures();
		return Integer.toHexString(print * 31 + (textures == null ? 0 : Arrays.hashCode(Arrays.copyOf(textures, faces))));
	}

	private String describe()
	{
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		Model model = composition == null ? null : player.getModel();
		if (model == null)
		{
			return "no model";
		}
		int[] ids = composition.getEquipmentIds();
		int[] colours = model.getFaceColors3();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		byte[] clear = model.getFaceTransparencies();
		int count = model.getFaceCount();
		int hat = headBuilder.hatFaces(PlayerBody.headgear(composition), composition.getGender() == 1);
		long hidden = IntStream.range(0, count).filter(face -> colours[face] == HIDDEN).count();
		long hatHidden = IntStream.range(0, Math.min(hat, count)).filter(face -> colours[face] == HIDDEN).count();
		long flat = IntStream.range(0, count).filter(face -> a[face] == b[face] && b[face] == c[face]).count();
		long seeThrough = clear == null ? 0 : IntStream.range(0, count).filter(face -> clear[face] == -1).count();
		return "head slot " + ids[KitType.HEAD.getIndex()] + ", hair " + ids[KitType.HAIR.getIndex()] + ", jaw "
			+ ids[KitType.JAW.getIndex()] + ", " + count + " faces, " + hidden + " hidden, hat " + hat + " faces, "
			+ hatHidden + " of the first " + hat + " hidden, " + flat + " flat, " + seeThrough + " see-through, prints hat "
			+ print(model, Math.min(hat, count)) + " all " + print(model, count);
	}
}

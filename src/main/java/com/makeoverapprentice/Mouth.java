package com.makeoverapprentice;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;
import net.runelite.api.gameval.AnimationID;

/**
 * Moves a chathead's mouth as it talks. A chat animation has a second part for that, which the game plays on top of
 * the first in dialogue but the API leaves out, so it's done here: on each step the jaw turns about its hinge. The
 * API doesn't tell which of a model's points are the jaw either, only the model's file does.
 */
final class Mouth
{
	// The game's file index with the models.
	private static final int MODEL_INDEX = 7;

	// How chathead skeletons label the points that turn as the mouth opens, and those they turn about.
	private static final Set<Integer> JAW = Set.of(2, 6, 9, 10);
	private static final int HINGE = 23;

	// How far the mouth is open on each frame, over and over while talking, in 2048ths of a full turn.
	private static final int[] OPEN = {0, 24, 48, 24, 48, 0};
	// Animations come in lengths for one to four lines of text. They talk for whole multiples of these
	// frames, up to a limit, and end silent.
	private static final int TALK_FRAMES = 24;
	private static final int MAX_TALK_FRAMES = 90;

	/** Which part of the skeleton each point of a chathead model goes with, read from the models' files. */
	@RequiredArgsConstructor
	static class Labels
	{
		private final Client client;
		private final Map<Integer, int[]> known = new Recent<>(20);

		void forget()
		{
			known.clear();
		}

		/** Has the game load the files of these models, but for any -1. */
		void load(@Nullable int... models)
		{
			for (int model : models == null ? new int[0] : models)
			{
				if (model != -1)
				{
					of(model);
				}
			}
		}

		/** Null if there are none, or the file can't be read (yet). */
		@Nullable
		private int[] of(int model)
		{
			if (known.containsKey(model))
			{
				return known.get(model);
			}
			IndexDataBase files = client.getIndex(MODEL_INDEX);
			byte[] file = files == null ? null : files.loadData(model, 0);
			int[] labels = file == null ? null : labels(file);
			if (file != null)
			{
				known.put(model, labels);
			}
			return labels;
		}
	}

	private final int[] jaw;
	private final int[] hinge;

	private Mouth(int[] jaw, int[] hinge)
	{
		this.jaw = jaw;
		this.hinge = hinge;
	}

	/**
	 * Finds the mouth in a head merged from the given models, which its faces must start with.
	 *
	 * @param hidden the head's faces that aren't shown, whose corners may be anywhere
	 * @return null if it can't be found, or not yet
	 */
	@Nullable
	static Mouth find(Labels all, int[] models, ModelData[] parts, ModelData head, boolean[] hidden)
	{
		int[] labels = new int[head.getVerticesCount()];
		Arrays.fill(labels, -1);
		int start = 0;
		for (int i = 0; i < parts.length; i++)
		{
			ModelData part = parts[i];
			int[] own = all.of(models[i]);
			// Merging reorders the points and joins those in the same place, but keeps the faces' order.
			for (int face = 0; own != null && own.length == part.getVerticesCount() && face < part.getFaceCount(); face++)
			{
				if (!hidden[start + face])
				{
					label(labels, head.getFaceIndices1()[start + face], own[part.getFaceIndices1()[face]]);
					label(labels, head.getFaceIndices2()[start + face], own[part.getFaceIndices2()[face]]);
					label(labels, head.getFaceIndices3()[start + face], own[part.getFaceIndices3()[face]]);
				}
			}
			start += part.getFaceCount();
		}
		int[] jaw = IntStream.range(0, labels.length).filter(point -> JAW.contains(labels[point])).toArray();
		int[] hinge = IntStream.range(0, labels.length).filter(point -> labels[point] == HINGE).toArray();
		return jaw.length == 0 ? null : new Mouth(jaw, hinge);
	}

	/** Labels a point, unless it has one: joined points keep the first one's. */
	private static void label(int[] labels, int point, int label)
	{
		if (labels[point] == -1)
		{
			labels[point] = label;
		}
	}

	/**
	 * Reads the label of each of a model's points from its file. They're a byte each, behind some lists whose sizes
	 * are at the end of the file.
	 *
	 * @return null if there are none, or the file is laid out in a way chathead models aren't
	 */
	@Nullable
	private static int[] labels(byte[] file)
	{
		int size = file.length;
		if (size < 26 || file[size - 2] != -1 || file[size - 1] != -2 && file[size - 1] != -3)
		{
			return null;
		}
		boolean newer = file[size - 1] == -3;
		int sizes = size - (newer ? 26 : 23);
		int points = (file[sizes] & 0xFF) << 8 | file[sizes + 1] & 0xFF;
		int faces = (file[sizes + 2] & 0xFF) << 8 | file[sizes + 3] & 0xFF;
		if (file[sizes + (newer ? 10 : 9)] != 1)
		{
			return null;
		}
		int start = points + faces;
		if (newer)
		{
			// A byte per texture.
			start += file[sizes + 4] & 0xFF;
		}
		// Lists that aren't in every file: the faces' kinds, priorities and labels.
		start += file[sizes + 5] == 1 ? faces : 0;
		start += file[sizes + 6] == -1 ? faces : 0;
		start += file[sizes + 8] == 1 ? faces : 0;
		int[] labels = new int[points];
		for (int point = 0; point < points; point++)
		{
			labels[point] = file[start + point] & 0xFF;
		}
		return labels;
	}

	/** Opens the mouth of a head that has been put in the given frame of an animation, by moving its points. */
	void pose(Model head, Animation animation, int frame)
	{
		int turn = frame < talkFrames(animation) ? OPEN[frame % OPEN.length] : 0;
		if (turn == 0)
		{
			return;
		}
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		// A head without hinge points, such as Fortunato's, has the jaw turn about the middle of the model.
		float middleY = 0;
		float middleZ = 0;
		for (int point : hinge)
		{
			middleY += y[point] / hinge.length;
			middleZ += z[point] / hinge.length;
		}
		float sin = Perspective.SINE[turn] / 65536f;
		float cos = Perspective.COSINE[turn] / 65536f;
		for (int point : jaw)
		{
			float down = y[point] - middleY;
			float back = z[point] - middleZ;
			y[point] = middleY + down * cos - back * sin;
			z[point] = middleZ + down * sin + back * cos;
		}
	}

	/** For how many frames from its start an animation talks. */
	private static int talkFrames(Animation animation)
	{
		int id = animation.getId();
		boolean talks = id >= AnimationID.CHATQUIZ1 && id < AnimationID.CHATLAUGH1
			|| id > AnimationID.CHATLAUGH4 && id <= AnimationID.CHATANG4;
		return talks ? Math.min(MAX_TALK_FRAMES, animation.getNumFrames() / TALK_FRAMES * TALK_FRAMES) : 0;
	}
}

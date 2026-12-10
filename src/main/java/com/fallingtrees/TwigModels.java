package com.fallingtrees;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.ModelData;

/**
 * Twigs from the ground twig objects' models (FULL_TWIG's one twig and BROKEN_TWIG's two), each given a mirrored
 * underside, recoloured per tree and turned end over end through a full circle for tumbling.
 */
@Singleton
class TwigModels
{
	// The models of ObjectID.FULL_TWIG and ObjectID.BROKEN_TWIG; the API gives no object's models.
	private static final int[] MODEL_IDS = {1625, 1644};
	// Size of each against its ground twig model: the full twig is halved, the broken twig's halves are already small.
	private static final float[] SCALES = {0.5f, 1};
	static final int TUMBLE_FRAMES = 16;
	// Frame 0 and the half-turn frame lie flat.
	static final int FLAT = 0;
	static final int FLAT_FLIPPED = TUMBLE_FRAMES / 2;
	// After the tumble frames: the flat twig smaller and smaller, for shrinking away, then the same lying flipped.
	static final int SHRINK_FROM = TUMBLE_FRAMES;
	static final int SHRINK_FRAMES = 6;
	static final int SHRINK_FLIPPED_FROM = SHRINK_FROM + SHRINK_FRAMES;
	private static final int COLOURS_KEPT = 16;

	private final Client client;
	private List<ModelData> shapes;
	private final Map<Integer, Frames[]> byColour = new LinkedHashMap<Integer, Frames[]>(COLOURS_KEPT, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, Frames[]> eldest)
		{
			return size() > COLOURS_KEPT;
		}
	};

	@Inject
	TwigModels(Client client)
	{
		this.client = client;
	}

	void clear()
	{
		shapes = null;
		byColour.clear();
	}

	/**
	 * Every twig shape in a colour (packed HSL), each as TUMBLE_FRAMES turned models then SHRINK_FRAMES shrinking
	 * ones for each flat side, lit as they're needed. Null if the twig models are missing.
	 */
	Frames[] forColour(int colour)
	{
		Frames[] known = byColour.get(colour);
		if (known != null)
		{
			return known;
		}
		if (shapes == null)
		{
			buildShapes();
		}
		if (shapes.isEmpty())
		{
			return null;
		}
		Frames[] sets = new Frames[shapes.size()];
		for (int s = 0; s < sets.length; s++)
		{
			ModelData coloured = recolour(shapes.get(s), colour);
			sets[s] = new Frames(TUMBLE_FRAMES + 2 * SHRINK_FRAMES, k ->
			{
				if (k < TUMBLE_FRAMES)
				{
					return turned(coloured, Math.PI * 2 * k / TUMBLE_FRAMES).light();
				}
				boolean flipped = k >= SHRINK_FLIPPED_FROM;
				int step = k - (flipped ? SHRINK_FLIPPED_FROM : SHRINK_FROM);
				ModelData lying = flipped ? turned(coloured, Math.PI) : coloured;
				return scaled(lying, 1 - (step + 1f) / (SHRINK_FRAMES + 1)).light();
			});
		}
		byColour.put(colour, sets);
		return sets;
	}

	private void buildShapes()
	{
		shapes = new ArrayList<>();
		for (int m = 0; m < MODEL_IDS.length; m++)
		{
			ModelData source = client.loadModelData(MODEL_IDS[m]);
			if (source == null)
			{
				continue;
			}
			int[] root = LeafModels.pieces(source);
			for (int piece : LeafModels.distinctPieces(source, root))
			{
				shapes.add(scaled(centred(withUnderside(LeafModels.onePiece(source, root, piece))), SCALES[m]));
			}
		}
	}

	/**
	 * A copy moved so its middle sits at the origin, for turning about it.
	 */
	private static ModelData centred(ModelData shape)
	{
		ModelData model = shape.shallowCopy().cloneVertices();
		float[][] axes = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		for (float[] axis : axes)
		{
			float min = Float.MAX_VALUE;
			float max = -Float.MAX_VALUE;
			for (int v = 0; v < model.getVerticesCount(); v++)
			{
				min = Math.min(min, axis[v]);
				max = Math.max(max, axis[v]);
			}
			float middle = (min + max) / 2;
			for (int v = 0; v < model.getVerticesCount(); v++)
			{
				axis[v] -= middle;
			}
		}
		return model;
	}

	/**
	 * The model merged with a copy mirrored across its underside. The ground twigs are only a top surface, so this
	 * makes them solid for tumbling.
	 */
	private ModelData withUnderside(ModelData model)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		// Which way the faces look, up or down (up is negative y); the underside is the other side.
		double facing = 0;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			facing += (z[b[f]] - z[a[f]]) * (x[c[f]] - x[a[f]]) - (x[b[f]] - x[a[f]]) * (z[c[f]] - z[a[f]]);
		}
		float under = facing < 0 ? -Float.MAX_VALUE : Float.MAX_VALUE;
		for (int v = 0; v < model.getVerticesCount(); v++)
		{
			under = facing < 0 ? Math.max(under, y[v]) : Math.min(under, y[v]);
		}
		ModelData mirrored = model.shallowCopy().cloneVertices();
		float[] mirroredY = mirrored.getVerticesY();
		for (int v = 0; v < mirrored.getVerticesCount(); v++)
		{
			mirroredY[v] = 2 * under - mirroredY[v];
		}
		int faces = model.getFaceCount();
		ModelData both = client.mergeModels(model, mirrored);
		// Mirroring turns the copy's faces inside out; swapping two corners turns them back.
		int[] bothB = both.getFaceIndices2();
		int[] bothC = both.getFaceIndices3();
		for (int f = faces; f < both.getFaceCount(); f++)
		{
			int swap = bothB[f];
			bothB[f] = bothC[f];
			bothC[f] = swap;
		}
		return both;
	}

	/**
	 * A copy in one colour; the twig models are a single colour.
	 */
	private static ModelData recolour(ModelData shape, int colour)
	{
		ModelData model = shape.shallowCopy().cloneColors();
		short[] colours = model.getFaceColors();
		for (int f = 0; f < colours.length; f++)
		{
			colours[f] = (short) colour;
		}
		return model;
	}

	private static ModelData scaled(ModelData shape, float scale)
	{
		ModelData model = shape.shallowCopy().cloneVertices();
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		for (int v = 0; v < model.getVerticesCount(); v++)
		{
			x[v] *= scale;
			y[v] *= scale;
			z[v] *= scale;
		}
		return model;
	}

	/**
	 * A copy turned about its east-west line.
	 */
	private static ModelData turned(ModelData shape, double angle)
	{
		ModelData model = shape.shallowCopy().cloneVertices();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		for (int v = 0; v < model.getVerticesCount(); v++)
		{
			float oldY = y[v];
			y[v] = (float) (oldY * cos - z[v] * sin);
			z[v] = (float) (oldY * sin + z[v] * cos);
		}
		return model;
	}
}

package com.fallingtrees;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.gameval.ItemID;

/**
 * Single leaves cut from the Smooth leaf item's model (six small leaves), with a back side added, recoloured per
 * tree and tipped at a range of angles for fluttering.
 */
@Singleton
class LeafModels
{
	static final int PITCH_FRAMES = 9;
	// The middle frame lies flat.
	static final int FLAT = PITCH_FRAMES / 2;
	// After the pitch frames: the flat leaf smaller and smaller, for shrinking away.
	static final int SHRINK_FROM = PITCH_FRAMES;
	static final int SHRINK_FRAMES = 6;
	private static final double PITCH_MOST = Math.toRadians(70);
	private static final int COLOURS_KEPT = 16;
	// Size of the leaves knocked loose by an axe hit, against those a felled tree throws.
	private static final float CHOP_SCALE = 0.7f;

	private final Client client;
	private List<ModelData> shapes;
	private int shadeMiddle;
	private final Map<Integer, Model[][]> byColour = new LinkedHashMap<Integer, Model[][]>(COLOURS_KEPT, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, Model[][]> eldest)
		{
			return size() > COLOURS_KEPT;
		}
	};

	@Inject
	LeafModels(Client client)
	{
		this.client = client;
	}

	void clear()
	{
		shapes = null;
		byColour.clear();
	}

	/**
	 * Every leaf shape in a colour (packed HSL), each as PITCH_FRAMES pitched models then SHRINK_FRAMES shrinking
	 * ones; smaller for leaves knocked loose by an axe. Null if the leaf model is missing.
	 */
	Model[][] forColour(int colour, boolean chop)
	{
		// Colours are 16 bits, so the size goes above them in the key.
		int key = colour | (chop ? 1 << 16 : 0);
		Model[][] known = byColour.get(key);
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
		Model[][] models = new Model[shapes.size()][];
		for (int s = 0; s < models.length; s++)
		{
			ModelData coloured = recolour(shapes.get(s), colour);
			if (chop)
			{
				coloured = scaled(coloured, CHOP_SCALE);
			}
			models[s] = new Model[PITCH_FRAMES + SHRINK_FRAMES];
			for (int k = 0; k < PITCH_FRAMES; k++)
			{
				double angle = -PITCH_MOST + 2 * PITCH_MOST * k / (PITCH_FRAMES - 1);
				models[s][k] = pitch(coloured, angle).light();
			}
			for (int k = 0; k < SHRINK_FRAMES; k++)
			{
				models[s][SHRINK_FROM + k] = scaled(coloured, 1 - (k + 1f) / (SHRINK_FRAMES + 1)).light();
			}
		}
		byColour.put(key, models);
		return models;
	}

	private void buildShapes()
	{
		shapes = new ArrayList<>();
		ModelData source = client.loadModelData(client.getItemDefinition(ItemID.AFL_LEAF1).getInventoryModel());
		if (source == null)
		{
			return;
		}
		short[] colours = source.getFaceColors();
		int shades = 0;
		for (short colour : colours)
		{
			shades += colour & 127;
		}
		shadeMiddle = shades / Math.max(1, colours.length);
		int[] root = pieces(source);
		for (int piece : distinctPieces(source, root))
		{
			shapes.add(bothSides(onePiece(source, root, piece)));
		}
	}

	/**
	 * Each vertex's piece (faces joined by shared corners), as the root vertex of the piece.
	 */
	private static int[] pieces(ModelData model)
	{
		int[] root = new int[model.getVerticesCount()];
		for (int v = 0; v < root.length; v++)
		{
			root[v] = v;
		}
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			root[find(root, b[f])] = find(root, a[f]);
			root[find(root, c[f])] = find(root, a[f]);
		}
		for (int v = 0; v < root.length; v++)
		{
			root[v] = find(root, v);
		}
		return root;
	}

	private static int find(int[] root, int v)
	{
		while (root[v] != v)
		{
			root[v] = root[root[v]];
			v = root[v];
		}
		return v;
	}

	/**
	 * The pieces that have faces, in face order.
	 */
	private static List<Integer> distinctPieces(ModelData model, int[] root)
	{
		List<Integer> found = new ArrayList<>();
		int[] a = model.getFaceIndices1();
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			int piece = root[a[f]];
			if (!found.contains(piece))
			{
				found.add(piece);
			}
		}
		return found;
	}

	/**
	 * A copy keeping one piece, moved to the middle; the other pieces' corners are pulled onto its middle so their
	 * faces vanish.
	 */
	private static ModelData onePiece(ModelData source, int[] root, int piece)
	{
		ModelData model = source.shallowCopy().cloneVertices();
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		float midX = 0;
		float midY = 0;
		float midZ = 0;
		int kept = 0;
		for (int v = 0; v < root.length; v++)
		{
			if (root[v] == piece)
			{
				midX += x[v];
				midY += y[v];
				midZ += z[v];
				kept++;
			}
		}
		midX /= kept;
		midY /= kept;
		midZ /= kept;
		for (int v = 0; v < root.length; v++)
		{
			boolean keep = root[v] == piece;
			x[v] = keep ? x[v] - midX : 0;
			y[v] = keep ? y[v] - midY : 0;
			z[v] = keep ? z[v] - midZ : 0;
		}
		return model;
	}

	/**
	 * The model merged with a copy of itself turned inside out, so it shows from both sides.
	 */
	private ModelData bothSides(ModelData model)
	{
		int faces = model.getFaceCount();
		ModelData both = client.mergeModels(model, model);
		int[] b = both.getFaceIndices2();
		int[] c = both.getFaceIndices3();
		for (int f = faces; f < both.getFaceCount(); f++)
		{
			int swap = b[f];
			b[f] = c[f];
			c[f] = swap;
		}
		return both;
	}

	/**
	 * A copy in a colour's hue and saturation, each face keeping its own shade relative to the rest.
	 */
	private ModelData recolour(ModelData shape, int colour)
	{
		ModelData model = shape.shallowCopy().cloneColors();
		short[] colours = model.getFaceColors();
		int shade = colour & 127;
		for (int f = 0; f < colours.length; f++)
		{
			int own = shade + (colours[f] & 127) - shadeMiddle;
			colours[f] = (short) (colour & ~127 | Math.max(2, Math.min(126, own)));
		}
		return model;
	}

	/**
	 * A copy scaled about its middle.
	 */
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
	 * A copy tipped about its east-west line.
	 */
	private static ModelData pitch(ModelData shape, double angle)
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

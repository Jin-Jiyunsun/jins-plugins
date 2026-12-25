package com.makeoverapprentice;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.runelite.api.Client;
import net.runelite.api.PlayerComposition;

/**
 * Finds which models the player's own hairstyle, beard and headgear have, in dialogue and in the world.
 * The API only has those of NPCs, so they're read from the game's settings files. Those are lists of numbered properties, each with a value whose size
 * goes by the number, and end with a zero.
 */
final class OwnChathead
{
	// Where the game keeps the settings of hairstyles and beards, and those of items.
	private static final int KITS = 3;
	private static final int ITEMS = 10;

	private final Client client;
	// What's been read so far: null for a file that doesn't tell.
	private final Map<Integer, int[]> known = new Recent<>(20);
	private final Map<Integer, ItemModels> knownItems = new Recent<>(100);

	OwnChathead(Client client)
	{
		this.client = client;
	}

	/**
	 * The models of something the player has on, by its equipment id.
	 *
	 * @return none if it doesn't show in dialogue; null if that can't be told
	 */
	@Nullable
	int[] models(int equipmentId, boolean bodyB)
	{
		if (equipmentId < PlayerComposition.KIT_OFFSET)
		{
			return new int[0];
		}
		if (equipmentId >= PlayerComposition.ITEM_OFFSET)
		{
			ItemModels item = itemModels(equipmentId, bodyB);
			return item == null ? null : item.getChathead();
		}
		return kitModels(equipmentId, false);
	}

	/** The models of a worn item, by its equipment id, or null if they can't be told. */
	@Nullable
	ItemModels itemModels(int equipmentId, boolean bodyB)
	{
		int key = equipmentId * 2 + (bodyB ? 1 : 0);
		if (knownItems.containsKey(key))
		{
			return knownItems.get(key);
		}
		byte[] file = client.getIndexConfig().loadData(ITEMS, equipmentId - PlayerComposition.ITEM_OFFSET);
		if (file == null)
		{
			return null;
		}
		ItemModels models = null;
		try
		{
			models = itemModels(ByteBuffer.wrap(file), bodyB);
		}
		catch (BufferUnderflowException e)
		{
			// Laid out in another way than expected.
		}
		knownItems.put(key, models);
		return models;
	}

	/**
	 * The models a hairstyle or beard has in the world, by its equipment id; the same as for dialogue otherwise. Of a team
	 * icon, which goes in the beard's place, only the beard that comes with it.
	 */
	@Nullable
	int[] worldModels(int equipmentId, boolean bodyB)
	{
		if (equipmentId >= PlayerComposition.ITEM_OFFSET)
		{
			ItemModels item = itemModels(equipmentId, bodyB);
			return item == null ? null : IntStream.of(item.getWorld()).limit(1).toArray();
		}
		return equipmentId < PlayerComposition.KIT_OFFSET ? new int[0] : kitModels(equipmentId, true);
	}

	@Nullable
	private int[] kitModels(int equipmentId, boolean world)
	{
		int key = equipmentId * 2 + (world ? 1 : 0);
		if (known.containsKey(key))
		{
			return known.get(key);
		}
		byte[] file = client.getIndexConfig().loadData(KITS, equipmentId - PlayerComposition.KIT_OFFSET);
		if (file == null)
		{
			return null;
		}
		int[] models = null;
		try
		{
			models = kitModels(ByteBuffer.wrap(file), world);
		}
		catch (BufferUnderflowException e)
		{
			// Laid out in another way than expected.
		}
		known.put(key, models);
		return models;
	}

	/** @param world whether to give the models for the world rather than those for dialogue */
	@Nullable
	private static int[] kitModels(ByteBuffer file, boolean world)
	{
		int[] models = new int[10];
		int[] worldModels = new int[0];
		while (true)
		{
			int property = file.get() & 0xFF;
			if (property == 0)
			{
				return world ? worldModels : IntStream.of(models).filter(model -> model > 0).toArray();
			}
			else if (property == 1)
			{
				skip(file, 1);
			}
			else if (property == 2 || property == 5)
			{
				worldModels = new int[file.get() & 0xFF];
				for (int i = 0; i < worldModels.length; i++)
				{
					worldModels[i] = property == 2 ? file.getShort() & 0xFFFF : file.getInt();
				}
			}
			else if (property >= 60 && property < 70)
			{
				models[property - 60] = file.getShort() & 0xFFFF;
			}
			else if (property >= 70 && property < 80)
			{
				models[property - 70] = file.getInt();
			}
			else if (property != 3)
			{
				// Also other colours or textures, which no hairstyle or beard has.
				return null;
			}
		}
	}

	@Nullable
	private static ItemModels itemModels(ByteBuffer file, boolean bodyB)
	{
		int[] chathead = new int[2];
		int[] world = new int[3];
		int worldDown = 0;
		while (true)
		{
			int property = file.get() & 0xFF;
			if (property == 0)
			{
				return new ItemModels(IntStream.of(chathead).filter(model -> model > 0).toArray(),
					IntStream.of(world).filter(model -> model > 0).toArray(), worldDown);
			}
			else if (property >= 45 && property <= 50)
			{
				// Three for body type A, then three for B. The first comes with how far down they go.
				int which = (property - 45) % 3;
				int model = file.getInt();
				int down = which == 0 ? file.get() & 0xFF : worldDown;
				if (property > 47 == bodyB)
				{
					world[which] = model;
					worldDown = down;
				}
			}
			else if (property >= 51 && property <= 54)
			{
				// Two for body type A, then two for B.
				int model = file.getInt();
				if (property > 52 == bodyB)
				{
					chathead[(property - 51) % 2] = model;
				}
			}
			else if (!skipItemProperty(file, property))
			{
				return null;
			}
		}
	}

	/** Moves past an item's property. Returns false for an unknown one, as the next can't be found then. */
	private static boolean skipItemProperty(ByteBuffer file, int property)
	{
		switch (property)
		{
			case 11: case 15: case 16: case 65: case 160: case 251:
				break;
			case 13: case 14: case 27: case 42: case 113: case 114: case 115:
				skip(file, 1);
				break;
			case 1: case 4: case 5: case 6: case 7: case 8: case 24: case 26: case 75: case 78: case 79: case 94: case 95:
			case 97: case 98: case 99: case 110: case 111: case 112: case 139: case 140: case 148: case 149:
				skip(file, 2);
				break;
			case 23: case 25:
				skip(file, 3);
				break;
			case 12: case 44:
			case 100: case 101: case 102: case 103: case 104: case 105: case 106: case 107: case 108: case 109:
				skip(file, 4);
				break;
			case 2: case 3: case 9:
			case 30: case 31: case 32: case 33: case 34: case 35: case 36: case 37: case 38: case 39:
				skipText(file);
				break;
			case 40: case 41:
				// Colours or textures, in pairs.
				skip(file, 4 * (file.get() & 0xFF));
				break;
			case 43:
				// An option's own options: numbered texts up to a zero.
				skip(file, 1);
				while (file.get() != 0)
				{
					skipText(file);
				}
				break;
			case 161:
				skip(file, 2 * (file.getShort() & 0xFFFF));
				break;
			case 200:
				skip(file, 2);
				skipText(file);
				break;
			case 201:
				skip(file, 13);
				skipText(file);
				break;
			case 202:
				skip(file, 15);
				skipText(file);
				break;
			case 249:
				for (int left = file.get() & 0xFF; left > 0; left--)
				{
					int kind = file.get();
					skip(file, 3);
					if (kind == 1)
					{
						skipText(file);
					}
					else
					{
						skip(file, kind == 2 ? 8 : 4);
					}
				}
				break;
			default:
				return false;
		}
		return true;
	}

	private static void skip(ByteBuffer file, int bytes)
	{
		if (bytes > file.remaining())
		{
			throw new BufferUnderflowException();
		}
		file.position(file.position() + bytes);
	}

	private static void skipText(ByteBuffer file)
	{
		while (file.get() != 0)
		{
			// Texts end with a zero.
		}
	}
}

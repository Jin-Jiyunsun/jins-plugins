package com.makeoverapprentice;

import java.util.List;
import java.util.regex.Pattern;
import lombok.Value;
import net.runelite.api.EquipmentInventorySlot;

/** An item that can be worn. Versions that only differ in charges and the like have the same name and count as one. */
@Value
class GearItem
{
	// Charges, and imbued, locked, poisoned and worn-down versions.
	private static final Pattern VERSION = Pattern.compile("( ?\\((\\d+|i\\d*|ri|r|l|p\\+*|uncharged|inactive|broken)\\)| (0|25|50|75|100))+$", Pattern.CASE_INSENSITIVE);

	int id;
	String name;
	EquipmentInventorySlot slot;

	static GearItem of(int id, String name, EquipmentInventorySlot slot)
	{
		return new GearItem(id, VERSION.matcher(name).replaceFirst(""), slot);
	}

	/** What's the same for all that count as one. */
	List<Object> key()
	{
		return List.of(slot, name);
	}
}

package com.makeoverapprentice;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.PlayerComposition;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.game.ItemManager;

/** The gear the player shows, also if a transmog plugin put it there, and the saved look that's set for it, or that's locked. */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class GearLooks
{
	private final Client client;
	private final ItemManager itemManager;
	private final SavedLooks savedLooks;

	private volatile boolean looksChanged = true;
	private volatile boolean wornChanged = true;
	private boolean bodyB;
	// The parts of the player's look when it was last read. Transmog plugins change them in place.
	private int[] parts = {};
	// Its own copies of the looks, as the others belong to the Swing thread.
	private List<SavedLook> looks = Collections.emptyList();

	/** By slot. For any thread. */
	@Getter
	private volatile Map<EquipmentInventorySlot, GearItem> worn = Collections.emptyMap();
	/** The look to show, or null for the one in the settings. For any thread. */
	@Getter
	@Nullable
	private volatile SavedLook look;
	/** Its colours, or null. */
	@Getter
	@Nullable
	private ColourSettings colours;
	/** Changes with the two above. For any thread. */
	@Getter
	private volatile int version;

	/** To run when the saved looks have changed. */
	void changeLooks()
	{
		looksChanged = true;
	}

	/** To run when the player may wear something else. */
	void changeWorn()
	{
		wornChanged = true;
	}

	/** Runs before each frame, on the client thread. */
	void update(PlayerComposition composition)
	{
		boolean bodyB = composition.getGender() == 1;
		int[] parts = composition.getEquipmentIds();
		if (!Arrays.equals(parts, this.parts))
		{
			this.parts = parts.clone();
			wornChanged = true;
		}
		if (!looksChanged && !wornChanged && bodyB == this.bodyB)
		{
			return;
		}
		this.bodyB = bodyB;
		if (looksChanged)
		{
			looksChanged = false;
			looks = savedLooks.read();
		}
		if (wornChanged)
		{
			wornChanged = false;
			worn = readWorn();
		}
		SavedLook best = null;
		int most = 0;
		for (SavedLook each : looks)
		{
			int fit = each.bodyB() == bodyB && !each.off() ? each.locked() ? Integer.MAX_VALUE : each.fit(worn) : 0;
			// The first one of those that fit as well.
			if (fit > most)
			{
				most = fit;
				best = each;
			}
		}
		if (best == null && look != null)
		{
			savedLooks.leaveGearLook(looks, bodyB);
		}
		colours = best == null ? null : ColourSettings.of(best);
		look = best;
		version++;
	}

	private Map<EquipmentInventorySlot, GearItem> readWorn()
	{
		Map<EquipmentInventorySlot, GearItem> items = new EnumMap<>(EquipmentInventorySlot.class);
		ItemContainer container = client.getItemContainer(InventoryID.WORN);
		for (EquipmentInventorySlot slot : GearPage.SLOTS)
		{
			int index = slot.getSlotIdx();
			// What shows comes first. Rings and ammunition never do.
			GearItem shown = index < parts.length ? read(parts[index] - PlayerComposition.ITEM_OFFSET, slot) : null;
			Item item = shown != null || container == null ? null : container.getItem(index);
			GearItem wears = item == null ? shown : read(item.getId(), slot);
			if (wears != null)
			{
				items.put(slot, wears);
			}
		}
		return Collections.unmodifiableMap(items);
	}

	/** An item, or null if there's none or it has no name. */
	@Nullable
	private GearItem read(int id, EquipmentInventorySlot slot)
	{
		String name = id > 0 ? itemManager.getItemComposition(id).getMembersName() : null;
		return name == null || name.equals("null") ? null : GearItem.of(id, name, slot);
	}
}

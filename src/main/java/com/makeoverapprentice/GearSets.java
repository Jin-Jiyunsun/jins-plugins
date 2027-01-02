package com.makeoverapprentice;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;

/** The sets that the player made in the Weapon/Gear/Anim Replacer plugin, read from its settings. */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class GearSets
{
	private static final String GROUP = "WeaponAnimationReplacer";
	private static final String KEY = "transmogSets";

	private final ConfigManager configManager;
	private final Gson gson;
	private final ClientThread clientThread;
	private final GearItems items;

	/** Those that show any items. */
	List<GearSet> get()
	{
		String text = configManager.getConfiguration(GROUP, KEY);
		// It's saved with a word in front.
		int start = text == null ? -1 : text.indexOf('[');
		if (start == -1)
		{
			return Collections.emptyList();
		}
		try
		{
			GearSet[] sets = gson.fromJson(text.substring(start), GearSet[].class);
			return Stream.of(sets).filter(set -> set != null && set.swaps().anyMatch(Swap::hasItems)).collect(Collectors.toList());
		}
		catch (JsonParseException e)
		{
			log.debug("The gear sets can't be read", e);
			return Collections.emptyList();
		}
	}

	/** Looks up the items that a set shows, and gives them on the Swing thread. */
	void read(GearSet set, Consumer<List<GearItem>> then)
	{
		clientThread.invoke(() ->
		{
			List<GearItem> found = new ArrayList<>();
			set.swaps().filter(Swap::hasItems).forEach(swap -> swap.items()
				.map(id -> items.read(id, swap.slotOverrides == null ? null : swap.slotOverrides.get(id)))
				.filter(Objects::nonNull).forEach(found::add));
			SwingUtilities.invokeLater(() -> then.accept(found));
		});
	}

	/** One set, with its fields as that plugin saves them. */
	static class GearSet
	{
		private String name;
		private List<Swap> swaps;

		private Stream<Swap> swaps()
		{
			return swaps == null ? Stream.empty() : swaps.stream().filter(Objects::nonNull);
		}

		/** Whether some of it only shows with certain items worn. */
		boolean isPartial()
		{
			return swaps().anyMatch(swap -> swap.hasItems() && swap.itemRestrictions != null && !swap.itemRestrictions.isEmpty());
		}

		@Override
		public String toString()
		{
			return name == null || name.trim().isEmpty() ? "Unnamed set" : name;
		}
	}

	private static class Swap
	{
		private List<Integer> itemRestrictions;
		private List<Integer> modelSwaps;
		private Map<Integer, Integer> slotOverrides;

		/** Hidden slots are in there too, below 0. */
		private Stream<Integer> items()
		{
			return modelSwaps == null ? Stream.empty() : modelSwaps.stream().filter(id -> id != null && id > 0);
		}

		private boolean hasItems()
		{
			return items().findAny().isPresent();
		}
	}
}

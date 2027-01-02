package com.makeoverapprentice;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;

/** The player's saved looks, kept as one setting. All on the Swing thread. */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class SavedLooks
{
	/** How many can be saved for each body type. RuneLite only syncs settings of up to 262,144 characters. */
	static final int MOST = 50;

	static final String KEY = "looks";
	// Set from when the main look is saved until the player is in game to hear about it.
	private static final String TELL = "tellMainLook";
	/** How much gear each can have, so the setting stays small enough. */
	static final int MOST_GEAR = 50;
	private static final String NAME = "Look ";
	private static final String UNSAVED_NAME = "Unsaved look";
	static final int LONGEST_NAME = 30;
	// What copied looks start with, so nothing else is taken for one.
	private static final String SHARED = "Makeover Apprentice: ";
	// The last look of each body type that another replaced before it was saved.
	private static final String UNSAVED = "unsavedLooks";

	private final MakeoverApprenticeConfig config;
	private final ColourSettings colours;
	private final ConfigManager configManager;
	private final Gson gson;
	private final ClientThread clientThread;

	// The setting as it was last read or saved, and the looks in it.
	private String saved;
	private List<SavedLook> looks;
	// Goes up with every change to them.
	private int version;
	// The one that was last asked for, with its picture.
	private SavedLook unsaved;
	// The last one that was put on or saved, as others can look the same.
	private SavedLook picked;

	/** Saves what's in the settings as the main look the first time, so it stays when they change. */
	void keepMain()
	{
		if (read().stream().filter(SavedLook::main).count() < 2)
		{
			boolean plain = worn(false).isPlain() && worn(true).isPlain();
			change(list -> { });
			if (!plain)
			{
				configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, TELL, true);
			}
		}
	}

	/** Whether the player still has to hear that their look was saved, which is only asked once. */
	boolean shouldTell()
	{
		boolean tell = configManager.getConfiguration(MakeoverApprenticeConfig.GROUP, TELL) != null;
		if (tell)
		{
			configManager.unsetConfiguration(MakeoverApprenticeConfig.GROUP, TELL);
		}
		return tell;
	}

	/** What the player goes back to without another look. */
	SavedLook getMain(boolean bodyB)
	{
		return all().stream().filter(look -> look.main() && look.bodyB() == bodyB).findFirst().orElseThrow(IllegalStateException::new);
	}

	/** The others for a body type, in the order they were saved. */
	List<SavedLook> get(boolean bodyB)
	{
		return all().stream().filter(look -> !look.main() && look.bodyB() == bodyB).collect(Collectors.toList());
	}

	private List<SavedLook> all()
	{
		String now = configManager.getConfiguration(MakeoverApprenticeConfig.GROUP, KEY);
		if (looks == null || !Objects.equals(now, saved))
		{
			saved = now;
			looks = new ArrayList<>(read(now));
			for (boolean bodyB : new boolean[]{false, true})
			{
				if (looks.stream().noneMatch(look -> look.main() && look.bodyB() == bodyB))
				{
					looks.add(worn(bodyB).toMain());
				}
			}
			version++;
		}
		return looks;
	}

	private List<SavedLook> read(@Nullable String text)
	{
		try
		{
			SavedLook[] read = text == null ? null : gson.fromJson(text, SavedLook[].class);
			return read == null ? Collections.emptyList()
				: Arrays.stream(read).filter(Objects::nonNull).map(SavedLook::repaired).collect(Collectors.toList());
		}
		catch (JsonParseException e)
		{
			log.warn("The saved looks can't be read", e);
			return Collections.emptyList();
		}
	}

	/** The looks as they're saved, in copies of their own. For any thread. */
	List<SavedLook> read()
	{
		return read(configManager.getConfiguration(MakeoverApprenticeConfig.GROUP, KEY));
	}

	/** Leaves out the defaults, as reading fills those in. */
	private String write(List<SavedLook> list)
	{
		JsonObject defaults = gson.toJsonTree(SavedLook.defaults()).getAsJsonObject();
		JsonArray written = new JsonArray();
		for (SavedLook look : list)
		{
			JsonObject each = gson.toJsonTree(look).getAsJsonObject();
			leaveOut(each, defaults);
			written.add(each);
		}
		return gson.toJson(written);
	}

	private static void leaveOut(JsonObject from, JsonObject defaults)
	{
		from.entrySet().removeIf(entry ->
		{
			JsonElement value = entry.getValue();
			JsonElement usual = defaults.get(entry.getKey());
			if (!value.isJsonObject() || usual == null)
			{
				return value.equals(usual);
			}
			leaveOut(value.getAsJsonObject(), usual.getAsJsonObject());
			return value.getAsJsonObject().size() == 0;
		});
	}

	/** Changes the list and saves it. */
	private void change(Consumer<List<SavedLook>> how)
	{
		List<SavedLook> kept = readUnsaved();
		// The one in the settings has replaced it.
		boolean older = kept.removeIf(look -> !isSaved(worn(look.bodyB())));
		List<SavedLook> changed = new ArrayList<>(all());
		how.accept(changed);
		looks = changed;
		version++;
		saved = write(changed);
		configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, KEY, saved);
		if (kept.removeIf(this::isSaved) || older)
		{
			writeUnsaved(kept);
		}
	}

	private List<SavedLook> readUnsaved()
	{
		return new ArrayList<>(read(configManager.getConfiguration(MakeoverApprenticeConfig.GROUP, UNSAVED)));
	}

	private void writeUnsaved(List<SavedLook> list)
	{
		configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, UNSAVED, write(list));
	}

	private boolean isSaved(SavedLook look)
	{
		return all().contains(look);
	}

	/** The look in the settings if it isn't saved, or else the last one that wasn't. Null if there's none. */
	@Nullable
	SavedLook getUnsaved(boolean bodyB)
	{
		SavedLook worn = worn(bodyB);
		SavedLook now = !isSaved(worn) ? worn
			: readUnsaved().stream().filter(look -> look.bodyB() == bodyB && !isSaved(look)).findFirst().orElse(null);
		if (now == null)
		{
			unsaved = null;
		}
		else if (!now.equals(unsaved))
		{
			now.name(UNSAVED_NAME);
			// Until the new picture is drawn.
			now.picture(unsaved == null || unsaved.bodyB() != bodyB ? null : unsaved.picture());
			unsaved = now;
		}
		return unsaved;
	}

	/** A number that's different once the looks have changed. */
	int getVersion()
	{
		all();
		return version;
	}

	/** Frees the memory for their pictures. */
	void forgetPictures()
	{
		all().forEach(look -> look.picture(null));
		unsaved = null;
	}

	/** The look in the settings. */
	SavedLook worn(boolean bodyB)
	{
		return SavedLook.of(config, colours, bodyB);
	}

	/** The saved look that's the one in the settings, or null. */
	@Nullable
	SavedLook getPicked(boolean bodyB)
	{
		SavedLook worn = worn(bodyB);
		return Stream.concat(Stream.of(getMain(bodyB)), get(bodyB).stream()).filter(look -> !look.off() && look.equals(worn))
			.reduce((first, next) -> next == picked ? next : first).orElse(null);
	}

	boolean isFull(boolean bodyB)
	{
		return get(bodyB).size() >= MOST;
	}

	void add(SavedLook look)
	{
		if (isFull(look.bodyB()))
		{
			return;
		}
		picked = look;
		change(list ->
		{
			number(look, list);
			list.add(look);
		});
	}

	private static void number(SavedLook look, List<SavedLook> others)
	{
		List<String> names = others.stream().map(SavedLook::name).collect(Collectors.toList());
		int number = 1;
		while (names.contains(NAME + number))
		{
			number++;
		}
		look.name(NAME + number);
	}

	/** A look as text, without its gear as others wear something else. */
	String copy(SavedLook look)
	{
		SavedLook copy = read(write(List.of(look))).get(0).toShared(false);
		copy.name(copy.name().equals(UNSAVED_NAME) ? "" : copy.name());
		return SHARED + write(List.of(copy));
	}

	/** All looks of both body types as text, with their gear. */
	String copyAll()
	{
		return SHARED + write(read(write(all())).stream().filter(look -> !look.main() || !look.isPlain())
			.map(look -> look.toShared(true)).collect(Collectors.toList()));
	}

	/**
	 * Adds the looks in a text before the others, but not those that are there already.
	 *
	 * @return what to tell the player, or null if they can all be seen
	 */
	@Nullable
	String paste(String text, boolean bodyB)
	{
		String trimmed = text.trim();
		List<SavedLook> pasted = trimmed.startsWith(SHARED) ? read(trimmed.substring(SHARED.length())) : Collections.emptyList();
		if (pasted.isEmpty())
		{
			return "There's no look on your clipboard. Right-click a look and copy it first.";
		}
		List<SavedLook> changed = new ArrayList<>(all());
		int added = 0;
		int there = 0;
		String same = "";
		int full = 0;
		int others = 0;
		for (SavedLook look : pasted)
		{
			look.toShared(look.gearCount() <= MOST_GEAR);
			String name = look.name().replaceAll("\\p{Cntrl}", "").trim();
			look.name(name.substring(0, Math.min(LONGEST_NAME, name.length())));
			SavedLook known = changed.stream().filter(look::isSame).findFirst().orElse(null);
			if (known != null)
			{
				same = known.name();
				there++;
			}
			else if (changed.stream().filter(each -> !each.main() && each.bodyB() == look.bodyB()).count() >= MOST)
			{
				full++;
			}
			else
			{
				if (look.name().isEmpty())
				{
					number(look, changed);
				}
				changed.add(added++, look);
				others += look.bodyB() == bodyB ? 0 : 1;
			}
		}
		if (added > 0)
		{
			change(list ->
			{
				list.clear();
				list.addAll(changed);
			});
		}
		List<String> told = new ArrayList<>();
		if (others > 0)
		{
			told.add("Added " + howMany(others, pasted) + " to your looks for body type " + (bodyB ? "A." : "B."));
		}
		if (there > 0)
		{
			told.add("You already have " + howMany(there, pasted) + (pasted.size() == 1 ? ": " + same : "."));
		}
		if (full > 0)
		{
			told.add("There's no room for " + howMany(full, pasted) + ". You can save up to " + MOST + " for each body type.");
		}
		return told.isEmpty() ? null : String.join("\n", told);
	}

	private static String howMany(int count, List<SavedLook> of)
	{
		return of.size() == 1 ? "this look" : count == of.size() ? "all of these looks" : count + " of these looks";
	}

	void rename(SavedLook look, String name)
	{
		change(list -> look.name(name));
	}

	void replace(SavedLook look, SavedLook by)
	{
		by.follow(look);
		// By place, as two that look the same are equal.
		change(list -> list.replaceAll(each -> each == look ? by : each));
	}

	/** Changes a look's gear. */
	void changeGear(Runnable how)
	{
		change(list -> how.run());
	}

	/** Moves a look to a place among the others for its body type. */
	void move(SavedLook look, int to)
	{
		List<SavedLook> others = get(look.bodyB());
		others.removeIf(each -> each == look);
		others.add(to, look);
		change(list ->
		{
			list.removeIf(each -> each.bodyB() == look.bodyB() && !each.main());
			list.addAll(others);
		});
	}

	void delete(SavedLook look)
	{
		if (worn(look.bodyB()).equals(look))
		{
			putOn(getMain(look.bodyB()));
		}
		change(list -> list.removeIf(each -> each == look));
	}

	/** Turns a look on or off. One that's worn comes off, back to the main look. */
	void turn(SavedLook look, boolean on)
	{
		boolean isWorn = worn(look.bodyB()).equals(look);
		change(list ->
		{
			look.off(!on);
			look.locked(look.locked() && on);
		});
		if (!on && isWorn)
		{
			apply(getMain(look.bodyB()));
		}
	}

	/** Makes a look always show, instead of any other that did, or lets go of it. */
	void lock(SavedLook look, boolean on)
	{
		change(list ->
		{
			list.stream().filter(each -> each.bodyB() == look.bodyB()).forEach(each -> each.locked(on && each == look));
			look.off(look.off() && !on);
		});
	}

	/**
	 * Puts the main look in the settings if they have one that's for other gear, so that doesn't show once the look for
	 * the worn gear or a locked one ends. Runs on the client thread.
	 *
	 * @param looks copies of all looks
	 */
	void leaveGearLook(List<SavedLook> looks, boolean bodyB)
	{
		SavedLook worn = worn(bodyB);
		List<SavedLook> same = looks.stream().filter(worn::equals).collect(Collectors.toList());
		if (!same.isEmpty() && same.stream().allMatch(SavedLook::hasGear))
		{
			looks.stream().filter(look -> look.main() && look.bodyB() == bodyB).findFirst().ifPresent(this::apply);
		}
	}

	/** Puts a look on, and keeps the one before it if it isn't saved. */
	void putOn(SavedLook look)
	{
		if (look.off())
		{
			return;
		}
		picked = look;
		SavedLook worn = worn(look.bodyB());
		if (worn.equals(look))
		{
			return;
		}
		if (!isSaved(worn))
		{
			List<SavedLook> kept = readUnsaved();
			kept.removeIf(each -> each.bodyB() == worn.bodyB());
			kept.add(worn);
			writeUnsaved(kept);
		}
		apply(look);
	}

	/** Changes the settings between two frames, so none shows half a look. */
	private void apply(SavedLook look)
	{
		clientThread.invoke(() ->
		{
			if (look.bodyB())
			{
				set("headBodyTypeB", config.headBodyTypeB(), look.headBodyTypeB());
			}
			else
			{
				set("headBodyTypeA", config.headBodyTypeA(), look.headBodyTypeA());
				set("beardBodyTypeA", config.beardBodyTypeA(), look.beardBodyTypeA());
			}
			set("hairColour", config.hairColour(), look.hairColour());
			set("highlights", config.highlights(), look.highlights());
			set("recolourEyes", config.recolourEyes(), look.recolourEyes());
			set("separateLeftEye", config.separateLeftEye(), look.separateLeftEye());
			set("matchEyes", config.matchEyes(), look.matchEyes());
			set("separateInGameLeftEye", config.separateInGameLeftEye(), look.separateInGameLeftEye());
			set("ears", config.ears(), look.ears());
			set("facePaint", config.facePaint(), look.facePaint());
			set("recolourBands", config.recolourBands(), look.recolourBands());
			set("recolourDecorations", config.recolourDecorations(), look.recolourDecorations());
			set("glasses", config.glasses(), look.glasses());
			set("earring", config.earring(), look.earring());
			set("earringSide", config.earringSide(), look.earringSide());
			set("pipe", config.pipe(), look.pipe());
			set("scarf", config.scarf(), look.scarf());
			look.colours().forEach((setting, colour) ->
			{
				if (colours.get(setting) != colour)
				{
					colours.set(setting, colour);
				}
			});
		});
	}

	private <T> void set(String key, T now, T to)
	{
		if (now != to && !now.equals(to))
		{
			configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, key, to);
		}
	}
}

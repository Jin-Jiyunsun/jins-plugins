package com.makeoverapprentice;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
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
	// How many looks can be gone back to.
	private static final int MOST_UNDONE = 20;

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
	private final Deque<SavedLook> before = new ArrayDeque<>();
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
		List<SavedLook> changed = new ArrayList<>(all());
		how.accept(changed);
		looks = changed;
		version++;
		saved = write(changed);
		configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, KEY, saved);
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
		List<String> names = all().stream().map(SavedLook::name).collect(Collectors.toList());
		int number = 1;
		while (names.contains(NAME + number))
		{
			number++;
		}
		look.name(NAME + number);
		picked = look;
		change(list -> list.add(look));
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

	/** Puts a look on, and remembers the one before it. */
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
		before.push(worn);
		if (before.size() > MOST_UNDONE)
		{
			before.removeLast();
		}
		apply(look);
	}

	boolean canUndo()
	{
		return !before.isEmpty();
	}

	/** Puts the look back on that the last one replaced. */
	void undo()
	{
		if (canUndo())
		{
			apply(before.pop());
		}
	}

	/** Forgets the looks to go back to. */
	void forget()
	{
		before.clear();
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

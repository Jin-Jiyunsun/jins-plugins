package com.makeoverapprentice;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.runelite.api.EquipmentInventorySlot;

/**
 * A saved look: every setting that changes how the head looks, as the settings would give them. It's saved by the names
 * of these fields and of the enums' constants, without what has the value given here. Two are equal if they look the same, whatever their names.
 */
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
class SavedLook implements MakeoverApprenticeConfig
{
	@Setter
	@EqualsAndHashCode.Exclude
	private String name = "";
	/** The body type it's for. The other one's hairstyle isn't part of it. */
	private boolean bodyB;
	private BodyTypeAHead headBodyTypeA = BodyTypeAHead.NONE;
	private Beard beardBodyTypeA = Beard.OWN;
	private BodyTypeBHead headBodyTypeB = BodyTypeBHead.NONE;
	private HairColour hairColour = HairColour.OWN;
	private boolean highlights;
	private boolean recolourEyes = true;
	private boolean separateLeftEye;
	private boolean matchEyes;
	private boolean separateInGameLeftEye;
	private Ears ears = Ears.HUMAN;
	private boolean facePaint;
	private boolean recolourBands;
	private boolean recolourDecorations;
	private Glasses glasses = Glasses.NONE;
	private Earring earring = Earring.NONE;
	private EarringSide earringSide = EarringSide.RIGHT;
	private Pipe pipe = Pipe.NONE;
	private boolean scarf;
	/** The game's colours, only those that are on. */
	private Map<ColourSetting, Integer> colours = new LinkedHashMap<>();

	/** The gear it shows with: in each slot any of these, by name, with an id for the picture. */
	@EqualsAndHashCode.Exclude
	private Map<EquipmentInventorySlot, Map<String, Integer>> gear = new LinkedHashMap<>();
	/** The slots where it also shows with any item, and with none. */
	@EqualsAndHashCode.Exclude
	private Set<EquipmentInventorySlot> any = new LinkedHashSet<>();
	@EqualsAndHashCode.Exclude
	private Set<EquipmentInventorySlot> empty = new LinkedHashSet<>();
	/** Whether it's what the player goes back to without another look. There's one for each body type. */
	@EqualsAndHashCode.Exclude
	private boolean main;
	/** Whether it's turned off, so neither a click nor its gear puts it on. */
	@Setter
	@EqualsAndHashCode.Exclude
	private boolean off;
	/** Whether it always shows, whatever is worn or picked. At most one for each body type. */
	@Setter
	@EqualsAndHashCode.Exclude
	private boolean locked;
	/** Whether every slot with gear has to fit, and not just one. */
	@Setter
	@EqualsAndHashCode.Exclude
	private boolean everySlot;

	/** Its picture, and the head that's in it. */
	@Setter
	@EqualsAndHashCode.Exclude
	private transient volatile BufferedImage picture;
	@Setter
	@EqualsAndHashCode.Exclude
	private transient Look pictured;
	/** Whether there's nothing to draw it with, such as the player's own hair under a helmet. */
	@Setter
	@EqualsAndHashCode.Exclude
	private transient volatile boolean unseen;

	/** One with every default, also the colours that are off. */
	static SavedLook defaults()
	{
		SavedLook look = new SavedLook();
		for (ColourSetting setting : ColourSetting.values())
		{
			look.colours.put(setting, ColourSettings.getDefault(setting));
		}
		return look;
	}

	/** Whether it's only the player's own head. */
	boolean isPlain()
	{
		SavedLook plain = new SavedLook().repaired();
		plain.bodyB = bodyB;
		return equals(plain);
	}

	/** Makes it the main look. */
	SavedLook toMain()
	{
		main = true;
		name = "Main look";
		return this;
	}

	/** The look in the settings. */
	static SavedLook of(MakeoverApprenticeConfig config, ColourSettings from, boolean bodyB)
	{
		SavedLook look = new SavedLook();
		look.bodyB = bodyB;
		if (bodyB)
		{
			look.headBodyTypeB = config.headBodyTypeB();
		}
		else
		{
			look.headBodyTypeA = config.headBodyTypeA();
			look.beardBodyTypeA = config.beardBodyTypeA();
		}
		look.hairColour = config.hairColour();
		look.highlights = config.highlights();
		look.recolourEyes = config.recolourEyes();
		look.separateLeftEye = config.separateLeftEye();
		look.matchEyes = config.matchEyes();
		look.separateInGameLeftEye = config.separateInGameLeftEye();
		look.ears = config.ears();
		look.facePaint = config.facePaint();
		look.recolourBands = config.recolourBands();
		look.recolourDecorations = config.recolourDecorations();
		look.glasses = config.glasses();
		look.earring = config.earring();
		look.earringSide = config.earringSide();
		look.pipe = config.pipe();
		look.scarf = config.scarf();
		for (ColourSetting setting : ColourSetting.values())
		{
			if (setting.isOn(config))
			{
				look.colours.put(setting, from.get(setting));
			}
		}
		return look;
	}

	/** Fills in default colours, and what couldn't be read, such as a style that no longer exists. */
	SavedLook repaired()
	{
		name = name == null || isHtml(name) ? "" : name;
		headBodyTypeA = or(headBodyTypeA, BodyTypeAHead.NONE);
		beardBodyTypeA = or(beardBodyTypeA, Beard.OWN);
		headBodyTypeB = or(headBodyTypeB, BodyTypeBHead.NONE);
		hairColour = or(hairColour, HairColour.OWN);
		ears = or(ears, Ears.HUMAN);
		glasses = or(glasses, Glasses.NONE);
		earring = or(earring, Earring.NONE);
		earringSide = or(earringSide, EarringSide.RIGHT);
		pipe = or(pipe, Pipe.NONE);
		colours = or(colours, new LinkedHashMap<>());
		colours.keySet().removeIf(Objects::isNull);
		colours.values().removeIf(Objects::isNull);
		colours.replaceAll((setting, colour) -> colour & 0xFFFF);
		gear = or(gear, new LinkedHashMap<>());
		gear.values().removeIf(Objects::isNull);
		// Names from others mustn't be read as HTML, which can load things.
		gear.values().forEach(items -> items.entrySet().removeIf(item -> item.getKey() == null || isHtml(item.getKey())
			|| item.getValue() == null || item.getValue() <= 0 || item.getValue() > 0xFFFF));
		gear.entrySet().removeIf(slot -> slot.getKey() == null || slot.getValue().isEmpty());
		any = or(any, new LinkedHashSet<>());
		any.removeIf(Objects::isNull);
		empty = or(empty, new LinkedHashSet<>());
		empty.removeIf(Objects::isNull);
		for (ColourSetting setting : ColourSetting.values())
		{
			if (setting.isOn(this))
			{
				colours.putIfAbsent(setting, ColourSettings.getDefault(setting));
			}
		}
		return this;
	}

	private static boolean isHtml(String text)
	{
		return text.toLowerCase(Locale.ROOT).startsWith("<html");
	}

	/** Makes it one to give to others, which can't show by itself for being locked. */
	SavedLook toShared(boolean withGear)
	{
		// The main look's name is only for that one.
		name = main ? "" : name;
		main = false;
		off = false;
		locked = false;
		if (!withGear)
		{
			gear.clear();
			any.clear();
			empty.clear();
			everySlot = false;
		}
		return this;
	}

	/** Whether another looks the same for the same gear, and has the same name if this has one. */
	boolean isSame(SavedLook other)
	{
		return equals(other) && (name.isEmpty() || name.equals(other.name)) && gear.equals(other.gear)
			&& any.equals(other.any) && empty.equals(other.empty) && everySlot == other.everySlot;
	}

	/** Takes over the name and gear of another. */
	void follow(SavedLook other)
	{
		name = other.name;
		gear = other.gear;
		any = other.any;
		empty = other.empty;
		off = other.off;
		locked = other.locked;
		main = other.main;
		everySlot = other.everySlot;
	}

	boolean hasGear()
	{
		return !slots().isEmpty();
	}

	/** The slots it goes by. */
	Set<EquipmentInventorySlot> slots()
	{
		Set<EquipmentInventorySlot> slots = new LinkedHashSet<>(gear.keySet());
		slots.addAll(any);
		slots.addAll(empty);
		return slots;
	}

	/** Makes it show with any item in a slot, or with none there. Only one of them can be on. */
	void general(EquipmentInventorySlot slot, boolean isEmpty, boolean on)
	{
		any.remove(slot);
		empty.remove(slot);
		if (on)
		{
			(isEmpty ? empty : any).add(slot);
		}
	}

	int gearCount()
	{
		return gear.values().stream().mapToInt(Map::size).sum();
	}

	boolean hasItem(GearItem item)
	{
		return gear.getOrDefault(item.getSlot(), Map.of()).containsKey(item.getName());
	}

	/** Adds an item to its slot, or removes it. */
	void toggle(GearItem item)
	{
		Map<String, Integer> items = gear.computeIfAbsent(item.getSlot(), slot -> new LinkedHashMap<>());
		if (items.remove(item.getName()) == null)
		{
			items.put(item.getName(), item.getId());
		}
		if (items.isEmpty())
		{
			gear.remove(item.getSlot());
		}
	}

	/** Takes out everything that's set for a slot. */
	void clear(EquipmentInventorySlot slot)
	{
		gear.remove(slot);
		any.remove(slot);
		empty.remove(slot);
	}

	List<GearItem> items(EquipmentInventorySlot slot)
	{
		return gear.getOrDefault(slot, Map.of()).entrySet().stream()
			.map(item -> new GearItem(item.getValue(), item.getKey(), slot)).collect(Collectors.toList());
	}

	/** How well it fits what's worn: 0 if it doesn't, 1 by any item in a slot or none, and more for the items it has. */
	int fit(Map<EquipmentInventorySlot, GearItem> worn)
	{
		Set<EquipmentInventorySlot> slots = slots();
		int items = 0;
		int fitting = 0;
		for (EquipmentInventorySlot slot : slots)
		{
			GearItem item = worn.get(slot);
			if (item != null && hasItem(item))
			{
				items++;
				fitting++;
			}
			else if ((item == null ? empty : any).contains(slot))
			{
				fitting++;
			}
		}
		if (fitting == 0 || everySlot && fitting < slots.size())
		{
			return 0;
		}
		return 1 + (everySlot ? items : Math.min(items, 1));
	}

	private static <T> T or(@Nullable T value, T other)
	{
		return value == null ? other : value;
	}
}

package com.potiontags;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(PotionTagsConfig.GROUP)
public interface PotionTagsConfig extends Config
{
	String GROUP = "potiontags";

	enum ShowTags
	{
		ALWAYS("Always"),
		IN_COMBAT("In combat");

		private final String name;

		ShowTags(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	@ConfigSection(name = "General", description = "When tags are shown", position = 0)
	String generalSection = "general";

	@ConfigSection(name = "Thresholds", description = "When each stat counts as low", position = 1)
	String thresholdsSection = "thresholds";

	@ConfigSection(name = "Stat colours", description = "Tag colour for each stat", position = 2)
	String statColoursSection = "statColours";

	@ConfigSection(
		name = "Potion colours",
		description = "Colours for single potions. Right-click a name<br>and pick Reset to unset it.",
		position = 3,
		closedByDefault = true
	)
	String potionColoursSection = "potionColours";

	@ConfigItem(
		keyName = "showTags",
		name = "Show tags",
		description = "When potion tags are shown.<br>"
			+ "<b>Always</b>: whenever a stat is low.<br>"
			+ "<b>In combat</b>: only while you are fighting.",
		section = generalSection,
		position = 0
	)
	default ShowTags showTags()
	{
		return ShowTags.ALWAYS;
	}

	@Range(min = 1, max = 60)
	@Units(Units.SECONDS)
	@ConfigItem(
		keyName = "combatTimeout",
		name = "Combat timeout",
		description = "How long after your last attack you<br>still count as in combat.",
		section = generalSection,
		position = 1
	)
	default int combatTimeout()
	{
		return 10;
	}

	@ConfigItem(
		keyName = "hitsCountAsCombat",
		name = "Getting hit counts as combat",
		description = "Being hit also counts as combat,<br>not just your own attacks.",
		section = generalSection,
		position = 2
	)
	default boolean hitsCountAsCombat()
	{
		return false;
	}

	@Range(min = 0, max = 30)
	@ConfigItem(
		keyName = "attackThreshold",
		name = "Attack",
		description = "Tag potions that boost Attack when your<br>boost is at or below this. 0 turns it off.",
		section = thresholdsSection,
		position = 0
	)
	default int attackThreshold()
	{
		return 0;
	}

	@Range(min = 0, max = 30)
	@ConfigItem(
		keyName = "strengthThreshold",
		name = "Strength",
		description = "Tag potions that boost Strength when your<br>boost is at or below this. 0 turns it off.",
		section = thresholdsSection,
		position = 1
	)
	default int strengthThreshold()
	{
		return 0;
	}

	@Range(min = 0, max = 30)
	@ConfigItem(
		keyName = "defenceThreshold",
		name = "Defence",
		description = "Tag potions that boost Defence when your<br>boost is at or below this. 0 turns it off.",
		section = thresholdsSection,
		position = 2
	)
	default int defenceThreshold()
	{
		return 0;
	}

	@Range(min = 0, max = 30)
	@ConfigItem(
		keyName = "rangedThreshold",
		name = "Ranged",
		description = "Tag potions that boost Ranged when your<br>boost is at or below this. 0 turns it off.",
		section = thresholdsSection,
		position = 3
	)
	default int rangedThreshold()
	{
		return 0;
	}

	@Range(min = 0, max = 30)
	@ConfigItem(
		keyName = "magicThreshold",
		name = "Magic",
		description = "Tag potions that boost Magic when your<br>boost is at or below this. 0 turns it off.",
		section = thresholdsSection,
		position = 4
	)
	default int magicThreshold()
	{
		return 0;
	}

	@Range(min = 0, max = 99)
	@ConfigItem(
		keyName = "prayerThreshold",
		name = "Prayer missing",
		description = "Tag prayer potions when you are missing at least<br>this many prayer points. 0 turns it off.",
		section = thresholdsSection,
		position = 5
	)
	default int prayerThreshold()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "attackColour",
		name = "Attack",
		description = "Colour of Attack tags.",
		section = statColoursSection,
		position = 0
	)
	default Color attackColor()
	{
		return new Color(0x5255D3);
	}

	@ConfigItem(
		keyName = "strengthColour",
		name = "Strength",
		description = "Colour of Strength tags.",
		section = statColoursSection,
		position = 1
	)
	default Color strengthColor()
	{
		return new Color(0xD6D4D4);
	}

	@ConfigItem(
		keyName = "defenceColour",
		name = "Defence",
		description = "Colour of Defence tags.",
		section = statColoursSection,
		position = 2
	)
	default Color defenceColor()
	{
		return new Color(0xD3B452);
	}

	@ConfigItem(
		keyName = "rangedColour",
		name = "Ranged",
		description = "Colour of Ranged tags.",
		section = statColoursSection,
		position = 3
	)
	default Color rangedColor()
	{
		return new Color(0x52B0D3);
	}

	@ConfigItem(
		keyName = "magicColour",
		name = "Magic",
		description = "Colour of Magic tags.",
		section = statColoursSection,
		position = 4
	)
	default Color magicColor()
	{
		return new Color(0xFF4FCB);
	}

	@ConfigItem(
		keyName = "prayerColour",
		name = "Prayer",
		description = "Colour of Prayer tags.",
		section = statColoursSection,
		position = 5
	)
	default Color prayerColor()
	{
		return new Color(0x52D3A6);
	}

	@ConfigItem(
		keyName = "attackPotionColour",
		name = "Attack potion",
		description = "Colour of Attack potion tags.<br>Unset uses the Attack colour.",
		section = potionColoursSection,
		position = 0
	)
	default Color attackPotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "superAttackColour",
		name = "Super attack",
		description = "Colour of Super attack tags.<br>Unset uses the Attack colour.",
		section = potionColoursSection,
		position = 1
	)
	default Color superAttackColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "strengthPotionColour",
		name = "Strength potion",
		description = "Colour of Strength potion tags.<br>Unset uses the Strength colour.",
		section = potionColoursSection,
		position = 2
	)
	default Color strengthPotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "superStrengthColour",
		name = "Super strength",
		description = "Colour of Super strength tags.<br>Unset uses the Strength colour.",
		section = potionColoursSection,
		position = 3
	)
	default Color superStrengthColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "defencePotionColour",
		name = "Defence potion",
		description = "Colour of Defence potion tags.<br>Unset uses the Defence colour.",
		section = potionColoursSection,
		position = 4
	)
	default Color defencePotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "superDefenceColour",
		name = "Super defence",
		description = "Colour of Super defence tags.<br>Unset uses the Defence colour.",
		section = potionColoursSection,
		position = 5
	)
	default Color superDefenceColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "combatPotionColour",
		name = "Combat potion",
		description = "Colour of Combat potion tags.<br>Unset uses the colour of the low stat.",
		section = potionColoursSection,
		position = 6
	)
	default Color combatPotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "zamorakBrewColour",
		name = "Zamorak brew",
		description = "Colour of Zamorak brew tags.<br>Unset uses the colour of the low stat.",
		section = potionColoursSection,
		position = 7
	)
	default Color zamorakBrewColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "superCombatColour",
		name = "Super combat",
		description = "Colour of Super combat tags.",
		section = potionColoursSection,
		position = 8
	)
	default Color superCombatColor()
	{
		return new Color(0x3FBF1F);
	}

	@ConfigItem(
		keyName = "coxElderColour",
		name = "CoX elder",
		description = "Colour of CoX elder tags.",
		section = potionColoursSection,
		position = 9
	)
	default Color coxElderColor()
	{
		return new Color(0x3FBF1F);
	}

	@ConfigItem(
		keyName = "rangingPotionColour",
		name = "Ranging potion",
		description = "Colour of Ranging potion tags.<br>Unset uses the Ranged colour.",
		section = potionColoursSection,
		position = 10
	)
	default Color rangingPotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "bastionColour",
		name = "Bastion",
		description = "Colour of Bastion tags.<br>Unset uses the Ranged colour.",
		section = potionColoursSection,
		position = 11
	)
	default Color bastionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "coxTwistedColour",
		name = "CoX twisted",
		description = "Colour of CoX twisted tags.<br>Unset uses the Ranged colour.",
		section = potionColoursSection,
		position = 12
	)
	default Color coxTwistedColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "magicPotionColour",
		name = "Magic potion",
		description = "Colour of Magic potion tags.<br>Unset uses the Magic colour.",
		section = potionColoursSection,
		position = 13
	)
	default Color magicPotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "battlemageColour",
		name = "Battlemage",
		description = "Colour of Battlemage tags.<br>Unset uses the Magic colour.",
		section = potionColoursSection,
		position = 14
	)
	default Color battlemageColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "ancientBrewColour",
		name = "Ancient brew",
		description = "Colour of Ancient brew tags.<br>Unset uses the Magic colour.",
		section = potionColoursSection,
		position = 15
	)
	default Color ancientBrewColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "forgottenBrewColour",
		name = "Forgotten brew",
		description = "Colour of Forgotten brew tags.<br>Unset uses the Magic colour.",
		section = potionColoursSection,
		position = 16
	)
	default Color forgottenBrewColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "magicEssenceColour",
		name = "Magic essence",
		description = "Colour of Magic essence tags.<br>Unset uses the Magic colour.",
		section = potionColoursSection,
		position = 17
	)
	default Color magicEssenceColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "coxKodaiColour",
		name = "CoX kodai",
		description = "Colour of CoX kodai tags.<br>Unset uses the Magic colour.",
		section = potionColoursSection,
		position = 18
	)
	default Color coxKodaiColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "nmzOverloadColour",
		name = "NMZ overload",
		description = "Colour of NMZ overload tags.<br>Unset uses the colour of the low stat.",
		section = potionColoursSection,
		position = 19
	)
	default Color nmzOverloadColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "coxOverloadColour",
		name = "CoX overload",
		description = "Colour of CoX overload tags.<br>Unset uses the colour of the low stat.",
		section = potionColoursSection,
		position = 20
	)
	default Color coxOverloadColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "smellingSaltsColour",
		name = "Smelling salts",
		description = "Colour of Smelling salts tags.<br>Unset uses the colour of the low stat.",
		section = potionColoursSection,
		position = 21
	)
	default Color smellingSaltsColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "prayerPotionColour",
		name = "Prayer potion",
		description = "Colour of Prayer potion tags.<br>Unset uses the Prayer colour.",
		section = potionColoursSection,
		position = 22
	)
	default Color prayerPotionColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "superRestoreColour",
		name = "Super restore",
		description = "Colour of Super restore tags.<br>Unset uses the Prayer colour.",
		section = potionColoursSection,
		position = 23
	)
	default Color superRestoreColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "sanfewSerumColour",
		name = "Sanfew serum",
		description = "Colour of Sanfew serum tags.<br>Unset uses the Prayer colour.",
		section = potionColoursSection,
		position = 24
	)
	default Color sanfewSerumColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "coxRevitalisationColour",
		name = "CoX revitalisation",
		description = "Colour of CoX revitalisation tags.<br>Unset uses the Prayer colour.",
		section = potionColoursSection,
		position = 25
	)
	default Color coxRevitalisationColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "tearsOfElidinisColour",
		name = "Tears of Elidinis",
		description = "Colour of Tears of Elidinis tags.<br>Unset uses the Prayer colour.",
		section = potionColoursSection,
		position = 26
	)
	default Color tearsOfElidinisColor()
	{
		return null;
	}

	@ConfigItem(
		keyName = "blessedCrystalScarabColour",
		name = "Blessed crystal scarab",
		description = "Colour of Blessed crystal scarab tags.<br>Unset uses the Prayer colour.",
		section = potionColoursSection,
		position = 27
	)
	default Color blessedCrystalScarabColor()
	{
		return null;
	}
}

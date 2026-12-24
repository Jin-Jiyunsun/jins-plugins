package com.makeoverapprentice;

import java.net.URL;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Names for the entries of the settings' dropdowns, with a small picture in front. RuneLite shows an entry by its text,
 * and that can be HTML. In the small font, as there'd be no room left for the setting's own name otherwise.
 */
final class IconText
{
	private static final int SIZE = 42;
	// On both sides of the picture.
	private static final int GAP = 1;
	// Longer names than this go on two lines.
	private static final int ONE_LINE = 9;
	// How much closer together those are than usual, to fit in a closed dropdown.
	private static final int CLOSER = 3;

	private static final Map<Enum<?>, String> KNOWN = new ConcurrentHashMap<>();

	private IconText()
	{
	}

	/** @param folder where the picture is, by the entry's name in the code; if there's none it's only the text */
	static String of(String folder, Enum<?> entry, String name)
	{
		return of(folder, entry, name, 0);
	}

	/** @param space how much further from the picture the name is than usual */
	static String of(String folder, Enum<?> entry, String name, int space)
	{
		return KNOWN.computeIfAbsent(entry, e -> make(folder, e, name, space));
	}

	private static String make(String folder, Enum<?> entry, String name, int further)
	{
		URL icon = IconText.class.getResource(folder + "/" + entry.name().toLowerCase(Locale.ROOT) + ".png");
		int space = name.lastIndexOf(' ');
		String lines = space == -1 || name.length() <= ONE_LINE ? name
			: name.substring(0, space) + "<div style='margin-top:-" + CLOSER + "'>" + name.substring(space + 1) + "</div>";
		String text = "<div style='font-family:RuneScape Small;margin-left:" + further + "'>" + lines + "</div>";
		return icon == null ? "<html>" + text + "</html>"
			: "<html><table cellpadding=0 cellspacing=0><tr><td><img src=\"" + icon
			+ "\" width=" + SIZE + " height=" + SIZE + " hspace=" + GAP + "></td><td>" + text + "</td></tr></table></html>";
	}
}

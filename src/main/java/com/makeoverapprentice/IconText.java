package com.makeoverapprentice;

import java.net.URL;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/** Names for dropdown entries with a small picture in front, as HTML in the small font. */
final class IconText
{
	private static final int SIZE = 42;
	// The space on both sides of the picture.
	private static final int GAP = 1;
	// Longer names go on two lines.
	private static final int ONE_LINE = 9;
	// How much closer together two lines are than usual, to fit a closed dropdown.
	private static final int CLOSER = 3;

	private static final Map<Enum<?>, String> KNOWN = new ConcurrentHashMap<>();

	private IconText()
	{
	}

	/**
	 * @param folder the pictures' folder, with files by the entries' names in the code; without one it's only text
	 */
	static String of(String folder, Enum<?> entry, String name)
	{
		return of(folder, entry, name, 0);
	}

	/**
	 * @param space extra room between the picture and the name
	 */
	static String of(String folder, Enum<?> entry, String name, int space)
	{
		return KNOWN.computeIfAbsent(entry, e -> make(folder, e, name, space));
	}

	/** An entry's picture, or null if it has none. */
	@Nullable
	static URL picture(String folder, Enum<?> entry)
	{
		return IconText.class.getResource(file(folder, entry));
	}

	static String file(String folder, Enum<?> entry)
	{
		return folder + "/" + entry.name().toLowerCase(Locale.ROOT) + ".png";
	}

	private static String make(String folder, Enum<?> entry, String name, int further)
	{
		URL icon = picture(folder, entry);
		int space = name.lastIndexOf(' ');
		String lines = space == -1 || name.length() <= ONE_LINE ? name
			: name.substring(0, space) + "<div style='margin-top:-" + CLOSER + "'>" + name.substring(space + 1) + "</div>";
		String text = "<div style='font-family:RuneScape Small;margin-left:" + further + "'>" + lines + "</div>";
		return icon == null ? "<html>" + text + "</html>"
			: "<html><table cellpadding=0 cellspacing=0><tr><td><img src=\"" + icon
			+ "\" width=" + SIZE + " height=" + SIZE + " hspace=" + GAP + "></td><td>" + text + "</td></tr></table></html>";
	}
}

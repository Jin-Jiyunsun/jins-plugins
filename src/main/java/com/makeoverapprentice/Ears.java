package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Which ears to have, on a chosen head or the player's own. */
@Getter
@RequiredArgsConstructor
public enum Ears
{
	HUMAN("Human"),
	ELVEN("Elven");

	private final String name;

	/** How it's shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("ears", this, name, 4);
	}
}

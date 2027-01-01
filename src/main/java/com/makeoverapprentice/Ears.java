package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The shape of the ears, on a chosen head or the player's own. A cat's are on top of the head. */
@Getter
@RequiredArgsConstructor
public enum Ears
{
	HUMAN("Human"),
	ELVEN("Elven"),
	CAT("Cat");

	private final String name;

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("ears", this, name, 4);
	}
}

package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The shape of the ears, on a chosen head or the player's own. */
@Getter
@RequiredArgsConstructor
public enum Ears
{
	HUMAN("Human"),
	ELVEN("Elven");

	private final String name;

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("ears", this, name, 4);
	}
}

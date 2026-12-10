package com.fallingtrees;

/**
 * Whose woodcutting sets off the falling trees and leaves.
 */
public enum Whose
{
	MINE("My own"),
	EVERYONE("Everyone's");

	private final String name;

	Whose(String name)
	{
		this.name = name;
	}

	@Override
	public String toString()
	{
		return name;
	}
}

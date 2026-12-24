package com.makeoverapprentice;

import java.util.LinkedHashMap;
import java.util.Map;

/** Remembers only what was used last, up to so many entries, so it never takes up much memory. */
final class Recent<K, V> extends LinkedHashMap<K, V>
{
	private final int most;

	Recent(int most)
	{
		super(16, 0.75f, true);
		this.most = most;
	}

	@Override
	protected boolean removeEldestEntry(Map.Entry<K, V> eldest)
	{
		return size() > most;
	}
}

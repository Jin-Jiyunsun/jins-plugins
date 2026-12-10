package com.fallingtrees;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class FallingTreesPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(FallingTreesPlugin.class);
		RuneLite.main(args);
	}
}

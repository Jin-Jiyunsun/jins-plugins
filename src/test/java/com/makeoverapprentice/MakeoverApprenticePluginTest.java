package com.makeoverapprentice;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class MakeoverApprenticePluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(MakeoverApprenticePlugin.class, MakeoverApprenticeDebugPlugin.class);
		RuneLite.main(args);
	}
}

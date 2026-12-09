package com.darkwintertodtplugin;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup("darkwintertodtplugin")
public interface DarkWintertodtConfig extends Config
{
	@ConfigItem(
		keyName = "godWarsDungeon",
		name = "God Wars Dungeon",
		description = "Enable darkening in the God Wars Dungeon"
	)
	default boolean godWarsDungeon()
	{
		return false;
	}

	@ConfigItem(
		keyName = "vardorvis",
		name = "Vardorvis",
		description = "Enable darkening in the Vardorvis fight area"
	)
	default boolean vardorvis()
	{
		return false;
	}

	@ConfigItem(
		keyName = "vorkath",
		name = "Vorkath",
		description = "Enable darkening in the Vorkath fight area"
	)
	default boolean vorkath()
	{
		return false;
	}

	@ConfigItem(
		keyName = "darknessStrength",
		name = "Darkness Strength",
		description = "How strongly to darken Wintertodt terrain and ground object colors"
	)
	@Range(
		min = 0,
		max = 100
	)
	default int darknessStrength()
	{
		return 45;
	}
}

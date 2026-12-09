package com.darkwintertodtplugin;

import com.google.inject.Provides;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.PreMapLoad;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(
	name = "Dark Wintertodt and other Winter areas",
	description = "Darkens selected winter combat areas and their ground and wall colors",
	tags = {"visuals", "graphics", "recolor"}
)
public class DarkWintertodtPlugin extends Plugin
{
	private static final int NEXT_REFRESH_UNSET = -1;
	private static final int MAX_HSL = 0xFFFF;
	private static final int HSL_HUE_SHIFT = 10;
	private static final int HSL_SATURATION_SHIFT = 7;
	private static final int HSL_HUE_MASK = 0x3F;
	private static final int HSL_SATURATION_MASK = 0x7;
	private static final int HSL_LIGHTNESS_MASK = 0x7F;
	private static final int HSL_HIDDEN_COLOR = 12345678;
	private static final Set<Integer> WINTERTODT_REGION_IDS = Set.of(6461, 6462);
	private static final Set<Integer> GOD_WARS_DUNGEON_REGION_IDS = Set.of(
		11345,
		11346,
		11347,
		11601,
		11602,
		11603
	);
	private static final Set<Integer> VARDORVIS_REGION_IDS = Set.of(4405);
	private static final Set<Integer> VORKATH_REGION_IDS = Set.of(9023);
	private static final Set<Integer> TARGET_OBJECT_IDS = Set.of(
		24720,
		29279,
		29287,
		29288,
		29289,
		29290,
		29291,
		29292,
		29293,
		29294,
		29295,
		29296,
		29297,
		29298,
		29322,
		29323,
		26423,
		26424,
		26425,
        26469,
        26470,
        26471,
        26472,
        26473,
        26474,
        26475,
        26476,
        26477,
        26481,
        26482,
        26355,
        26486,
        26350,
        26361,
        26362,
        26360,
		26485,
        26359,
        26351,
        26480,
		26484,
		26483,
		26341,
		26399,
		26320,
		26384,
		26385,
		26386,
		26387,
		26388
	);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private DarkWintertodtConfig config;

	private final int[] remappedHsl = new int[MAX_HSL + 1];
	private final Set<Renderable> processedRenderables = Collections.newSetFromMap(new IdentityHashMap<>());
	private final Set<Model> processedModels = Collections.newSetFromMap(new IdentityHashMap<>());
	private int nextReloadTick = NEXT_REFRESH_UNSET;

	@Override
	protected void startUp()
	{
		updateColorMap();
		triggerMapReload();
	}

	@Override
	protected void shutDown()
	{
		triggerMapReload();
	}

	@Subscribe
	public void onPreMapLoad(PreMapLoad preMapLoad)
	{
		updateColorMap();
		recolorMap(preMapLoad.getScene());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!"darkwintertodtplugin".equals(event.getGroup()))
		{
			return;
		}

		updateColorMap();
		nextReloadTick = client.getTickCount() + 1;
	}

	@Subscribe
	public void onGameTick(GameTick gameTick)
	{
		if (nextReloadTick != NEXT_REFRESH_UNSET && client.getTickCount() >= nextReloadTick)
		{
			triggerMapReload();
			nextReloadTick = NEXT_REFRESH_UNSET;
		}
	}

	@Provides
	DarkWintertodtConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(DarkWintertodtConfig.class);
	}

	private void triggerMapReload()
	{
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				client.setGameState(GameState.LOADING);
			}
		});
	}

	private void recolorMap(Scene scene)
	{
		processedRenderables.clear();
		processedModels.clear();
		Tile[][][] tiles = scene.isInstance() ? scene.getTiles() : scene.getExtendedTiles();
		if (tiles == null)
		{
			return;
		}

		for (Tile[][] zTiles : tiles)
		{
			for (Tile[] xTiles : zTiles)
			{
				for (Tile tile : xTiles)
				{
					if (!canRecolorTile(scene, tile))
					{
						continue;
					}

						recolorTile(tile);
				}
			}
		}
	}

	private boolean canRecolorTile(Scene scene, Tile tile)
	{
		if (tile == null)
		{
			return false;
		}

		WorldPoint worldPoint = scene.isInstance()
			? WorldPoint.fromLocalInstance(scene, tile.getLocalLocation(), tile.getPlane())
			: WorldPoint.fromLocal(
				scene,
				tile.getLocalLocation().getX(),
				tile.getLocalLocation().getY(),
				tile.getPlane()
			);
		if (worldPoint == null)
		{
			return false;
		}

		return isSupportedRegion(worldPoint.getRegionID());
	}

	private boolean isSupportedRegion(int regionId)
	{
		return WINTERTODT_REGION_IDS.contains(regionId)
			|| (config.godWarsDungeon() && GOD_WARS_DUNGEON_REGION_IDS.contains(regionId))
			|| (config.vardorvis() && VARDORVIS_REGION_IDS.contains(regionId))
			|| (config.vorkath() && VORKATH_REGION_IDS.contains(regionId));
	}

	private void recolorTile(Tile tile)
	{
		Tile current = tile;
		while (current != null)
		{
			recolorTilePaint(current.getSceneTilePaint());
			recolorTileModel(current.getSceneTileModel());
		recolorGroundObject(current.getGroundObject());
			recolorGameObjects(current.getGameObjects());
			recolorTargetObject(
				current.getDecorativeObject() != null ? current.getDecorativeObject().getId() : -1,
				current.getDecorativeObject() != null ? current.getDecorativeObject().getRenderable() : null,
				current.getDecorativeObject() != null ? current.getDecorativeObject().getRenderable2() : null
			);
			recolorTargetObject(
				current.getWallObject() != null ? current.getWallObject().getId() : -1,
				current.getWallObject() != null ? current.getWallObject().getRenderable1() : null,
				current.getWallObject() != null ? current.getWallObject().getRenderable2() : null
			);
			current = current.getBridge();
		}
	}

	private void recolorTilePaint(SceneTilePaint paint)
	{
		if (paint == null || paint.getTexture() != -1)
		{
			return;
		}

		paint.setNwColor(remappedHsl(paint.getNwColor()));
		paint.setNeColor(remappedHsl(paint.getNeColor()));
		paint.setSwColor(remappedHsl(paint.getSwColor()));
		paint.setSeColor(remappedHsl(paint.getSeColor()));
	}

	private void recolorTileModel(SceneTileModel model)
	{
		if (model == null)
		{
			return;
		}

		adjustColors(model.getTriangleColorA(), model.getTriangleTextureId());
		adjustColors(model.getTriangleColorB(), model.getTriangleTextureId());
		adjustColors(model.getTriangleColorC(), model.getTriangleTextureId());
	}

	private void recolorGroundObject(GroundObject groundObject)
	{
		recolorRenderable(groundObject == null ? null : groundObject.getRenderable());
	}

	private void recolorGameObjects(GameObject[] gameObjects)
	{
		if (gameObjects == null)
		{
			return;
		}

		for (GameObject gameObject : gameObjects)
		{
			recolorTargetObject(gameObject == null ? -1 : gameObject.getId(),
				gameObject == null ? null : gameObject.getRenderable());
		}
	}

	private void recolorTargetObject(int objectId, Renderable renderable)
	{
		if (!TARGET_OBJECT_IDS.contains(objectId) || renderable == null)
		{
			return;
		}

		recolorRenderable(renderable);
	}

	private void recolorTargetObject(int objectId, Renderable renderable1, Renderable renderable2)
	{
		if (!TARGET_OBJECT_IDS.contains(objectId))
		{
			return;
		}

		recolorRenderable(renderable1);
		recolorRenderable(renderable2);
	}

	private void recolorRenderable(Renderable renderable)
	{
		if (renderable == null || !processedRenderables.add(renderable))
		{
			return;
		}

		Model model = renderable instanceof Model ? (Model) renderable : renderable.getModel();
		if (model == null || !processedModels.add(model))
		{
			return;
		}

		recolorModel(model);
	}

	private void recolorModel(Model model)
	{
		adjustColors(model.getFaceColors1(), null);
		adjustColors(model.getFaceColors2(), null);
		adjustColors(model.getFaceColors3(), null);
		adjustShortColors(model.getUnlitFaceColors());
	}

	private void adjustColors(int[] colors, int[] textures)
	{
		if (colors == null)
		{
			return;
		}

		for (int i = 0; i < colors.length; i++)
		{
			if (textures != null && textures.length > i && textures[i] != -1)
			{
				continue;
			}

			colors[i] = remappedHsl(colors[i]);
		}
	}

	private void adjustShortColors(short[] colors)
	{
		if (colors == null)
		{
			return;
		}

		for (int i = 0; i < colors.length; i++)
		{
			colors[i] = (short) remappedHsl(colors[i] & 0xFFFF);
		}
	}

	private void updateColorMap()
	{
		if (client.getGameState() != GameState.LOGGED_IN && client.getGameState() != GameState.LOADING)
		{
			return;
		}

		int darknessStrength = Math.max(0, Math.min(100, config.darknessStrength()));
		double scale = (100.0 - darknessStrength) / 100.0;
		for (int hsl = 0; hsl < remappedHsl.length; hsl++)
		{
			remappedHsl[hsl] = darkenPackedHsl(hsl, scale);
		}
	}

	private int remappedHsl(int hsl)
	{
		if (hsl == HSL_HIDDEN_COLOR || hsl < 0 || hsl >= remappedHsl.length)
		{
			return hsl;
		}

		return remappedHsl[hsl];
	}

	private int darkenPackedHsl(int packedHsl, double scale)
	{
		if (packedHsl == HSL_HIDDEN_COLOR || packedHsl < 0 || packedHsl > MAX_HSL)
		{
			return packedHsl;
		}

		int hue = (packedHsl >> HSL_HUE_SHIFT) & HSL_HUE_MASK;
		int saturation = (packedHsl >> HSL_SATURATION_SHIFT) & HSL_SATURATION_MASK;
		int lightness = packedHsl & HSL_LIGHTNESS_MASK;
		int newLightness = Math.max(1, Math.min(HSL_LIGHTNESS_MASK, (int) Math.ceil(scale * lightness)));
		return (hue << HSL_HUE_SHIFT) | (saturation << HSL_SATURATION_SHIFT) | newLightness;
	}

}

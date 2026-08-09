package dev.drygo.tally.client.theme;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.drygo.tally.Tally;

import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleResourceReloader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceReloader;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

// Lazy rather than preloaded: which themes exist is up to whichever event is running, and the
// client only ever needs the ones a core actually names.
public final class ThemeLoader {
	public static final String DEFAULT_THEME_ID = "tally:default";

	private static final Map<String, BoardTheme> CACHE = new HashMap<>();

	public static void register() {
		ResourceLoader.get(ResourceType.CLIENT_RESOURCES).registerReloader(Tally.id("themes"),
				new SimpleResourceReloader<Void>() {
					@Override
					protected Void prepare(ResourceReloader.Store store) {
						return null;
					}

					@Override
					protected void apply(Void data, ResourceReloader.Store store) {
						// So a designer editing the pack sees the change on F3+T instead of having
						// to reconnect.
						CACHE.clear();
						TextureSizes.invalidate();
					}
				});
	}

	// Null if neither the theme nor the bundled default could be loaded, in which case there is
	// nothing sensible to draw.
	public static BoardTheme get(String themeId) {
		if (CACHE.containsKey(themeId)) {
			return CACHE.get(themeId);
		}

		BoardTheme theme = load(themeId);

		if (theme == null && !DEFAULT_THEME_ID.equals(themeId)) {
			Tally.LOGGER.warn("Falling back to {} for theme {}", DEFAULT_THEME_ID, themeId);
			theme = get(DEFAULT_THEME_ID);
		}

		// Failures cached too. Without that, a broken theme is re-parsed and re-logged every frame.
		CACHE.put(themeId, theme);

		return theme;
	}

	private static BoardTheme load(String themeId) {
		Identifier id = Identifier.tryParse(themeId);

		if (id == null) {
			Tally.LOGGER.warn("Theme id '{}' is not a valid identifier", themeId);
			return null;
		}

		Identifier path = Identifier.of(id.getNamespace(), "tally/themes/" + id.getPath() + ".json");
		Optional<Resource> resource = MinecraftClient.getInstance().getResourceManager().getResource(path);

		if (resource.isEmpty()) {
			Tally.LOGGER.warn("No theme at {}", path);
			return null;
		}

		try (BufferedReader reader = resource.get().getReader()) {
			JsonElement json = JsonParser.parseReader(reader);

			return BoardTheme.CODEC.parse(JsonOps.INSTANCE, json)
					.resultOrPartial(error -> Tally.LOGGER.error("Theme {} is malformed: {}", path, error))
					.orElse(null);
		} catch (IOException e) {
			Tally.LOGGER.error("Could not read theme {}: {}", path, e.getMessage());
			return null;
		}
	}

	private ThemeLoader() {
	}
}

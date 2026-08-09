package dev.drygo.tally.client.theme;

import dev.drygo.tally.Tally;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.Resource;
import net.minecraft.util.Identifier;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

// Texture dimensions, which are what row width and scale are derived from.
//
// Read straight from the PNG header rather than by decoding the image: this runs on the render
// thread the first time a board appears, and a full decode would allocate native memory someone
// then has to free.
public final class TextureSizes {
	public record Size(int width, int height) {
		public static final Size UNKNOWN = new Size(0, 0);

		public boolean usable() {
			return width > 0 && height > 0;
		}
	}

	private static final Map<Identifier, Size> CACHE = new HashMap<>();
	private static final Map<String, Identifier> RESOLVED = new HashMap<>();

	public static Size get(Identifier texture) {
		return CACHE.computeIfAbsent(texture, TextureSizes::read);
	}

	// The one place that knows theme paths are relative to textures/. withPrefixedPath does not
	// exist before 1.20.5, so a version port rewrites these two methods and nothing else.
	public static Identifier underTextures(Identifier id) {
		return id.withPrefixedPath("textures/");
	}

	public static Identifier withoutTextures(Identifier id) {
		return Identifier.of(id.getNamespace(), id.getPath().replaceFirst("^textures/", ""));
	}

	// The api module is platform-free and cannot speak in Identifiers, so a core sends team icons
	// as plain strings. Same rule as a theme's textures: the path is relative to textures/, so
	// myevent:tally/red.png lives at assets/myevent/textures/tally/red.png. Null if unparseable.
	public static Identifier resolve(String raw) {
		// Failures are cached too, keyed by the raw string: this runs once per row per frame, and
		// both parsing and warning belong to the first frame only.
		if (RESOLVED.containsKey(raw)) {
			return RESOLVED.get(raw);
		}

		Identifier id = Identifier.tryParse(raw);

		if (id == null) {
			Tally.LOGGER.warn("Icon texture '{}' is not a valid identifier", raw);
		}

		Identifier resolved = id == null ? null : underTextures(id);
		RESOLVED.put(raw, resolved);

		return resolved;
	}

	static void invalidate() {
		CACHE.clear();
	}

	private static Size read(Identifier texture) {
		Optional<Resource> resource = MinecraftClient.getInstance().getResourceManager().getResource(texture);

		if (resource.isEmpty()) {
			Tally.LOGGER.warn("Theme texture {} is missing from the resource pack", texture);
			return Size.UNKNOWN;
		}

		try (InputStream stream = resource.get().getInputStream(); DataInputStream in = new DataInputStream(stream)) {
			// 8-byte PNG signature, then the IHDR chunk's 4-byte length and 4-byte type, then
			// width and height as big-endian ints.
			in.skipNBytes(16);

			return new Size(in.readInt(), in.readInt());
		} catch (IOException e) {
			Tally.LOGGER.warn("Could not read the dimensions of theme texture {}: {}", texture, e.getMessage());
			return Size.UNKNOWN;
		}
	}

	private TextureSizes() {
	}
}

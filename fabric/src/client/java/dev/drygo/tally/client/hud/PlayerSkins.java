package dev.drygo.tally.client.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Everything that reads the client's player cache, isolated because it keeps moving: SkinTextures
// changed package, its texture used to be an Identifier rather than an AssetInfo.TextureAsset, and
// authlib 7 turned GameProfile into a record, so getId() became id().
public final class PlayerSkins {

	// The tab list drops a player the moment they disconnect, but the board keeps their row —
	// they are still competing. Without this, a row loses its head mid-event.
	private static final Map<UUID, Identifier> LAST_SEEN = new HashMap<>();

	private PlayerSkins() {
	}

	// Null only for someone this client has never seen online.
	public static Identifier skinOf(UUID uuid) {
		Identifier live = lookup(uuid);

		if (live != null) {
			LAST_SEEN.put(uuid, live);
			return live;
		}

		return LAST_SEEN.get(uuid);
	}

	// Called on disconnect. Skins belong to accounts rather than servers, but the boards are wiped
	// too, so nothing would ever read these again.
	public static void clear() {
		LAST_SEEN.clear();
	}

	// Whoever is in the tab list. Used to give preview rows real heads so head rendering is
	// exercised rather than assumed.
	public static List<UUID> knownPlayers() {
		if (MinecraftClient.getInstance().getNetworkHandler() == null) {
			return List.of();
		}

		List<UUID> uuids = new ArrayList<>();

		for (PlayerListEntry entry : MinecraftClient.getInstance().getNetworkHandler().getPlayerList()) {
			uuids.add(entry.getProfile().id());
		}

		return uuids;
	}

	private static Identifier lookup(UUID uuid) {
		if (MinecraftClient.getInstance().getNetworkHandler() == null) {
			return null;
		}

		PlayerListEntry entry = MinecraftClient.getInstance().getNetworkHandler().getPlayerListEntry(uuid);

		return entry == null ? null : entry.getSkinTextures().body().texturePath();
	}
}

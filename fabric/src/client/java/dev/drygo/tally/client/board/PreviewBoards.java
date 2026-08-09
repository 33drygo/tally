package dev.drygo.tally.client.board;

import dev.drygo.tally.api.BoardView;
import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.RowIcon;
import dev.drygo.tally.api.TallyS2CPacket;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;

// A fake board so a theme can be looked at without running an event: edit the art, F3+T, run the
// command again. Purely local — packets go straight to ClientBoardManager instead of being sent
// anywhere, so nobody else's screen is touched.
//
// Live mode churns the scores on a timer without recreating the board, which is the only way to
// see rows slide and scores count up. A rebuilt board animates nothing: every entry is new, so
// there is no previous position to move from.
public final class PreviewBoards {
	public static final String BOARD_ID = "tally:preview";

	private static final String[] NAMES = {
			"Aurora", "Basalt", "Cinder", "Driftwood", "Ember", "Fathom", "Gale", "Harrow",
			"Iris", "Juniper", "Kelp", "Lumen", "Mistral", "Nimbus", "Onyx", "Pyre"
	};

	private static final Random RANDOM = new Random();

	private static List<LeaderboardRow> ranking;
	private static int eliminationCount;
	// Tracked by entry rather than by rank: in live mode the viewer moves up and down the board,
	// which is the whole point.
	private static String selfEntryId;
	private static int seq;

	private static boolean live;
	private static int intervalTicks = 20;
	private static int countdown;

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
	}

	// selfRank outside 1..entries previews the spectator case, where no row is substituted.
	public static int show(String themeId, int entries, int eliminated, int selfRank) {
		// Removed first so the board is rebuilt from scratch: a stale sequence number from an
		// earlier preview would make the client discard this one as old.
		ClientBoardManager.handle(new TallyS2CPacket.BoardRemove(BOARD_ID));
		ClientBoardManager.handle(new TallyS2CPacket.BoardCreate(BOARD_ID, themeId));

		ranking = fakeRanking(entries);
		eliminationCount = eliminated;
		selfEntryId = selfRank >= 1 && selfRank <= entries ? ranking.get(selfRank - 1).entryId() : null;
		live = false;

		return push();
	}

	public static void stop() {
		ClientBoardManager.handle(new TallyS2CPacket.BoardRemove(BOARD_ID));
		ranking = null;
		selfEntryId = null;
		live = false;
	}

	public static boolean active() {
		return ClientBoardManager.get(BOARD_ID) != null;
	}

	public static boolean live() {
		return live;
	}

	public static int intervalTicks() {
		return intervalTicks;
	}

	// Returns the new state, or null when there is no preview to animate.
	public static Boolean toggleLive(Integer ticks) {
		if (ranking == null) {
			return null;
		}

		if (ticks != null) {
			intervalTicks = ticks;
		}

		live = !live;
		countdown = 0;

		return live;
	}

	private static void tick() {
		if (!live || ranking == null) {
			return;
		}

		if (--countdown > 0) {
			return;
		}

		countdown = intervalTicks;
		churn();
		push();
	}

	// Scores drift up at different rates, so entries genuinely overtake each other. Rebuilding the
	// rows keeps entryId, name and icon: the client recognises them and animates the move rather
	// than treating them as new arrivals.
	private static void churn() {
		List<LeaderboardRow> next = new ArrayList<>(ranking.size());

		for (LeaderboardRow row : ranking) {
			next.add(new LeaderboardRow(row.entryId(), row.rank(), row.name(),
					row.value() + RANDOM.nextInt(400), row.display(), row.icon()));
		}

		next.sort(Comparator.comparingLong(LeaderboardRow::value).reversed());

		ranking = reranked(next);
	}

	private static int push() {
		seq++;

		TallyS2CPacket.BoardSnapshot snapshot = BoardView.of(BOARD_ID, seq, ranking, eliminationCount);
		ClientBoardManager.handle(snapshot);
		ClientBoardManager.handle(new TallyS2CPacket.BoardSelf(BOARD_ID, seq, selfRow()));
		ClientBoardManager.handle(new TallyS2CPacket.BoardShow(BOARD_ID));

		return snapshot.rows().size();
	}

	private static LeaderboardRow selfRow() {
		if (selfEntryId == null) {
			return null;
		}

		for (LeaderboardRow row : ranking) {
			if (row.entryId().equals(selfEntryId)) {
				return row;
			}
		}

		return null;
	}

	private static List<LeaderboardRow> reranked(List<LeaderboardRow> sorted) {
		List<LeaderboardRow> ranked = new ArrayList<>(sorted.size());

		for (int i = 0; i < sorted.size(); i++) {
			LeaderboardRow row = sorted.get(i);
			ranked.add(new LeaderboardRow(row.entryId(), i + 1, row.name(), row.value(), row.display(), row.icon()));
		}

		return ranked;
	}

	private static List<LeaderboardRow> fakeRanking(int entries) {
		List<UUID> heads = knownPlayers();
		List<LeaderboardRow> rows = new ArrayList<>(entries);

		for (int i = 0; i < entries; i++) {
			int rank = i + 1;
			String name = NAMES[i % NAMES.length] + " " + (i / NAMES.length + 1);

			// Every seventh name is deliberately overlong, so a designer sees their overflow
			// setting working instead of discovering it mid-event.
			if (rank % 7 == 0) {
				name = name + " of the Long Banner";
			}

			RowIcon icon = heads.isEmpty()
					? RowIcon.none()
					: RowIcon.playerHead(heads.get(i % heads.size()));

			rows.add(new LeaderboardRow("preview-" + rank, rank, name, (entries - i) * 137L, null, icon));
		}

		return rows;
	}

	private static List<UUID> knownPlayers() {
		if (MinecraftClient.getInstance().getNetworkHandler() == null) {
			return List.of();
		}

		List<UUID> uuids = new ArrayList<>();

		for (PlayerListEntry entry : MinecraftClient.getInstance().getNetworkHandler().getPlayerList()) {
			uuids.add(entry.getProfile().id());
		}

		return uuids;
	}

	private PreviewBoards() {
	}
}

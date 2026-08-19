package dev.drygo.tally.api;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TallyPacketsTest {
	@Test
	void snapshotSurvivesARoundTripWithEveryIconType() {
		List<LeaderboardRow> rows = List.of(
				new LeaderboardRow("red", 1, "Red Team", 1200L, null, RowIcon.texture("myevent:tally/red.png")),
				new LeaderboardRow("alice", 2, "Alice", 84_000L, "1:24.000",
						RowIcon.playerHead(UUID.fromString("11111111-2222-3333-4444-555555555555"))),
				new LeaderboardRow("ghost", 3, "Ghost", 0L, null, RowIcon.none()));

		TallyS2CPacket.BoardSnapshot original = new TallyS2CPacket.BoardSnapshot("main", 7, 50, 10, rows);

		assertEquals(original, TallyPackets.decodeS2C(TallyPackets.encode(original)));
	}

	@Test
	void spectatorSelfRoundTrips() {
		TallyS2CPacket.BoardSelf original = new TallyS2CPacket.BoardSelf("main", 7, null);

		TallyS2CPacket.BoardSelf decoded = assertInstanceOf(TallyS2CPacket.BoardSelf.class,
				TallyPackets.decodeS2C(TallyPackets.encode(original)));

		assertNull(decoded.row());
	}

	@Test
	void everyServerToClientPacketRoundTrips() {
		List<TallyS2CPacket> packets = List.of(
				new TallyS2CPacket.BoardCreate("main", "myevent:elytra_race"),
				new TallyS2CPacket.BoardSelf("main", 3, new LeaderboardRow("alice", 47, "Alice", 12L)),
				new TallyS2CPacket.BoardShow("main"),
				new TallyS2CPacket.BoardShow(""),
				new TallyS2CPacket.BoardRemove("main"),
				new TallyS2CPacket.HelloAck(TallyProtocol.PROTOCOL_VERSION));

		for (TallyS2CPacket packet : packets) {
			assertEquals(packet, TallyPackets.decodeS2C(TallyPackets.encode(packet)), packet.toString());
		}
	}

	@Test
	void everyClientToServerPacketRoundTrips() {
		List<TallyC2SPacket> packets = List.of(
				new TallyC2SPacket.Hello(TallyProtocol.PROTOCOL_VERSION),
				new TallyC2SPacket.RequestSync("main"));

		for (TallyC2SPacket packet : packets) {
			assertEquals(packet, TallyPackets.decodeC2S(TallyPackets.encode(packet)), packet.toString());
		}
	}

	@Test
	void theFirstByteIsThePacketId() {
		// Paper frames nothing around a plugin message, so the discriminator has to be the very
		// first byte for both platforms to produce identical payloads.
		byte[] encoded = TallyPackets.encode(new TallyS2CPacket.BoardShow("main"));

		assertEquals(TallyProtocol.BOARD_SHOW, encoded[0]);
	}

	@Test
	void unknownPacketIdIsRejected() {
		assertThrows(TallyProtocolException.class, () -> TallyPackets.decodeS2C(new byte[]{0x7F}));
	}

	@Test
	void truncatedPacketIsRejected() {
		byte[] encoded = TallyPackets.encode(new TallyS2CPacket.BoardCreate("main", "myevent:elytra_race"));
		byte[] truncated = new byte[encoded.length / 2];
		System.arraycopy(encoded, 0, truncated, 0, truncated.length);

		assertThrows(TallyProtocolException.class, () -> TallyPackets.decodeS2C(truncated));
	}

	@Test
	void aRosterSurvivesARoundTrip() {
		Map<String, List<UUID>> members = new LinkedHashMap<>();
		members.put("red", List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));
		members.put("blue", List.of(UUID.randomUUID()));
		// An entry can legitimately have nobody on it — a team wiped out, or one not drafted yet.
		members.put("green", List.of());

		TallyS2CPacket.BoardRoster original = new TallyS2CPacket.BoardRoster("main", members);

		assertEquals(original, TallyPackets.decodeS2C(TallyPackets.encode(original)));
	}

	@Test
	void aRosterCannotListMoreMembersThanTheProtocolAllows() {
		List<UUID> crowd = new java.util.ArrayList<>();

		for (int member = 0; member <= TallyProtocol.MAX_MEMBERS; member++) {
			crowd.add(UUID.randomUUID());
		}

		assertThrows(IllegalArgumentException.class,
				() -> new TallyS2CPacket.BoardRoster("main", Map.of("red", crowd)));
	}

	// The roster is what lets an older client keep working: it has to be a packet of its own, so
	// that discarding it costs nothing else.
	@Test
	void anUnknownPacketIdDoesNotDisturbTheOnesAroundIt() {
		TallyS2CPacket.BoardSnapshot snapshot = new TallyS2CPacket.BoardSnapshot("main", 7, 50, 10,
				List.of(new LeaderboardRow("red", 1, "Red Team", 1200L)));

		// What a v1 client does with a roster: refuses that payload alone.
		assertThrows(TallyProtocolException.class,
				() -> TallyPackets.decodeS2C(new byte[]{TallyProtocol.BOARD_ROSTER, 0, 0}));

		assertEquals(snapshot, TallyPackets.decodeS2C(TallyPackets.encode(snapshot)));
	}

	// The records enforce their invariants with IllegalArgumentException, but a receiver only
	// catches TallyProtocolException. Anything reachable from the wire has to arrive as the
	// latter, or it escapes the handler that is supposed to discard it.
	@Test
	void aRowCountBeyondTheBoardIsRejectedAsAProtocolError() {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		// rowCount is an unsigned byte on the wire, so any core can claim far more rows than a
		// board can hold. The rows themselves are never reached: the count is refused first.
		assertDoesNotThrow(() -> {
			try (DataOutputStream out = new DataOutputStream(bytes)) {
				out.writeByte(TallyProtocol.BOARD_SNAPSHOT);
				out.writeUTF("main");
				out.writeInt(1);
				out.writeInt(200);
				out.writeInt(0);
				out.writeByte(200);
			}
		});

		assertThrows(TallyProtocolException.class, () -> TallyPackets.decodeS2C(bytes.toByteArray()));
	}

	@Test
	void aRowWithAnInvalidRankIsRejectedAsAProtocolError() {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		assertDoesNotThrow(() -> {
			try (DataOutputStream out = new DataOutputStream(bytes)) {
				out.writeByte(TallyProtocol.BOARD_SELF);
				out.writeUTF("main");
				out.writeInt(1);
				out.writeBoolean(true);
				out.writeUTF("alice");
				// rank is 1-based; 0 is what a core off by one sends.
				out.writeInt(0);
				out.writeUTF("Alice");
				out.writeLong(0L);
				out.writeBoolean(false);
				out.writeByte(RowIcon.NONE_ID);
			}
		});

		assertThrows(TallyProtocolException.class, () -> TallyPackets.decodeS2C(bytes.toByteArray()));
	}

	@Test
	void aBoardCannotExceedTwelveRows() {
		List<LeaderboardRow> rows = new java.util.ArrayList<>();

		for (int rank = 1; rank <= 13; rank++) {
			rows.add(new LeaderboardRow("team-" + rank, rank, "Team " + rank, 0L));
		}

		assertThrows(IllegalArgumentException.class,
				() -> new TallyS2CPacket.BoardSnapshot("main", 1, 13, 0, rows));
	}
}

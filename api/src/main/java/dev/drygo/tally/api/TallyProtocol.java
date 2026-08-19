package dev.drygo.tally.api;

// Wire constants shared by the Fabric mod, the Paper plugin and the event cores.
// Packet layouts and sync rules are in docs/PROTOCOL.md.
public final class TallyProtocol {
	// The channel name changes only when the framing does, so that a future incompatible format
	// can run alongside this one instead of stranding older clients mid-season. Everything inside
	// the framing is versioned by PROTOCOL_VERSION below, which is what adding a packet moves.
	public static final String CHANNEL = "tally:v1";

	// v2 added BOARD_ROSTER. The channel stays v1 because nothing about the existing packets
	// changed: a v1 client meets an unknown packet id, discards that one payload and carries on
	// with a board that simply draws team textures instead of member heads. Cores that care can
	// check protocolVersion(player) and skip sending rosters to older clients entirely.
	public static final int PROTOCOL_VERSION = 2;

	// Content rows. The header sits outside this budget.
	public static final int MAX_ROWS = 12;

	// Rows the elimination zone may take over at the bottom.
	public static final int MAX_ELIMINATED = 4;

	// Members one entry may list in a roster. Well past any real team, and low enough that a
	// malformed roster cannot ask the client to look up hundreds of skins per row.
	public static final int MAX_MEMBERS = 16;

	// Server -> client.
	public static final byte BOARD_CREATE = 0x01;
	public static final byte BOARD_SNAPSHOT = 0x02;
	public static final byte BOARD_SELF = 0x03;
	public static final byte BOARD_SHOW = 0x04;
	public static final byte BOARD_REMOVE = 0x05;
	public static final byte HELLO_ACK = 0x06;
	public static final byte BOARD_ROSTER = 0x07;

	// Client -> server.
	public static final byte HELLO = (byte) 0x81;
	public static final byte REQUEST_SYNC = (byte) 0x82;

	private TallyProtocol() {
	}
}

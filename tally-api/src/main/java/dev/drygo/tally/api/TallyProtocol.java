package dev.drygo.tally.api;

// Wire constants shared by the Fabric mod, the Paper plugin and the event cores.
// Packet layouts and sync rules are in docs/PROTOCOL.md.
public final class TallyProtocol {
	// Version is part of the channel name so a future v2 can run alongside v1 instead of
	// stranding older clients mid-season.
	public static final String CHANNEL = "tally:v1";

	public static final int PROTOCOL_VERSION = 1;

	// Content rows. The header sits outside this budget.
	public static final int MAX_ROWS = 12;

	// Rows the elimination zone may take over at the bottom.
	public static final int MAX_ELIMINATED = 4;

	// Server -> client.
	public static final byte BOARD_CREATE = 0x01;
	public static final byte BOARD_SNAPSHOT = 0x02;
	public static final byte BOARD_SELF = 0x03;
	public static final byte BOARD_SHOW = 0x04;
	public static final byte BOARD_REMOVE = 0x05;
	public static final byte HELLO_ACK = 0x06;

	// Client -> server.
	public static final byte HELLO = (byte) 0x81;
	public static final byte REQUEST_SYNC = (byte) 0x82;

	private TallyProtocol() {
	}
}

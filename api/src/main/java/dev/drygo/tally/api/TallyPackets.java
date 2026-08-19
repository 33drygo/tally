package dev.drygo.tally.api;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Plain DataOutputStream over a byte array, never ByteBuf or PacketByteBuf. Those would tie this
// module to one platform, and the point of it is that Paper, Fabric and every event core encode
// to identical bytes.
//
// The instanceof chains below would read better as pattern-matching switches, but this module
// targets Java 17 so the Paper plugin can shade it into a jar that loads on 1.20.x servers.
public final class TallyPackets {
	public static byte[] encode(TallyS2CPacket packet) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (DataOutputStream out = new DataOutputStream(bytes)) {
			out.writeByte(packet.id());

			if (packet instanceof TallyS2CPacket.BoardCreate p) {
				out.writeUTF(p.boardId());
				out.writeUTF(p.themeId());
			} else if (packet instanceof TallyS2CPacket.BoardSnapshot p) {
				out.writeUTF(p.boardId());
				out.writeInt(p.seq());
				out.writeInt(p.totalEntries());
				out.writeInt(p.eliminationCount());
				out.writeByte(p.rows().size());

				for (LeaderboardRow row : p.rows()) {
					writeRow(out, row);
				}
			} else if (packet instanceof TallyS2CPacket.BoardSelf p) {
				out.writeUTF(p.boardId());
				out.writeInt(p.seq());
				out.writeBoolean(p.present());

				if (p.present()) {
					writeRow(out, p.row());
				}
			} else if (packet instanceof TallyS2CPacket.BoardShow p) {
				out.writeUTF(p.boardId());
			} else if (packet instanceof TallyS2CPacket.BoardRemove p) {
				out.writeUTF(p.boardId());
			} else if (packet instanceof TallyS2CPacket.BoardRoster p) {
				out.writeUTF(p.boardId());
				out.writeByte(p.members().size());

				for (Map.Entry<String, List<UUID>> entry : p.members().entrySet()) {
					out.writeUTF(entry.getKey());
					out.writeByte(entry.getValue().size());

					for (UUID member : entry.getValue()) {
						out.writeLong(member.getMostSignificantBits());
						out.writeLong(member.getLeastSignificantBits());
					}
				}
			} else if (packet instanceof TallyS2CPacket.HelloAck p) {
				out.writeInt(p.protocolVersion());
			} else {
				// Unreachable while the interface stays sealed, but a new variant would otherwise
				// encode to a bare id byte and be decoded as a truncated packet.
				throw new TallyProtocolException("no encoder for " + packet.getClass().getName());
			}
		} catch (IOException e) {
			throw new TallyProtocolException("failed to encode " + packet.getClass().getSimpleName(), e);
		}

		return bytes.toByteArray();
	}

	public static byte[] encode(TallyC2SPacket packet) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (DataOutputStream out = new DataOutputStream(bytes)) {
			out.writeByte(packet.id());

			if (packet instanceof TallyC2SPacket.Hello p) {
				out.writeInt(p.protocolVersion());
			} else if (packet instanceof TallyC2SPacket.RequestSync p) {
				out.writeUTF(p.boardId());
			} else {
				throw new TallyProtocolException("no encoder for " + packet.getClass().getName());
			}
		} catch (IOException e) {
			throw new TallyProtocolException("failed to encode " + packet.getClass().getSimpleName(), e);
		}

		return bytes.toByteArray();
	}

	public static TallyS2CPacket decodeS2C(byte[] data) {
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
			byte id = in.readByte();

			return switch (id) {
				case TallyProtocol.BOARD_CREATE -> new TallyS2CPacket.BoardCreate(in.readUTF(), in.readUTF());
				case TallyProtocol.BOARD_SNAPSHOT -> {
					String boardId = in.readUTF();
					int seq = in.readInt();
					int totalEntries = in.readInt();
					int eliminationCount = in.readInt();
					int rowCount = in.readUnsignedByte();

					List<LeaderboardRow> rows = new ArrayList<>(rowCount);

					for (int i = 0; i < rowCount; i++) {
						rows.add(readRow(in));
					}

					yield new TallyS2CPacket.BoardSnapshot(boardId, seq, totalEntries, eliminationCount, rows);
				}
				case TallyProtocol.BOARD_SELF -> {
					String boardId = in.readUTF();
					int seq = in.readInt();
					LeaderboardRow row = in.readBoolean() ? readRow(in) : null;

					yield new TallyS2CPacket.BoardSelf(boardId, seq, row);
				}
				case TallyProtocol.BOARD_SHOW -> new TallyS2CPacket.BoardShow(in.readUTF());
				case TallyProtocol.BOARD_REMOVE -> new TallyS2CPacket.BoardRemove(in.readUTF());
				case TallyProtocol.BOARD_ROSTER -> {
					String boardId = in.readUTF();
					int entryCount = in.readUnsignedByte();

					Map<String, List<UUID>> members = new LinkedHashMap<>(entryCount);

					for (int entry = 0; entry < entryCount; entry++) {
						String entryId = in.readUTF();
						int memberCount = in.readUnsignedByte();

						// Checked before the loop rather than by the record afterwards: an
						// oversized count would otherwise have us allocate and read it first.
						if (memberCount > TallyProtocol.MAX_MEMBERS) {
							throw new TallyProtocolException("entry '" + entryId + "' lists " + memberCount
									+ " members, more than the " + TallyProtocol.MAX_MEMBERS + " a roster allows");
						}

						List<UUID> uuids = new ArrayList<>(memberCount);

						for (int member = 0; member < memberCount; member++) {
							uuids.add(new UUID(in.readLong(), in.readLong()));
						}

						members.put(entryId, uuids);
					}

					yield new TallyS2CPacket.BoardRoster(boardId, members);
				}
				case TallyProtocol.HELLO_ACK -> new TallyS2CPacket.HelloAck(in.readInt());
				default -> throw new TallyProtocolException("unknown server-to-client packet id " + id);
			};
		} catch (IOException e) {
			throw new TallyProtocolException("malformed server-to-client packet", e);
		} catch (IllegalArgumentException e) {
			// The records validate their own invariants, and everything on the wire can violate
			// them: rowCount is an unsigned byte, so 13..255 is one edit away in a buggy core.
			// Wrapped so a receiver has one exception to catch and discard the packet on, rather
			// than an IllegalArgumentException escaping into the game's generic error handling.
			throw new TallyProtocolException("invalid server-to-client packet: " + e.getMessage(), e);
		}
	}

	public static TallyC2SPacket decodeC2S(byte[] data) {
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
			byte id = in.readByte();

			return switch (id) {
				case TallyProtocol.HELLO -> new TallyC2SPacket.Hello(in.readInt());
				case TallyProtocol.REQUEST_SYNC -> new TallyC2SPacket.RequestSync(in.readUTF());
				default -> throw new TallyProtocolException("unknown client-to-server packet id " + id);
			};
		} catch (IOException e) {
			throw new TallyProtocolException("malformed client-to-server packet", e);
		} catch (IllegalArgumentException e) {
			// Nothing decoded here validates today. Kept symmetrical with decodeS2C so a future
			// packet that does validate cannot quietly reintroduce the escape.
			throw new TallyProtocolException("invalid client-to-server packet: " + e.getMessage(), e);
		}
	}

	private static void writeRow(DataOutputStream out, LeaderboardRow row) throws IOException {
		out.writeUTF(row.entryId());
		out.writeInt(row.rank());
		out.writeUTF(row.name());
		out.writeLong(row.value());
		out.writeBoolean(row.hasDisplay());

		if (row.hasDisplay()) {
			out.writeUTF(row.display());
		}

		RowIcon icon = row.icon();
		out.writeByte(icon.id());

		if (icon instanceof RowIcon.PlayerHead head) {
			out.writeLong(head.uuid().getMostSignificantBits());
			out.writeLong(head.uuid().getLeastSignificantBits());
		} else if (icon instanceof RowIcon.Texture texture) {
			out.writeUTF(texture.identifier());
		}
		// None carries nothing beyond its id byte.
	}

	private static LeaderboardRow readRow(DataInputStream in) throws IOException {
		String entryId = in.readUTF();
		int rank = in.readInt();
		String name = in.readUTF();
		long value = in.readLong();
		String display = in.readBoolean() ? in.readUTF() : null;

		byte iconType = in.readByte();

		RowIcon icon = switch (iconType) {
			case RowIcon.NONE_ID -> RowIcon.none();
			case RowIcon.PLAYER_HEAD_ID -> RowIcon.playerHead(new UUID(in.readLong(), in.readLong()));
			case RowIcon.TEXTURE_ID -> RowIcon.texture(in.readUTF());
			default -> throw new TallyProtocolException("unknown icon type " + iconType);
		};

		return new LeaderboardRow(entryId, rank, name, value, display, icon);
	}

	private TallyPackets() {
	}
}

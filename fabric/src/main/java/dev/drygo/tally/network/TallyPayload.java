package dev.drygo.tally.network;

import dev.drygo.tally.api.TallyProtocol;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

// Raw byte array on the tally:v1 channel.
//
// The codec writes and reads unframed, with no length prefix. That is load-bearing: Paper can
// only send raw plugin messages, so anything Fabric wrapped around the payload would make the two
// platforms produce different bytes and force a second client implementation. Never switch this
// to writeByteArray.
public record TallyPayload(byte[] data) implements CustomPayload {
	public static final CustomPayload.Id<TallyPayload> ID =
			new CustomPayload.Id<>(Identifier.of(TallyProtocol.CHANNEL));

	public static final PacketCodec<PacketByteBuf, TallyPayload> CODEC = PacketCodec.of(
			(payload, buf) -> buf.writeBytes(payload.data()),
			buf -> {
				byte[] data = new byte[buf.readableBytes()];
				buf.readBytes(data);

				return new TallyPayload(data);
			});

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}

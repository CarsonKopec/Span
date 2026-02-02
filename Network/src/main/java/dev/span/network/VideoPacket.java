package dev.span.network;

import java.nio.ByteBuffer;

public class VideoPacket {
    public int magic = ProtocolConstants.MAGIC;
    public int streamId;
    public int frameId;
    public short packetId;
    public short packetCount;
    public long pts;
    public short flags;
    public byte[] payload;

    public byte[] toBytes() {
        int maxPayloadSize = ProtocolConstants.MAX_UDP_PACKET_SIZE - 26;
        int actualPayloadSize = Math.min(payload.length, maxPayloadSize);

        ByteBuffer buffer = ByteBuffer.allocate(26 + actualPayloadSize);
        buffer.putInt(magic);
        buffer.putInt(streamId);
        buffer.putInt(frameId);
        buffer.putShort(packetId);
        buffer.putShort(packetCount);
        buffer.putLong(pts);
        buffer.putShort(flags);
        buffer.put(payload, 0, actualPayloadSize);

        byte[] result = new byte[buffer.position()];
        buffer.flip();
        buffer.get(result);
        return result;
    }
}
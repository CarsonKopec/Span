package dev.span.network;

import java.nio.ByteBuffer;
import java.util.BitSet;

public class FrameAssembly {
    public final int frameId;
    public final long pts;
    public final int totalPackets;
    private final byte[][] packets;
    private final BitSet received;

    private long firstPacketTime;

    public FrameAssembly(int frameId, long pts, int totalPackets) {
        this.frameId = frameId;
        this.pts = pts;
        this.totalPackets = totalPackets;
        this.packets = new byte[totalPackets][];
        this.received = new BitSet(totalPackets);
        this.firstPacketTime = System.currentTimeMillis();
    }

    public void addPacket(short packetId, byte[] data) {
        if (packetId >= totalPackets || packetId < 0) return;
        packets[packetId] = data.clone();
        received.set(packetId);
    }

    public boolean isComplete() {
        return received.cardinality() == totalPackets;
    }

    public boolean hasMissingPackets() {
        return received.cardinality() < totalPackets;
    }

    public int getMissingPacketCount() {
        return totalPackets - received.cardinality();
    }

    public ByteBuffer assembleFrame() {
        int totalSize = 0;
        for (byte[] packet : packets) {
            if (packet != null) {
                totalSize += packet.length;
            }
        }

        ByteBuffer frame = ByteBuffer.allocate(totalSize);
        for (int i = 0; i < packets.length; i++) {
            if (packets[i] != null) {
                frame.put(packets[i]);
            } else {
                System.err.println("ERROR: Missing packet " + i + "/" + totalPackets + " in frame " + frameId);
            }
        }
        frame.flip();
        return frame;
    }

    public boolean isExpired(long timeoutMs) {
        return System.currentTimeMillis() - firstPacketTime > timeoutMs;
    }
}
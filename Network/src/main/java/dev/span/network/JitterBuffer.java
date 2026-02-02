package dev.span.network;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class JitterBuffer {
    private final ConcurrentHashMap<Integer, FrameAssembly> frames = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<FrameAssembly> readyFrames = new ConcurrentLinkedQueue<>();
    private final long frameTimeoutMs;

    public JitterBuffer(long frameTimeoutMs) {
        this.frameTimeoutMs = frameTimeoutMs;
    }

    public void addPacket(VideoPacket packet) {
        frames.compute(packet.frameId, (id, assembly) -> {
            if (assembly == null) {
                assembly = new FrameAssembly(packet.frameId, packet.pts, packet.packetCount);
            }
            assembly.addPacket(packet.packetId, packet.payload);
            if (assembly.isComplete()) {
                readyFrames.add(assembly);
                return null; // remove from map once complete
            }
            return assembly;
        });
    }

    public FrameAssembly pollReadyFrame() {
        return readyFrames.poll();
    }

    public void cleanupExpiredFrames() {
        frames.entrySet().removeIf(entry -> entry.getValue().isExpired(frameTimeoutMs));
    }
}

package dev.span.network;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.ByteBuffer;

public class UdpReceiver implements Runnable {
    private final DatagramSocket socket;
    private final JitterBuffer jitterBuffer;
    private volatile boolean running = true;

    public UdpReceiver(int port, JitterBuffer jitterBuffer) throws Exception {
        this.socket = new DatagramSocket(port);
        this.jitterBuffer = jitterBuffer;
    }

    @Override
    public void run() {
        byte[] buffer = new byte[ProtocolConstants.MAX_UDP_PACKET_SIZE];
        while (running) {
            try {
                DatagramPacket dp = new DatagramPacket(buffer, buffer.length);
                socket.receive(dp);

                ByteBuffer bb = ByteBuffer.wrap(dp.getData(), 0, dp.getLength());
                VideoPacket packet = new VideoPacket();
                packet.magic = bb.getInt();
                packet.streamId = bb.getInt();
                packet.frameId = bb.getInt();
                packet.packetId = bb.getShort();
                packet.packetCount = bb.getShort();
                packet.pts = bb.getLong();
                packet.flags = bb.getShort();
                int payloadLength = dp.getLength() - 26;
                packet.payload = new byte[payloadLength];
                bb.get(packet.payload);

                jitterBuffer.addPacket(packet);

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        socket.close();
    }

    public void stop() {
        running = false;
    }
}

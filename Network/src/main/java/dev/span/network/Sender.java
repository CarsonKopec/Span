package dev.span.network;

import dev.span.sender.capture.DxgiNvencCapture;
import dev.span.utils.Args;

public class Sender {

    public static void run(String[] args) throws Exception {
        Args a = new Args(args);

        String host = a.get("--host", "127.0.0.1");
        int port = a.getInt("--port", 5555);
        int screen = a.getInt("--screen", 0);
        int width = a.getInt("--width", 1920);
        int height = a.getInt("--height", 1080);
        int fps = a.getInt("--fps", 60);
        int streamId = a.getInt("--stream-id", 1);
        boolean printFirstFrame = a.has("--print-first-frame");

        System.out.println("Sender config:");
        System.out.println("  Target: " + host + ":" + port);
        System.out.println("  Screen: " + screen);
        System.out.println("  Resolution: " + width + "x" + height);
        System.out.println("  FPS: " + fps);
        System.out.println("  Stream ID: " + streamId);

        DxgiNvencCapture capture = new DxgiNvencCapture();
        if (!capture.init(screen, width, height, fps)) {
            throw new RuntimeException("Failed to initialize DXGI/NVENC");
        }

        UdpSender sender = new UdpSender(host, port);

        int frameId = 0;
        boolean firstFrame = true;

        final int maxPayload =
                ProtocolConstants.MAX_UDP_PACKET_SIZE - 26;

        long frameDelayMs = Math.max(1, 1000 / fps);

        System.out.println("Sender started");

        while (true) {
            byte[] encoded = capture.captureFrame();

            if (encoded != null && encoded.length > 0) {

                if (firstFrame && printFirstFrame) {
                    System.out.println("FIRST FRAME SIZE: " + encoded.length);
                    System.out.print("First bytes: ");
                    for (int i = 0; i < Math.min(20, encoded.length); i++) {
                        System.out.printf("%02X ", encoded[i]);
                    }
                    System.out.println();
                    firstFrame = false;
                }

                int packets =
                        (encoded.length + maxPayload - 1) / maxPayload;

                for (int i = 0; i < packets; i++) {
                    int start = i * maxPayload;
                    int len = Math.min(maxPayload, encoded.length - start);

                    byte[] payload = new byte[len];
                    System.arraycopy(encoded, start, payload, 0, len);

                    VideoPacket packet = new VideoPacket();
                    packet.streamId = streamId;
                    packet.frameId = frameId;
                    packet.packetId = (short) i;
                    packet.packetCount = (short) packets;
                    packet.pts = System.nanoTime();
                    packet.flags = (short)
                            (i == 0
                                    ? ProtocolConstants.FLAG_KEYFRAME
                                    : ProtocolConstants.FLAG_DELTA);
                    packet.payload = payload;

                    sender.send(packet);
                }

                frameId++;
            }

            Thread.sleep(frameDelayMs);
        }
    }
}

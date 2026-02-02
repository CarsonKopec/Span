package dev.span.network;

import dev.span.utils.Args;
import org.bytedeco.javacv.*;
import org.bytedeco.javacpp.*;
import org.bytedeco.ffmpeg.avcodec.*;
import org.bytedeco.ffmpeg.avutil.*;
import org.bytedeco.ffmpeg.swscale.*;

import static org.bytedeco.ffmpeg.global.avcodec.*;
import static org.bytedeco.ffmpeg.global.avutil.*;
import static org.bytedeco.ffmpeg.global.swscale.*;

import java.nio.ByteBuffer;
import javax.swing.SwingUtilities;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

public class Receiver {

    public static void run(String[] args) throws Exception {
        Args a = new Args(args);

        int port = a.getInt("--port", 5555);
        int width = a.getInt("--width", 1920);
        int height = a.getInt("--height", 1080);
        int timeout = a.getInt("--timeout", 30);
        boolean skipIncomplete = !a.has("--no-skip");
        String title = a.get("--title", "Screen Share - Live");

        System.out.println("Receiver config:");
        System.out.println("  Port: " + port);
        System.out.println("  Resolution: " + width + "x" + height);
        System.out.println("  Jitter timeout: " + timeout + "ms");
        System.out.println("  Skip incomplete frames: " + skipIncomplete);

        JitterBuffer buffer = new JitterBuffer(timeout);
        UdpReceiver receiver = new UdpReceiver(port, buffer);

        // UI
        final CanvasFrame[] canvasHolder = new CanvasFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            canvasHolder[0] = new CanvasFrame(title);
            canvasHolder[0].setDefaultCloseOperation(javax.swing.JFrame.EXIT_ON_CLOSE);
            canvasHolder[0].setCanvasSize(width, height);
            canvasHolder[0].setVisible(true);
        });
        CanvasFrame canvas = canvasHolder[0];

        // Decoder
        AVCodec codec = avcodec_find_decoder(AV_CODEC_ID_H264);
        if (codec == null) {
            throw new RuntimeException("H264 codec not found");
        }

        AVCodecContext codecContext = avcodec_alloc_context3(codec);
        codecContext.width(width);
        codecContext.height(height);

        if (avcodec_open2(codecContext, codec, (AVDictionary) null) < 0) {
            throw new RuntimeException("Could not open H264 decoder");
        }

        AVPacket packet = av_packet_alloc();
        AVFrame avFrame = av_frame_alloc();
        AVFrame rgbFrame = av_frame_alloc();

        int numBytes = av_image_get_buffer_size(AV_PIX_FMT_BGR24, width, height, 1);
        BytePointer rgbBuffer = new BytePointer(av_malloc(numBytes));
        av_image_fill_arrays(rgbFrame.data(), rgbFrame.linesize(),
                rgbBuffer, AV_PIX_FMT_BGR24, width, height, 1);

        SwsContext sws = sws_getContext(
                width, height, AV_PIX_FMT_YUV420P,
                width, height, AV_PIX_FMT_BGR24,
                SWS_BILINEAR, null, null, (DoublePointer) null
        );

        Thread recvThread = new Thread(receiver, "udp-receiver");
        recvThread.start();

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);

        int received = 0;
        int decoded = 0;

        System.out.println("Receiver started");

        while (canvas.isVisible()) {
            FrameAssembly frame = buffer.pollReadyFrame();
            if (frame != null) {

                if (skipIncomplete && frame.hasMissingPackets()) {
                    System.err.println("Skipping frame " + frame.frameId +
                            " (" + frame.getMissingPacketCount() + " missing packets)");
                    continue;
                }

                ByteBuffer full = frame.assembleFrame();
                byte[] data = new byte[full.remaining()];
                full.get(data);

                BytePointer ptr = new BytePointer(data);
                packet.data(ptr);
                packet.size(data.length);

                int ret = avcodec_send_packet(codecContext, packet);
                if (ret < 0) {
                    ptr.deallocate();
                    continue;
                }

                while (ret >= 0) {
                    ret = avcodec_receive_frame(codecContext, avFrame);
                    if (ret == AVERROR_EAGAIN() || ret == AVERROR_EOF()) break;
                    if (ret < 0) break;

                    sws_scale(sws, avFrame.data(), avFrame.linesize(),
                            0, height, rgbFrame.data(), rgbFrame.linesize());

                    byte[] imgData = ((DataBufferByte) image.getRaster()
                            .getDataBuffer()).getData();
                    rgbFrame.data(0).position(0).get(imgData, 0, numBytes);

                    canvas.showImage(image);
                    decoded++;
                }

                ptr.deallocate();
                received++;
            }

            buffer.cleanupExpiredFrames();
            Thread.sleep(5);
        }

        System.out.println("Receiver stopped");
        System.out.println("Frames received: " + received);
        System.out.println("Frames decoded: " + decoded);

        receiver.stop();
        canvas.dispose();
        av_frame_free(rgbFrame);
        av_frame_free(avFrame);
        av_packet_free(packet);
        sws_freeContext(sws);
        av_free(rgbBuffer);
        avcodec_free_context(codecContext);
    }
}

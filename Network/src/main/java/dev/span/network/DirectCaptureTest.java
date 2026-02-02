package dev.span.network;

import dev.span.sender.capture.DxgiNvencCapture;

import java.io.FileOutputStream;

public class DirectCaptureTest {
    public static void main(String[] args) throws Exception {
        DxgiNvencCapture capture = new DxgiNvencCapture();

        if (!capture.init(0, 1920, 1080, 30)) {
            System.err.println("Failed to init capture");
            return;
        }

        FileOutputStream fos = new FileOutputStream("direct_capture.h264");

        for (int i = 0; i < 300; i++) {  // 10 seconds
            byte[] frame = capture.captureFrame();
            if (frame != null && frame.length > 0) {
                fos.write(frame);
                System.out.println("Frame " + i + " size: " + frame.length);
            }
            Thread.sleep(33);  // ~30fps
        }

        fos.close();
        capture.shutdown();
        System.out.println("Test complete - check direct_capture.h264 with ffplay");
    }
}

package dev.span.sender.capture;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;

public class DxgiNvencCapture {

    static {
        try {
            String libName = "DxgiNvencCapture.dll";

            try (InputStream in =
                         DxgiNvencCapture.class.getResourceAsStream("/" + libName)) {

                if (in == null) {
                    throw new RuntimeException("Cannot find " + libName + " in resources");
                }

                File temp = Files.createTempFile("DxgiNvencCapture-", ".dll").toFile();
                temp.deleteOnExit();

                try (FileOutputStream out = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                }

                System.load(temp.getAbsolutePath());
            }

        } catch (Exception e) {
            throw new RuntimeException("Failed to load native library", e);
        }
    }

    public native boolean init(int screen, int width, int height, int fps);
    public native byte[] captureFrame();
    public native void shutdown();
}

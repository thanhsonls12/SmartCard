package vn.labaccess.desktop.ui.shared;

import java.awt.image.BufferedImage;
import java.io.IOException;
import javafx.scene.image.WritableImage;
import vn.labaccess.desktop.card.PhotoImage;

public final class PhotoRenderer {
    private PhotoRenderer() {
    }

    public static WritableImage render(byte[] data) {
        return render(data, PhotoImage.FORMAT_JPEG);
    }

    public static WritableImage render(vn.labaccess.desktop.card.PhotoData data) {
        return data == null ? null : render(data.bytes(), data.format());
    }

    public static WritableImage render(byte[] data, byte format) {
        if (data == null) {
            return null;
        }
        try {
            BufferedImage decoded = PhotoImage.decode(data, format);
            WritableImage image = new WritableImage(decoded.getWidth(), decoded.getHeight());
            for (int y = 0; y < decoded.getHeight(); y++) {
                for (int x = 0; x < decoded.getWidth(); x++) {
                    image.getPixelWriter().setArgb(x, y, decoded.getRGB(x, y));
                }
            }
            return image;
        } catch (IOException | IllegalArgumentException failure) {
            return null;
        }
    }
}

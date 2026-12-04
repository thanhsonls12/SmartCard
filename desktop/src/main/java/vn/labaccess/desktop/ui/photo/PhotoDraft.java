package vn.labaccess.desktop.ui.photo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.IIOImage;
import javax.imageio.plugins.jpeg.JPEGImageWriteParam;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import vn.labaccess.desktop.card.PhotoImage;

public final class PhotoDraft {

    private static final int WHITE = 0xFF;

    private PhotoDraft() {
    }

    public static byte[] fromFile(Path file) throws IOException {
        if (Files.size(file) > 20L * 1024 * 1024) {
            throw new IOException("Tệp ảnh vượt 20 MiB");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Không đọc được ảnh: " + file.getFileName());
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels <= 0 || pixels > 20_000_000L) {
                    throw new IOException("Ảnh phải trong giới hạn 20 triệu pixel");
                }
                return fromImage(reader.read(0));
            } finally {
                reader.dispose();
            }
        }
    }

    public static byte[] fromImage(BufferedImage source) {
        if (source == null || (long) source.getWidth() * source.getHeight() > 20_000_000L) {
            throw new IllegalArgumentException("Ảnh không hợp lệ hoặc vượt 20 triệu pixel");
        }
        BufferedImage canvas = new BufferedImage(
                PhotoImage.WIDTH, PhotoImage.HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        try {
            graphics.setColor(new Color(WHITE, WHITE, WHITE));
            graphics.fillRect(0, 0, PhotoImage.WIDTH, PhotoImage.HEIGHT);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            double scale = Math.max(
                    (double) PhotoImage.WIDTH / source.getWidth(),
                    (double) PhotoImage.HEIGHT / source.getHeight());
            int width = (int) Math.ceil(source.getWidth() * scale);
            int height = (int) Math.ceil(source.getHeight() * scale);
            int x = Math.floorDiv(PhotoImage.WIDTH - width, 2);
            int y = Math.floorDiv(PhotoImage.HEIGHT - height, 2);
            graphics.drawImage(source, x, y, width, height, null);
        } finally {
            graphics.dispose();
        }
        try {
            for (int quality = 90; quality >= 80; quality--) {
                byte[] encoded = encode(canvas, quality);
                if (encoded.length <= PhotoImage.LENGTH) {
                    return encoded;
                }
            }
            throw new IllegalArgumentException("Ảnh quá nhiều chi tiết để giữ chất lượng Q80 trong 12 KiB");
        } catch (IOException failure) {
            throw new IllegalArgumentException("Không nén được JPEG", failure);
        }
    }

    private static byte[] encode(BufferedImage image, int quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("JPEG").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            JPEGImageWriteParam params = (JPEGImageWriteParam) writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(quality / 100f);
            params.setOptimizeHuffmanTables(true);
            writer.write(null, new IIOImage(image, null, null), params);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}

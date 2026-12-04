package vn.labaccess.desktop.card;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

public final class PhotoImage {

    public static final int WIDTH = 180;
    public static final int HEIGHT = 240;
    public static final int LENGTH = 12288;
    public static final int BLOCK_LENGTH = 512;
    public static final int RECORD_HEADER_LENGTH = 20;
    public static final int BLOCK_OVERHEAD = 28;
    public static final int CHUNK_MAX_LENGTH = 128;
    static final int BEGIN_DATA_LENGTH = 13;
    static final int ADMIN_PIN_LENGTH = 8;
    static final int OFFSET_FORMAT = 8;
    static final int OFFSET_WIDTH = 9;
    static final int OFFSET_HEIGHT = 10;
    static final int OFFSET_TOTAL = 11;
    public static final byte FORMAT_JPEG = (byte) 0x02;
    static final int FINGERPRINT_BYTES = 4;

    private PhotoImage() {
    }

    static byte[] beginPayload(char[] adminPin, int length) {
        byte[] payload = new byte[BEGIN_DATA_LENGTH];
        for (int index = 0; index < ADMIN_PIN_LENGTH; index++) {
            payload[index] = (byte) adminPin[index];
        }
        payload[OFFSET_FORMAT] = FORMAT_JPEG;
        payload[OFFSET_WIDTH] = (byte) WIDTH;
        payload[OFFSET_HEIGHT] = (byte) HEIGHT;
        payload[OFFSET_TOTAL] = (byte) (length >> 8);
        payload[OFFSET_TOTAL + 1] = (byte) length;
        return payload;
    }

    static byte[] chunk(byte[] image, int offset, int length) {
        return Arrays.copyOfRange(image, offset, offset + length);
    }

    static int chunkLength(int offset) {
        return Math.min(CHUNK_MAX_LENGTH, LENGTH - offset);
    }

    public static boolean validJpeg(byte[] data) {
        try {
            decodeJpeg(data);
            return true;
        } catch (IOException | IllegalArgumentException failure) {
            return false;
        }
    }

    public static BufferedImage decodeJpeg(byte[] data) throws IOException {
        if (data == null || data.length < 4 || data.length > LENGTH
                || (data[0] & 255) != 255 || (data[1] & 255) != 216
                || (data[data.length - 2] & 255) != 255 || (data[data.length - 1] & 255) != 217) {
            throw new IOException("Ảnh JPEG không hợp lệ hoặc vượt 12 KiB");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Không có bộ giải mã JPEG");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                if (!reader.getFormatName().equalsIgnoreCase("JPEG")
                        || reader.getWidth(0) != WIDTH || reader.getHeight(0) != HEIGHT) {
                    throw new IOException("JPEG phải đúng 180 × 240 px");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    public static BufferedImage decode(byte[] data) throws IOException {
        return decode(data, FORMAT_JPEG);
    }

    public static BufferedImage decode(byte[] data, byte format) throws IOException {
        if (format == FORMAT_JPEG) {
            return decodeJpeg(data);
        }
        throw new IOException("Định dạng hoặc độ dài ảnh không được hỗ trợ");
    }

    public static String fingerprint(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            return HexFormat.of().withUpperCase().formatHex(hash, 0, FINGERPRINT_BYTES);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JDK không có SHA-256", exception);
        }
    }

    public static String firstMismatch(byte[] expected, byte[] actual) {
        if (actual == null) {
            return "không có dữ liệu đọc lại";
        }
        if (expected.length != actual.length) {
            return String.format("độ dài lệch: nguồn=%d đọc lại=%d", expected.length, actual.length);
        }
        for (int index = 0; index < expected.length; index++) {
            if (expected[index] != actual[index]) {
                return String.format("lệch tại byte %d: nguồn=%02X đọc lại=%02X",
                        index, expected[index] & 0xFF, actual[index] & 0xFF);
            }
        }
        return null;
    }
}

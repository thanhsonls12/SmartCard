package vn.labaccess.desktop.card;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

public final class EncryptedRecord implements AutoCloseable {

    public static final int HEADER_LENGTH = 14;
    public static final int NONCE_OFFSET = 2;
    public static final int TAG_LENGTH = 16;
    private final byte[] bytes;

    private EncryptedRecord(byte[] bytes) {
        this.bytes = bytes.clone();
    }

    public static EncryptedRecord parse(byte[] bytes, boolean photo) {
        if (photo && bytes != null && bytes.length >= PhotoImage.RECORD_HEADER_LENGTH
                && bytes[0] == 2 && bytes[1] == 2) {
            int length = (bytes[5] & 255) << 8 | bytes[6] & 255;
            int blocks = (length + PhotoImage.BLOCK_LENGTH - 1) / PhotoImage.BLOCK_LENGTH;
            if (bytes[2] != PhotoImage.FORMAT_JPEG || (bytes[3] & 255) != PhotoImage.WIDTH
                    || (bytes[4] & 255) != PhotoImage.HEIGHT || bytes[19] != 9
                    || length <= 0 || length > PhotoImage.LENGTH
                    || bytes.length != PhotoImage.RECORD_HEADER_LENGTH + length
                            + blocks * PhotoImage.BLOCK_OVERHEAD) {
                throw new IllegalArgumentException("Bản ghi JPEG theo khối không hợp lệ");
            }
            return new EncryptedRecord(bytes);
        }
        if (photo) {
            throw new IllegalArgumentException("Bản ghi JPEG theo khối không hợp lệ");
        }
        int minimum = ProfileCodec.MIN_LENGTH;
        int maximum = ProfileCodec.MAX_LENGTH;
        if (bytes == null || bytes.length < HEADER_LENGTH + TAG_LENGTH + minimum
                || bytes.length > HEADER_LENGTH + TAG_LENGTH + maximum
                || bytes[0] != 1 || bytes[1] != 1) {
            throw new IllegalArgumentException("Bản ghi AES-GCM không hợp lệ");
        }
        return new EncryptedRecord(bytes);
    }

    public byte[] bytes() { return bytes.clone(); }
    public int recordVersion() { return bytes[0] & 0xFF; }
    public int algorithmId() { return bytes[1] & 0xFF; }
    public int length() { return bytes.length; }
    public int ciphertextLength() { return plaintextLength(); }
    public int tagOffset() { return chunked() ? PhotoImage.RECORD_HEADER_LENGTH + 12
            + Math.min(PhotoImage.BLOCK_LENGTH, plaintextLength()) : bytes.length - TAG_LENGTH; }
    public String nonceHex() { return chunked()
            ? hex(bytes, PhotoImage.RECORD_HEADER_LENGTH, PhotoImage.RECORD_HEADER_LENGTH + 12)
                : hex(bytes, NONCE_OFFSET, HEADER_LENGTH); }
    public String tagHex() { return hex(bytes, tagOffset(), tagOffset() + TAG_LENGTH); }
    public String ciphertextHex() { return HexFormat.of().withUpperCase().formatHex(ciphertext()); }
    public String ciphertextHash() { return sha256(ciphertext()); }
    public String recordHash() { return sha256(bytes); }

    public boolean chunked() { return bytes[0] == 2 && bytes[1] == 2; }
    public int plaintextLength() { return chunked() ? (bytes[5] & 255) << 8 | bytes[6] & 255
            : bytes.length - HEADER_LENGTH - TAG_LENGTH; }
    public int blockCount() { return chunked() ? (plaintextLength() + PhotoImage.BLOCK_LENGTH - 1)
            / PhotoImage.BLOCK_LENGTH : 1; }
    private byte[] ciphertext() {
        if (!chunked()) { return Arrays.copyOfRange(bytes, HEADER_LENGTH, tagOffset()); }
        byte[] result = new byte[plaintextLength()];
        for (int block = 0; block < blockCount(); block++) {
            int count = Math.min(PhotoImage.BLOCK_LENGTH, result.length - block * PhotoImage.BLOCK_LENGTH);
            int offset = PhotoImage.RECORD_HEADER_LENGTH + block * (PhotoImage.BLOCK_LENGTH
                    + PhotoImage.BLOCK_OVERHEAD) + 12;
            System.arraycopy(bytes, offset, result, block * PhotoImage.BLOCK_LENGTH, count);
        }
        return result;
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("JDK thiếu SHA-256", failure);
        }
    }

    public static String hex(byte[] bytes, int start, int end) {
        return HexFormat.of().withUpperCase().formatHex(bytes, start, end);
    }

    @Override
    public void close() {
        Arrays.fill(bytes, (byte) 0);
    }
}

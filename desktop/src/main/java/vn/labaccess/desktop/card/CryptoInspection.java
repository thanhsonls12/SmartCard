package vn.labaccess.desktop.card;

import java.time.Instant;
import java.util.Arrays;

public final class CryptoInspection implements AutoCloseable {
    private final String cardId;
    private final boolean photo;
    private final EncryptedRecord record;
    private final byte[] plaintext;
    private final byte[] original;
    private final Instant readAt;
    private final int sw;

    CryptoInspection(String cardId, boolean photo, EncryptedRecord record,
            byte[] plaintext, byte[] original, int sw) {
        this.cardId = cardId;
        this.photo = photo;
        this.record = record;
        this.plaintext = plaintext.clone();
        this.original = original == null ? null : original.clone();
        this.readAt = Instant.now();
        this.sw = sw;
    }

    public String cardId() { return cardId; }
    public boolean photo() { return photo; }
    public EncryptedRecord record() { return record; }
    public byte[] plaintext() { return plaintext.clone(); }
    public byte[] original() { return original == null ? null : original.clone(); }
    public Instant readAt() { return readAt; }
    public int sw() { return sw; }
    public String comparison() {
        return original == null ? "NOT AVAILABLE" : Arrays.equals(original, plaintext) ? "MATCH" : "MISMATCH";
    }

    @Override
    public void close() {
        record.close();
        Arrays.fill(plaintext, (byte) 0);
        if (original != null) {
            Arrays.fill(original, (byte) 0);
        }
    }
}

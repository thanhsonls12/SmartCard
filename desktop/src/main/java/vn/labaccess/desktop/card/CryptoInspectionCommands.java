package vn.labaccess.desktop.card;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import javax.smartcardio.CardException;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import vn.labaccess.desktop.transport.ApduActivity;
import vn.labaccess.desktop.transport.CardTransport;

public final class CryptoInspectionCommands {

    public static final int INS_PROFILE_RECORD = 0x43;
    public static final int INS_PHOTO_RECORD = 0x44;
    public static final int INS_PHOTO_META = 0x45;
    public static final int INS_VERIFY_COPY = 0x46;
    private static final int CHUNK_LENGTH = 128;
    private final CardGateway gateway;
    private final CardTransport transport;
    private Snapshot profileSnapshot;
    private Snapshot photoSnapshot;
    private volatile long revision;

    private record Snapshot(String cardId, String recordHash, byte[] plaintext) {
        void clear() { Arrays.fill(plaintext, (byte) 0); }
    }

    public record PersistenceBaseline(String cardId, boolean photo, String recordHash,
            String ciphertextHash, long revision, Instant readAt) {
    }

    public record TamperResult(int offset, int before, int after, int controlSw, int controlLength,
            int sw, int responseLength, boolean originalUnchanged, byte[] original, byte[] modified)
            implements AutoCloseable {
        @Override
        public void close() {
            Arrays.fill(original, (byte) 0);
            Arrays.fill(modified, (byte) 0);
        }
        public boolean detected() {
            return controlSw == Sw.OK && controlLength == 2 && sw == Sw.INTERNAL_ERROR
                    && responseLength == 0 && originalUnchanged;
        }
    }

    public record NonceResult(boolean photo, EncryptedRecord first, EncryptedRecord second,
            byte[] firstPlaintext, byte[] secondPlaintext, int firstSw, int secondSw) implements AutoCloseable {
        public boolean matches() { return Arrays.equals(firstPlaintext, secondPlaintext); }
        public boolean noncesDiffer() { return !first.nonceHex().equals(second.nonceHex()); }
        public boolean ciphertextsDiffer() { return !first.ciphertextHex().equals(second.ciphertextHex()); }
        public boolean verified() { return firstSw == Sw.OK && secondSw == Sw.OK; }
        @Override
        public void close() {
            first.close();
            second.close();
            Arrays.fill(firstPlaintext, (byte) 0);
            Arrays.fill(secondPlaintext, (byte) 0);
        }
    }

    CryptoInspectionCommands(CardGateway gateway, CardTransport transport) {
        this.gateway = gateway;
        this.transport = transport;
    }

    public static boolean enabled() { return Boolean.getBoolean("labaccess.cryptoInspector"); }
    public long revision() { return revision; }
    public List<ApduActivity> activity() { return transport.activity(); }

    public synchronized void clear() {
        if (profileSnapshot != null) { profileSnapshot.clear(); }
        if (photoSnapshot != null) { photoSnapshot.clear(); }
        profileSnapshot = null;
        photoSnapshot = null;
        revision++;

    }

    private void requireReady() {
        if (!enabled()) { throw new IllegalStateException("Crypto Inspector chưa được bật"); }
        if (!gateway.isReady() || gateway.status() == null
                || gateway.status().lifecycle() != CardLifecycle.ISSUED) {
            throw new IllegalStateException("Cần kết nối và nhận diện thẻ ISSUED");
        }
    }

    private void authorize(char[] pin) throws CardException {
        CardOperationResult verified = gateway.verifyStudentPin(pin);
        if (!verified.ok()) {
            clear();
            throw new CardException("Xác thực bị từ chối; không đọc dữ liệu. SW="
                    + String.format("%04X", gateway.lastPinSw()));
        }
    }

    private ResponseAPDU readAuthorized(char[] pin, int ins, int offset, int le) throws CardException {
        authorize(pin);
        int p1 = (offset >>> 8) & 0xFF;
        int p2 = offset & 0xFF;
        return transport.transmit(ins >= INS_PROFILE_RECORD && ins <= INS_VERIFY_COPY
                ? new CommandAPDU(CardProtocol.CLA_APPLICATION, ins, p1, p2, new byte[] {0}, le)
                : new CommandAPDU(CardProtocol.CLA_APPLICATION, ins, p1, p2, le));
    }

    private static byte[] requireResponse(ResponseAPDU response) throws CardException {
        if (response.getSW() != Sw.OK) {
            throw new CardException(String.format("Applet từ chối: SW=%04X, response=%d byte",
                    response.getSW(), response.getData().length));
        }
        return response.getData();
    }

    public EncryptedRecord readRecord(char[] pin, boolean photo) throws CardException {
        requireReady();
        byte[] metadata = requireResponse(readAuthorized(pin, photo ? INS_PHOTO_META : 0x40, 0, 256));
        if (metadata.length != 65 || metadata[0] != (photo ? 2 : 1) || metadata[1] != (photo ? 2 : 1)
                || metadata[2] != 2) {
            throw new CardException("Metadata mật mã không hợp lệ");
        }
        int length = ((metadata[3] & 0xFF) << 8) | (metadata[4] & 0xFF);
        if (photo ? length <= 0 || length > PhotoImage.LENGTH : length < ProfileCodec.MIN_LENGTH
                || length > ProfileCodec.MAX_LENGTH) {
            throw new CardException("Độ dài ciphertext ngoài giới hạn");
        }
        byte[] bytes = new byte[photo ? PhotoImage.RECORD_HEADER_LENGTH + length
                + ((length + PhotoImage.BLOCK_LENGTH - 1) / PhotoImage.BLOCK_LENGTH) * PhotoImage.BLOCK_OVERHEAD
                : length + EncryptedRecord.HEADER_LENGTH + EncryptedRecord.TAG_LENGTH];
        try {
            for (int offset = 0; offset < bytes.length;) {
                int requested = Math.min(CHUNK_LENGTH, bytes.length - offset);
                byte[] part = requireResponse(readAuthorized(pin,
                        photo ? INS_PHOTO_RECORD : INS_PROFILE_RECORD, offset, requested));
                if (part.length != requested) { throw new CardException("Chunk bản mã thiếu dữ liệu"); }
                System.arraycopy(part, 0, bytes, offset, part.length);
                offset += part.length;
            }
            EncryptedRecord record = EncryptedRecord.parse(bytes, photo);
            String hash = EncryptedRecord.hex(metadata, 33, 65);
            if (!record.ciphertextHash().equals(hash)
                    || !record.nonceHex().equals(EncryptedRecord.hex(metadata, 5, 17))
                    || !record.tagHex().equals(EncryptedRecord.hex(metadata, 17, 33))) {
                record.close();
                throw new CardException("Metadata và bản mã không cùng bản ghi — không hiển thị PASS");
            }
            return record;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private record PlaintextRead(byte[] bytes, int sw) { }

    private PlaintextRead readPlaintext(char[] pin, boolean photo) throws CardException {
        if (!photo) {
            ResponseAPDU response = readAuthorized(pin, 0x31, 0, 256);
            byte[] bytes = requireResponse(response);
            if (!ProfileCodec.parse(bytes).ok()) {
                Arrays.fill(bytes, (byte) 0);
                throw new CardException("Plaintext hồ sơ sai schema");
            }
            return new PlaintextRead(bytes, response.getSW());
        }
        authorize(pin);
        try (EncryptedRecord record = readRecord(pin, true)) {
            return readPhotoPlaintext(pin, record.plaintextLength());
        }
    }

    private PlaintextRead readPhotoPlaintext(char[] pin, int length) throws CardException {
        authorize(pin);
        byte[] bytes = new byte[length];
        boolean complete = false;
        int sw = -1;
        try {
            for (int offset = 0; offset < bytes.length;) {
                int requested = Math.min(CHUNK_LENGTH, bytes.length - offset);
                ResponseAPDU response = transport.transmit(new CommandAPDU(CardProtocol.CLA_APPLICATION,
                        0x34, offset >>> 8, offset & 0xFF, requested));
                byte[] part = requireResponse(response);
                try {
                    if (part.length != requested) {
                        throw new CardException("Chunk plaintext ảnh thiếu dữ liệu");
                    }
                    System.arraycopy(part, 0, bytes, offset, part.length);
                    offset += part.length;
                    sw = response.getSW();
                } finally {
                    Arrays.fill(part, (byte) 0);
                }
            }
            complete = true;
            return new PlaintextRead(bytes, sw);
        } finally {
            if (!complete) {
                Arrays.fill(bytes, (byte) 0);
            }
        }
    }

    public CryptoInspection inspect(char[] pin, boolean photo) throws CardException {
        requireReady();
        EncryptedRecord record = null;
        byte[] plaintext = null;
        try {
            record = readRecord(pin, photo);
            PlaintextRead read = readPlaintext(pin, photo);
            plaintext = read.bytes();
            try (EncryptedRecord after = readRecord(pin, photo)) {
                if (!record.recordHash().equals(after.recordHash())) {
                    throw new CardException("Bản ghi đổi trong lúc kiểm chứng");
                }
            }
            Snapshot snapshot = photo ? photoSnapshot : profileSnapshot;
            String cardId = gateway.status().cardId();
            byte[] original = snapshot != null && snapshot.cardId().equals(cardId)
                    && snapshot.recordHash().equals(record.recordHash()) ? snapshot.plaintext() : null;
            CryptoInspection result = new CryptoInspection(cardId, photo, record, plaintext, original, read.sw());
            record = null;
            return result;
        } catch (CardException | RuntimeException failure) {
            clear();
            throw failure;
        } finally {
            if (plaintext != null) { Arrays.fill(plaintext, (byte) 0); }
            if (record != null) { record.close(); }
        }
    }

    void capturePersonalization(byte[] plaintext, char[] pin) {
        try (EncryptedRecord record = readRecord(pin, false)) {
            if (profileSnapshot != null) { profileSnapshot.clear(); }
            profileSnapshot = new Snapshot(gateway.status().cardId(), record.recordHash(), plaintext.clone());
        } catch (CardException | RuntimeException failure) {
            clear();
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    public CryptoInspection rewriteSame(char[] pin, char[] adminPin, boolean photo) throws CardException {
        try (CryptoInspection before = inspect(pin, photo)) {
            byte[] input = before.plaintext();
            try {
                if (photo) {
                    CardOperationResult write = gateway.replacePhoto(input, adminPin);
                    if (!write.ok()) { throw new CardException("Ghi ảnh bị từ chối"); }
                } else {
                    Profile profile = ProfileCodec.parse(input).profile();
                    ProfileEditRequest request = new ProfileEditRequest(profile.studentId(),
                            profile.displayName(), profile.classCode());
                    byte[] actual = ProfileCodec.plaintext(profile.studentId(), profile.displayName(),
                            profile.classCode());
                    try {
                        if (!Arrays.equals(actual, input)) {
                            throw new CardException("Codec lần ghi không giữ nguyên plaintext");
                        }
                    } finally {
                        Arrays.fill(actual, (byte) 0);
                    }
                    CardProfileUpdateCommands.IdentityWrite write = gateway.updateIdentity(request, adminPin,
                            java.util.HexFormat.of().parseHex(before.record().nonceHex()));
                    if (!write.result().ok()) { throw new CardException("Ghi hồ sơ bị từ chối"); }
                }
                try (EncryptedRecord stored = readRecord(pin, photo)) {
                    Snapshot captured = new Snapshot(gateway.status().cardId(), stored.recordHash(), input.clone());
                    if (photo) {
                        if (photoSnapshot != null) { photoSnapshot.clear(); }
                        photoSnapshot = captured;
                    } else {
                        if (profileSnapshot != null) { profileSnapshot.clear(); }
                        profileSnapshot = captured;
                    }
                }
                return inspect(pin, photo);
            } finally {
                Arrays.fill(input, (byte) 0);
            }
        } catch (CardException | RuntimeException failure) {
            clear();
            throw failure;
        }
    }

    private ResponseAPDU verifyCopy(char[] pin, boolean photo, int offset, boolean flip) throws CardException {
        authorize(pin);
        byte[] request = {(byte) (photo ? 1 : 0), (byte) (offset >>> 8), (byte) offset, (byte) (flip ? 1 : 0)};
        return transport.transmit(new CommandAPDU(CardProtocol.CLA_APPLICATION,
                INS_VERIFY_COPY, 0, 0, request, 2));
    }

    public TamperResult tamper(char[] pin, boolean photo, int offset) throws CardException {
        try (EncryptedRecord before = readRecord(pin, photo)) {
            if (offset < EncryptedRecord.NONCE_OFFSET || offset >= before.length()) {
                throw new IllegalArgumentException("Offset ngoài nonce/ciphertext/tag");
            }
            ResponseAPDU control = verifyCopy(pin, photo, offset, false);
            ResponseAPDU changed = verifyCopy(pin, photo, offset, true);
            try (EncryptedRecord after = readRecord(pin, photo)) {
                byte[] bytes = before.bytes();
                int value = bytes[offset] & 0xFF;
                byte[] modified = bytes.clone();
                modified[offset] ^= 1;
                return new TamperResult(offset, value, value ^ 1, control.getSW(), control.getData().length,
                        changed.getSW(), changed.getData().length, before.recordHash().equals(after.recordHash()),
                        bytes, modified);
            }
        }
    }

    public NonceResult compareNonces(char[] pin, char[] adminPin, boolean photo) throws CardException {
        requireReady();
        EncryptedRecord first = null;
        EncryptedRecord second = null;
        byte[] firstPlaintext = null;
        byte[] secondPlaintext = null;
        try {
            int firstSw;
            try (CryptoInspection before = inspect(pin, photo)) {
                first = EncryptedRecord.parse(before.record().bytes(), photo);
                firstPlaintext = before.plaintext();
                firstSw = before.sw();
            }
            int secondSw;
            try (CryptoInspection after = rewriteSame(pin, adminPin, photo)) {
                second = EncryptedRecord.parse(after.record().bytes(), photo);
                secondPlaintext = after.plaintext();
                secondSw = after.sw();
            }
            NonceResult result = new NonceResult(photo, first, second, firstPlaintext, secondPlaintext,
                    firstSw, secondSw);
            first = null;
            second = null;
            firstPlaintext = null;
            secondPlaintext = null;
            return result;
        } catch (CardException | RuntimeException failure) {
            clear();
            throw failure;
        } finally {
            if (first != null) { first.close(); }
            if (second != null) { second.close(); }
            if (firstPlaintext != null) { Arrays.fill(firstPlaintext, (byte) 0); }
            if (secondPlaintext != null) { Arrays.fill(secondPlaintext, (byte) 0); }
        }
    }

    public PersistenceBaseline baseline(char[] pin, boolean photo) throws CardException {
        try (EncryptedRecord record = readRecord(pin, photo)) {
            return new PersistenceBaseline(gateway.status().cardId(), photo, record.recordHash(),
                    record.ciphertextHash(), gateway.connectionEpoch(), Instant.now());
        }
    }

    public String comparePersistence(char[] pin, PersistenceBaseline before) throws CardException {
        requireReady();
        if (before == null || before.revision() == gateway.connectionEpoch()) {
            return "CHƯA KIỂM — cần ngắt và kết nối/nhận diện lại";
        }
        if (!before.cardId().equals(gateway.status().cardId())) {
            return "KHÁC THẺ — không so sánh";
        }
        try (EncryptedRecord now = readRecord(pin, before.photo())) {
            return before.recordHash().equals(now.recordHash()) ? "MATCH — đọc APDU mới; không dùng cache"
                    : "MISMATCH — bản ghi đã thay đổi";
        }
    }
}

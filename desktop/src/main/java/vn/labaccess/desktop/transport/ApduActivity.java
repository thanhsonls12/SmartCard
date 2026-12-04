package vn.labaccess.desktop.transport;

public record ApduActivity(int cla, int ins, int p1, int p2, int lc, int le,
        int sw, int responseLength, long elapsedNanos) {

    public String display() {
        String status = sw < 0 ? "không có response" : String.format("%04X", sw);
        return String.format("%s CLA=%02X INS=%02X P1=%02X P2=%02X Lc=%d Le=%d SW=%s len=%d %.2f ms",
                commandName(), cla, ins, p1, p2, lc, le, status, responseLength, elapsedNanos / 1_000_000.0);
    }

    public String commandName() {
        return switch (ins) {
            case 0x20 -> "VERIFY_STUDENT_PIN [payload loại bỏ]";
            case 0x30 -> "PERSONALIZE [payload loại bỏ]";
            case 0x31 -> "GET_PROFILE";
            case 0x34 -> "PHOTO_READ_CHUNK";
            case 0x40 -> "GET_PROFILE_CRYPTO_META";
            case 0x43 -> "GET_PROFILE_ENCRYPTED_RECORD";
            case 0x44 -> "GET_PHOTO_ENCRYPTED_RECORD";
            case 0x45 -> "GET_PHOTO_CRYPTO_META";
            case 0x46 -> "VERIFY_ENCRYPTED_COPY";
            default -> "APDU [không lưu payload]";
        };
    }
}

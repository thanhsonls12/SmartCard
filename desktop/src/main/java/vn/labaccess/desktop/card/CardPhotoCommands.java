package vn.labaccess.desktop.card;

import java.util.Arrays;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import javax.smartcardio.CardException;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

import vn.labaccess.desktop.transport.CardTransport;

public final class CardPhotoCommands {

    private static final byte INS_PHOTO_BEGIN = (byte) 0x32;
    private static final byte INS_PHOTO_WRITE_CHUNK = (byte) 0x33;
    private static final byte INS_PHOTO_READ_CHUNK = (byte) 0x34;
    private static final byte INS_PHOTO_FINISH = (byte) 0x35;
    private static final byte INS_PHOTO_REPLACE_BEGIN = (byte) 0x36;

    private final CardTransport transport;
    private final PinCheck pinCheck;
    private final IntConsumer responseSwSink;
    private final Supplier<CardStatus> status;

    private volatile PhotoData lastPhoto;
    private boolean photoAbsent;

    public CardPhotoCommands(CardTransport transport, PinCheck pinCheck, IntConsumer responseSwSink,
            Supplier<CardStatus> status) {
        this.transport = transport;
        this.pinCheck = pinCheck;
        this.responseSwSink = responseSwSink;
        this.status = status;
    }

    ResponseAPDU transmitPhotoBegin(byte[] data) throws CardException {
        transport.requireConnected();
        ResponseAPDU begin = transport.transmit(new CommandAPDU(
                CardProtocol.CLA_APPLICATION, INS_PHOTO_BEGIN, 0x00, 0x00, data));
        responseSwSink.accept(begin.getSW());
        return begin;
    }

    ResponseAPDU transmitPhotoWriteChunk(int offset, byte[] chunk) throws CardException {
        transport.requireConnected();
        ResponseAPDU write = transport.transmit(new CommandAPDU(CardProtocol.CLA_APPLICATION,
                INS_PHOTO_WRITE_CHUNK, (offset >> 8) & 0xFF, offset & 0xFF, chunk));
        responseSwSink.accept(write.getSW());
        return write;
    }

    ResponseAPDU transmitPhotoFinish() throws CardException {
        transport.requireConnected();
        ResponseAPDU finish = transport.transmit(new CommandAPDU(
                CardProtocol.CLA_APPLICATION, INS_PHOTO_FINISH, 0x00, 0x00));
        responseSwSink.accept(finish.getSW());
        return finish;
    }

    ResponseAPDU transmitPhotoReplaceBegin(byte[] data) throws CardException {
        transport.requireConnected();
        ResponseAPDU begin = transport.transmit(new CommandAPDU(
                CardProtocol.CLA_APPLICATION, INS_PHOTO_REPLACE_BEGIN, 0x00, 0x00, data));
        responseSwSink.accept(begin.getSW());
        return begin;
    }

    CardOperationResult uploadPhoto(byte[] image, char[] adminPin) throws CardException {
        return writePhoto(image, adminPin, false);
    }

    public CardOperationResult replacePhoto(byte[] image, char[] adminPin) throws CardException {
        return writePhoto(image, adminPin, true);
    }

    private CardOperationResult writePhoto(byte[] image, char[] adminPin, boolean replace)
            throws CardException {
        transport.requireConnected();
        lastPhoto = null;
        photoAbsent = false;
        if (!PhotoImage.validJpeg(image)) {
            return CardOperationResult.fail("ảnh phải là JPEG 180 × 240, tối đa 12 KiB (chưa gửi APDU)");
        }
        if (adminPin == null || adminPin.length != PhotoImage.ADMIN_PIN_LENGTH) {
            return CardOperationResult.fail("admin PIN phải đúng " + PhotoImage.ADMIN_PIN_LENGTH
                    + " ký tự (chưa gửi APDU)");
        }
        CardStatus session = status.get();
        if (session == null || session.protocolVersion() != CardProtocol.VERSION) {
            return CardOperationResult.fail("Cần kết nối và nhận diện applet hiện hành trước khi ghi ảnh"
                    + " (chưa gửi APDU)");
        }
        ResponseAPDU info = transmitPhotoInfo();
        if (!validInfo(info)) {
            return CardOperationResult.fail("Không đọc được định dạng ảnh của thẻ");
        }
        byte[] beginData = PhotoImage.beginPayload(adminPin, image.length);
        String beginName = replace ? "PHOTO_REPLACE_BEGIN" : "PHOTO_BEGIN";
        try {
            ResponseAPDU begin = replace ? transmitPhotoReplaceBegin(beginData)
                    : transmitPhotoBegin(beginData);
            if (begin.getSW() != Sw.OK) {
                String reason = replace && begin.getSW() == Sw.CONDITIONS_NOT_SATISFIED
                        ? "thẻ chưa có ảnh để thay — dùng tab Ảnh để ghi ảnh lần đầu"
                        : photoStatusText(begin.getSW());
                return CardOperationResult.fail(String.format(
                        "%s Case 3S Lc=%d SW=%04X | %s",
                        beginName, beginData.length, begin.getSW(), reason));
            }

            int offset = 0;
            int chunks = 0;
            while (offset < image.length) {
                int length = Math.min(PhotoImage.CHUNK_MAX_LENGTH, image.length - offset);
                ResponseAPDU write = transmitPhotoWriteChunk(offset,
                        PhotoImage.chunk(image, offset, length));
                if (write.getSW() != Sw.OK) {
                    return CardOperationResult.fail(String.format(
                            "PHOTO_WRITE_CHUNK offset=%d Lc=%d SW=%04X | %s",
                            offset, length, write.getSW(), photoStatusText(write.getSW())));
                }
                offset += length;
                chunks++;
            }

            ResponseAPDU finish = transmitPhotoFinish();
            if (finish.getSW() != Sw.OK) {
                return CardOperationResult.fail(String.format(
                        "PHOTO_FINISH Case 1 SW=%04X | %s",
                        finish.getSW(), photoStatusText(finish.getSW())));
            }
            return CardOperationResult.ok(String.format(
                    "%s SW=9000 | PHOTO_WRITE_CHUNK x%d tổng=%d byte SW=9000"
                            + " | PHOTO_FINISH SW=9000 | photoReady=true | sha256 nguồn=%s",
                    beginName, chunks, offset, PhotoImage.fingerprint(image)));
        } finally {
            Arrays.fill(beginData, (byte) 0);
        }
    }

    ResponseAPDU transmitReadChunk(int offset, int le) throws CardException {
        transport.requireConnected();
        ResponseAPDU chunk = transport.transmit(new CommandAPDU(CardProtocol.CLA_APPLICATION,
                INS_PHOTO_READ_CHUNK, (offset >> 8) & 0xFF, offset & 0xFF, le));
        responseSwSink.accept(chunk.getSW());
        return chunk;
    }

    private ResponseAPDU transmitPhotoInfo() throws CardException {
        ResponseAPDU response = transport.transmit(new CommandAPDU(CardProtocol.CLA_APPLICATION,
                0x37, 0, 0, 7));
        responseSwSink.accept(response.getSW());
        return response;
    }

    private static boolean validInfo(ResponseAPDU response) {
        byte[] data = response.getData();
        if (response.getSW() != Sw.OK || data.length != 7 || data[0] != 1
                || data[1] != PhotoImage.FORMAT_JPEG || (data[2] & 255) != PhotoImage.WIDTH
                || (data[3] & 255) != PhotoImage.HEIGHT || (data[6] != 0 && data[6] != 1)) {
            return false;
        }
        int length = (data[4] & 255) << 8 | data[5] & 255;
        return data[6] == 0 ? length == 0 : length > 0 && length <= PhotoImage.LENGTH;
    }

    CardOperationResult readPhoto(char[] pin) throws CardException {
        transport.requireConnected();
        lastPhoto = null;
        photoAbsent = false;
        CardStatus session = status.get();
        if (session == null || session.protocolVersion() != CardProtocol.VERSION) {
            return CardOperationResult.fail("Cần kết nối và nhận diện applet hiện hành trước khi đọc ảnh");
        }
        ResponseAPDU info = transmitPhotoInfo();
        if (!validInfo(info)) {
            return CardOperationResult.fail("PHOTO_INFO sai schema hoặc độ dài");
        }
        if (info.getData()[6] == 0) {
            photoAbsent = true;
            return CardOperationResult.fail("Thẻ chưa có ảnh");
        }
        int total = (info.getData()[4] & 255) << 8 | info.getData()[5] & 255;
        CardOperationResult verified = pinCheck.verify(pin);
        if (!verified.ok()) {
            return CardOperationResult.fail("đọc ảnh không chạy — VERIFY: " + verified.text());
        }
        byte[] image = new byte[total];
        try {
            int offset = 0;
            int chunks = 0;
            while (offset < total) {
                int length = Math.min(PhotoImage.CHUNK_MAX_LENGTH, total - offset);
                ResponseAPDU chunk = transmitReadChunk(offset, length);
                if (chunk.getSW() != Sw.OK) {
                    photoAbsent = offset == 0 && chunk.getSW() == Sw.CONDITIONS_NOT_SATISFIED;
                    return CardOperationResult.fail(String.format(
                            "PHOTO_READ_CHUNK offset=%d Le=%d SW=%04X | %s",
                            offset, length, chunk.getSW(), photoStatusText(chunk.getSW())));
                }
                byte[] data = chunk.getData();
                if (data.length != length) {
                    return CardOperationResult.fail(String.format(
                            "PHOTO_READ_CHUNK offset=%d trả %d byte, cần đúng %d",
                            offset, data.length, length));
                }
                System.arraycopy(data, 0, image, offset, data.length);
                offset += data.length;
                chunks++;
            }
            if (!PhotoImage.validJpeg(image)) {
                return CardOperationResult.fail("Ảnh đọc lại không phải JPEG 180 × 240 hợp lệ");
            }
            lastPhoto = new PhotoData(image, PhotoImage.FORMAT_JPEG);
            return CardOperationResult.ok(String.format(
                    "VERIFY SW=9000 (quyền tiêu thụ khi hết chuỗi) | PHOTO_READ_CHUNK x%d"
                            + " tổng=%d byte SW=9000 | sha256 đọc lại=%s",
                    chunks, offset, PhotoImage.fingerprint(image)));
        } finally {
            Arrays.fill(image, (byte) 0);
        }
    }

    byte[] lastPhoto() {
        PhotoData current = lastPhoto;
        return current == null ? null : current.bytes();
    }

    PhotoData lastPhotoData() {
        return lastPhoto;
    }

    boolean photoAbsent() {
        return photoAbsent;
    }

    void reset() {
        lastPhoto = null;
        photoAbsent = false;
    }

    private static String photoStatusText(int sw) {
        if (sw == Sw.CONDITIONS_NOT_SATISFIED) {
            return "photoReady/phiên không cho phép: chưa BEGIN, đã ready, hoặc thiếu dữ liệu";
        }
        if (sw == Sw.SECURITY_NOT_SATISFIED) {
            return "thiếu quyền student — VERIFY ngay trước chuỗi đọc";
        }
        if (sw == Sw.WRONG_P1P2) {
            return "offset không liền mạch hoặc vượt tổng ảnh";
        }
        if (sw == Sw.WRONG_LENGTH) {
            return "Lc/Le sai (chunk 1..128, BEGIN Lc=13, FINISH không data/Le)";
        }
        if (sw == Sw.WRONG_DATA) {
            return "admin PIN sai định dạng hoặc format/kích thước sai";
        }
        if (sw == Sw.AUTH_BLOCKED) {
            return "admin PIN đã bị khóa";
        }
        return String.format("SW=%04X không đọc được ảnh", sw);
    }

    public interface PinCheck {
        CardOperationResult verify(char[] pin) throws CardException;
    }
}

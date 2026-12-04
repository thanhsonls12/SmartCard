package vn.labaccess.card.photo;

import vn.labaccess.card.protocol.Protocol;
import vn.labaccess.card.protocol.Sw;
import javacard.framework.ISOException;
import javacard.framework.Util;
import javacard.security.RandomData;

final class PhotoRecord {
    static final short OFFSET_WIDTH = (short) 3;
    static final short OFFSET_HEIGHT = (short) 4;
    static final short OFFSET_BLOCK_SHIFT = (short) 19;
    static final byte BLOCK_SHIFT = (byte) 9;
    static final byte VERSION = (byte) 2;
    static final byte ALGORITHM = (byte) 2;
    static final short HEADER_LENGTH = (short) 20;
    static final short BLOCK_LENGTH = (short) 512;
    static final short NONCE_LENGTH = (short) 12;
    static final short TAG_LENGTH = (short) 16;
    static final short BLOCK_OVERHEAD = (short) 28;
    static final short MAX_BLOCKS = (short) 24;
    static final short MAX_RECORD_LENGTH = (short) (HEADER_LENGTH + Protocol.PHOTO_LENGTH
            + MAX_BLOCKS * BLOCK_OVERHEAD);
    static final short OFFSET_LENGTH = (short) 5;
    static final short OFFSET_ID = (short) 7;
    static final short ID_LENGTH = (short) 12;
    private final byte[] bytes = new byte[MAX_RECORD_LENGTH];

    byte[] bytes() {
        return bytes;
    }

    void begin(short length, RandomData random) {
        bytes[0] = VERSION;
        bytes[1] = ALGORITHM;
        bytes[2] = Protocol.PHOTO_FORMAT_JPEG;
        bytes[OFFSET_WIDTH] = (byte) Protocol.PHOTO_WIDTH;
        bytes[OFFSET_HEIGHT] = (byte) Protocol.PHOTO_HEIGHT;
        Util.setShort(bytes, OFFSET_LENGTH, length);
        random.generateData(bytes, OFFSET_ID, ID_LENGTH);
        bytes[OFFSET_BLOCK_SHIFT] = BLOCK_SHIFT;
    }

    short length() {
        return Util.getShort(bytes, OFFSET_LENGTH);
    }

    short blocks() {
        return (short) ((length() + BLOCK_LENGTH - 1) / BLOCK_LENGTH);
    }

    short serializedLength() {
        return (short) (HEADER_LENGTH + length() + blocks() * BLOCK_OVERHEAD);
    }

    short blockOffset(short index) {
        return (short) (HEADER_LENGTH + index * (BLOCK_LENGTH + BLOCK_OVERHEAD));
    }

    short blockLength(short index) {
        short remaining = (short) (length() - index * BLOCK_LENGTH);
        return remaining < BLOCK_LENGTH ? remaining : BLOCK_LENGTH;
    }

    void requireValid() {
        if (bytes[0] != VERSION || bytes[1] != ALGORITHM
                || bytes[2] != Protocol.PHOTO_FORMAT_JPEG
                || bytes[OFFSET_WIDTH] != (byte) Protocol.PHOTO_WIDTH
                || bytes[OFFSET_HEIGHT] != (byte) Protocol.PHOTO_HEIGHT || bytes[OFFSET_BLOCK_SHIFT] != BLOCK_SHIFT
                || length() <= (short) 0 || length() > Protocol.PHOTO_LENGTH) {
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
    }
}

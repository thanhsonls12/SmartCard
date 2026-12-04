package vn.labaccess.card.pin;

import vn.labaccess.card.protocol.Protocol;
import vn.labaccess.card.protocol.Sw;

import javacard.framework.ISOException;

public final class PinFormat {

    private PinFormat() {
    }

    public static void requireDigits(byte[] buffer, short offset, byte length) {
        for (short index = (short) 0; index < length; index++) {
            byte value = buffer[(short) (offset + index)];
            if (value < Protocol.ASCII_DIGIT_ZERO || value > Protocol.ASCII_DIGIT_NINE) {
                ISOException.throwIt(Sw.WRONG_DATA);
            }
        }
    }
}

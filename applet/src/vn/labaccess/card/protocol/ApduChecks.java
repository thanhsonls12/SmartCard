package vn.labaccess.card.protocol;

import javacard.framework.APDU;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.Util;

public final class ApduChecks {

    private ApduChecks() {
    }

    public static void requireZeroP1P2(byte[] buffer) {
        if (buffer[ISO7816.OFFSET_P1] != Protocol.P1P2_ZERO
                || buffer[ISO7816.OFFSET_P2] != Protocol.P1P2_ZERO) {
            ISOException.throwIt(Sw.WRONG_P1P2);
        }
    }

    public static void requireCase3(APDU apdu) {
        if (apdu.setOutgoing() != (short) 0) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        }
    }

    public static void clearApduCommandData(byte[] buffer) {
        short length = (short) (buffer.length - ISO7816.OFFSET_CDATA);
        Util.arrayFillNonAtomic(buffer, ISO7816.OFFSET_CDATA, length, (byte) 0);
    }

    public static short receiveCommandData(APDU apdu, byte[] buffer, byte[] target,
            short maximumLength) {
        short received = apdu.setIncomingAndReceive();
        short lc = apdu.getIncomingLength();
        if (lc > maximumLength) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        }
        short cdataOffset = apdu.getOffsetCdata();
        short total = (short) 0;
        while (total < lc) {
            if (received <= (short) 0 || (short) (total + received) > lc) {
                ISOException.throwIt(Sw.WRONG_LENGTH);
            }
            Util.arrayCopyNonAtomic(buffer, cdataOffset, target, total, received);
            total += received;
            if (total < lc) {
                received = apdu.receiveBytes(cdataOffset);
            }
        }
        return lc;
    }
}

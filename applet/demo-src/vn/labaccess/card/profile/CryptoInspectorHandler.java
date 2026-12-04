package vn.labaccess.card.profile;

import vn.labaccess.card.crypto.ProfileCrypto;
import vn.labaccess.card.enrollment.Personalization;
import vn.labaccess.card.photo.PhotoStore;
import vn.labaccess.card.pin.PinStore;
import vn.labaccess.card.protocol.ApduChecks;
import vn.labaccess.card.protocol.Protocol;
import vn.labaccess.card.protocol.Sw;
import vn.labaccess.card.state.CardState;

import javacard.framework.APDU;
import javacard.framework.APDUException;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.MessageDigest;

public final class CryptoInspectorHandler {
    public static final byte GET_PROFILE_RECORD = (byte) 0x43;
    public static final byte GET_PHOTO_RECORD = (byte) 0x44;
    public static final byte GET_PHOTO_META = (byte) 0x45;
    public static final byte VERIFY_COPY = (byte) 0x46;
    private static final short PHOTO_RECORD_LENGTH = (short) (Protocol.PHOTO_LENGTH
            + ProfileCrypto.RECORD_HEADER_LENGTH + ProfileCrypto.GCM_TAG_LENGTH);
    private static final short CHUNK_MAX = (short) 128;
    private static final short VERIFY_COPY_REQUEST_LENGTH = (short) 4;
    private final CardState state;
    private final PinStore pins;
    private final Personalization personalization;
    private final PhotoStore photos;
    private final byte[] scratch;
    private final MessageDigest digest;

    public CryptoInspectorHandler(CardState state, PinStore pins, Personalization personalization,
            PhotoStore photos) {
        this.state = state;
        this.pins = pins;
        this.personalization = personalization;
        this.photos = photos;
        scratch = JCSystem.makeTransientByteArray((short) (ProfileCrypto.RECORD_HEADER_LENGTH
                + ProfileCrypto.GCM_TAG_LENGTH), JCSystem.CLEAR_ON_DESELECT);
        digest = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
    }

    public void handle(APDU apdu, byte[] buffer, byte ins) {
        try {
            requireInput(apdu, buffer, ins);
            short offset = Util.getShort(buffer, ISO7816.OFFSET_P1);
            short ne = apdu.setOutgoing();
            if (!state.isIssued()) {
                ISOException.throwIt(Sw.CONDITIONS_NOT_SATISFIED);
            }
            if (!pins.isStudentAuthorized()) {
                ISOException.throwIt(Sw.SECURITY_STATUS_NOT_SATISFIED);
            }
            if (ins == GET_PROFILE_RECORD) {
                short length = chunkLength(state.profileCiphertextLength(), offset, ne);
                send(apdu, state.profileCiphertext(), offset, length);
            } else if (ins == GET_PHOTO_RECORD) {
                short length = chunkLength(photos.inspectSerializedLength(), offset, ne);
                photos.inspectStoredChunk(offset, buffer, length, scratch);
                send(apdu, buffer, (short) 0, length);
            } else if (ins == GET_PHOTO_META) {
                requireLength(ne, Protocol.PROFILE_META_RESPONSE_LENGTH);
                photos.inspectMetadata(buffer, digest);
                send(apdu, buffer, (short) 0, Protocol.PROFILE_META_RESPONSE_LENGTH);
            } else if (ins == VERIFY_COPY) {
                requireLength(ne, (short) 2);
                short length = verifyCopy();
                Util.setShort(buffer, (short) 0, length);
                send(apdu, buffer, (short) 0, (short) 2);
            } else {
                ISOException.throwIt(Sw.INS_NOT_SUPPORTED);
            }
        } catch (APDUException failure) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        } finally {
            state.clearWorkingBuffers();
            state.clearCommandData();
            Util.arrayFillNonAtomic(scratch, (short) 0, (short) scratch.length, (byte) 0);
            photos.inspectRelease();
            pins.clearStudentAuthorization();
        }
    }

    private short verifyCopy() {
        byte[] request = state.commandData();
        if ((request[0] != (byte) 0 && request[0] != (byte) 1)
                || (request[3] != (byte) 0 && request[3] != (byte) 1)) {
            ISOException.throwIt(Sw.WRONG_DATA);
        }
        short total = request[0] == (byte) 1 ? photos.inspectSerializedLength() : state.profileCiphertextLength();
        short changed = Util.getShort(request, (short) 1);
        if (changed < (short) 2 || changed >= total) {
            ISOException.throwIt(Sw.WRONG_DATA);
        }
        if (request[0] == (byte) 1) {
            return photos.inspectVerifyCopy(changed, request[3], scratch);
        }
        photos.inspectClaim();
        byte[] work = photos.inspectBuffer();
        Util.arrayCopyNonAtomic(state.profileCiphertext(), (short) 0, work, (short) 0, total);
        work[changed] ^= request[3];
        return personalization.inspectDecrypt(work, total);
    }

    private void requireInput(APDU apdu, byte[] buffer, byte ins) {
        if (ins == VERIFY_COPY) {
            ApduChecks.requireZeroP1P2(buffer);
            if (ApduChecks.receiveCommandData(apdu, buffer, state.commandData(),
                    VERIFY_COPY_REQUEST_LENGTH) != VERIFY_COPY_REQUEST_LENGTH) {
                ISOException.throwIt(Sw.WRONG_LENGTH);
            }
            return;
        }
        // Demo reads use case 4S with a single reserved zero byte.
        // This avoids treating Le as Lc on Oracle JCRE's incoming path.
        if (ApduChecks.receiveCommandData(apdu, buffer, state.commandData(), (short) 1) != (short) 1
                || state.commandData()[0] != (byte) 0) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        }
        if (ins == GET_PHOTO_META) {
            ApduChecks.requireZeroP1P2(buffer);
        }
    }

    private static short chunkLength(short total, short offset, short ne) {
        if (offset < (short) 0 || offset >= total) {
            ISOException.throwIt(Sw.WRONG_P1P2);
        }
        if (ne <= (short) 0 || ne > CHUNK_MAX) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        }
        short remaining = (short) (total - offset);
        return remaining < ne ? remaining : ne;
    }

    private static void requireLength(short ne, short minimum) {
        if (ne < minimum) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        }
    }

    private static void send(APDU apdu, byte[] source, short offset, short length) {
        apdu.setOutgoingLength(length);
        apdu.sendBytesLong(source, offset, length);
    }
}

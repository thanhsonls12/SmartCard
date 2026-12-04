package vn.labaccess.card.enrollment;

import vn.labaccess.card.crypto.CardSigner;
import vn.labaccess.card.crypto.EcKeys;
import vn.labaccess.card.crypto.ProfileCrypto;
import vn.labaccess.card.photo.PhotoStore;
import vn.labaccess.card.pin.AdminPinVerifier;
import vn.labaccess.card.pin.PinStore;
import vn.labaccess.card.profile.ProfileCodec;
import vn.labaccess.card.profile.UpdateIdentityPayload;
import vn.labaccess.card.protocol.ApduChecks;
import vn.labaccess.card.protocol.Protocol;
import vn.labaccess.card.protocol.Sw;
import vn.labaccess.card.state.CardState;
import vn.labaccess.card.transaction.ReceiptSigner;

import javacard.framework.APDU;
import javacard.framework.APDUException;
import javacard.framework.ISO7816;
import javacard.framework.JCSystem;
import javacard.framework.ISOException;
import javacard.framework.Util;
import javacard.security.ECPublicKey;

public final class Personalization {
    private static final short PERSONALIZE_EXPECTED_NE = (short) 256;

    private final CardState state;
    private final PinStore pins;
    private final PhotoStore photos;
    private ProfileCrypto crypto;
    private EcKeys ecKeys;

    public Personalization(CardState state, PinStore pins, PhotoStore photos) {
        this.state = state;
        this.pins = pins;
        this.photos = photos;
    }

    public void handlePersonalize(APDU apdu, byte[] buffer) {
        if (buffer[ISO7816.OFFSET_P1] != Protocol.P1P2_ZERO
                || buffer[ISO7816.OFFSET_P2] != Protocol.P1P2_ZERO) {
            ISOException.throwIt(Sw.WRONG_P1P2);
        }
        try {
            short lc = ApduChecks.receiveCommandData(apdu, buffer, state.commandData(),
                    PersonalizePayload.MAX_LENGTH);
            short ne = apdu.setOutgoing();
            if (ne != PERSONALIZE_EXPECTED_NE) {
                ISOException.throwIt(Sw.WRONG_LENGTH);
            }
            process(state.commandData(), lc, buffer);
            ISOException.throwIt(Sw.OK);
        } catch (APDUException exception) {
            ISOException.throwIt(Sw.WRONG_LENGTH);
        } finally {
            Util.arrayFillNonAtomic(buffer, (short) 0, (short) buffer.length, (byte) 0);
            state.clearCommandData();
        }
    }

    private void process(byte[] buffer, short lc, byte[] apduBuffer) {
        try {
            PersonalizePayload.requireLength(buffer, lc);
            if (state.isIssued()) {
                ISOException.throwIt(Sw.CONDITIONS_NOT_SATISFIED);
            }
            PersonalizePayload.validateFormat(buffer);
            AdminPinVerifier.verify(pins.admin(), buffer, PersonalizePayload.OFFSET_ADMIN_PIN);
            personalize(buffer, lc, apduBuffer);
        } finally {
            pins.admin().reset();
            clearCommandSecrets(buffer, lc);
            state.clearCommandData();
        }
    }

    private void personalize(byte[] buffer, short lc, byte[] apduBuffer) {
        state.resetUnissued();
        boolean transactionStarted = false;
        try {
            state.ensureWorkingBuffers();
            if (crypto == null) {
                crypto = new ProfileCrypto();
            }
            if (ecKeys == null) {
                ecKeys = new EcKeys();
            }
            crypto.generateAesKey();
            photos.generateKey();
            ecKeys.generatePair();
            state.setReceiptSigner(new ReceiptSigner(ecKeys.privateKey()));
            state.setCardSigner(new CardSigner(ecKeys.privateKey()));
            buildProfilePlaintext(buffer, lc);
            short recordLength = crypto.encryptRecord(
                    state.profilePlaintext(), state.profilePlaintextLength(),
                    apduBuffer);

            JCSystem.beginTransaction();
            transactionStarted = true;
            state.setCardId(buffer, PersonalizePayload.OFFSET_CARD_ID);
            state.setProfileCiphertext(apduBuffer, (short) 0, recordLength);
            state.setProfileNonce(apduBuffer, ProfileCrypto.RECORD_HEADER_OFFSET_NONCE);
            pins.assignStudentPin(buffer, PersonalizePayload.studentPinOffset(buffer));
            state.setKeysReady();
            state.markIssued();
            JCSystem.commitTransaction();
            transactionStarted = false;
        } catch (ISOException exception) {
            rollback(transactionStarted);
            throw exception;
        } catch (RuntimeException exception) {
            rollback(transactionStarted);
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        } finally {
            state.clearWorkingBuffers();
        }
    }

    private void rollback(boolean transactionStarted) {
        if (transactionStarted) {
            JCSystem.abortTransaction();
        }
        state.resetUnissued();
        state.setReceiptSigner(null);
        state.setCardSigner(null);
        if (crypto != null) {
            crypto.clearAesKey();
        }
        photos.clearKey();
        if (ecKeys != null) {
            ecKeys.clearKeys();
        }
    }

    private void buildProfilePlaintext(byte[] buffer, short lc) {
        byte[] plaintext = state.profilePlaintext();
        short studentIdLength = PersonalizePayload.studentIdLength(buffer);
        short displayNameLength = PersonalizePayload.displayNameLength(buffer);
        short offset = (short) 0;
        plaintext[offset++] = ProfileCrypto.PROFILE_SCHEMA_VERSION;
        plaintext[offset++] = (byte) studentIdLength;
        offset = Util.arrayCopyNonAtomic(buffer, PersonalizePayload.OFFSET_STUDENT_ID,
                plaintext, offset, studentIdLength);
        plaintext[offset++] = (byte) displayNameLength;
        offset = Util.arrayCopyNonAtomic(buffer, PersonalizePayload.displayNameOffset(buffer),
                plaintext, offset, displayNameLength);
        short extensionOffset = PersonalizePayload.totalLength(buffer);
        offset = Util.arrayCopyNonAtomic(buffer, extensionOffset, plaintext, offset,
                (short) (lc - extensionOffset));
        state.setProfilePlaintextLength(offset);
    }

    private static void clearCommandSecrets(byte[] buffer, short lc) {
        Util.arrayFillNonAtomic(buffer, (short) 0, lc, (byte) 0);
    }

    void readPublicKey(byte[] target, short offset) {
        ecKeys.publicKey().getW(target, offset);
    }

    ECPublicKey publicKey() {
        return ecKeys.publicKey();
    }

    public short readProfilePlaintext(byte[] plaintext) {
        return crypto.decryptStoredRecord(state.profileCiphertext(),
                state.profileCiphertextLength(), plaintext);
    }

    public short readProfileMetadata(byte[] target) {
        return crypto.writeMetadata(state.profileCiphertext(),
                state.profileCiphertextLength(), state.profilePlaintext(), target);
    }

    public void updateDisplayName(byte[] data, short nameOffset, short nameLength, byte[] apduBuffer) {
        byte[] plaintext = state.profilePlaintext();
        short storedLength = crypto.decryptStoredRecord(state.profileCiphertext(),
                state.profileCiphertextLength(), plaintext);
        ProfileCodec.requireValid(plaintext, storedLength);
        short studentIdLength = ProfileCodec.studentIdLength(plaintext);
        short nameLengthOffset = Protocol.profileDisplayNameLengthOffset(studentIdLength);
        short oldExtensionOffset = ProfileCodec.extensionOffset(plaintext);
        short extensionLength = (short) (storedLength - oldExtensionOffset);
        short newExtensionOffset = (short) (nameLengthOffset + 1 + nameLength);
        moveWithinArray(plaintext, oldExtensionOffset, newExtensionOffset, extensionLength);
        plaintext[nameLengthOffset] = (byte) nameLength;
        Util.arrayCopyNonAtomic(data, nameOffset, plaintext, (short) (nameLengthOffset + 1),
                nameLength);
        short plaintextLength = (short) (newExtensionOffset + extensionLength);
        state.setProfilePlaintextLength(plaintextLength);

        reserveNextNonce();
        short recordLength = crypto.encryptRecordWithNonce(plaintext, plaintextLength,
                apduBuffer, state.profileNonce());
        boolean transactionStarted = false;
        try {
            JCSystem.beginTransaction();
            transactionStarted = true;
            state.setProfileCiphertextAtomic(apduBuffer, (short) 0, recordLength);
            JCSystem.commitTransaction();
            transactionStarted = false;
        } catch (RuntimeException exception) {
            if (transactionStarted) {
                JCSystem.abortTransaction();
            }
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
    }

    private static void moveWithinArray(byte[] data, short sourceOffset, short targetOffset,
            short length) {
        if (targetOffset > sourceOffset) {
            for (short remaining = length; remaining > (short) 0; remaining--) {
                data[(short) (targetOffset + remaining - 1)] =
                        data[(short) (sourceOffset + remaining - 1)];
            }
        } else if (targetOffset < sourceOffset) {
            for (short index = (short) 0; index < length; index++) {
                data[(short) (targetOffset + index)] = data[(short) (sourceOffset + index)];
            }
        }
    }

    private void reserveNextNonce() {
        boolean transactionStarted = false;
        try {
            JCSystem.beginTransaction();
            transactionStarted = true;
            state.advanceProfileNonce();
            JCSystem.commitTransaction();
            transactionStarted = false;
        } catch (RuntimeException exception) {
            if (transactionStarted) {
                JCSystem.abortTransaction();
            }
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
    }

    public void updateIdentity(byte[] data, short expectedVersionOffset, short nameLength, short lc,
            byte[] apduBuffer) {
        requireCurrentVersion(data, expectedVersionOffset);
        byte[] plaintext = state.profilePlaintext();
        short storedLength = crypto.decryptStoredRecord(state.profileCiphertext(),
                state.profileCiphertextLength(), plaintext);
        ProfileCodec.requireValid(plaintext, storedLength);
        short studentIdLength = UpdateIdentityPayload.studentIdLength(data);
        short extensionOffset = (short) (UpdateIdentityPayload.nameOffset(data) + nameLength);
        short offset = (short) 0;
        plaintext[offset++] = ProfileCrypto.PROFILE_SCHEMA_VERSION;
        plaintext[offset++] = (byte) studentIdLength;
        offset = Util.arrayCopyNonAtomic(data, Protocol.UPDATE_IDENTITY_OFFSET_STUDENT_ID,
                plaintext, offset, studentIdLength);
        plaintext[offset++] = (byte) nameLength;
        offset = Util.arrayCopyNonAtomic(data, UpdateIdentityPayload.nameOffset(data),
                plaintext, offset, nameLength);
        offset = Util.arrayCopyNonAtomic(data, extensionOffset, plaintext, offset,
                (short) (lc - extensionOffset));
        state.setProfilePlaintextLength(offset);

        reserveNextNonce();
        short recordLength = crypto.encryptRecordWithNonce(plaintext, offset,
                apduBuffer, state.profileNonce());
        boolean transactionStarted = false;
        try {
            JCSystem.beginTransaction();
            transactionStarted = true;
            state.setProfileCiphertextAtomic(apduBuffer, (short) 0, recordLength);
            JCSystem.commitTransaction();
            transactionStarted = false;
        } catch (RuntimeException exception) {
            if (transactionStarted) {
                JCSystem.abortTransaction();
            }
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
    }

    public short signProfileChallenge(byte[] data, short nonceOffset) {
        byte[] plaintext = state.profilePlaintext();
        short plaintextLength = crypto.decryptStoredRecord(state.profileCiphertext(),
                state.profileCiphertextLength(), plaintext);
        ProfileCodec.requireValid(plaintext, plaintextLength);
        CardSigner signer = state.cardSigner();
        if (signer == null) {
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
        short length = signer.signProfile(data, nonceOffset, state.cardId(), publicKey(),
                plaintext, plaintextLength);
        if (length <= (short) 0 || length > Protocol.ENROLLMENT_SIGNATURE_MAX_LENGTH) {
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
        return length;
    }

    public byte[] signature() {
        return state.cardSigner().signature();
    }

    private void requireCurrentVersion(byte[] data, short expectedVersionOffset) {
        byte[] record = state.profileCiphertext();
        if (state.profileCiphertextLength() < ProfileCrypto.RECORD_MIN_LENGTH) {
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
        for (short index = (short) 0; index < ProfileCrypto.GCM_NONCE_LENGTH; index++) {
            if (record[(short) (ProfileCrypto.RECORD_HEADER_OFFSET_NONCE + index)]
                    != data[(short) (expectedVersionOffset + index)]) {
                ISOException.throwIt(Sw.CONDITIONS_NOT_SATISFIED);
            }
        }
    }
}

package vn.labaccess.card.photo;

import vn.labaccess.card.crypto.ProfileCrypto;
import vn.labaccess.card.protocol.Protocol;
import vn.labaccess.card.protocol.Sw;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.AESKey;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import javacard.security.RandomData;
import javacardx.crypto.AEADCipher;

public final class PhotoStore {
    static final byte RECORD_VERSION = PhotoRecord.VERSION;
    static final byte ALGORITHM_ID_GCM = PhotoRecord.ALGORITHM;
    private static final short SESSION_OPEN = (short) 0;
    private static final short SESSION_UPLOAD_OFFSET = (short) 1;
    private static final short SESSION_READ_OFFSET = (short) 3;
    private static final short SESSION_OWNER = (short) 5;
    private static final short SESSION_TOTAL = (short) 6;
    private static final short SESSION_CACHED_BLOCK = (short) 8;
    private static final short SESSION_LENGTH = (short) 10;
    private static final byte OWNER_NONE = (byte) 0;
    private static final byte OWNER_UPLOAD = (byte) 1;
    private static final byte OWNER_READ = (byte) 2;
    private static final short AAD_BLOCK_FIELDS_LENGTH = (short) 4;
    private static final short AAD_LENGTH = (short) (Protocol.MAGIC_LENGTH
            + PhotoRecord.HEADER_LENGTH + 4);
    private final PhotoRecord first = new PhotoRecord();
    private final PhotoRecord second = new PhotoRecord();
    private final byte[] plaintext;
    private final byte[] session;
    private final byte[] aad;
    private final AESKey key;
    private final AEADCipher gcm;
    private final RandomData random;
    private byte activeSlot;
    private byte recordVersion;
    private byte algorithmId;
    private short photoLength;
    private boolean photoReady;

    public PhotoStore() {
        plaintext = JCSystem.makeTransientByteArray(PhotoRecord.BLOCK_LENGTH,
                JCSystem.CLEAR_ON_DESELECT);
        session = JCSystem.makeTransientByteArray(SESSION_LENGTH, JCSystem.CLEAR_ON_DESELECT);
        aad = JCSystem.makeTransientByteArray(AAD_LENGTH, JCSystem.CLEAR_ON_DESELECT);
        gcm = (AEADCipher) AEADCipher.getInstance(AEADCipher.ALG_AES_GCM, false);
        key = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        random = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
    }

    public void generateKey() {
        key.clearKey();
        try {
            random.generateData(plaintext, (short) 0, ProfileCrypto.AES_KEY_LENGTH_BYTES);
            key.setKey(plaintext, (short) 0);
        } finally {
            wipePlaintext();
        }
    }

    public void clearKey() {
        key.clearKey();
    }

    short capacity() {
        return Protocol.PHOTO_LENGTH;
    }

    public boolean ready() {
        return photoReady;
    }

    public short length() {
        return photoLength;
    }

    boolean uploadOpen() {
        return session[SESSION_OPEN] == (byte) 1;
    }

    short uploadOffset() {
        return Util.getShort(session, SESSION_UPLOAD_OFFSET);
    }

    short uploadLength() {
        return Util.getShort(session, SESSION_TOTAL);
    }

    void openUpload(short total) {
        claimPlaintext(OWNER_UPLOAD);
        spareRecord().begin(total, random);
        session[SESSION_OPEN] = (byte) 1;
        Util.setShort(session, SESSION_UPLOAD_OFFSET, (short) 0);
        Util.setShort(session, SESSION_TOTAL, total);
    }

    public void closeUpload() {
        session[SESSION_OPEN] = (byte) 0;
        Util.setShort(session, SESSION_UPLOAD_OFFSET, (short) 0);
        Util.setShort(session, SESSION_TOTAL, (short) 0);
        releasePlaintext(OWNER_UPLOAD);
    }

    void appendUploaded(byte[] source, short sourceOffset, short length) {
        short offset = uploadOffset();
        short remaining = length;
        while (remaining > (short) 0) {
            short inBlock = (short) (offset % PhotoRecord.BLOCK_LENGTH);
            short count = (short) (PhotoRecord.BLOCK_LENGTH - inBlock);
            if (count > remaining) {
                count = remaining;
            }
            Util.arrayCopyNonAtomic(source, sourceOffset, plaintext, inBlock, count);
            offset += count;
            sourceOffset += count;
            remaining -= count;
            if ((short) (offset % PhotoRecord.BLOCK_LENGTH) == (short) 0) {
                encryptBlock((short) (offset / PhotoRecord.BLOCK_LENGTH - 1));
                wipePlaintext();
            }
        }
        Util.setShort(session, SESSION_UPLOAD_OFFSET, offset);
    }

    void commitPhoto(short total) {
        if ((short) (total % PhotoRecord.BLOCK_LENGTH) != (short) 0) {
            encryptBlock((short) (total / PhotoRecord.BLOCK_LENGTH));
        }
        boolean transactionStarted = false;
        try {
            JCSystem.beginTransaction();
            transactionStarted = true;
            activeSlot = activeSlot == (byte) 0 ? (byte) 1 : (byte) 0;
            photoLength = total;
            recordVersion = RECORD_VERSION;
            algorithmId = ALGORITHM_ID_GCM;
            photoReady = true;
            JCSystem.commitTransaction();
            transactionStarted = false;
        } catch (RuntimeException exception) {
            if (transactionStarted) {
                JCSystem.abortTransaction();
            }
            ISOException.throwIt(Sw.INTERNAL_ERROR);
        }
        releasePlaintext(OWNER_UPLOAD);
    }

    public short readOffset() {
        return Util.getShort(session, SESSION_READ_OFFSET);
    }

    void setReadOffset(short offset) {
        Util.setShort(session, SESSION_READ_OFFSET, offset);
    }

    public void clearReadStream() {
        Util.setShort(session, SESSION_READ_OFFSET, (short) 0);
        releasePlaintext(OWNER_READ);
    }

    void checkRecord() {
        if (recordVersion != RECORD_VERSION || algorithmId != ALGORITHM_ID_GCM
                || photoLength <= (short) 0 || photoLength > Protocol.PHOTO_LENGTH) {
            failIntegrity();
        }
        activeRecord().requireValid();
        if (activeRecord().length() != photoLength) {
            failIntegrity();
        }
    }

    void loadForRead() {
        claimPlaintext(OWNER_READ);
        try {
            for (short block = (short) 0; block < activeRecord().blocks(); block++) {
                decryptBlock(block);
            }
            wipePlaintext();
            Util.setShort(session, SESSION_CACHED_BLOCK, (short) -1);
        } catch (RuntimeException exception) {
            failIntegrity();
        }
    }

    void copyPhoto(short offset, byte[] target, short targetOffset, short length) {
        short remaining = length;
        while (remaining > (short) 0) {
            short block = (short) (offset / PhotoRecord.BLOCK_LENGTH);
            if (Util.getShort(session, SESSION_CACHED_BLOCK) != block) {
                decryptBlock(block);
                Util.setShort(session, SESSION_CACHED_BLOCK, block);
            }
            short start = (short) (offset % PhotoRecord.BLOCK_LENGTH);
            short count = (short) (activeRecord().blockLength(block) - start);
            if (count > remaining) {
                count = remaining;
            }
            Util.arrayCopyNonAtomic(plaintext, start, target, targetOffset, count);
            targetOffset += count;
            offset += count;
            remaining -= count;
        }
    }

    void wipeAll() {
        wipePlaintext();
        session[SESSION_OWNER] = OWNER_NONE;
    }

    private PhotoRecord activeRecord() {
        return activeSlot == (byte) 0 ? first : second;
    }

    private PhotoRecord spareRecord() {
        return activeSlot == (byte) 0 ? second : first;
    }

    private void buildAad(PhotoRecord record, short block) {
        Util.arrayCopyNonAtomic(Protocol.MAGIC, (short) 0, aad, (short) 0, Protocol.MAGIC_LENGTH);
        Util.arrayCopyNonAtomic(record.bytes(), (short) 0, aad, Protocol.MAGIC_LENGTH,
                PhotoRecord.HEADER_LENGTH);
        Util.setShort(aad, (short) (AAD_LENGTH - AAD_BLOCK_FIELDS_LENGTH), block);
        Util.setShort(aad, (short) (AAD_LENGTH - 2), record.blockLength(block));
    }

    private void encryptBlock(short block) {
        PhotoRecord record = spareRecord();
        byte[] target = record.bytes();
        short offset = record.blockOffset(block);
        short length = record.blockLength(block);
        random.generateData(target, offset, PhotoRecord.NONCE_LENGTH);
        buildAad(record, block);
        gcm.init(key, AEADCipher.MODE_ENCRYPT, target, offset, PhotoRecord.NONCE_LENGTH);
        gcm.updateAAD(aad, (short) 0, AAD_LENGTH);
        gcm.doFinal(plaintext, (short) 0, length, target,
                (short) (offset + PhotoRecord.NONCE_LENGTH));
        gcm.retrieveTag(target, (short) (offset + PhotoRecord.NONCE_LENGTH + length),
                PhotoRecord.TAG_LENGTH);
    }

    private void decryptBlock(short block) {
        PhotoRecord record = activeRecord();
        byte[] source = record.bytes();
        short offset = record.blockOffset(block);
        short length = record.blockLength(block);
        wipePlaintext();
        try {
            buildAad(record, block);
            gcm.init(key, AEADCipher.MODE_DECRYPT, source, offset, PhotoRecord.NONCE_LENGTH);
            gcm.updateAAD(aad, (short) 0, AAD_LENGTH);
            gcm.doFinal(source, (short) (offset + PhotoRecord.NONCE_LENGTH), length,
                    plaintext, (short) 0);
            if (!gcm.verifyTag(source, (short) (offset + PhotoRecord.NONCE_LENGTH + length),
                    PhotoRecord.TAG_LENGTH, PhotoRecord.TAG_LENGTH)) {
                failIntegrity();
            }
        } catch (CryptoException exception) {
            failIntegrity();
        }
    }

    private void failIntegrity() {
        wipeAll();
        ISOException.throwIt(Sw.INTERNAL_ERROR);
    }

    private void claimPlaintext(byte owner) {
        wipePlaintext();
        session[SESSION_OWNER] = owner;
    }

    private void releasePlaintext(byte owner) {
        if (session[SESSION_OWNER] == owner) {
            wipePlaintext();
            session[SESSION_OWNER] = OWNER_NONE;
        }
    }

    private void wipePlaintext() {
        Util.arrayFillNonAtomic(plaintext, (short) 0, PhotoRecord.BLOCK_LENGTH, (byte) 0);
        Util.arrayFillNonAtomic(aad, (short) 0, AAD_LENGTH, (byte) 0);
    }
}

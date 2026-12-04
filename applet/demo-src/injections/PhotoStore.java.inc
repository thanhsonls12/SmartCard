    private static final byte OWNER_INSPECTOR = (byte) 3;

    public byte[] inspectBuffer() {
        return plaintext;
    }

    public void inspectClaim() {
        claimPlaintext(OWNER_INSPECTOR);
    }

    public void inspectRelease() {
        wipeAll();
    }

    public short inspectSerializedLength() {
        if (!photoReady) {
            ISOException.throwIt(Sw.CONDITIONS_NOT_SATISFIED);
        }
        checkRecord();
        return activeRecord().serializedLength();
    }

    public void inspectStoredChunk(short offset, byte[] target, short length, byte[] header) {
        inspectSerializedLength();
        Util.arrayCopyNonAtomic(activeRecord().bytes(), offset, target, (short) 0, length);
    }

    public void inspectMetadata(byte[] target, javacard.security.MessageDigest digest) {
        inspectSerializedLength();
        loadForRead();
        try {
            PhotoRecord record = activeRecord();
            target[0] = RECORD_VERSION;
            target[1] = ALGORITHM_ID_GCM;
            target[2] = Protocol.PHOTO_FORMAT_JPEG;
            Util.setShort(target, (short) 3, photoLength);
            short firstBlock = record.blockOffset((short) 0);
            Util.arrayCopyNonAtomic(record.bytes(), firstBlock, target, (short) 5,
                    PhotoRecord.NONCE_LENGTH);
            Util.arrayCopyNonAtomic(record.bytes(), (short) (firstBlock + PhotoRecord.NONCE_LENGTH
                    + record.blockLength((short) 0)), target, (short) 17, PhotoRecord.TAG_LENGTH);
            digest.reset();
            for (short block = (short) 0; block < record.blocks(); block++) {
                short position = (short) (record.blockOffset(block) + PhotoRecord.NONCE_LENGTH);
                if (block == (short) (record.blocks() - 1)) {
                    digest.doFinal(record.bytes(), position, record.blockLength(block), target, (short) 33);
                } else {
                    digest.update(record.bytes(), position, record.blockLength(block));
                }
            }
        } finally {
            clearReadStream();
        }
    }

    public short inspectVerifyCopy(short changed, byte mask, byte[] header) {
        inspectSerializedLength();
        inspectClaim();
        try {
            PhotoRecord record = activeRecord();
            for (short block = (short) 0; block < record.blocks(); block++) {
                short position = record.blockOffset(block);
                short length = record.blockLength(block);
                buildAad(record, block);
                if (changed < PhotoRecord.HEADER_LENGTH) {
                    aad[(short) (Protocol.MAGIC_LENGTH + changed)] ^= mask;
                }
                Util.arrayCopyNonAtomic(record.bytes(), position, header, (short) 0, PhotoRecord.NONCE_LENGTH);
                Util.arrayCopyNonAtomic(record.bytes(), (short) (position + PhotoRecord.NONCE_LENGTH
                        + length), header, PhotoRecord.NONCE_LENGTH, PhotoRecord.TAG_LENGTH);
                Util.arrayCopyNonAtomic(record.bytes(), (short) (position + PhotoRecord.NONCE_LENGTH),
                        plaintext, (short) 0, length);
                if (changed >= position && changed < (short) (position + PhotoRecord.NONCE_LENGTH)) {
                    header[(short) (changed - position)] ^= mask;
                } else if (changed >= (short) (position + PhotoRecord.NONCE_LENGTH)
                        && changed < (short) (position + PhotoRecord.NONCE_LENGTH + length)) {
                    plaintext[(short) (changed - position - PhotoRecord.NONCE_LENGTH)] ^= mask;
                } else if (changed >= (short) (position + PhotoRecord.NONCE_LENGTH + length)
                        && changed < (short) (position + PhotoRecord.BLOCK_OVERHEAD + length)) {
                    header[(short) (changed - position - length)] ^= mask;
                }
                gcm.init(key, AEADCipher.MODE_DECRYPT, header, (short) 0, PhotoRecord.NONCE_LENGTH);
                gcm.updateAAD(aad, (short) 0, AAD_LENGTH);
                gcm.doFinal(plaintext, (short) 0, length, plaintext, (short) 0);
                if (!gcm.verifyTag(header, PhotoRecord.NONCE_LENGTH, PhotoRecord.TAG_LENGTH,
                        PhotoRecord.TAG_LENGTH)) {
                    failIntegrity();
                }
            }
            return photoLength;
        } catch (CryptoException failure) {
            failIntegrity();
            return (short) 0;
        } finally {
            inspectRelease();
        }
    }

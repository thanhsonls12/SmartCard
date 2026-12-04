    public short inspectDecrypt(byte[] record, short length) {
        return crypto.decryptStoredRecord(record, length, state.profilePlaintext());
    }

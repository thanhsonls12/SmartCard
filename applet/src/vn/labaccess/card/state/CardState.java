package vn.labaccess.card.state;

import vn.labaccess.card.crypto.CardSigner;
import vn.labaccess.card.crypto.ProfileCrypto;
import vn.labaccess.card.protocol.Protocol;
import vn.labaccess.card.protocol.Sw;
import vn.labaccess.card.transaction.QuotaLedger;
import vn.labaccess.card.transaction.Receipt;
import vn.labaccess.card.transaction.ReceiptSigner;
import vn.labaccess.card.transaction.VisitLedger;

import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;

public final class CardState {

    private static final short PROFILE_CIPHERTEXT_MAX = (short) (Protocol.PROFILE_MAX_LENGTH
            + ProfileCrypto.RECORD_HEADER_LENGTH + ProfileCrypto.GCM_TAG_LENGTH);
    private static final short PROFILE_PLAINTEXT_MAX = Protocol.PROFILE_MAX_LENGTH;

    private final byte[] cardId = new byte[Protocol.CARD_ID_LENGTH];
    private final QuotaLedger quota = new QuotaLedger();
    private final VisitLedger visits = new VisitLedger();
    private final Receipt receipt = new Receipt();
    private final byte[] profileCiphertext = new byte[PROFILE_CIPHERTEXT_MAX];
    private short profileCiphertextLength;
    private final byte[] profileNonce = new byte[ProfileCrypto.GCM_NONCE_LENGTH];

    private byte[] profilePlaintext;
    private short profilePlaintextLength;

    private final byte[] commandData;

    private byte lifecycle;
    private boolean keysReady;
    private ReceiptSigner receiptSigner;
    private CardSigner cardSigner;

    public CardState() {
        commandData = JCSystem.makeTransientByteArray(Protocol.COMMAND_DATA_MAX_LENGTH,
                JCSystem.CLEAR_ON_DESELECT);
    }

    public byte[] commandData() {
        return commandData;
    }

    public void clearCommandData() {
        Util.arrayFillNonAtomic(commandData, (short) 0,
                Protocol.COMMAND_DATA_MAX_LENGTH, (byte) 0);
    }

    public void ensureWorkingBuffers() {
        if (profilePlaintext == null) {
            profilePlaintext = JCSystem.makeTransientByteArray(PROFILE_PLAINTEXT_MAX,
                    JCSystem.CLEAR_ON_DESELECT);
        }
    }

    public void resetUnissued() {
        lifecycle = Protocol.LIFECYCLE_UNPERSONALIZED;
        keysReady = false;
        profileCiphertextLength = 0;
        profilePlaintextLength = 0;
        quota.reset();
        visits.reset();
        receipt.reset();
        Util.arrayFillNonAtomic(cardId, (short) 0, Protocol.CARD_ID_LENGTH,
                Protocol.CARD_ID_UNASSIGNED);
        Util.arrayFillNonAtomic(profileCiphertext, (short) 0, PROFILE_CIPHERTEXT_MAX,
                (byte) 0);
        Util.arrayFillNonAtomic(profileNonce, (short) 0, ProfileCrypto.GCM_NONCE_LENGTH,
                (byte) 0);
        clearWorkingBuffers();
    }

    public void clearWorkingBuffers() {
        if (profilePlaintext != null) {
            Util.arrayFillNonAtomic(profilePlaintext, (short) 0, PROFILE_PLAINTEXT_MAX, (byte) 0);
            profilePlaintextLength = 0;
        }
    }

    byte lifecycle() {
        return lifecycle;
    }

    public boolean isIssued() {
        return lifecycle == Protocol.LIFECYCLE_ISSUED;
    }

    public void markIssued() {
        lifecycle = Protocol.LIFECYCLE_ISSUED;
    }

    public boolean keysReady() {
        return keysReady;
    }

    public void setKeysReady() {
        keysReady = true;
    }

    public byte[] cardId() {
        return cardId;
    }

    public QuotaLedger quota() {
        return quota;
    }

    public VisitLedger visits() {
        return visits;
    }

    public Receipt receipt() {
        return receipt;
    }

    public ReceiptSigner receiptSigner() {
        return receiptSigner;
    }

    public void setReceiptSigner(ReceiptSigner signer) {
        receiptSigner = signer;
    }

    public CardSigner cardSigner() {
        return cardSigner;
    }

    public void setCardSigner(CardSigner signer) {
        cardSigner = signer;
    }

    public void setCardId(byte[] source, short offset) {
        Util.arrayCopyNonAtomic(source, offset, cardId, (short) 0, Protocol.CARD_ID_LENGTH);
    }

    public byte[] profileCiphertext() {
        return profileCiphertext;
    }

    public short profileCiphertextLength() {
        return profileCiphertextLength;
    }

    public void setProfileCiphertext(byte[] source, short offset, short length) {
        Util.arrayCopyNonAtomic(source, offset, profileCiphertext, (short) 0, length);
        profileCiphertextLength = length;
    }

    public void setProfileCiphertextAtomic(byte[] source, short offset, short length) {
        Util.arrayCopy(source, offset, profileCiphertext, (short) 0, length);
        profileCiphertextLength = length;
    }

    public byte[] profileNonce() {
        return profileNonce;
    }

    public void setProfileNonce(byte[] source, short offset) {
        Util.arrayCopyNonAtomic(source, offset, profileNonce, (short) 0,
                ProfileCrypto.GCM_NONCE_LENGTH);
    }

    public void advanceProfileNonce() {
        for (short index = (short) (ProfileCrypto.GCM_NONCE_LENGTH - 1); index >= (short) 0;
                index--) {
            byte next = (byte) (profileNonce[index] + (byte) 1);
            profileNonce[index] = next;
            if (next != (byte) 0) {
                return;
            }
        }
        ISOException.throwIt(Sw.INTERNAL_ERROR);
    }

    public byte[] profilePlaintext() {
        return profilePlaintext;
    }

    public short profilePlaintextLength() {
        return profilePlaintextLength;
    }

    public void setProfilePlaintextLength(short length) {
        profilePlaintextLength = length;
    }

}

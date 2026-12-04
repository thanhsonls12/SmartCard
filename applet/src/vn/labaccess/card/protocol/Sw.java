package vn.labaccess.card.protocol;

public final class Sw {

    public static final short OK = (short) 0x9000;

    public static final short WRONG_LENGTH = (short) 0x6700;

    public static final short WRONG_DATA = (short) 0x6A80;

    public static final short WRONG_P1P2 = (short) 0x6A86;

    public static final short INS_NOT_SUPPORTED = (short) 0x6D00;

    public static final short CLA_NOT_SUPPORTED = (short) 0x6E00;

    public static final short VERIFY_FAIL_WITH_RETRIES = (short) 0x63C0;

    public static final short PIN_BLOCKED = (short) 0x6983;

    public static final short SECURITY_STATUS_NOT_SATISFIED = (short) 0x6982;

    public static final short CONDITIONS_NOT_SATISFIED = (short) 0x6985;

    public static final short INTERNAL_ERROR = (short) 0x6F00;

    private Sw() {
    }
}

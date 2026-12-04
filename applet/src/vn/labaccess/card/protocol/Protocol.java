package vn.labaccess.card.protocol;

import vn.labaccess.card.crypto.ProfileCrypto;

public final class Protocol {

    public static final byte CLA_APPLICATION = (byte) 0x80;
    public static final byte INS_GET_STATUS = (byte) 0x10;
    public static final byte INS_GET_ADMIN_STATUS = (byte) 0x11;
    public static final byte INS_VERIFY_STUDENT_PIN = (byte) 0x20;
    public static final byte INS_CHANGE_STUDENT_PIN = (byte) 0x21;
    public static final byte INS_UNBLOCK_STUDENT_PIN = (byte) 0x23;
    public static final byte INS_PERSONALIZE = (byte) 0x30;
    public static final byte INS_GET_PROFILE = (byte) 0x31;
    public static final byte INS_GET_PROFILE_CRYPTO_META = (byte) 0x40;
    public static final byte INS_UPDATE_PROFILE = (byte) 0x41;
    public static final byte INS_UPDATE_IDENTITY = (byte) 0x42;
    public static final byte INS_PHOTO_REPLACE_BEGIN = (byte) 0x36;
    public static final byte INS_SIGN_PROFILE_CHALLENGE = (byte) 0x64;
    public static final byte INS_PHOTO_BEGIN = (byte) 0x32;
    public static final byte INS_PHOTO_WRITE_CHUNK = (byte) 0x33;
    public static final byte INS_PHOTO_READ_CHUNK = (byte) 0x34;
    public static final byte INS_PHOTO_INFO = (byte) 0x37;
    public static final byte INS_PHOTO_FINISH = (byte) 0x35;
    public static final byte INS_GRANT_QUOTA = (byte) 0x50;
    public static final byte INS_START_VISIT = (byte) 0x51;
    public static final byte INS_END_VISIT = (byte) 0x52;
    public static final byte INS_GET_LAST_RECEIPT = (byte) 0x60;
    public static final byte INS_GET_CARD_PUBLIC_KEY = (byte) 0x61;
    public static final byte INS_SIGN_REGISTRATION_CHALLENGE = (byte) 0x62;
    public static final byte INS_GET_ADMIN_LAST_RECEIPT = (byte) 0x63;

    public static final byte PROTOCOL_VERSION = (byte) 0x02;

    public static final byte[] MAGIC = {
            (byte) 'L', (byte) 'A', (byte) 'B', (byte) 'A', (byte) 'C',
            (byte) 'C', (byte) 'E', (byte) 'S', (byte) 'S'
    };
    public static final short MAGIC_LENGTH = (short) 9;

    static final short MIN_LE = (short) 27;

    public static final byte PROVISIONING_VERSION = (byte) 0x01;

    public static final byte ADMIN_PIN_LENGTH = (byte) 8;
    public static final byte ADMIN_PIN_MAX_TRIES = (byte) 5;

    public static final byte STUDENT_PIN_LENGTH = (byte) 6;
    public static final byte STUDENT_PIN_MAX_TRIES = (byte) 3;
    public static final byte ASCII_DIGIT_ZERO = (byte) '0';
    public static final byte ASCII_DIGIT_NINE = (byte) '9';

    public static final short STUDENT_ID_MAX_LENGTH = (short) 32;
    public static final short DISPLAY_NAME_MAX_LENGTH = (short) 96;

    public static final short PROFILE_OFFSET_SCHEMA_VERSION = (short) 0;
    public static final short PROFILE_OFFSET_STUDENT_ID_LENGTH = (short) 1;
    static final short PROFILE_OFFSET_STUDENT_ID = (short) 2;
    public static final short PROFILE_MIN_LENGTH = (short) 5;
    public static final short CLASS_MIN_LENGTH = (short) 4;
    public static final short CLASS_MAX_LENGTH = (short) 7;
    public static final short MAJOR_MAX_LENGTH = (short) 64;
    static final short PROFILE_EXTENSION_MAX_LENGTH = (short) (2 + CLASS_MAX_LENGTH + MAJOR_MAX_LENGTH);
    public static final short PROFILE_MAX_LENGTH = (short) 204;

    public static final short PROFILE_META_OFFSET_RECORD_VERSION = (short) 0;
    public static final short PROFILE_META_OFFSET_ALGORITHM_ID = (short) 1;
    public static final short PROFILE_META_OFFSET_SCHEMA_VERSION = (short) 2;
    public static final short PROFILE_META_OFFSET_CIPHERTEXT_LENGTH = (short) 3;
    public static final short PROFILE_META_OFFSET_NONCE =
            (short) (PROFILE_META_OFFSET_CIPHERTEXT_LENGTH + 2);
    public static final short PROFILE_META_OFFSET_TAG =
            (short) (PROFILE_META_OFFSET_NONCE + ProfileCrypto.GCM_NONCE_LENGTH);
    public static final short PROFILE_META_OFFSET_CIPHERTEXT_HASH =
            (short) (PROFILE_META_OFFSET_TAG + ProfileCrypto.GCM_TAG_LENGTH);
    static final short PROFILE_META_CIPHERTEXT_HASH_LENGTH = (short) 32;
    public static final short PROFILE_META_RESPONSE_LENGTH =
            (short) (PROFILE_META_OFFSET_CIPHERTEXT_HASH + PROFILE_META_CIPHERTEXT_HASH_LENGTH);

    public static final short UPDATE_PROFILE_OFFSET_ADMIN_PIN = (short) 0;
    public static final short UPDATE_PROFILE_OFFSET_NAME_LENGTH = (short) ADMIN_PIN_LENGTH;
    public static final short UPDATE_PROFILE_OFFSET_NAME =
            (short) (UPDATE_PROFILE_OFFSET_NAME_LENGTH + 1);
    public static final short UPDATE_PROFILE_MIN_LENGTH = (short) (UPDATE_PROFILE_OFFSET_NAME + 1);
    public static final short UPDATE_PROFILE_MAX_LENGTH =
            (short) (UPDATE_PROFILE_OFFSET_NAME + DISPLAY_NAME_MAX_LENGTH);

    public static final short UPDATE_IDENTITY_OFFSET_ADMIN_PIN = (short) 0;
    public static final short UPDATE_IDENTITY_OFFSET_VERSION = (short) ADMIN_PIN_LENGTH;
    public static final short UPDATE_IDENTITY_OFFSET_STUDENT_ID_LENGTH =
            (short) (UPDATE_IDENTITY_OFFSET_VERSION + ProfileCrypto.GCM_NONCE_LENGTH);
    public static final short UPDATE_IDENTITY_OFFSET_STUDENT_ID =
            (short) (UPDATE_IDENTITY_OFFSET_STUDENT_ID_LENGTH + 1);
    public static final short UPDATE_IDENTITY_MIN_LENGTH =
            (short) (UPDATE_IDENTITY_OFFSET_STUDENT_ID + 1 + 1 + 1);
    public static final short UPDATE_IDENTITY_MAX_LENGTH =
            (short) (UPDATE_IDENTITY_OFFSET_STUDENT_ID + STUDENT_ID_MAX_LENGTH + 1
                    + DISPLAY_NAME_MAX_LENGTH + PROFILE_EXTENSION_MAX_LENGTH);
    public static final short COMMAND_DATA_MAX_LENGTH = UPDATE_IDENTITY_MAX_LENGTH;

    public static final short MAX_BALANCE = (short) 9999;

    public static final short PHOTO_WIDTH = (short) 180;
    public static final short PHOTO_HEIGHT = (short) 240;
    public static final short PHOTO_LENGTH = (short) 12288;
    public static final byte PHOTO_FORMAT_JPEG = (byte) 0x02;
    public static final short PHOTO_INFO_LENGTH = (short) 7;
    public static final short PHOTO_BEGIN_DATA_LENGTH = (short) 13;
    public static final short PHOTO_BEGIN_OFFSET_ADMIN_PIN = (short) 0;
    public static final short PHOTO_BEGIN_OFFSET_FORMAT = (short) (PHOTO_BEGIN_OFFSET_ADMIN_PIN
            + ADMIN_PIN_LENGTH);
    public static final short PHOTO_BEGIN_OFFSET_WIDTH = (short) (PHOTO_BEGIN_OFFSET_FORMAT + 1);
    public static final short PHOTO_BEGIN_OFFSET_HEIGHT = (short) (PHOTO_BEGIN_OFFSET_WIDTH + 1);
    public static final short PHOTO_BEGIN_OFFSET_TOTAL = (short) (PHOTO_BEGIN_OFFSET_HEIGHT + 1);
    public static final short PHOTO_CHUNK_MAX_LENGTH = (short) 128;
    public static final short PHOTO_READ_MAX_LENGTH = (short) 128;
    public static final short COUNTER_LENGTH = (short) 4;
    public static final short GRANT_QUOTA_DATA_LENGTH = (short) (ADMIN_PIN_LENGTH + 2);
    public static final short GRANT_ADMIN_PIN_OFFSET = (short) 0;
    public static final short GRANT_DELTA_OFFSET = (short) ADMIN_PIN_LENGTH;
    public static final short STATE_OFFSET_BALANCE = (short) 0;
    public static final short STATE_OFFSET_COUNTER = (short) 2;
    public static final short STATE_RESPONSE_LENGTH = (short) (STATE_OFFSET_COUNTER + COUNTER_LENGTH);

    public static final short VISIT_ID_LENGTH = (short) 16;
    public static final byte[] UNASSIGNED_VISIT_ID = new byte[VISIT_ID_LENGTH];

    public static final byte OPERATION_GRANT_QUOTA = (byte) 0x01;
    public static final byte OPERATION_START_VISIT = (byte) 0x02;
    public static final byte OPERATION_END_VISIT = (byte) 0x03;
    static final short GRANT_VISIT_DELTA = (short) 1;
    public static final short START_VISIT_DELTA = (short) -1;
    public static final short END_VISIT_DELTA = (short) 0;

    public static final byte RECEIPT_VERSION = (byte) 0x01;
    public static final short RECEIPT_OFFSET_VERSION = (short) 0;
    public static final short RECEIPT_OFFSET_CARD_ID = (short) 1;
    public static final short RECEIPT_OFFSET_COUNTER = (short) 9;
    public static final short RECEIPT_OFFSET_OPERATION = (short) 13;
    public static final short RECEIPT_OFFSET_DELTA = (short) 14;
    public static final short RECEIPT_OFFSET_BALANCE = (short) 16;
    public static final short RECEIPT_OFFSET_VISIT_ID = (short) 18;
    public static final short RECEIPT_PAYLOAD_LENGTH = (short) 34;
    public static final short RECEIPT_SIGNATURE_MAX_LENGTH = (short) 72;
    public static final short RECEIPT_LENGTH_FIELD_LENGTH = (short) 1;
    public static final short RECEIPT_RESPONSE_MAX_LENGTH = (short) (RECEIPT_PAYLOAD_LENGTH
            + RECEIPT_LENGTH_FIELD_LENGTH + RECEIPT_SIGNATURE_MAX_LENGTH);
    public static final byte[] RECEIPT_DOMAIN = {
            (byte) 'L', (byte) 'A', (byte) 'B', (byte) 'A', (byte) 'C', (byte) 'C',
            (byte) 'E', (byte) 'S', (byte) 'S', (byte) '-', (byte) 'R', (byte) 'E',
            (byte) 'C', (byte) 'E', (byte) 'I', (byte) 'P', (byte) 'T', (byte) '-',
            (byte) 'v', (byte) '1'
    };
    public static final short RECEIPT_DOMAIN_LENGTH = (short) 20;

    public static final short ENROLLMENT_NONCE_LENGTH = (short) 32;
    public static final short ENROLLMENT_PUBLIC_KEY_HASH_LENGTH = (short) 32;
    public static final short ENROLLMENT_SIGNATURE_MAX_LENGTH = (short) 72;
    public static final short ENROLLMENT_MIN_LE = (short) 72;
    public static final byte[] ENROLLMENT_DOMAIN = {
            (byte) 'L', (byte) 'A', (byte) 'B', (byte) 'A', (byte) 'C', (byte) 'C',
            (byte) 'E', (byte) 'S', (byte) 'S', (byte) '-', (byte) 'E', (byte) 'N',
            (byte) 'R', (byte) 'O', (byte) 'L', (byte) 'L', (byte) 'M', (byte) 'E',
            (byte) 'N', (byte) 'T', (byte) '-', (byte) 'v', (byte) '1'
    };
    public static final short ENROLLMENT_DOMAIN_LENGTH = (short) 23;

    public static final byte VERIFY_STUDENT_PIN_DATA_LENGTH = STUDENT_PIN_LENGTH;
    public static final byte CHANGE_STUDENT_PIN_DATA_LENGTH = (byte) (STUDENT_PIN_LENGTH * 2);
    public static final byte UNBLOCK_STUDENT_PIN_DATA_LENGTH = (byte) (ADMIN_PIN_LENGTH + STUDENT_PIN_LENGTH);
    public static final short CHANGE_OLD_PIN_OFFSET = (short) 0;
    public static final short CHANGE_NEW_PIN_OFFSET = (short) STUDENT_PIN_LENGTH;
    public static final short UNBLOCK_ADMIN_PIN_OFFSET = (short) 0;
    public static final short UNBLOCK_NEW_STUDENT_PIN_OFFSET = (short) ADMIN_PIN_LENGTH;

    public static final byte P1_GET_STATUS = (byte) 0x00;
    public static final byte P2_GET_STATUS = (byte) 0x00;
    public static final byte P1P2_ZERO = (byte) 0x00;

    public static final byte LIFECYCLE_UNPERSONALIZED = (byte) 0x00;
    public static final byte LIFECYCLE_ISSUED = (byte) 0x01;
    public static final short CARD_ID_LENGTH = (short) 8;

    public static final short ENROLLMENT_OFFSET_CARD_ID = ENROLLMENT_DOMAIN_LENGTH;
    public static final short ENROLLMENT_OFFSET_PUBLIC_KEY_HASH =
            (short) (ENROLLMENT_OFFSET_CARD_ID + CARD_ID_LENGTH);
    public static final short ENROLLMENT_OFFSET_NONCE =
            (short) (ENROLLMENT_OFFSET_PUBLIC_KEY_HASH + ENROLLMENT_PUBLIC_KEY_HASH_LENGTH);
    public static final short ENROLLMENT_MESSAGE_LENGTH =
            (short) (ENROLLMENT_OFFSET_NONCE + ENROLLMENT_NONCE_LENGTH);
    public static final byte CARD_ID_UNASSIGNED = (byte) 0x00;

    public static final short PROFILE_SIGN_OFFSET_ADMIN_PIN = (short) 0;
    public static final short PROFILE_SIGN_OFFSET_NONCE = (short) ADMIN_PIN_LENGTH;
    public static final short PROFILE_SIGN_DATA_LENGTH =
            (short) (PROFILE_SIGN_OFFSET_NONCE + ENROLLMENT_NONCE_LENGTH);
    public static final short PROFILE_SIGN_MIN_LE = (short) 72;
    static final short PROFILE_HASH_LENGTH = (short) 32;
    public static final byte[] PROFILE_DOMAIN = {
            (byte) 'L', (byte) 'A', (byte) 'B', (byte) 'A', (byte) 'C', (byte) 'C',
            (byte) 'E', (byte) 'S', (byte) 'S', (byte) '-', (byte) 'P', (byte) 'R',
            (byte) 'O', (byte) 'F', (byte) 'I', (byte) 'L', (byte) 'E', (byte) '-',
            (byte) 'v', (byte) '1'
    };
    public static final short PROFILE_DOMAIN_LENGTH = (short) 20;
    public static final short PROFILE_OFFSET_CARD_ID = PROFILE_DOMAIN_LENGTH;
    public static final short PROFILE_OFFSET_PUBLIC_KEY_HASH =
            (short) (PROFILE_OFFSET_CARD_ID + CARD_ID_LENGTH);
    public static final short PROFILE_OFFSET_NONCE =
            (short) (PROFILE_OFFSET_PUBLIC_KEY_HASH + ENROLLMENT_PUBLIC_KEY_HASH_LENGTH);
    public static final short PROFILE_OFFSET_HASH =
            (short) (PROFILE_OFFSET_NONCE + ENROLLMENT_NONCE_LENGTH);
    public static final short PROFILE_MESSAGE_LENGTH =
            (short) (PROFILE_OFFSET_HASH + PROFILE_HASH_LENGTH);

    public static final short OFFSET_MAGIC = (short) 0;
    public static final short OFFSET_PROTOCOL_VERSION = (short) 9;
    public static final short OFFSET_AID_LENGTH = (short) 10;
    public static final short OFFSET_INSTANCE_AID = (short) 11;
    static final short STATUS_AUTH_OFFSET_BALANCE = (short) 0;
    public static final short STATUS_AUTH_OFFSET_COUNTER = STATE_OFFSET_COUNTER;
    public static final short STATUS_AUTH_OFFSET_ACTIVE_VISIT = STATE_RESPONSE_LENGTH;
    public static final short STATUS_AUTH_OFFSET_ACTIVE_VISIT_ID =
            (short) (STATUS_AUTH_OFFSET_ACTIVE_VISIT + 1);
    public static final byte STATUS_ACTIVE_VISIT_CLOSED = (byte) 0x00;
    public static final byte STATUS_ACTIVE_VISIT_OPEN = (byte) 0x01;
    static final short STATUS_AUTH_STATE_LENGTH =
            (short) (STATUS_AUTH_OFFSET_ACTIVE_VISIT_ID + VISIT_ID_LENGTH);

    private Protocol() {
    }

    public static short statusResponseLength(byte instanceAidLength) {
        return (short) (OFFSET_INSTANCE_AID + instanceAidLength + 1 + CARD_ID_LENGTH);
    }

    public static short authenticatedStatusResponseLength(byte instanceAidLength) {
        return (short) (statusResponseLength(instanceAidLength) + STATUS_AUTH_STATE_LENGTH);
    }

    public static short lifecycleOffset(byte instanceAidLength) {
        return (short) (OFFSET_INSTANCE_AID + instanceAidLength);
    }

    public static short cardIdOffset(byte instanceAidLength) {
        return (short) (lifecycleOffset(instanceAidLength) + 1);
    }

    public static short profileDisplayNameLengthOffset(short studentIdLength) {
        return (short) (PROFILE_OFFSET_STUDENT_ID + studentIdLength);
    }

    static short profileResponseLength(short studentIdLength, short displayNameLength) {
        return (short) (profileDisplayNameLengthOffset(studentIdLength) + 1 + displayNameLength);
    }
}

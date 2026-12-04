package vn.labaccess.desktop;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import vn.labaccess.desktop.card.PersonalizeRequest;
import vn.labaccess.desktop.transport.SimulatorConnection;

public final class PhotoJpegBoundaryVerify {
    private static int checks;
    private static final String PRODUCT_AID = "F04C4142010101";
    private static final String TEST_AID = "F04C4142020101";
    private PhotoJpegBoundaryVerify() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toAbsolutePath();
        Path evidence = Path.of(args[1]).toAbsolutePath();
        char[] admin = pin(8), student = pin(6);
        try {
            for (String mode : new String[] {"memory-report", "photo-wipe-check",
                    "photo-finish-after-length-fault", "photo-tag-tamper", "photo-ciphertext-tamper",
                    "photo-metadata-version-tamper", "photo-metadata-algorithm-tamper", "photo-length-zero-tamper"}) {
                Path cap = root.resolve("applet/build/variants/" + mode
                        + "-deliverables/vn/labaccess/card/javacard/card.cap");
                try (CryptoInspectorSimulator simulator = new CryptoInspectorSimulator(root, evidence.resolve(mode))) {
                    simulator.install(cap, admin);
                    SimulatorConnection connection = open(simulator.port(), TEST_AID);
                    try {
                        if (mode.equals("memory-report")) { memory(connection, "install"); }
                        byte[] payload = PersonalizeRequest.payload(admin, "A1B2C3D411223344", "CT2024008",
                                student, "Sinh viên ảnh", "CNTT1");
                        try { expect(connection.transmit(new CommandAPDU(0x80, 0x30, 0, 0, payload, 256)), 0x9000, "personalize " + mode); }
                        finally { Arrays.fill(payload, (byte) 0); }
                        if (mode.equals("memory-report") || mode.equals("photo-wipe-check")) {
                            byte[] baseline = mode.equals("memory-report") ? memory(connection, "personalize") : null;
                            for (int length : new int[] {1, 128, 512, 513, 12288}) {
                                byte[] image = bytes(length);
                                upload(connection, admin, image, length != 1, 0x9000);
                                require(Arrays.equals(image, read(connection, student, length)), "boundary roundtrip " + length);
                            }
                            byte[] original = bytes(12288);
                            begin(connection, admin, 513, true, 0x9000);
                            write(connection, 0, bytes(128), 0x9000);
                            expect(connection.transmit(new CommandAPDU(0x80, 0x35, 0, 0)), 0x6985, "reject incomplete finish");
                            require(Arrays.equals(original, read(connection, student, original.length)), "incomplete upload preserves active image");
                            begin(connection, admin, 513, true, 0x9000);
                            write(connection, 0, bytes(128), 0x9000);
                            expect(connection.transmit(new CommandAPDU(0x80, 0x10, 0, 0, 256)), 0x9000, "intervening command");
                            write(connection, 128, bytes(1), 0x6985);
                            require(Arrays.equals(original, read(connection, student, original.length)), "interruption preserves active image");
                            begin(connection, admin, 12289, true, 0x6A80);
                            begin(connection, admin, 0, true, 0x6A80);
                            begin(connection, admin, 513, true, 0x9000);
                            write(connection, 0x8000, bytes(1), 0x6A86);
                            begin(connection, admin, 513, true, 0x9000);
                            write(connection, 0, bytes(129), 0x6700);
                            verify(connection, student);
                            expect(connection.transmit(new CommandAPDU(0x80, 0x34, 0x80, 0, 1)), 0x6A86, "negative read offset");
                            verify(connection, student);
                            expect(connection.transmit(new CommandAPDU(0x80, 0x34, 0, 1, 1)), 0x6A86, "nonsequential read");
                            verify(connection, student);
                            expect(connection.transmit(new CommandAPDU(0x80, 0x34, 0, 0, 1)), 0x9000, "partial read before SELECT");
                            select(connection, TEST_AID);
                            expect(connection.transmit(new CommandAPDU(0x80, 0x34, 0, 1, 1)), 0x6982, "SELECT clears authorization");
                            require(Arrays.equals(original, read(connection, student, original.length)), "read after SELECT has clean scratch");
                            if (baseline != null) {
                                byte[] after = memory(connection, "after uploads reads replacements");
                                require(Arrays.equals(baseline, after), "no persistent or transient growth across repeated operations");
                            }
                        } else if (mode.equals("photo-finish-after-length-fault")) {
                            byte[] original = bytes(513);
                            upload(connection, admin, original, false, 0x9000);
                            upload(connection, admin, bytes(12287), true, 0x6F00);
                            require(Arrays.equals(original, read(connection, student, original.length)), "transaction rollback preserves old photo");
                        } else {
                            upload(connection, admin, bytes(1025), false, 0x9000);
                            verify(connection, student);
                            ResponseAPDU response = connection.transmit(new CommandAPDU(0x80, 0x34, 0, 0, 128));
                            expect(response, 0x6F00, mode + " rejected before first byte");
                            require(response.getData().length == 0, mode + " zero plaintext");
                            expect(connection.transmit(new CommandAPDU(0x80, 0x34, 0, 0, 128)), 0x6982, mode + " clears authorization");
                        }
                    } finally { connection.close(); }
                }
            }
            System.out.println("PHOTO JPEG BOUNDARY PASS: " + checks + " checks");
        } finally { Arrays.fill(admin, '\0'); Arrays.fill(student, '\0'); }
    }

    private static SimulatorConnection open(int port, String aid) throws Exception {
        SimulatorConnection connection = SimulatorConnection.open("127.0.0.1", port);
        select(connection, aid);
        return connection;
    }

    private static void select(SimulatorConnection connection, String aid) throws Exception {
        expect(connection.transmit(new CommandAPDU(0, 0xA4, 4, 0, HexFormat.of().parseHex(aid))), 0x9000, "select");
    }

    private static void begin(SimulatorConnection connection, char[] admin, int length, boolean replace, int sw) throws Exception {
        byte[] payload = new byte[13];
        for (int i = 0; i < admin.length; i++) { payload[i] = (byte) admin[i]; }
        payload[8] = 2; payload[9] = (byte) 180; payload[10] = (byte) 240;
        payload[11] = (byte) (length >>> 8); payload[12] = (byte) length;
        try { expect(connection.transmit(new CommandAPDU(0x80, replace ? 0x36 : 0x32, 0, 0, payload)), sw, "begin length " + length); }
        finally { Arrays.fill(payload, (byte) 0); }
    }

    private static void write(SimulatorConnection connection, int offset, byte[] bytes, int sw) throws Exception {
        expect(connection.transmit(new CommandAPDU(0x80, 0x33, offset >>> 8, offset & 255, bytes)), sw, "write " + offset + "/" + bytes.length);
    }

    private static void upload(SimulatorConnection connection, char[] admin, byte[] bytes, boolean replace, int finishSw) throws Exception {
        begin(connection, admin, bytes.length, replace, 0x9000);
        for (int offset = 0; offset < bytes.length; offset += 128) {
            write(connection, offset, Arrays.copyOfRange(bytes, offset, Math.min(bytes.length, offset + 128)), 0x9000);
        }
        expect(connection.transmit(new CommandAPDU(0x80, 0x35, 0, 0)), finishSw, "finish " + bytes.length);
    }

    private static void verify(SimulatorConnection connection, char[] pin) throws Exception {
        byte[] bytes = new byte[pin.length];
        for (int i = 0; i < pin.length; i++) { bytes[i] = (byte) pin[i]; }
        try { expect(connection.transmit(new CommandAPDU(0x80, 0x20, 0, 0, bytes)), 0x9000, "verify"); }
        finally { Arrays.fill(bytes, (byte) 0); }
    }

    private static byte[] read(SimulatorConnection connection, char[] pin, int length) throws Exception {
        verify(connection, pin);
        byte[] bytes = new byte[length];
        for (int offset = 0; offset < length;) {
            int count = Math.min(128, length - offset);
            ResponseAPDU response = connection.transmit(new CommandAPDU(0x80, 0x34, offset >>> 8, offset & 255, count));
            expect(response, 0x9000, "read " + offset);
            require(response.getData().length == count, "exact read length");
            System.arraycopy(response.getData(), 0, bytes, offset, count);
            offset += count;
        }
        return bytes;
    }

    private static byte[] memory(SimulatorConnection connection, String stage) throws Exception {
        ResponseAPDU response = connection.transmit(new CommandAPDU(0x80, 0x7F, 0, 0, 12));
        expect(response, 0x9000, "32-bit memory report");
        byte[] data = response.getData();
        require(data.length == 12, "memory report length 12");
        java.nio.ByteBuffer values = java.nio.ByteBuffer.wrap(data);
        System.out.println("MEMORY " + stage + " persistent=" + values.getInt()
                + " reset=" + values.getInt() + " deselect=" + values.getInt());
        return data;
    }

    private static byte[] bytes(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) { bytes[i] = (byte) (i * 31 + i / 512); }
        return bytes;
    }

    private static char[] pin(int length) {
        SecureRandom random = new SecureRandom();
        char[] pin = new char[length];
        for (int i = 0; i < length; i++) { pin[i] = (char) ('0' + random.nextInt(10)); }
        return pin;
    }

    private static void expect(ResponseAPDU response, int sw, String name) {
        require(response.getSW() == sw, name + String.format(" SW=%04X expected=%04X", response.getSW(), sw));
    }

    private static void require(boolean condition, String name) {
        if (!condition) { throw new AssertionError(name); }
        checks++;
    }
}

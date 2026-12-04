package vn.labaccess.desktop;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

import vn.labaccess.desktop.card.CardGateway;
import vn.labaccess.desktop.card.CryptoInspection;
import vn.labaccess.desktop.card.CryptoInspectionCommands;
import vn.labaccess.desktop.card.EncryptedRecord;
import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.card.ProfileCodec;
import vn.labaccess.desktop.card.Sw;
import vn.labaccess.desktop.transport.SimulatorConnection;

public final class CryptoInspectorVerify {
    private static final byte[] AID = HexFormat.of().parseHex("F04C4142010101");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static int checks;

    private CryptoInspectorVerify() { }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toAbsolutePath();
        Path evidence = Path.of(args[1]).toAbsolutePath();
        System.setProperty("labaccess.cryptoInspector", "true");
        System.clearProperty("labaccess.virtualReader");
        char[] admin = pin(8);
        char[] student = pin(6);
        try {
            Path demo = root.resolve("applet/build/crypto-inspector/deliverables/card/javacard/card.cap");
            try (CryptoInspectorSimulator simulator = new CryptoInspectorSimulator(root, evidence.resolve("demo"))) {
                simulator.install(demo, admin);
                rawUnissued(simulator.port());
                CardGateway gateway = new CardGateway("127.0.0.1", simulator.port());
                require(gateway.connect().ok() && gateway.identify().ok(), "demo identify");
                try {
                    require(gateway.personalize(admin, "A1B2C3D411223344", "CT2024008", student,
                            "Sinh viên kiểm thử Á", "CNTT1").ok(), "personalization unchanged");
                    CryptoInspectionCommands commands = gateway.inspection();
                    try (CryptoInspection profile = commands.inspect(student, false)) {
                        require(profile.comparison().equals("MATCH"), "original write snapshot matches fresh decrypt");
                        require(ProfileCodec.parse(profile.plaintext()).ok(), "profile schema from Applet");
                        require(profile.record().length() == profile.plaintext().length + 30,
                                "record framing is ciphertext plus header nonce tag");
                    }
                    byte[] image = vn.labaccess.desktop.ui.photo.PhotoDraft.fromFile(root.resolve("docs/anhthe2.jpeg"));
                    require(gateway.uploadPhoto(image, admin).ok(), "photo upload unchanged");
                    try (CryptoInspection photo = commands.inspect(student, true)) {
                        require(Arrays.equals(image, photo.plaintext()), "JPEG bytes authenticated through blocks");
                        require(photo.record().blockCount() == (image.length + 511) / 512, "photo view contains actual active-slot ciphertext");
                        require(photo.comparison().equals("NOT AVAILABLE"), "no fabricated original photo snapshot");
                    }
                    for (boolean photo : new boolean[] {false, true}) {
                        proofs(commands, student, admin, photo);
                    }
                    persistence(gateway, simulator, student);
                    regression(gateway, admin, student);
                    gateway.disconnect();
                    rawIssued(simulator.port(), student);
                    require(gateway.connect().ok() && gateway.identify().ok(), "reconnect after boundary tests");
                    gateway.disconnect();
                    CryptoInspectorUiVerify.run(simulator.port(), student, admin, evidence);
                    Arrays.fill(image, (byte) 0);
                } finally {
                    gateway.disconnect();
                }
            }
            Path product = root.resolve("applet/build/deliverables/card/javacard/card.cap");
            if (!Files.exists(product)) {
                try (var files = Files.walk(root.resolve("applet/build/deliverables"))) {
                    product = files.filter(path -> path.toString().endsWith(".cap")).findFirst().orElseThrow();
                }
            }
            try (CryptoInspectorSimulator simulator = new CryptoInspectorSimulator(root, evidence.resolve("product"))) {
                simulator.install(product, admin);
                rawProduction(simulator.port());
            }
            System.out.println("CRYPTO INSPECTOR PASS: " + checks + " runtime checks plus JavaFX checks");
        } finally {
            Arrays.fill(admin, '\0');
            Arrays.fill(student, '\0');
        }
    }

    private static void proofs(CryptoInspectionCommands commands, char[] student, char[] admin,
            boolean photo) throws Exception {
        String kind = photo ? "photo" : "profile";
        try (CryptoInspection written = commands.rewriteSame(student, admin, photo)) {
            require(written.comparison().equals("MATCH"), kind + " snapshot comes from actual confirmed rewrite");
            int[] offsets = {2, 14, written.record().tagOffset()};
            for (int offset : offsets) {
                try (var tamper = commands.tamper(student, photo, offset)) {
                    require(tamper.detected(), kind + " real GCM rejects changed bit at offset " + offset);
                    require(tamper.responseLength() == 0 && tamper.originalUnchanged(),
                            kind + " no plaintext on tag failure and stored bytes unchanged");
                }
            }
        }
        try (var nonce = commands.compareNonces(student, admin, photo)) {
            require(nonce.matches() && nonce.noncesDiffer() && nonce.ciphertextsDiffer() && nonce.verified(),
                    kind + " two real persistent records of one plaintext use different nonces");
            samplesMatchStored(commands, student, nonce, photo, kind);
        }
    }

    private static void samplesMatchStored(CryptoInspectionCommands commands, char[] student,
            CryptoInspectionCommands.NonceResult nonce, boolean photo, String kind) throws Exception {
        byte[] stored;
        try (CryptoInspection live = commands.inspect(student, photo)) {
            stored = live.plaintext();
        }
        try {
            require(Arrays.equals(stored, nonce.firstPlaintext()) && Arrays.equals(stored, nonce.secondPlaintext()),
                    kind + " both records decrypt to the stored plaintext, not only to each other"
                            + diagnostic(stored, nonce.firstPlaintext(), photo));
            if (!photo) {
                ProfileCodec.Parse parsed = ProfileCodec.parse(nonce.firstPlaintext());
                require(parsed.ok(), kind + " first record decrypts to schema-valid profile: " + parsed.problem());
            }
        } finally {
            Arrays.fill(stored, (byte) 0);
        }
    }

    private static String diagnostic(byte[] stored, byte[] sample, boolean photo) {
        int first = -1;
        int differences = 0;
        int zeros = 0;
        for (int index = 0; index < Math.min(stored.length, sample.length); index++) {
            if (stored[index] != sample[index]) {
                differences++;
                if (first < 0) { first = index; }
            }
        }
        for (byte value : sample) {
            if (value == 0) { zeros++; }
        }
        boolean shifted = sample.length == stored.length
                && Arrays.equals(Arrays.copyOfRange(stored, 1, stored.length),
                        Arrays.copyOfRange(sample, 0, sample.length - 1));
        String schema = photo ? "JPEG valid=" + PhotoImage.validJpeg(sample)
                : String.valueOf(ProfileCodec.parse(sample).problem());
        return " | stored=" + stored.length + "B sample=" + sample.length + "B firstDiff=" + first
                + " diffCount=" + differences + " sampleZeros=" + zeros + " shiftedByOne=" + shifted
                + " storedSchema=" + (photo ? "n/a" : ProfileCodec.parse(stored).ok())
                + " sampleSchema=" + schema;
    }

    private static void persistence(CardGateway gateway, CryptoInspectorSimulator simulator, char[] student)
            throws Exception {
        var commands = gateway.inspection();
        var profile = commands.baseline(student, false);
        var photo = commands.baseline(student, true);
        require(commands.comparePersistence(student, profile).startsWith("CHƯA KIỂM"),
                "same-session cache is not persistent evidence");
        require(gateway.disconnect().ok(), "disconnect before fresh read");
        require(gateway.connect().ok() && gateway.identify().ok(), "same simulator fresh connection");
        require(commands.comparePersistence(student, profile).startsWith("MATCH"), "profile persists after reconnect");
        require(commands.comparePersistence(student, photo).startsWith("MATCH"), "photo persists after reconnect");
        require(gateway.disconnect().ok(), "disconnect before EEPROM restart");
        simulator.restart();
        require(gateway.connect().ok() && gateway.identify().ok(), "restart with same EEPROM identify");
        require(commands.comparePersistence(student, profile).startsWith("MATCH"), "profile persists after EEPROM reload");
        require(commands.comparePersistence(student, photo).startsWith("MATCH"), "photo persists after EEPROM reload");
        try (CryptoInspection read = commands.inspect(student, false)) {
            require(read.comparison().equals("NOT AVAILABLE"), "reconnect clears input snapshot, not replaced by decrypt");
        }
    }

    private static void regression(CardGateway gateway, char[] admin, char[] student) throws Exception {
        require(gateway.readProfileWithPin(student).ok(), "regression GET_PROFILE");
        require(gateway.readProfileCryptoMetaWithPin(student).ok(), "regression metadata INS40 unchanged");
        require(gateway.readPhoto(student).ok() && PhotoImage.validJpeg(gateway.lastPhoto()),
                "regression regular photo read");
        byte[] digits = new byte[admin.length];
        for (int index = 0; index < digits.length; index++) { digits[index] = (byte) admin[index]; }
        try {
            require(gateway.grantCommand(digits, 3).transmit().getSW() == Sw.OK, "regression GRANT transaction");
            require(gateway.verifyStudentPin(student).ok() && gateway.readLastReceipt(null).ok()
                    && gateway.lastReceiptSignatureOk(), "regression receipt signature verified");
        } finally {
            Arrays.fill(digits, (byte) 0);
        }
        String activity = gateway.inspection().activity().toString();
        require(!activity.contains(new String(admin)) && !activity.contains(new String(student)),
                "APDU activity does not contain PIN or payload");
    }

    private static SimulatorConnection raw(int port) throws Exception {
        SimulatorConnection connection = SimulatorConnection.open("127.0.0.1", port);
        require(connection.transmit(new CommandAPDU(0, 0xA4, 4, 0, AID, 256)).getSW() == Sw.OK,
                "raw select");
        return connection;
    }

    private static void rawUnissued(int port) throws Exception {
        SimulatorConnection connection = raw(port);
        try {
            for (int ins = 0x43; ins <= 0x46; ins++) {
                expect(connection, command(ins, 0, 0, 128), Sw.CONDITIONS_NOT_SATISFIED, "unissued rejected");
            }
        } finally { connection.close(); }
    }

    private static void rawProduction(int port) throws Exception {
        SimulatorConnection connection = raw(port);
        try {
            for (int ins = 0x43; ins <= 0x46; ins++) {
                expect(connection, command(ins, 0, 0, 128), Sw.INS_NOT_SUPPORTED, "product rejects demo INS");
            }
        } finally { connection.close(); }
    }

    private static void rawIssued(int port, char[] student) throws Exception {
        SimulatorConnection connection = raw(port);
        try {
            for (int ins = 0x43; ins <= 0x46; ins++) {
                expect(connection, command(ins, 0, 0, 128), Sw.SECURITY_NOT_SATISFIED, "PIN required");
            }
            authorize(connection, student);
            expect(connection, command(0x43, 0, 0, 128), Sw.OK, "authorized record read");
            expect(connection, command(0x43, 0, 0, 128), Sw.SECURITY_NOT_SATISFIED, "permission consumed");
            authorize(connection, student);
            expect(connection, command(0x43, 255, 255, 128), Sw.WRONG_P1P2, "out-of-range record offset");
            expect(connection, command(0x43, 0, 0, 128), Sw.SECURITY_NOT_SATISFIED, "error consumes permission");
            authorize(connection, student);
            expect(connection, command(0x43, 0, 0, 129), Sw.WRONG_LENGTH, "oversized Le");
            authorize(connection, student);
            expect(connection, new CommandAPDU(0x80, 0x43, 0, 0, new byte[] {1}, 32),
                    Sw.WRONG_LENGTH, "unexpected Lc");
            authorize(connection, student);
            expect(connection, new CommandAPDU(0x80, 0x46, 0, 0, new byte[] {0, 0, 14}, 2),
                    Sw.WRONG_LENGTH, "verify copy requires four request bytes");
            authorize(connection, student);
            expect(connection, new CommandAPDU(0x80, 0x46, 0, 1, new byte[] {0, 0, 14, 0}, 2),
                    Sw.WRONG_P1P2, "verify copy requires zero P1/P2");
            authorize(connection, student);
            expect(connection, new CommandAPDU(0x80, 0x46, 0, 0, new byte[] {2, 0, 14, 0}, 2),
                    Sw.WRONG_DATA, "verify copy rejects unknown asset id");
            authorize(connection, student);
            expect(connection, new CommandAPDU(0x80, 0x46, 0, 0, new byte[] {0, (byte) 0xFF, (byte) 0xFF, 0}, 2),
                    Sw.WRONG_DATA, "verify copy rejects offset outside record");
            authorize(connection, student);
            expect(connection, new CommandAPDU(0x80, 0x46, 0, 0, new byte[] {0, 0, 14, 2}, 2),
                    Sw.WRONG_DATA, "verify copy rejects unknown mask");
        } finally { connection.close(); }
    }

    private static CommandAPDU command(int ins, int p1, int p2, int le) {
        return ins == 0x46 ? new CommandAPDU(0x80, ins, p1, p2, new byte[] {0, 0, 14, 0}, le)
                : new CommandAPDU(0x80, ins, p1, p2, new byte[] {0}, le);
    }

    private static void authorize(SimulatorConnection connection, char[] pin) throws Exception {
        byte[] digits = new byte[pin.length];
        for (int index = 0; index < digits.length; index++) { digits[index] = (byte) pin[index]; }
        try {
            expect(connection, new CommandAPDU(0x80, 0x20, 0, 0, digits), Sw.OK, "VERIFY");
        } finally { Arrays.fill(digits, (byte) 0); }
    }

    private static void expect(SimulatorConnection connection, CommandAPDU command, int expected, String name)
            throws Exception {
        ResponseAPDU response = connection.transmit(command);
        require(response.getSW() == expected && (expected == Sw.OK || response.getData().length == 0),
                String.format("%s INS=%02X SW=%04X len=%d", name, command.getINS(), response.getSW(),
                        response.getData().length));
    }

    static void require(boolean condition, String name) {
        if (!condition) { throw new AssertionError(name); }
        checks++;
        System.out.println("PASS " + name);
    }

    private static char[] pin(int length) {
        char[] value = new char[length];
        for (int index = 0; index < length; index++) { value[index] = (char) ('0' + RANDOM.nextInt(10)); }
        return value;
    }
}

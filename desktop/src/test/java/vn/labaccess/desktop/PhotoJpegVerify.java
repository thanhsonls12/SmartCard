package vn.labaccess.desktop;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import vn.labaccess.desktop.card.CardGateway;
import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.ui.photo.PhotoDraft;

public final class PhotoJpegVerify {
    private static int checks;
    private PhotoJpegVerify() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toAbsolutePath();
        Path evidence = Path.of(args[1]).toAbsolutePath();
        char[] admin = pin(8), student = pin(6);
        System.clearProperty("labaccess.virtualReader");
        System.clearProperty("labaccess.cryptoInspector");
        byte[] first = PhotoDraft.fromFile(root.resolve("docs/anhthe.jpg"));
        byte[] second = PhotoDraft.fromFile(root.resolve("docs/anhthe2.jpeg"));
        require(PhotoImage.validJpeg(first) && PhotoImage.validJpeg(second), "bounded 180x240 JPEG drafts");
        System.out.println("JPEG bytes: first=" + first.length + " second=" + second.length);
        Files.createDirectories(evidence);
        Files.write(evidence.resolve("first.jpg"), first);
        Files.write(evidence.resolve("second.jpg"), second);
        try (CryptoInspectorSimulator simulator = new CryptoInspectorSimulator(root, evidence.resolve("product"))) {
            simulator.install(root.resolve("applet/build/deliverables/vn/labaccess/card/javacard/card.cap"), admin);
            CardGateway gateway = new CardGateway("127.0.0.1", simulator.port());
            try {
                require(gateway.connect().ok() && gateway.identify().ok(), "identify protocol v2");
                require(gateway.status().protocolVersion() == 2, "v2 reported");
                require(gateway.personalize(admin, "A1B2C3D411223344", "CT2024008", student,
                        "Sinh viên kiểm thử ảnh", "CNTT1").ok(), "personalize");
                require(gateway.uploadPhoto(first, admin).ok(), "upload first JPEG");
                require(gateway.readPhoto(student).ok(), "read first JPEG");
                require(Arrays.equals(first, gateway.lastPhoto()), "first byte-for-byte roundtrip");
                require(gateway.replacePhoto(second, admin).ok(), "replace second JPEG");
                require(gateway.readPhoto(student).ok(), "read replacement JPEG");
                require(Arrays.equals(second, gateway.lastPhoto()), "replacement byte-for-byte roundtrip");
                gateway.disconnect();
                simulator.restart();
                require(gateway.connect().ok() && gateway.identify().ok(), "restart with private EEPROM");
                require(gateway.readPhoto(student).ok(), "read after EEPROM restart");
                require(Arrays.equals(second, gateway.lastPhoto()), "replacement survives restart");
            } finally {
                gateway.disconnect();
            }
        } finally {
            Arrays.fill(admin, '\0');
            Arrays.fill(student, '\0');
        }
        System.out.println("PHOTO JPEG PASS: " + checks + " checks");
    }

    private static char[] pin(int length) {
        SecureRandom random = new SecureRandom();
        char[] result = new char[length];
        for (int i = 0; i < length; i++) { result[i] = (char) ('0' + random.nextInt(10)); }
        return result;
    }

    private static void require(boolean ok, String name) {
        if (!ok) { throw new AssertionError(name); }
        checks++;
        System.out.println("PASS " + name);
    }
}

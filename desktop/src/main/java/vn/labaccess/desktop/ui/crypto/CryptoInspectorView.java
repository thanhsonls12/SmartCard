package vn.labaccess.desktop.ui.crypto;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import vn.labaccess.desktop.card.CryptoInspection;
import vn.labaccess.desktop.card.CryptoInspectionCommands;
import vn.labaccess.desktop.card.EncryptedRecord;
import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.card.Sw;
import vn.labaccess.desktop.transport.ApduActivity;
import vn.labaccess.desktop.ui.foundation.Icons;
import vn.labaccess.desktop.ui.foundation.UiColumns;
import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.ui.foundation.UiSection;
import vn.labaccess.desktop.ui.shared.UiLabels;
import vn.labaccess.desktop.ui.shared.UiRows;

public final class CryptoInspectorView {

    public enum Action { READ, REWRITE, NONCE, TAMPER, BASELINE, COMPARE }
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private final BorderPane node = new BorderPane();
    private final Label identity = UiLabels.value();
    private final Label feedback = UiLabels.value();
    private final PasswordField pin = new PasswordField();
    private final ToggleGroup assets = new ToggleGroup();
    private final ToggleButton profileScope;
    private final ToggleButton photoScope;
    private final TabPane modes = new TabPane();
    private final EnumMap<Action, Button> actions = new EnumMap<>(Action.class);
    private final PlaintextPane original = new PlaintextPane("01 · Plaintext trước mã hóa");
    private final PlaintextPane decrypted = new PlaintextPane("03 · Plaintext sau giải mã");
    private final HexViewer stored = new HexViewer();
    private final TextArea metadata = codeArea(8, true, "Chưa đọc — nhập PIN rồi bấm Đọc & kiểm chứng");
    private final Label checks = status();
    private final PlaintextPane noncePlain1 = new PlaintextPane("Plaintext 1 — Applet giải mã");
    private final PlaintextPane noncePlain2 = new PlaintextPane("Plaintext 2 — Applet giải mã");
    private final TextArea nonceMeta1 = codeArea(7, true, "Chưa có record của lần ghi thứ nhất");
    private final TextArea nonceMeta2 = codeArea(7, true, "Chưa có record của lần ghi thứ hai");
    private final Label nonceChecks = status();
    private final ComboBox<String> tamperTarget = new ComboBox<>();
    private final HexViewer tamperBefore = new HexViewer();
    private final HexViewer tamperAfter = new HexViewer();
    private final Label tamperChecks = status();
    private final TextArea persistence = codeArea(5, true, "Chưa có mốc — bấm 1. Ghi nhận mốc SHA-256");
    private final TextArea activity = codeArea(16, false, "Chưa có APDU — thao tác trên thẻ sẽ được ghi ở đây");
    private int recordLength;

    public CryptoInspectorView(Consumer<Action> action, Runnable assetChanged) {
        node.getStyleClass().add("la-crypto-inspector");
        modes.setId("crypto-modes");
        modes.getStyleClass().add("la-tabs");
        checks.setId("crypto-checks");
        feedback.setId("crypto-feedback");
        nonceChecks.setId("crypto-nonce-checks");
        tamperChecks.setId("crypto-tamper-checks");
        Label title = new Label("Crypto Inspector");
        title.getStyleClass().add("la-brand");
        Label badge = new Label("DEMO / TEST");
        badge.getStyleClass().add("la-crypto-badge");
        HBox titleRow = new HBox(UiScale.SPACE_3, title, badge);
        titleRow.setAlignment(Pos.BOTTOM_LEFT);
        Label subtitle = UiLabels.caption("Bằng chứng mật mã từ Java Card Applet · AES-128-GCM tại chỗ,"
                + " khóa chỉ nằm trong thẻ");
        subtitle.setWrapText(true);
        identity.getStyleClass().add("la-crypto-facts");
        identity.setWrapText(true);
        feedback.setWrapText(true);
        node.setMinWidth(0);
        pin.setId("crypto-pin");
        pin.setAccessibleText("PIN sinh viên, 6 chữ số; xóa ngay sau khi gửi");
        pin.setPromptText("6 chữ số");
        pin.setPrefColumnCount(8);
        Button read = button(Action.READ, "Đọc & kiểm chứng", action);
        read.getStyleClass().add("la-primary");
        Button rewrite = button(Action.REWRITE, "Ghi lại cùng dữ liệu…", action);
        profileScope = scope("Hồ sơ sinh viên", 0);
        photoScope = scope("Ảnh sinh viên", 1);
        profileScope.setSelected(true);
        assets.selectedToggleProperty().addListener((observable, was, now) -> {
            if (now == null) {
                assets.selectToggle(was);
                return;
            }
            assetChanged.run();
        });
        HBox scope = new HBox(UiScale.SPACE_1, profileScope, photoScope);
        scope.setId("crypto-assets");
        scope.setAlignment(Pos.CENTER_LEFT);
        FlowPane controls = UiRows.wrapping(scope, UiRows.field("PIN sinh viên", pin), read, rewrite);
        controls.getStyleClass().add("la-crypto-bar");
        controls.setRowValignment(VPos.CENTER);
        Label warning = UiLabels.caption("APDU hiện tại truyền plaintext. Mã hóa at-rest ≠ Secure Messaging.");
        warning.getStyleClass().add("la-crypto-warning");
        warning.setGraphic(Icons.warning());
        warning.setWrapText(true);
        VBox header = new VBox(UiScale.SPACE_2, titleRow, subtitle, identity, controls, feedback, warning);
        header.getStyleClass().add("la-crypto-hero");
        header.setPadding(UiScale.blockInsets());
        node.setTop(header);

        FlowPane coloredLegend = UiRows.wrapping(legend("Header", "la-hex-header", "la-crypto-swatch--header"),
                legend("Nonce", "la-hex-nonce", "la-crypto-swatch--nonce"),
                legend("Ciphertext", "la-hex-ciphertext", "la-crypto-swatch--ciphertext"),
                legend("Authentication Tag", "la-hex-tag", "la-crypto-swatch--tag"));
        coloredLegend.getStyleClass().add("la-crypto-legend");
        Label legend = UiLabels.caption("Header 00–01 · Nonce 02–0D · Ciphertext từ 0E · Tag 16 byte cuối");
        legend.setWrapText(true);
        VBox encrypted = UiSection.of("02 · Encrypted record trong thẻ", checks, metadata,
                coloredLegend, stored.node());
        encrypted.getStyleClass().add("la-crypto-panel--focus");
        UiColumns three = new UiColumns(1200, 31, original.node(),
                new UiColumns(760, 55, encrypted, decrypted.node()));
        VBox flow = UiSection.of("Ranh giới thực thi",
                UiLabels.caption("HOST APPLICATION  →  Command APDU (plaintext hồ sơ / ảnh)"),
                UiLabels.caption("JAVA CARD APPLET  →  AES-GCM Encrypt  →  Persistent Memory"),
                UiLabels.caption("JAVA CARD APPLET  →  AES-GCM Decrypt + Verify Tag  →  Response APDU"),
                UiLabels.caption("HOST APPLICATION  ←  Plaintext chỉ khi xác thực Tag thành công"));
        modes.getTabs().add(UiSection.tab("Encryption & Decryption", three, legend, flow));

        VBox first = UiSection.of("Record lần 1 — sau lần ghi thứ nhất", nonceMeta1, noncePlain1.node());
        VBox second = UiSection.of("Record lần 2 — sau lần ghi thứ hai", nonceMeta2, noncePlain2.node());
        modes.getTabs().add(UiSection.tab("Nonce Comparison",
                button(Action.NONCE, "Ghi lại cùng dữ liệu & so sánh nonce", action),
                UiLabels.caption("Đọc record hiện tại, ghi lại đúng plaintext đó qua lệnh cập nhật hợp lệ"
                        + " (cần Admin PIN), rồi đọc record mới. Không mã hóa lại trên Host; mỗi lần ghi"
                        + " phải dùng nonce mới nên ciphertext và tag phải khác."),
                nonceChecks, new UiColumns(1000, 50, first, second)));
        tamperTarget.getItems().addAll("Ciphertext", "Authentication Tag", "Nonce");
        tamperTarget.getSelectionModel().selectFirst();
        tamperTarget.setId("crypto-tamper-target");
        modes.getTabs().add(UiSection.tab("Integrity Verification",
                UiLabels.caption("Cần bấm \"Đọc & kiểm chứng\" ở tab Encryption & Decryption trước;"
                        + " nút mờ cho đến khi đã nạp một encrypted record."),
                UiRows.wrapping(tamperTarget, button(Action.TAMPER, "Đổi 1 bit & kiểm tra Tag", action)),
                UiLabels.caption("Đổi bit thấp nhất của byte đầu vùng đã chọn trên bản sao transient trong Applet."
                        + " [XX] đánh dấu byte đổi; không sửa encrypted record gốc."),
                tamperChecks, new UiColumns(1100, 50,
                        UiSection.of("Bản sao trước sửa", tamperBefore.node()),
                        UiSection.of("Bản sao sau sửa", tamperAfter.node()))));
        modes.getTabs().add(UiSection.tab("Persistent Storage",
                UiRows.wrapping(button(Action.BASELINE, "1. Ghi nhận mốc SHA-256", action),
                        button(Action.COMPARE, "2. Đọc mới & so sánh", action)),
                UiLabels.caption("Ghi mốc → ngắt kết nối → rút/đưa lại cùng thẻ trong Virtual Reader"
                        + " → kết nối, nhận diện lại → nhập PIN và so sánh."),
                persistence,
                UiLabels.caption("Đây là bằng chứng qua phiên kết nối/reset. Restart simulator với cùng EEPROM"
                        + " là kịch bản riêng trong bộ kiểm thử; không đồng nhất với ngắt Host.")));
        modes.getTabs().add(UiSection.tab("APDU Activity",
                UiLabels.caption("Chỉ header, Lc/Le, SW, độ dài response và thời gian đo thực tế."
                        + " Không lưu PIN, plaintext hoặc payload. Tối đa 100 APDU gần nhất."), activity));
        modes.getTabs().add(UiSection.tab("Luồng Host ↔ Applet", CryptoFlowPane.create()));
        VBox.setVgrow(modes, javafx.scene.layout.Priority.ALWAYS);
        node.setCenter(modes);
        clear("Chưa kiểm chứng — nhập PIN rồi đọc dữ liệu từ Applet.");
    }

    public BorderPane node() { return node; }
    public boolean photo() { return photoScope.isSelected(); }
    public char[] takePin() {
        char[] value = pin.getText().toCharArray();
        pin.clear();
        return value;
    }

    public int tamperOffset() {
        return switch (tamperTarget.getSelectionModel().getSelectedIndex()) {
            case 1 -> recordLength - EncryptedRecord.TAG_LENGTH;
            case 2 -> photo() ? PhotoImage.RECORD_HEADER_LENGTH : EncryptedRecord.NONCE_OFFSET;
            default -> photo() ? PhotoImage.RECORD_HEADER_LENGTH + 12 : EncryptedRecord.HEADER_LENGTH;
        };
    }

    public void identity(String value) { identity.setText(value); }
    public void busy(boolean busy, boolean ready) {
        pin.setDisable(busy || !ready);
        profileScope.setDisable(busy);
        photoScope.setDisable(busy);
        actions.forEach((action, button) -> button.setDisable(busy || !ready
                || action == Action.TAMPER && recordLength == 0));
    }

    public void feedback(String text, UiLabels.Tone tone) {
        feedback.setText(text);
        UiLabels.applyChip(feedback, tone);
    }

    public void clear(String reason) {
        pin.clear();
        original.clear("NOT AVAILABLE — chưa có snapshot lần ghi tương ứng.");
        decrypted.clear("Chưa đọc plaintext đã xác thực.");
        stored.clear();
        metadata.clear();
        checks.setText("Encryption: CHƯA KIỂM · Decryption: CHƯA KIỂM · Tag: CHƯA KIỂM");
        noncePlain1.clear("Chưa có record của lần ghi thứ nhất");
        noncePlain2.clear("Chưa có record của lần ghi thứ hai");
        nonceMeta1.clear();
        nonceMeta2.clear();
        nonceChecks.setText("Chưa kiểm chứng nonce");
        tamperBefore.clear();
        tamperAfter.clear();
        tamperChecks.setText("Chưa kiểm chứng tính toàn vẹn");
        activity.clear();
        persistence.clear();
        recordLength = 0;
        feedback(reason, UiLabels.Tone.NEUTRAL);
    }

    public void show(CryptoInspection result) {
        original.show(result.original(), result.photo());
        decrypted.show(result.plaintext(), result.photo());
        EncryptedRecord record = result.record();
        recordLength = record.length();
        metadata.setText(recordText(record) + "\nĐọc lúc: " + TIME.format(result.readAt())
                + (result.photo() ? "\nẢnh: view từ metadata + slot active; không phải mảng record liên tục."
                        : "\nHồ sơ: record liên tục trong CardState.profileCiphertext."));
        byte[] bytes = record.bytes();
        try {
            stored.show(bytes, true, -1);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
        boolean verified = result.sw() == Sw.OK;
        checks.setText("Encryption / Decryption: " + (verified ? "SUCCESS" : "FAILED")
                + " · Authentication Tag: " + (verified ? "VERIFIED" : "FAILED")
                + String.format(" (Applet chỉ trả plaintext sau verifyTag; SW=%04X)", result.sw())
                + "\nĐã đối chiếu metadata 65B + SHA-256 của Applet — lệch thì không hiển thị"
                + " · Plaintext Comparison: " + result.comparison());
        checks.setWrapText(true);
        feedback("Đã đọc mới từ Applet; quyền PIN tiêu thụ theo từng lệnh/chuỗi ảnh.", UiLabels.Tone.OK);
    }

    public void showNonce(CryptoInspectionCommands.NonceResult result) {
        nonceMeta1.setText(recordText(result.first()) + "\nCiphertext:\n" + result.first().ciphertextHex());
        nonceMeta2.setText(recordText(result.second()) + "\nCiphertext:\n" + result.second().ciphertextHex());
        byte[] firstPlain = result.firstPlaintext().clone();
        byte[] secondPlain = result.secondPlaintext().clone();
        try {
            noncePlain1.show(firstPlain, result.photo());
            noncePlain2.show(secondPlain, result.photo());
        } catch (RuntimeException failure) {
            Arrays.fill(firstPlain, (byte) 0);
            Arrays.fill(secondPlain, (byte) 0);
            throw failure;
        } finally {
            Arrays.fill(firstPlain, (byte) 0);
            Arrays.fill(secondPlain, (byte) 0);
        }
        nonceChecks.setText("Plaintext: " + (result.matches() ? "MATCH" : "MISMATCH")
                + " · Nonce khác: " + result.noncesDiffer() + " · Ciphertext khác: " + result.ciphertextsDiffer()
                + "\nCả hai được Applet giải mã + xác thực Tag: " + result.verified()
                + String.format(" · SW1=%04X · SW2=%04X", result.firstSw(), result.secondSw()));
        nonceChecks.setWrapText(true);
        feedback(result.matches() && result.noncesDiffer() && result.ciphertextsDiffer() && result.verified()
                ? "PASS — hai bản ghi AES-GCM thực trên persistent memory, cùng plaintext, khác nonce"
                : "FAILED — xem bằng chứng nonce",
                result.matches() && result.noncesDiffer() && result.ciphertextsDiffer() && result.verified()
                        ? UiLabels.Tone.OK : UiLabels.Tone.ERROR);
    }

    public void showTamper(CryptoInspectionCommands.TamperResult result) {
        recordLength = result.original().length;
        tamperBefore.show(result.original(), true, result.offset());
        tamperAfter.show(result.modified(), true, result.offset());
        tamperChecks.setText(String.format("Offset 0x%04X (%d): %02X → %02X\n"
                        + "Control SW=%04X, response=%d byte · Sửa bit: SW=%04X, response=%d byte\n"
                        + "Tag: %s · Bản ghi gốc không đổi: %s · Không trả plaintext khi bị sửa: %s",
                result.offset(), result.offset(), result.before(), result.after(),
                result.controlSw(), result.controlLength(), result.sw(), result.responseLength(),
                result.detected() ? "FAILED (đúng kỳ vọng)" : "CHƯA CHỨNG MINH",
                result.originalUnchanged(), result.responseLength() == 0));
        tamperChecks.setWrapText(true);
        feedback(result.detected() ? "PASS — Applet phát hiện sửa đổi; bản gốc giữ nguyên"
                : "FAILED — chưa đủ bằng chứng tính toàn vẹn", result.detected()
                        ? UiLabels.Tone.OK : UiLabels.Tone.ERROR);
    }

    public void persistence(String text) { persistence.setText(text); }
    public void activity(List<ApduActivity> records) {
        activity.setText(records.stream().map(ApduActivity::display).collect(Collectors.joining("\n")));
    }

    private ToggleButton scope(String label, int index) {
        ToggleButton toggle = new ToggleButton(label);
        toggle.setId("crypto-asset-" + index);
        toggle.setToggleGroup(assets);
        toggle.getStyleClass().add("la-crypto-scope");
        toggle.setMinWidth(Region.USE_PREF_SIZE);
        return toggle;
    }

    private Button button(Action key, String label, Consumer<Action> action) {
        Button button = new Button(label);
        button.setId("crypto-" + key.name().toLowerCase(Locale.ROOT));
        button.setOnAction(event -> action.accept(key));
        button.getStyleClass().add("la-action");
        actions.put(key, button);
        return button;
    }

    private static Label status() {
        Label label = UiLabels.value();
        label.getStyleClass().add("la-crypto-status");
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    private static Label legend(String text, String textStyle, String swatchStyle) {
        Label label = UiLabels.caption(text);
        label.getStyleClass().add(textStyle);
        Region swatch = new Region();
        swatch.getStyleClass().addAll("la-crypto-swatch", swatchStyle);
        label.setGraphic(swatch);
        return label;
    }

    private static TextArea codeArea(int rows, boolean wrap, String prompt) {
        TextArea area = new TextArea();
        area.setEditable(false);
        area.setWrapText(wrap);
        area.setPrefRowCount(rows);
        area.setPromptText(prompt);
        area.getStyleClass().add("la-crypto-code");
        return area;
    }

    private static String recordText(EncryptedRecord record) {
        String framing = record.chunked() ? "JPEG · " + record.blockCount()
                + " khối GCM (≤512B/khối) · nonce/tag dưới đây của khối đầu\n" : "";
        return framing + String.format("Record Version: %02X · Algorithm ID: %02X · AES-128-GCM\n"
                        + "Nonce (12B): %s\nTag (16B): %s\nCiphertext: %d byte · Record/view: %d byte\n"
                        + "SHA-256 của ciphertext (không phải plaintext — không lộ nội dung):\n%s",
                record.recordVersion(), record.algorithmId(), record.nonceHex(), record.tagHex(),
                record.ciphertextLength(), record.length(), record.ciphertextHash());
    }
}

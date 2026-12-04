package vn.labaccess.desktop.ui.crypto;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import vn.labaccess.desktop.ui.foundation.UiColumns;
import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.ui.foundation.UiSection;
import vn.labaccess.desktop.ui.shared.UiLabels;

final class CryptoFlowPane {
    private CryptoFlowPane() { }

    static VBox create() {
        VBox host = UiSection.of("HOST · JavaFX LabAccess",
                step("01", "Snapshot plaintext của lần ghi đã xác nhận",
                        "Byte schema hồ sơ / ảnh JPEG màu. Không có snapshot tương ứng → NOT AVAILABLE."),
                step("02", "Command APDU → Applet",
                        "Plaintext đi qua APDU; không Secure Messaging. PIN chỉ cấp quyền truy cập."),
                step("07", "← Response APDU plaintext đã xác thực",
                        "Host hiển thị byte và so sánh snapshot; Host không giữ khóa AES của Applet."));
        VBox memory = UiSection.of("PERSISTENT MEMORY · thuộc Applet",
                step("04", "Hồ sơ: version | algorithm | nonce 12B | ciphertext | tag 16B",
                        "CardState.profileCiphertext lưu record liên tục."),
                text("Ảnh: 2 slot persistent · active / spare. Mỗi khối ≤512B có nonce/tag riêng."
                        + " Encrypt vào spare → transaction đổi activeSlot."),
                text("View Inspector ghép metadata + slot active, không phải một mảng record ảnh liên tục."));
        memory.getStyleClass().add("la-crypto-memory");
        VBox applet = UiSection.of("JAVA CARD APPLET · ranh giới thực thi mật mã",
                step("03", "AES-128-GCM encrypt · khóa chỉ trong Applet · AAD xác thực header/thứ tự khối ảnh",
                        "↓ lưu ciphertext + nonce + tag vào persistent memory"),
                memory,
                step("05", "Đọc persistent → GCM decrypt vào buffer transient", null),
                step("06", "verifyTag thành công → mới gửi plaintext",
                        "Tag sai → xóa buffer / trả lỗi; không trả plaintext cho Host."));
        VBox chunks = UiSection.of("Ảnh JPEG màu 180 × 240 · tối đa 12 KiB · chunking",
                text("Ghi: BEGIN / REPLACE_BEGIN → WRITE_CHUNK theo offset → FINISH → encrypt / commit."),
                text("Đọc: VERIFY PIN → READ_CHUNK offset 0 xác thực toàn bộ ảnh trước chunk đầu;"
                        + " các chunk sau nối tiếp offset."),
                text("Inspector: đọc view ciphertext theo chunk ≤128B; PIN xác thực lại trước mỗi lệnh demo."));
        VBox result = new VBox(UiScale.SPACE_4,
                text("Sơ đồ từ code, không phải kết quả kiểm thử. PASS/FAIL chỉ nằm ở các tab có APDU thật."),
                new UiColumns(1000, 38, host, applet), chunks);
        result.setId("crypto-execution-flow");
        result.setMinWidth(0);
        return result;
    }

    private static Node step(String index, String headline, String detail) {
        Label chip = new Label(index);
        chip.getStyleClass().add("la-crypto-step-index");
        VBox body = new VBox(UiScale.SPACE_1, text(headline));
        if (detail != null) {
            body.getChildren().add(text(detail));
        }
        body.setMinWidth(0);
        HBox.setHgrow(body, Priority.ALWAYS);
        HBox row = new HBox(UiScale.SPACE_2, chip, body);
        row.setAlignment(Pos.TOP_LEFT);
        row.setMinWidth(0);
        return row;
    }

    private static Label text(String value) {
        Label label = UiLabels.value();
        label.setText(value);
        label.setWrapText(true);
        label.setMinWidth(0);
        return label;
    }
}

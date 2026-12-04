package vn.labaccess.desktop.ui.crypto;

import java.util.Arrays;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.card.Profile;
import vn.labaccess.desktop.card.ProfileCodec;
import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.ui.foundation.UiSection;
import vn.labaccess.desktop.ui.shared.UiLabels;

final class PlaintextPane {

    private static final double PHOTO_SIZE = 176;
    private final Label summary = UiLabels.value();
    private final Label length = UiLabels.caption("Chưa đọc");
    private final ImageView image = new ImageView();
    private final StackPane frame = new StackPane(image);
    private final HexViewer bytes = new HexViewer();
    private final VBox node;

    PlaintextPane(String title) {
        summary.setWrapText(true);
        summary.setMinWidth(0);
        image.setFitWidth(PHOTO_SIZE);
        image.setFitHeight(PHOTO_SIZE);
        image.setPreserveRatio(true);
        image.setSmooth(true);
        frame.getStyleClass().add("la-crypto-photo");
        frame.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        UiLabels.show(frame, false);
        node = UiSection.of(title, summary, frame, length, bytes.node());
        node.setSpacing(UiScale.SPACE_3);
    }

    VBox node() { return node; }

    void clear(String reason) {
        summary.setText(reason);
        length.setText("Chưa có dữ liệu");
        image.setImage(null);
        UiLabels.show(frame, false);
        bytes.clear();
    }

    void show(byte[] data, boolean photo) {
        if (data == null) {
            clear("NOT AVAILABLE — không có snapshot đầu vào của lần ghi tương ứng.");
            return;
        }
        try {
            length.setText(data.length + " byte plaintext · HEX là byte thật đưa vào / nhận từ Applet");
            if (photo) {
                summary.setText(PhotoImage.validJpeg(data)
                        ? "Ảnh JPEG màu · 180 × 240 px"
                        : "Dữ liệu ảnh JPEG không hợp lệ");
                image.setImage(vn.labaccess.desktop.ui.shared.PhotoRenderer.render(data));
                UiLabels.show(frame, true);
            } else {
                ProfileCodec.Parse parsed = ProfileCodec.parse(data);
                if (parsed.ok()) {
                    Profile profile = parsed.profile();
                    summary.setText(profile.studentId() + "\n" + profile.displayName()
                            + "\nLớp: " + profile.classCode() + "\nChuyên ngành: " + profile.major()
                            + "\nSchema: " + profile.schemaVersion());
                } else {
                    summary.setText("Byte không khớp schema hồ sơ: " + parsed.problem());
                }
                image.setImage(null);
                UiLabels.show(frame, false);
            }
            bytes.show(data, false, -1);
        } finally {
            Arrays.fill(data, (byte) 0);
        }
    }
}

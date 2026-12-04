package vn.labaccess.desktop.ui.shared;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.ui.foundation.UiSection;

import vn.labaccess.desktop.card.CardStatus;
import vn.labaccess.desktop.card.Profile;

public final class CardIdentityPanel {

    private static final double PORTRAIT_SIZE = 80;

    private final Label name = new Label();
    private final Label studentId = UiLabels.caption("");
    private final Label note = UiLabels.caption("");
    private final Label emptyPhoto = UiLabels.caption("Chưa đọc ảnh");
    private final ImageView portrait = new ImageView();
    private final VBox node;
    private byte[] displayedPhoto;
    private byte displayedFormat;

    public CardIdentityPanel() {
        name.setId("operator-student-name");
        name.getStyleClass().add("la-profile-name");
        name.setWrapText(true);
        studentId.setId("operator-student-id");
        note.setWrapText(true);
        StackPane frame = PhotoPreview.frame(portrait, emptyPhoto, PORTRAIT_SIZE, PORTRAIT_SIZE);
        VBox details = new VBox(UiScale.SPACE_1, name, studentId, note);
        details.setMinWidth(0);
        HBox.setHgrow(details, Priority.ALWAYS);
        HBox identity = new HBox(UiScale.SPACE_3, frame, details);
        identity.setAlignment(Pos.CENTER_LEFT);
        node = UiSection.of("Người sử dụng thẻ", identity);
        show(null, null, null, false);
    }

    public VBox node() {
        return node;
    }

    public void show(CardStatus card, Profile profile, byte[] photo, boolean photoAbsent) {
        showPhotoData(card, profile, photo == null || card == null ? null
                : new vn.labaccess.desktop.card.PhotoData(photo,
                        vn.labaccess.desktop.card.PhotoImage.FORMAT_JPEG), photoAbsent);
    }

    public void showPhotoData(CardStatus card, Profile profile, vn.labaccess.desktop.card.PhotoData data,
            boolean photoAbsent) {
        byte[] photo = data == null ? null : data.bytes();
        boolean identified = card != null && profile != null;
        name.setText(identified ? profile.displayName() : "Chưa đọc thông tin sinh viên");
        studentId.setText(identified ? "Mã sinh viên: " + profile.studentId() : "");
        UiLabels.show(studentId, identified);
        note.setText(identified ? photo == null && !photoAbsent
                ? "Ảnh chưa được đọc lại. Nhập PIN và bấm Đọc thẻ."
                : "Đối chiếu người đang dùng thẻ trước khi giao dịch."
                : card == null ? "Kết nối thẻ để bắt đầu."
                : "Nhập PIN và bấm Đọc thẻ để xem hồ sơ, ảnh và số lượt.");
        emptyPhoto.setText(identified && photoAbsent ? "Thẻ chưa có ảnh" : "Chưa đọc ảnh");
        byte[] currentPhoto = identified ? photo : null;
        byte format = data == null ? 0 : data.format();
        if (displayedFormat != format || !java.util.Arrays.equals(displayedPhoto, currentPhoto)) {
            displayedPhoto = currentPhoto == null ? null : currentPhoto.clone();
            displayedFormat = format;
            portrait.setImage(identified ? PhotoRenderer.render(data) : null);
        }
    }
}

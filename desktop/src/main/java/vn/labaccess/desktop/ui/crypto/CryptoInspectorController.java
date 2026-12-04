package vn.labaccess.desktop.ui.crypto;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import vn.labaccess.desktop.card.CardGateway;
import vn.labaccess.desktop.card.CardLifecycle;
import vn.labaccess.desktop.card.CardOperationResult;
import vn.labaccess.desktop.card.CardStatus;
import vn.labaccess.desktop.card.CryptoInspection;
import vn.labaccess.desktop.card.CryptoInspectionCommands;
import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.ui.foundation.UiTheme;
import vn.labaccess.desktop.ui.shared.CardOpRunner;
import vn.labaccess.desktop.ui.shared.PinOperation;
import vn.labaccess.desktop.ui.shared.UiDialogs;
import vn.labaccess.desktop.ui.shared.UiRows;
import vn.labaccess.desktop.ui.shared.UiLabels;
import vn.labaccess.desktop.validation.PinFormat;

public final class CryptoInspectorController {

    private final CardGateway gateway;
    private final CryptoInspectionCommands commands;
    private final CardOpRunner runner;
    private final Button launch = new Button("Kiểm chứng mã hóa");
    private final AtomicReference<AutoCloseable> pending = new AtomicReference<>();
    private CryptoInspectorView view;
    private Stage window;
    private Timeline watcher;
    private CryptoInspectionCommands.PersistenceBaseline baseline;
    private volatile long epoch;
    private long revision;
    private boolean ownBusy;
    private boolean applicationBusy;

    public CryptoInspectorController(CardGateway gateway, CardOpRunner runner) {
        this.gateway = gateway;
        this.commands = gateway.inspection();
        this.runner = runner;
        launch.setId("crypto-inspector-launch");
        launch.setAccessibleText("Mở cửa sổ kiểm chứng mã hóa trên thẻ");
        launch.getStyleClass().add("la-action");
        launch.setOnAction(event -> open());
        UiLabels.show(launch, CryptoInspectionCommands.enabled());
    }

    public Button launchButton() { return launch; }

    public void open() {
        if (!CryptoInspectionCommands.enabled()) { return; }
        if (window != null) {
            window.toFront();
            return;
        }
        view = new CryptoInspectorView(this::execute, this::assetChanged);
        window = new Stage();
        if (launch.getScene() != null) { window.initOwner(launch.getScene().getWindow()); }
        window.setTitle("LabAccess – Crypto Inspector");
        var bounds = Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(view.node(), Math.min(1540, bounds.getWidth() - 40),
                Math.min(940, bounds.getHeight() - 60));
        UiTheme.apply(scene);
        window.setScene(scene);
        window.setMinWidth(480);
        window.setMinHeight(400);
        window.setOnHidden(event -> close());
        revision = commands.revision();
        watcher = new Timeline(new KeyFrame(Duration.millis(250), event -> synchronize(applicationBusy)));
        watcher.setCycleCount(Timeline.INDEFINITE);
        watcher.play();
        synchronize(applicationBusy);
        window.show();
    }

    public void synchronize(boolean busy) {
        applicationBusy = busy;
        launch.setDisable(busy);
        if (view == null) { return; }
        boolean ready = gateway.isConnected() && gateway.isReady();
        if (!ownBusy && (!ready || revision != commands.revision())) {
            view.clear("Phiên thẻ đã thay đổi — dữ liệu hiển thị đã được xóa.");
            revision = commands.revision();
        }
        CardStatus status = gateway.status();
        if (baseline != null && ready && status != null && !baseline.cardId().equals(status.cardId())) {
            baseline = null;
        }
        view.identity("Mã thẻ: " + (status == null ? "—" : status.cardId())
                + " · " + (ready ? "Đã kết nối / nhận diện" : "Chưa sẵn sàng")
                + " · " + (status == null ? "Chưa xác định phát hành" : CardLifecycle.caption(status.lifecycle()))
                + "\nAES-128-GCM · Thực thi: Java Card Applet · Lưu trữ: Persistent Memory"
                + "\nPIN: xác thực lại mỗi thao tác; không lưu phiên quyền hoặc giá trị PIN.");
        view.busy(busy || ownBusy, ready && status != null && status.lifecycle() == CardLifecycle.ISSUED);
    }

    private void assetChanged() {
        epoch++;
        if (view != null) {
            view.clear("Đã đổi loại dữ liệu — cần đọc mới từ thẻ.");
            synchronize(applicationBusy);
        }
    }

    private void execute(CryptoInspectorView.Action action) {
        if (ownBusy || applicationBusy || view == null) { return; }
        char[] pin = view.takePin();
        if (!PinFormat.isDigits(pin, 6)) {
            Arrays.fill(pin, '\0');
            view.clear("PIN phải đúng 6 chữ số — chưa gửi APDU.");
            view.feedback("PIN không hợp lệ.", UiLabels.Tone.ERROR);
            return;
        }
        char[] adminPin = action == CryptoInspectorView.Action.REWRITE
                || action == CryptoInspectorView.Action.NONCE ? askAdmin() : new char[0];
        if (adminPin == null) {
            Arrays.fill(pin, '\0');
            return;
        }
        boolean photo = view.photo();
        int offset = view.tamperOffset();
        long requestEpoch = epoch;
        CryptoInspectionCommands.PersistenceBaseline before = baseline;
        AtomicReference<Object> result = new AtomicReference<>();
        ownBusy = true;
        view.clear("Đang kiểm chứng mới — không dùng kết quả cũ.");
        view.feedback("Đang trao đổi APDU với Applet… không tự retry.", UiLabels.Tone.PENDING);
        synchronize(true);
        PinOperation<CardOperationResult> operation = PinOperation.of(() -> {
            Object value = switch (action) {
                case READ -> commands.inspect(pin, photo);
                case REWRITE -> commands.rewriteSame(pin, adminPin, photo);
                case NONCE -> commands.compareNonces(pin, adminPin, photo);
                case TAMPER -> commands.tamper(pin, photo, offset);
                case BASELINE -> commands.baseline(pin, photo);
                case COMPARE -> commands.comparePersistence(pin, before);
            };
            if (value instanceof AutoCloseable sensitive) {
                pending.set(sensitive);
                if (epoch != requestEpoch) {
                    closePending();
                    return CardOperationResult.fail("Cửa sổ đã đổi — đã xóa kết quả.");
                }
            }
            result.set(value);
            return CardOperationResult.ok("Đã nhận kết quả kiểm chứng từ Applet; không log payload.");
        }, pin, adminPin);
        boolean accepted;
        try {
            accepted = runner.run("CRYPTO_INSPECTOR_" + action.name(), operation, ok -> {
                ownBusy = false;
                revision = commands.revision();
                try {
                    if (view == null || requestEpoch != epoch) { return; }
                    if (!ok) {
                        baseline = null;
                        commands.clear();
                        revision = commands.revision();
                        view.clear("Kiểm chứng thất bại — không giữ plaintext hoặc kết quả cũ.");
                        view.feedback("FAILED — xem SW và độ dài response trong APDU Activity.", UiLabels.Tone.ERROR);
                    } else {
                        render(action, result.get());
                    }
                    view.activity(commands.activity());
                    synchronize(false);
                } finally {
                    closePending();
                }
            });
        } catch (RuntimeException failure) {
            PinOperation.discard(operation);
            ownBusy = false;
            synchronize(false);
            throw failure;
        }
        if (!accepted) {
            PinOperation.discard(operation);
            ownBusy = false;
            view.feedback("Không chạy — ứng dụng đang xử lý thao tác khác.", UiLabels.Tone.PENDING);
            synchronize(applicationBusy);
        }
    }

    private void render(CryptoInspectorView.Action action, Object value) {
        switch (action) {
            case READ, REWRITE -> view.show((CryptoInspection) value);
            case NONCE -> view.showNonce((CryptoInspectionCommands.NonceResult) value);
            case TAMPER -> view.showTamper((CryptoInspectionCommands.TamperResult) value);
            case BASELINE -> {
                baseline = (CryptoInspectionCommands.PersistenceBaseline) value;
                view.persistence("MỐC THAM CHIẾU (không phải lần đọc sau reconnect)\nThẻ: " + baseline.cardId()
                        + " · " + (baseline.photo() ? "Ảnh" : "Hồ sơ") + " · " + baseline.readAt()
                        + "\nSHA-256 ciphertext: " + baseline.ciphertextHash()
                        + "\nSHA-256 toàn record/view: " + baseline.recordHash());
                view.feedback("Đã đọc và ghi nhận mốc. Bây giờ ngắt kết nối, rút/đưa lại thẻ.", UiLabels.Tone.NEUTRAL);
            }
            case COMPARE -> {
                String outcome = (String) value;
                view.persistence(outcome + (baseline == null ? "" : "\nMốc cũ: " + baseline.readAt()
                        + "\nSHA-256 record/view trước: " + baseline.recordHash()));
                view.feedback(outcome, outcome.startsWith("MATCH") ? UiLabels.Tone.OK
                        : outcome.startsWith("MISMATCH") ? UiLabels.Tone.ERROR : UiLabels.Tone.PENDING);
            }
            default -> throw new IllegalArgumentException("Thao tác Inspector không được hỗ trợ");
        }
    }

    private char[] askAdmin() {
        Dialog<char[]> dialog = new Dialog<>();
        dialog.setTitle("Xác nhận ghi lại dữ liệu demo");
        PasswordField input = new PasswordField();
        input.setId("crypto-admin-pin");
        input.setPromptText("8 chữ số");
        Label explanation = new Label("Giữ nguyên nội dung, ghi lại qua lệnh cập nhật hợp lệ (dùng cho"
                + " Ghi lại và So sánh nonce). Nonce, ciphertext và tag sẽ đổi; nội dung plaintext không đổi."
                + " Chỉ dùng thẻ demo.");
        explanation.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(UiScale.SPACE_3, explanation,
                UiRows.field("PIN quản trị", input)));
        ButtonType confirm = new ButtonType("Xác nhận ghi", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, confirm);
        dialog.getDialogPane().lookupButton(confirm).disableProperty()
                .bind(input.textProperty().length().isNotEqualTo(8));
        dialog.setResultConverter(button -> button == confirm ? input.getText().toCharArray() : null);
        UiDialogs.attach(dialog, window.getScene().getRoot());
        try {
            char[] value = dialog.showAndWait().orElse(null);
            if (value != null && !PinFormat.isDigits(value, 8)) {
                Arrays.fill(value, '\0');
                view.feedback("Admin PIN phải đúng 8 chữ số; chưa ghi.", UiLabels.Tone.ERROR);
                return null;
            }
            return value;
        } finally {
            input.clear();
        }
    }

    private void closePending() {
        AutoCloseable value = pending.getAndSet(null);
        if (value != null) {
            try {
                value.close();
            } catch (Exception failure) {
                throw new IllegalStateException("Không xóa được kết quả kiểm chứng", failure);
            }
        }
    }

    public void close() {
        epoch++;
        commands.clear();
        if (watcher != null) {
            watcher.stop();
            watcher = null;
        }
        if (view != null) {
            view.clear("Đã đóng cửa sổ kiểm chứng.");
            view = null;
        }
        baseline = null;
        closePending();
        Stage old = window;
        window = null;
        if (old != null && old.isShowing()) { old.hide(); }
    }
}

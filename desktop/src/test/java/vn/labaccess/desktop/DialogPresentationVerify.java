package vn.labaccess.desktop;

import static vn.labaccess.desktop.RoleLedgerDisplayVerify.fx;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.PixelFormat;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.VBox;
import javafx.scene.robot.Robot;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import vn.labaccess.desktop.backend.BackendClient;
import vn.labaccess.desktop.card.CardGateway;
import vn.labaccess.desktop.card.CardOperationResult;
import vn.labaccess.desktop.card.CardStatus;
import vn.labaccess.desktop.card.PendingJournal;
import vn.labaccess.desktop.card.Receipt;
import vn.labaccess.desktop.session.StaffManualReconcile;
import vn.labaccess.desktop.ui.crypto.CryptoInspectorController;
import vn.labaccess.desktop.ui.enrollment.EnrollmentPanel;
import vn.labaccess.desktop.ui.enrollment.PersonalizePanel;
import vn.labaccess.desktop.ui.foundation.UiTheme;
import vn.labaccess.desktop.ui.photo.PhotoUploadPanel;
import vn.labaccess.desktop.ui.receipt.ReceiptPanel;
import vn.labaccess.desktop.ui.shared.CardOpRunner;
import vn.labaccess.desktop.ui.shared.JournalRecoveryView;
import vn.labaccess.desktop.ui.shared.StaffCredentialsDialog;
import vn.labaccess.desktop.ui.shared.SupersededDialog;
import vn.labaccess.desktop.ui.shared.UiDialogs;

public final class DialogPresentationVerify {

    private static final String CARD_ID = "A1B2C3D411223344";
    private static Path output;
    private static Stage owner;
    private static VBox root;
    private static Robot robot;
    private static int checks;

    public static void main(String[] args) throws Exception {
        output = Path.of(args[0]).toAbsolutePath();
        Files.createDirectories(output);
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            fx(() -> {
                root = new VBox();
                owner = new Stage();
                owner.setTitle("LabAccess — kiểm tra trình bày dialog");
                Scene scene = new Scene(root, 960, 720);
                UiTheme.apply(scene);
                owner.setAlwaysOnTop(true);
                owner.setScene(scene);
                owner.show();
                robot = new Robot();
                return null;
            });
            confirmations();
            forms();
            reader();
            narrow();
            System.out.println("DIALOG PRESENTATION PASS: " + checks + " checks; screenshots=" + output);
        } finally {
            fx(() -> {
                for (Window window : java.util.List.copyOf(Window.getWindows())) {
                    window.hide();
                }
                return null;
            });
            Platform.exit();
        }
    }

    private static void confirmations() throws Exception {
        CardGateway gateway = fx(() -> new CardGateway("127.0.0.1", 1));
        CardOpRunner noIo = (label, work, result) -> {
            throw new AssertionError("Dialog must not perform card I/O");
        };
        PersonalizePanel issue = fx(() -> new PersonalizePanel(gateway, noIo,
                new BackendClient("http://127.0.0.1:1"), ignored -> { }, (ok, card) -> { }));
        mount(issue.node());
        for (boolean accept : new boolean[] {false, true}) {
            var result = open(() -> invoke(issue, "confirmIssue", CARD_ID, "CT070247",
                    "Nguyễn Thị Phương Thảo", "CT7B"));
            DialogPane pane = pane("issue-" + accept);
            check("issue uses structured details", fx(() -> pane.lookup(".la-dialog-details") != null));
            key(accept ? KeyCode.ENTER : KeyCode.ESCAPE);
            check("issue confirmation result " + accept, result.get(5, TimeUnit.SECONDS).equals(accept));
        }
        EnrollmentPanel enrollment = fx(() -> new EnrollmentPanel(gateway, null,
                new BackendClient("http://127.0.0.1:1"), ignored -> { }, (kind, message) -> { }));
        mount(enrollment.node());
        var restart = open(() -> invoke(enrollment, "confirmRestart", CARD_ID));
        pane("restart");
        key(KeyCode.ESCAPE);
        check("restart cancel unchanged", restart.get(5, TimeUnit.SECONDS).equals(false));
        PhotoUploadPanel photo = fx(() -> new PhotoUploadPanel(gateway, noIo, ignored -> { }));
        mount(photo.node());
        var write = open(() -> invoke(photo, "confirmWrite"));
        pane("photo");
        key(KeyCode.ESCAPE);
        check("photo cancel unchanged", write.get(5, TimeUnit.SECONDS).equals(false));
        ReceiptPanel receipt = fx(() -> new ReceiptPanel(gateway, noIo, ignored -> { },
                (ReceiptPanel.StaffSession) null));
        mount(receipt.node());
        PendingJournal.Entry entry = new PendingJournal.Entry(CARD_ID, 2, Receipt.OPERATION_GRANT,
                5, 10, null, System.currentTimeMillis());
        var reconcile = open(() -> receipt.confirmReconcile(entry));
        pane("reconcile");
        key(KeyCode.ENTER);
        check("reconcile confirmation unchanged", reconcile.get(5, TimeUnit.SECONDS));
        var manual = open(() -> invoke(receipt, "confirmManual", new StaffManualReconcile.Decision(
                StaffManualReconcile.Kind.NEEDS_CONFIRMATION, null, null,
                "Biên nhận GRANT, giao dịch 2, số lượt sau giao dịch 10.")));
        DialogPane manualPane = pane("manual");
        PasswordField input = fx(() -> (PasswordField) manualPane.lookup(".password-field"));
        key(KeyCode.ESCAPE);
        check("manual cancel clears PIN", manual.get(5, TimeUnit.SECONDS) == null
                && fx(() -> input.getText().isEmpty()));
        var recovery = open(() -> {
            JournalRecoveryView.show(root, new PendingJournal.Loaded(true, false, null, null,
                    "Nội dung nhật ký cần quản trị viên kiểm tra"), output.resolve("journal-demo.txt"));
            return null;
        });
        pane("recovery");
        key(KeyCode.ESCAPE);
        recovery.get(5, TimeUnit.SECONDS);
    }

    private static void forms() throws Exception {
        mount(new VBox());
        var credentials = open(() -> StaffCredentialsDialog.ask(root));
        DialogPane pane = pane("credentials");
        TextField username = fx(() -> (TextField) pane.lookup("#kiosk-staff-username"));
        PasswordField password = fx(() -> (PasswordField) pane.lookup("#kiosk-staff-password"));
        check("credentials submit disabled while empty", fx(() -> submit(pane).isDisabled()));
        check("credentials initial focus is username", fx(username::isFocused));
        ScrollPane content = fx(() -> (ScrollPane) pane.getContent());
        check("short form has no unnecessary scrolling", fx(() -> content.getContent().getLayoutBounds().getHeight()
                <= content.getViewportBounds().getHeight()));
        String generated = Long.toUnsignedString(new SecureRandom().nextLong(), 36);
        fx(() -> {
            username.setText("nhanvien-demo");
            password.setText(generated);
            return null;
        });
        check("credentials submit enables with fields", fx(() -> !submit(pane).isDisabled()));
        click(fx(() -> submit(pane)));
        try (var value = credentials.get(5, TimeUnit.SECONDS)) {
            check("credentials result unchanged", value != null && value.username().equals("nhanvien-demo")
                    && Arrays.equals(value.password(), generated.toCharArray()));
        }
        check("password cleared after close", fx(() -> password.getText().isEmpty()));
        CardStatus state = new CardStatus(1, 1, "", CARD_ID, CardStatus.StateSource.STUDENT, 5, 2, false, "");
        var proof = new CardOperationResult.SupersededProof("layout-only", state, 2, "00", "00");
        var superseded = open(() -> SupersededDialog.confirm(root, proof, 4));
        DialogPane pinPane = pane("superseded");
        PasswordField pin = fx(() -> (PasswordField) pinPane.lookup(".password-field"));
        check("superseded submit disabled without PIN", fx(() -> submit(pinPane).isDisabled()));
        fx(() -> { pin.setText("x".repeat(8)); return null; });
        check("superseded rejects non-digit PIN", fx(() -> submit(pinPane).isDisabled()));
        String generatedPin = String.format("%08d", new SecureRandom().nextInt(100_000_000));
        fx(() -> { pin.setText(generatedPin); return null; });
        check("superseded accepts PIN format", fx(() -> !submit(pinPane).isDisabled()));
        click(fx(() -> submit(pinPane)));
        char[] returned = superseded.get(5, TimeUnit.SECONDS);
        check("superseded PIN result unchanged", Arrays.equals(returned, generatedPin.toCharArray()));
        Arrays.fill(returned, '\0');
        check("superseded input cleared", fx(() -> pin.getText().isEmpty()));
        var inspector = fx(() -> new CryptoInspectorController(new CardGateway("127.0.0.1", 1), null));
        fx(() -> {
            var window = inspector.getClass().getDeclaredField("window");
            window.setAccessible(true);
            window.set(inspector, owner);
            return null;
        });
        var admin = open(() -> invoke(inspector, "askAdmin"));
        DialogPane adminPane = pane("inspector");
        check("inspector submit disabled without PIN", fx(() -> submit(adminPane).isDisabled()));
        key(KeyCode.ESCAPE);
        check("inspector cancel returns no PIN", admin.get(5, TimeUnit.SECONDS) == null);
    }

    private static void reader() throws Exception {
        System.setProperty("labaccess.virtualReader", output.resolve("reader").toString());
        VirtualReaderApp app = new VirtualReaderApp();
        Stage stage = fx(() -> {
            Stage window = new Stage();
            app.start(window);
            return window;
        });
        Button create = fx(() -> (Button) stage.getScene().getRoot().lookupAll(".button").stream()
                .filter(node -> node instanceof Button button && button.getText().equals("Tạo thẻ trắng"))
                .findFirst().orElseThrow());
        Platform.runLater(() -> create.fire());
        DialogPane pane = pane("reader-create");
        check("reader create action localized", fx(() -> submit(pane).getText().equals("Tạo thẻ")));
        key(KeyCode.ESCAPE);
        Object readerView = fx(() -> RoleLedgerDisplayVerify.field(app, "view"));
        var name = open(() -> invoke(readerView, "askCardName", "Tên EEPROM mẫu rất dài để kiểm tra ô nhập",
                "Tên hiển thị", "Đăng ký đường dẫn EEPROM gốc, không tạo bản sao.", "Thêm thẻ"));
        pane("reader-name");
        key(KeyCode.ENTER);
        check("text input retains result converter", name.get(5, TimeUnit.SECONDS) instanceof java.util.Optional<?> value
                && value.orElseThrow().equals("Tên EEPROM mẫu rất dài để kiểm tra ô nhập"));
        fx(() -> { stage.close(); return null; });
        try (var cards = Files.list(output.resolve("reader/cards"))) {
            check("reader cancel creates no card", cards.findAny().isEmpty());
        }
    }

    private static void narrow() throws Exception {
        for (boolean kiosk : new boolean[] {false, true}) {
            fx(() -> {
                root.getStyleClass().setAll(kiosk ? "la-kiosk" : "root");
                owner.setWidth(kiosk ? 640 : 375);
                owner.setHeight(600);
                return null;
            });
            var result = open(() -> {
                Alert dialog = new Alert(Alert.AlertType.CONFIRMATION);
                dialog.setTitle("Xác nhận thông tin dài");
                dialog.setHeaderText("Kiểm tra thông tin trước khi tiếp tục.");
                dialog.getDialogPane().setContent(UiDialogs.details("Hồ sơ được mã hóa và lưu trên thẻ.",
                        "Mã thẻ", CARD_ID, "Họ tên", "Nguyễn Thị Phương Thảo ".repeat(4),
                        "Chuyên ngành", "Công nghệ thông tin và an toàn hệ thống ".repeat(15)));
                return UiDialogs.confirm(dialog, root, "Phát hành thẻ");
            });
            DialogPane pane = pane(kiosk ? "kiosk-long" : "narrow-long");
            ScrollPane scroll = fx(() -> (ScrollPane) pane.getContent());
            fx(() -> { scroll.setVvalue(1); return null; });
            check("long content scrolls " + kiosk, fx(() -> scroll.getContent().getLayoutBounds().getHeight()
                    > scroll.getViewportBounds().getHeight()));
            check("content stays within viewport width " + kiosk, fx(() ->
                    scroll.getContent().getLayoutBounds().getWidth() <= scroll.getViewportBounds().getWidth() + 1));
            key(KeyCode.ESCAPE);
            check("long dialog cancels " + kiosk, !result.get(5, TimeUnit.SECONDS));
        }
    }

    private static DialogPane pane(String name) throws Exception {
        DialogPane pane = null;
        for (int attempt = 0; attempt < 100 && pane == null; attempt++) {
            pane = fx(() -> Window.getWindows().stream().filter(Window::isShowing).map(Window::getScene)
                    .filter(scene -> scene != null && scene.getRoot() instanceof DialogPane)
                    .map(scene -> (DialogPane) scene.getRoot()).findFirst().orElse(null));
            if (pane == null) {
                Thread.sleep(30);
            }
        }
        if (pane == null) {
            throw new AssertionError("Dialog did not open: " + name);
        }
        DialogPane shown = pane;
        fx(() -> {
            Stage window = (Stage) shown.getScene().getWindow();
            window.setAlwaysOnTop(true);
            window.toFront();
            window.requestFocus();
            return null;
        });
        Thread.sleep(180);
        fx(() -> {
            shown.applyCss();
            shown.layout();
            Window window = shown.getScene().getWindow();
            check(name + " uses app presentation", shown.getStyleClass().contains("la-dialog"));
            check(name + " fits screen", window.getHeight() <= Screen.getPrimary().getVisualBounds().getHeight());
            check(name + " fits owner", window.getWidth() <= ((Stage) window).getOwner().getWidth() + 1);
            check(name + " has no stock graphic", shown.getGraphic() == null);
            for (ButtonType type : shown.getButtonTypes()) {
                Node button = shown.lookupButton(type);
                var bounds = button.localToScene(button.getBoundsInLocal());
                check(name + " button visible", bounds.getMinY() >= 0
                        && bounds.getMaxY() <= shown.getScene().getHeight() + 1);
                check(name + " button themed", button.getStyleClass().contains("la-action"));
                var label = (javafx.scene.control.Labeled) button;
                var text = (javafx.scene.text.Text) button.lookup(".text");
                check(name + " button text not clipped", text == null || text.getText().equals(label.getText()));
            }
            var image = shown.snapshot(null, null);
            int width = (int) image.getWidth();
            int height = (int) image.getHeight();
            int[] pixels = new int[width * height];
            image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
            var buffered = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            buffered.setRGB(0, 0, width, height, pixels, 0, width);
            ImageIO.write(buffered, "png", output.resolve(name + ".png").toFile());
            return null;
        });
        return pane;
    }

    private static Button submit(DialogPane pane) {
        return pane.getButtonTypes().stream().filter(type -> type.getButtonData().isDefaultButton())
                .map(type -> (Button) pane.lookupButton(type)).findFirst().orElseThrow();
    }

    private static void mount(Parent node) throws Exception {
        fx(() -> { root.getChildren().setAll(node); return null; });
    }

    private static <T> CompletableFuture<T> open(Callable<T> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result;
    }

    private static Object invoke(Object target, String name, Object... args) throws Exception {
        Method method = Arrays.stream(target.getClass().getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals(name)).findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    private static void key(KeyCode key) throws Exception {
        fx(() -> { robot.keyPress(key); robot.keyRelease(key); return null; });
        Thread.sleep(120);
    }

    private static void click(Node node) throws Exception {
        fx(() -> {
            var bounds = node.localToScreen(node.getBoundsInLocal());
            robot.mouseMove(bounds.getCenterX(), bounds.getCenterY());
            robot.mouseClick(MouseButton.PRIMARY);
            return null;
        });
        Thread.sleep(120);
    }

    private static void check(String label, boolean condition) {
        if (!condition) {
            throw new AssertionError(label);
        }
        checks++;
        System.out.println("PASS " + label);
    }
}

package vn.labaccess.desktop;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;
import javafx.stage.Window;

import vn.labaccess.desktop.session.CardSession;
import vn.labaccess.desktop.ui.crypto.CryptoInspectorController;
import vn.labaccess.desktop.ui.shared.CardTaskRunner;

final class CryptoInspectorUiVerify {
    private static App app;
    private static Stage main;
    private static CryptoInspectorController inspector;
    private static CardTaskRunner tasks;

    private CryptoInspectorUiVerify() { }

    static void run(int port, char[] pin, char[] admin, Path evidence) throws Exception {
        System.setProperty("labaccess.port", Integer.toString(port));
        System.setProperty("labaccess.backend", "http://127.0.0.1:1");
        System.setProperty("labaccess.journal", evidence.resolve("ui-journal.txt").toString());
        CountDownLatch ready = new CountDownLatch(1);
        Platform.startup(() -> { Platform.setImplicitExit(false); ready.countDown(); });
        ready.await();
        try {
            fx(() -> {
                app = new App();
                main = new Stage();
                app.start(main);
                tasks = field(app, "taskRunner");
                inspector = field(app, "cryptoInspector");
                ((ToggleButton) field(app, "techToggle")).setSelected(true);
                CryptoInspectorVerify.require(app.pressConnect(), "real app Connect button");
                return null;
            });
            idle();
            fx(() -> { inspector.launchButton().fire(); return null; });
            action(pin, "read");
            assertText("#crypto-checks", "Decryption: SUCCESS");
            assertText("#crypto-checks", "NOT AVAILABLE");
            write(pin, admin, "rewrite");
            assertText("#crypto-checks", "Plaintext Comparison: MATCH");
            selectMode(1);
            capture(evidence.resolve("inspector-profile-wide.png"), 1480, 900);
            selectMode(5);
            capture(evidence.resolve("inspector-native-flow.png"), 1480, 1100);
            selectMode(0);
            write(pin, admin, "nonce");
            assertText("#crypto-nonce-checks", "Plaintext: MATCH");
            selectMode(1);
            capture(evidence.resolve("inspector-profile-nonce.png"), 1480, 900);
            selectMode(0);
            action(pin, "read");
            selectMode(2);
            action(pin, "tamper");
            assertText("#crypto-tamper-checks", "FAILED (đúng kỳ vọng)");
            capture(evidence.resolve("inspector-profile-tamper.png"), 1480, 900);
            selectAsset(1);
            selectMode(0);
            write(pin, admin, "rewrite");
            assertText("#crypto-checks", "Plaintext Comparison: MATCH");
            capture(evidence.resolve("inspector-photo-wide.png"), 1480, 900);
            capture(evidence.resolve("inspector-photo-small.png"), 680, 760);
            selectMode(1);
            write(pin, admin, "nonce");
            assertText("#crypto-nonce-checks", "Plaintext: MATCH");
            capture(evidence.resolve("inspector-photo-nonce.png"), 1480, 900);
            selectMode(0);
            action(pin, "read");
            char[] wrong = pin.clone();
            wrong[0] = wrong[0] == '9' ? '0' : (char) (wrong[0] + 1);
            action(wrong, "read");
            java.util.Arrays.fill(wrong, '\0');
            assertText("#crypto-checks", "CHƯA KIỂM");
            assertText("#crypto-feedback", "FAILED");
            capture(evidence.resolve("inspector-pin-failure.png"), 1480, 900);
            fx(() -> {
                ((PasswordField) root().lookup("#crypto-pin")).setText(new String(pin));
                ((Button) root().lookup("#crypto-read")).fire();
                window().close();
                return null;
            });
            idle();
            fx(() -> { inspector.launchButton().fire(); return null; });
            assertText("#crypto-checks", "CHƯA KIỂM");
            CryptoInspectorVerify.require(fx(() -> ((PasswordField) root().lookup("#crypto-pin")).getText().isEmpty()),
                    "window close during card IO leaves no PIN or stale result on reopen");
            fx(() -> { inspector.close(); app.pressDisconnect(); return null; });
            idle();
            System.out.println("CRYPTO INSPECTOR UI PASS: actual App window, buttons, APDU results and screenshots");
        } finally {
            fx(() -> {
                if (inspector != null) { inspector.close(); }
                if (main != null) { main.hide(); }
                return null;
            });
            if (app != null) { ((CardSession) field(app, "session")).disconnect(); }
            Platform.exit();
        }
    }

    private static void write(char[] pin, char[] admin, String id) throws Exception {
        Thread dialog = new Thread(() -> {
            try {
                for (int attempt = 0; attempt < 300; attempt++) {
                    boolean finished = fx(() -> {
                        for (Window candidate : Window.getWindows()) {
                            Parent root = candidate.getScene() == null ? null : candidate.getScene().getRoot();
                            if (root instanceof DialogPane pane && pane.lookup("#crypto-admin-pin") != null) {
                                ((PasswordField) pane.lookup("#crypto-admin-pin")).setText(new String(admin));
                                pane.getButtonTypes().stream()
                                        .filter(type -> type.getButtonData() == ButtonBar.ButtonData.OK_DONE)
                                        .findFirst().ifPresent(type -> ((Button) pane.lookupButton(type)).fire());
                                return true;
                            }
                        }
                        return false;
                    });
                    if (finished) { return; }
                    Thread.sleep(40);
                }
                throw new AssertionError("Admin confirmation dialog did not open");
            } catch (Exception failure) { throw new IllegalStateException(failure); }
        }, "crypto-admin-confirmation-driver");
        dialog.setDaemon(true);
        dialog.start();
        action(pin, id);
        dialog.join(15000);
        CryptoInspectorVerify.require(!dialog.isAlive(), "Admin confirmation completed for UI action: " + id);
    }

    private static void action(char[] pin, String id) throws Exception {
        fx(() -> {
            PasswordField input = (PasswordField) root().lookup("#crypto-pin");
            input.setText(new String(pin));
            Button action = (Button) root().lookup("#crypto-" + id);
            CryptoInspectorVerify.require(!action.isDisabled(), "UI action enabled: " + id);
            action.fire();
            CryptoInspectorVerify.require(input.getText().isEmpty(), "PIN cleared after UI action: " + id);
            return null;
        });
        idle();
    }

    private static void idle() throws Exception {
        for (int attempt = 0; attempt < 1200; attempt++) {
            if (fx(() -> !tasks.isBusy())) { return; }
            Thread.sleep(40);
        }
        throw new AssertionError("UI worker did not complete");
    }

    private static void selectAsset(int index) throws Exception {
        fx(() -> {
            ToggleButton scope = (ToggleButton) root().lookup("#crypto-asset-" + index);
            CryptoInspectorVerify.require(scope != null && scope.isVisible(), "UI asset switch visible: " + index);
            scope.fire();
            CryptoInspectorVerify.require(scope.isSelected(), "UI asset switch selected: " + index);
            root().applyCss();
            root().layout();
            return null;
        });
    }

    private static void selectMode(int index) throws Exception {
        fx(() -> {
            ((TabPane) root().lookup("#crypto-modes")).getSelectionModel().select(index);
            root().applyCss();
            root().layout();
            return null;
        });
    }

    private static Parent root() throws Exception { return window().getScene().getRoot(); }
    private static Stage window() throws Exception { return field(inspector, "window"); }

    private static void assertText(String id, String expected) throws Exception {
        CryptoInspectorVerify.require(fx(() -> ((Label) root().lookup(id)).getText().contains(expected)),
                "UI evidence " + id + " contains " + expected);
    }

    private static void capture(Path path, double width, double height) throws Exception {
        fx(() -> { window().setWidth(width); window().setHeight(height); return null; });
        Thread.sleep(200);
        fx(() -> {
            root().applyCss();
            root().layout();
            var image = root().snapshot(null, null);
            BufferedImage png = new BufferedImage((int) image.getWidth(), (int) image.getHeight(),
                    BufferedImage.TYPE_INT_ARGB);
            for (int row = 0; row < png.getHeight(); row++) {
                for (int column = 0; column < png.getWidth(); column++) {
                    png.setRGB(column, row, image.getPixelReader().getArgb(column, row));
                }
            }
            ImageIO.write(png, "png", path.toFile());
            return null;
        });
        System.out.println("SCREENSHOT " + path.getFileName());
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(object);
    }

    private static <T> T fx(Callable<T> operation) throws Exception {
        FutureTask<T> task = new FutureTask<>(operation);
        Platform.runLater(task);
        try {
            return task.get(30, TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException blocked) {
            dumpThreads();
            throw blocked;
        }
    }

    private static void dumpThreads() {
        Thread.getAllStackTraces().forEach((thread, frames) -> {
            System.out.println("STUCK THREAD " + thread.getName() + " state=" + thread.getState());
            for (StackTraceElement frame : frames) {
                System.out.println("    at " + frame);
            }
        });
    }
}

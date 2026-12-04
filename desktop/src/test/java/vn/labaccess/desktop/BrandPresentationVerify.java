package vn.labaccess.desktop;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.image.PixelFormat;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Stage;
import javax.imageio.ImageIO;

import vn.labaccess.desktop.session.CardSession;
import vn.labaccess.desktop.ui.foundation.UiBrand;
import vn.labaccess.desktop.ui.foundation.UiTheme;
import vn.labaccess.desktop.ui.kiosk.KioskOperations;
import vn.labaccess.desktop.ui.kiosk.KioskWorkspace;
import vn.labaccess.desktop.ui.shared.CardOpRunner;
import vn.labaccess.desktop.ui.shared.CardTaskRunner;
import vn.labaccess.desktop.ui.shared.EnrollmentRunner;
import vn.labaccess.desktop.ui.shared.UiDialogs;
import vn.labaccess.desktop.ui.staff.StaffLoginView;
import vn.labaccess.desktop.ui.staff.StaffWorkspace;
import vn.labaccess.desktop.virtualreader.VirtualReaderController;
import vn.labaccess.desktop.virtualreader.VirtualReaderView;

public final class BrandPresentationVerify {

    private static final List<Integer> ICON_SIZES = List.of(16, 24, 32, 48, 64, 128, 256, 512);
    private static int checks;
    private static Path output;

    private BrandPresentationVerify() {
    }

    public static void main(String[] args) throws Exception {
        output = Path.of(args[0]).toAbsolutePath();
        Files.createDirectories(output);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> Platform.setImplicitExit(false));
        Platform.runLater(() -> {
            try {
                verify();
                System.out.println("BRAND PRESENTATION PASS: " + checks + " checks");
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                done.countDown();
            }
        });
        boolean completed = done.await(60, TimeUnit.SECONDS);
        Platform.exit();
        if (!completed) {
            throw new AssertionError("Brand presentation timed out");
        }
        if (failure.get() != null) {
            throw new AssertionError("Brand presentation regression", failure.get());
        }
    }

    private static void verify() throws Exception {
        CardOpRunner cardOps = (label, operation, completed) -> {
            throw new AssertionError("Unexpected card operation: " + label);
        };
        EnrollmentRunner backendOps = new EnrollmentRunner() {
            @Override
            public <T> void run(String label, Callable<T> operation, Consumer<T> success, Consumer<Exception> failed) {
                throw new AssertionError("Unexpected backend operation: " + label);
            }
        };
        CardSession staffSession = new CardSession(output.resolve("staff-journal.txt"), ignored -> { });
        CardSession kioskSession = new CardSession(output.resolve("kiosk-journal.txt"), ignored -> { });
        StaffLoginView login = new StaffLoginView((username, password) -> {
            throw new AssertionError("Unexpected login");
        });
        StaffWorkspace staff = new StaffWorkspace(staffSession, new CardTaskRunner(), cardOps, backendOps);
        KioskWorkspace kiosk = new KioskWorkspace(kioskSession, new KioskOperations(kioskSession),
                new CardTaskRunner(), cardOps, request -> { }, (proof, pin) -> { }, backendOps);
        Path root = Path.of("").toAbsolutePath();
        VirtualReaderController staffReader = new VirtualReaderController(root, output.resolve("reader"),
                29025, CardSession.Role.STAFF);
        VirtualReaderController kioskReader = new VirtualReaderController(root, output.resolve("reader"),
                29025, CardSession.Role.KIOSK);
        VirtualReaderView reader = new VirtualReaderView(staffReader, kioskReader, 29025, (label, work) -> {
            throw new AssertionError("Unexpected reader operation");
        });
        reader.reload();
        preview("staff-login", login.node(), 1000, 760);
        preview("staff", staff.node(), 1180, 800);
        preview("kiosk", kiosk.node(), 1060, 800);
        preview("virtual-reader", reader.node(), 960, 780);
        windowLifecycle();
        vectorSizes();
    }

    private static void preview(String name, Parent root, double width, double height) throws Exception {
        Stage stage = new Stage();
        try {
            Scene scene = new Scene(root, width, height);
            UiTheme.apply(scene);
            stage.setScene(scene);
            stage.setTitle("LabAccess — Cardline verification — " + name);
            stage.show();
            root.applyCss();
            root.layout();
            verifyIcons(stage, name);
            Node mark = root.lookup(".la-brand-mark");
            check(name + " has vector Cardline mark", mark instanceof Pane);
            SVGPath outline = (SVGPath) mark.lookup(".la-brand-outline");
            check(name + " uses chosen teal", Color.web("#0b7a6b").equals(outline.getStroke()));
            check(name + " vector is visible", outline.isVisible() && outline.getBoundsInParent().getWidth() > 0);
            capture(scene, name + ".png");
            double narrowWidth = name.equals("kiosk") || name.equals("virtual-reader") ? 480 : 640;
            scene.setRoot(new VBox());
            Scene narrow = new Scene(root, narrowWidth, 420);
            UiTheme.apply(narrow);
            stage.setScene(narrow);
            stage.sizeToScene();
            root.applyCss();
            root.layout();
            check(name + " narrow scene uses requested width", narrow.getWidth() <= narrowWidth + 1);
            var bounds = mark.localToScene(mark.getBoundsInLocal());
            check(name + " mark fits narrow window", bounds.getMinX() >= 0
                    && bounds.getMaxX() <= narrow.getWidth() + 1
                    && bounds.getMinY() >= 0 && bounds.getMaxY() <= narrow.getHeight() + 1);
            Label brand = (Label) root.lookup(".la-brand-name");
            check(name + " wordmark fits narrow window", !brand.isNeedsLayout()
                    && brand.prefWidth(-1) <= brand.getWidth() + 1);
            capture(narrow, name + "-narrow.png");
            if (name.equals("staff-login")) {
                Alert dialog = new Alert(Alert.AlertType.INFORMATION, "Kiểm tra nhận diện");
                dialog.setTitle("LabAccess");
                UiDialogs.attach(dialog, root);
                try {
                    dialog.show();
                    verifyIcons((Stage) dialog.getDialogPane().getScene().getWindow(), "dialog");
                } finally {
                    dialog.close();
                }
            }
        } finally {
            stage.close();
        }
    }

    private static void windowLifecycle() {
        Stage stage = new Stage();
        try {
            Scene scene = new Scene(new VBox());
            stage.setScene(scene);
            UiTheme.apply(scene);
            verifyIcons(stage, "theme after scene assignment");
            UiBrand.followWindow(scene);
            verifyIcons(stage, "repeat apply does not duplicate icons");
            scene.setRoot(new StaffLoginView((user, password) -> { }).node());
            verifyIcons(stage, "root change keeps window icons");
        } finally {
            stage.close();
        }
    }

    private static void vectorSizes() throws Exception {
        HBox samples = new HBox(16);
        for (int size : List.of(16, 24, 32, 48, 64)) {
            Pane mark = UiBrand.mark(size);
            samples.getChildren().add(new VBox(8, mark, new Label(size + " px")));
            check("vector reserves square at " + size, mark.getPrefWidth() == size && mark.getPrefHeight() == size);
        }
        Scene scene = new Scene(samples, 420, 110);
        UiTheme.apply(scene);
        samples.applyCss();
        samples.layout();
        capture(scene, "vector-sizes.png");
    }

    private static void verifyIcons(Stage stage, String name) {
        check(name + " has all window icon sizes", stage.getIcons().size() == ICON_SIZES.size());
        for (int index = 0; index < ICON_SIZES.size(); index++) {
            int size = ICON_SIZES.get(index);
            var image = stage.getIcons().get(index);
            check(name + " loads " + size + " px", !image.isError()
                    && image.getWidth() == size && image.getHeight() == size);
            check(name + " transparent corners " + size, image.getPixelReader().getColor(0, 0).getOpacity() < 0.1);
        }
    }

    private static void capture(Scene scene, String name) throws Exception {
        var shot = scene.snapshot(null);
        int width = (int) shot.getWidth();
        int height = (int) shot.getHeight();
        int[] pixels = new int[width * height];
        shot.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        result.setRGB(0, 0, width, height, pixels, 0, width);
        ImageIO.write(result, "png", output.resolve(name).toFile());
    }

    private static void check(String name, boolean passed) {
        if (!passed) {
            throw new AssertionError(name);
        }
        checks++;
        System.out.println("PASS " + name);
    }
}

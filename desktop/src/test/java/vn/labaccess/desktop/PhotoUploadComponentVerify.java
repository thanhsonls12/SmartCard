package vn.labaccess.desktop;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import javax.imageio.ImageIO;
import javax.smartcardio.Card;
import javax.smartcardio.CardChannel;
import javax.smartcardio.CardException;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import vn.labaccess.desktop.ui.foundation.UiTheme;

import vn.labaccess.desktop.card.CardGateway;
import vn.labaccess.desktop.card.CardOperationResult;
import vn.labaccess.desktop.card.PersonalizeRequest;
import vn.labaccess.desktop.card.PhotoImage;

import vn.labaccess.desktop.ui.shared.CardIdentityPanel;
import vn.labaccess.desktop.ui.shared.CardOpRunner;
import vn.labaccess.desktop.ui.shared.PhotoPreview;

import vn.labaccess.desktop.ui.photo.PhotoDraft;
import vn.labaccess.desktop.ui.photo.PhotoDraftPicker;
import vn.labaccess.desktop.ui.photo.PhotoPanel;
import vn.labaccess.desktop.ui.photo.PhotoUploadPanel;

public final class PhotoUploadComponentVerify {

    private static int checks;

    private PhotoUploadComponentVerify() {
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("labaccess-photo-upload-");
        Path image = directory.resolve("draft.png");
        Path invalid = directory.resolve("invalid.png");
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
        Files.writeString(invalid, "not an image");
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            fx(() -> {
                selectionAndCleanup(image, invalid);
                rejectedAndCancelled(image);
                previewFitsImage(image);
                previewAspect();
                return null;
            });
            uploadCompletion(image);
            System.out.println("PHOTO UPLOAD COMPONENT PASS: " + checks + " checks");
        } finally {
            Platform.exit();
            Files.deleteIfExists(image);
            Files.deleteIfExists(invalid);
            Files.delete(directory);
        }
    }

    private static void selectionAndCleanup(Path image, Path invalid) {
        Submission submission = new Submission();
        PhotoUploadPanel panel = new PhotoUploadPanel(new CardGateway(new PhotoCard()), submission,
                ignored -> { });
        panel.setEnabled(true, null);
        check("standalone owns only Admin PIN and no Student read controls",
                nodes(panel.node(), PasswordField.class).size() == 1
                        && nodes(panel.node(), Button.class).stream().noneMatch(b -> b.getText().equals("Đọc ảnh"))
                        && !text(panel.node()).contains("PIN sinh viên"));
        check("no upload before a draft", !panel.pressUpload() && submission.work == null);
        check("invalid initial file explains selection failure", !PhotoDraftAwait.await(panel.loadDraft(invalid))
                && !panel.hasDraft() && text(panel.node()).contains("Không đọc được ảnh. Chọn tệp ảnh khác."));
        check("valid draft uses existing conversion", PhotoDraftAwait.await(panel.loadDraft(image))
                && Arrays.equals(panel.draftBytes(), converted(image)));
        byte[] previous = panel.draftBytes();
        check("invalid replacement retains previous draft", !PhotoDraftAwait.await(panel.loadDraft(invalid))
                && Arrays.equals(previous, panel.draftBytes())
                && text(panel.node()).contains("Đang giữ ảnh nháp trước đó."));
        byte[] returned = panel.draftBytes();
        returned[0] ^= 1;
        check("draft bytes are defensive copies", Arrays.equals(previous, panel.draftBytes()));
        panel.fillAdminPin(new char[] {'x'});
        panel.pressUpload();
        check("invalid Admin PIN does not reach runner", submission.work == null
                && nodes(panel.node(), Label.class).stream().anyMatch(label -> label.isVisible()
                        && label.getText().equals(PersonalizeRequest.adminPinProblem() + ".")));
        panel.clearInputs();
        check("input cleanup clears PIN and validation", nodes(panel.node(), PasswordField.class).stream()
                .allMatch(field -> field.getText().isEmpty())
                && !text(panel.node()).contains(PersonalizeRequest.adminPinProblem()));
        panel.onCard("aabb");
        PhotoDraftAwait.await(panel.loadDraft(image));
        panel.onCard(" AABB ");
        check("same normalized card preserves draft", panel.hasDraft());
        panel.onCard("ccdd");
        check("changed card clears draft and errors", !panel.hasDraft()
                && nodes(panel.node(), Label.class).stream()
                        .filter(label -> label.getStyleClass().contains("la-field-error"))
                        .allMatch(label -> label.getText().isEmpty()));
        panel.setEnabled(false, "chưa kết nối thẻ");
        check("session gate disables choose and upload", !panel.pressChoose() && !panel.pressUpload());

        PhotoPanel legacy = new PhotoPanel(new CardGateway(new PhotoCard()), submission, ignored -> { });
        check("legacy retains both photo responsibilities", nodes(legacy.node(), PasswordField.class).size() == 2
                && text(legacy.node()).contains("Ghi ảnh lên thẻ")
                && text(legacy.node()).contains("Đọc ảnh từ thẻ")
                && legacy.statusText().equals("Chưa chọn ảnh | Chưa đọc ảnh từ thẻ — chưa đọc ảnh từ thẻ"));
    }

    private static void previewFitsImage(Path image) {
        PhotoDraftPicker picker = new PhotoDraftPicker(ignored -> { }, () -> { });
        VBox pickerRoot = picker.node();
        UiTheme.apply(new Scene(pickerRoot, 640, 480));
        lay(pickerRoot, 640, 480);
        Fit pickerEmpty = fits(pickerRoot).get(0);
        System.out.println("DO khung Sửa hồ sơ (trống): " + pickerEmpty);
        PhotoDraftAwait.await(picker.loadDraft(image));
        lay(pickerRoot, 640, 480);
        Fit pickerLoaded = fits(pickerRoot).get(0);
        System.out.println("DO khung Sửa hồ sơ (có ảnh): " + pickerLoaded);
        check("ô xem trước Sửa hồ sơ ôm khít ảnh, chỉ còn viền khung: " + pickerLoaded,
                pickerLoaded.snug() && pickerLoaded.aspectError() <= 0.01
                        && pickerLoaded.shownHeight() == PhotoPreview.HEIGHT);
        check("ô xem trước Sửa hồ sơ không đổi kích thước khi nạp ảnh: "
                + pickerEmpty + " -> " + pickerLoaded,
                pickerEmpty.frameWidth() == pickerLoaded.frameWidth()
                        && pickerEmpty.frameHeight() == pickerLoaded.frameHeight());

        PhotoPanel photoPanel = new PhotoPanel(new CardGateway(new PhotoCard()),
                (label, operation, finished) -> false, ignored -> { });
        VBox photoRoot = photoPanel.node();
        UiTheme.apply(new Scene(photoRoot, 1180, 672));
        lay(photoRoot, 1180, 672);
        PhotoDraftAwait.await(photoPanel.loadDraft(image));
        lay(photoRoot, 1180, 672);
        List<Fit> photoFits = fits(photoRoot);
        photoFits.forEach(fit -> System.out.println("DO khung tab Ảnh: " + fit));
        check("hai ô xem trước ở tab Ảnh cùng ôm khít ảnh, chỉ còn viền khung: " + photoFits,
                photoFits.size() == 2 && photoFits.stream().allMatch(Fit::snug));

        CardIdentityPanel identity = new CardIdentityPanel();
        VBox identityRoot = identity.node();
        UiTheme.apply(new Scene(identityRoot, 600, 240));
        lay(identityRoot, 600, 240);
        Fit portrait = fits(identityRoot).get(0);
        System.out.println("DO khung nhận diện người dùng thẻ: " + portrait);
        check("khung ảnh nhận diện người dùng thẻ ôm khít ảnh thẻ: " + portrait, portrait.snug());
    }

    private static void previewAspect() {
        ImageView view = new ImageView();
        Label placeholder = new Label("Chọn ảnh để xem trước");
        placeholder.getStyleClass().add("la-preview-empty");
        StackPane frame = PhotoPreview.frame(view, placeholder);
        VBox root = new VBox(frame);
        UiTheme.apply(new Scene(root, 640, 480));
        lay(root, 640, 480);
        Fit empty = fits(root).get(0);
        System.out.println("DO tỉ lệ (trạng thái rỗng): " + empty);

        view.setImage(new WritableImage(480, 640));
        lay(root, 640, 480);
        Fit tall = fits(root).get(0);
        System.out.println("DO tỉ lệ (chân dung 480×640): " + tall);

        view.setImage(new WritableImage(640, 480));
        lay(root, 640, 480);
        Fit wide = fits(root).get(0);
        System.out.println("DO tỉ lệ (ngang 640×480): " + wide);

        view.setImage(new WritableImage(480, 480));
        lay(root, 640, 480);
        Fit square = fits(root).get(0);
        System.out.println("DO tỉ lệ (vuông 480×480): " + square);

        check("khung trạng thái rỗng đúng tỉ lệ ảnh thẻ " + PhotoImage.WIDTH + "×" + PhotoImage.HEIGHT
                + " và cao bằng lúc có ảnh: " + empty + " | có ảnh " + tall,
                Math.abs(empty.contentAspect() - (double) PhotoImage.WIDTH / PhotoImage.HEIGHT) <= 0.01
                        && Math.abs(empty.shownHeight() - tall.shownHeight()) < 0.5);
        check("khung ôm khít ảnh chân dung 480×640, tỉ lệ sai ≤1%: " + tall,
                tall.snug() && tall.aspectError() <= 0.01 && tall.shownHeight() == PhotoPreview.HEIGHT);
        check("khung ôm khít ảnh ngang 640×480, tỉ lệ sai ≤1%, chặn bề rộng: " + wide,
                wide.snug() && wide.aspectError() <= 0.01 && wide.shownWidth() == PhotoPreview.MAX_WIDTH);
        check("khung ôm khít ảnh vuông 480×480, tỉ lệ sai ≤1%: " + square,
                square.snug() && square.aspectError() <= 0.01);
    }

    private static List<Fit> fits(Parent root) {
        List<Fit> fits = new ArrayList<>();
        for (Node node : root.lookupAll(".la-preview")) {
            StackPane frame = (StackPane) node;
            ImageView view = images(frame).get(0);
            Insets insets = frame.getInsets();
            fits.add(new Fit(frame.getWidth(), frame.getHeight(),
                    view.getBoundsInParent().getWidth(), view.getBoundsInParent().getHeight(),
                    insets.getLeft() + insets.getRight(), insets.getTop() + insets.getBottom(),
                    view.getFitWidth(), view.getFitHeight()));
        }
        return fits;
    }

    private static List<ImageView> images(Parent frame) {
        List<ImageView> found = new ArrayList<>();
        for (Node child : frame.getChildrenUnmodifiable()) {
            if (child instanceof ImageView view) {
                found.add(view);
            }
        }
        return found;
    }

    private static void lay(Parent root, double width, double height) {
        root.resize(width, height);
        root.applyCss();
        root.layout();
        root.applyCss();
        root.layout();
    }

    private record Fit(double frameWidth, double frameHeight, double imageWidth, double imageHeight,
            double insetX, double insetY, double fitWidth, double fitHeight) {

        double shownWidth() {
            return imageWidth > 0 ? imageWidth : fitWidth;
        }

        double shownHeight() {
            return imageHeight > 0 ? imageHeight : fitHeight;
        }

        double contentAspect() {
            return shownWidth() / shownHeight();
        }

        double aspectError() {
            return Math.abs(contentAspect() - imageWidth / imageHeight) / (imageWidth / imageHeight);
        }

        boolean snug() {
            return Math.abs(frameWidth - shownWidth() - insetX) < 0.5
                    && Math.abs(frameHeight - shownHeight() - insetY) < 0.5
                    && insetX <= 4 && insetY <= 4;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "khung %.0f×%.0f | ảnh %.0f×%.0f | viền %.0f×%.0f",
                    frameWidth, frameHeight, imageWidth, imageHeight, insetX, insetY);
        }
    }

    private static void rejectedAndCancelled(Path image) {
        Submission submission = new Submission();
        PhotoUploadPanel panel = new PhotoUploadPanel(new CardGateway(new PhotoCard()), submission,
                ignored -> { });
        panel.setEnabled(true, null);
        PhotoDraftAwait.await(panel.loadDraft(image));
        char[] pin = randomPin();
        try {
            panel.fillAdminPin(pin);
            answerConfirmation(false);
            panel.pressUpload();
            check("cancel does not submit or clear editable PIN", submission.work == null
                    && !nodes(panel.node(), PasswordField.class).get(0).getText().isEmpty());
            submission.accepted = false;
            answerConfirmation(true);
            panel.pressUpload();
            check("rejected runner clears input and captured PIN", submission.work != null
                    && allZero(submission.pin)
                    && nodes(panel.node(), PasswordField.class).get(0).getText().isEmpty());
            submission.throwOnSubmit = true;
            panel.fillAdminPin(pin);
            answerConfirmation(true);
            try {
                panel.pressUpload();
                throw new AssertionError("expected runner rejection exception");
            } catch (IllegalStateException expected) {
                check("throwing runner also wipes captured PIN", allZero(submission.pin));
            }
        } finally {
            Arrays.fill(pin, '\0');
            panel.clearInputs();
        }
    }

    private static void uploadCompletion(Path image) throws Exception {
        PhotoCard card = new PhotoCard();
        Submission submission = new Submission();
        PhotoUploadPanel panel = fx(() -> {
            PhotoUploadPanel value = new PhotoUploadPanel(readyGateway(card), submission, ignored -> { });
            value.onCard("aabb");
            value.setEnabled(true, null);
            PhotoDraftAwait.await(value.loadDraft(image));
            submit(value);
            return value;
        });
        CardOperationResult result = submission.work.call();
        int expectedChunks = (converted(image).length + PhotoImage.CHUNK_MAX_LENGTH - 1)
                / PhotoImage.CHUNK_MAX_LENGTH;
        check("upload uses JPEG INFO + BEGIN + variable chunks + FINISH without Student VERIFY", result.ok()
                && card.commands.size() == expectedChunks + 3 && card.commands.get(0) == 0x37
                && card.commands.get(1) == 0x32 && card.commands.get(card.commands.size() - 1) == 0x35
                && card.commands.subList(2, card.commands.size() - 1).stream().allMatch(ins -> ins == 0x33)
                && Arrays.equals(card.image, converted(image)) && allZero(submission.pin));
        fx(() -> {
            submission.finished.accept(result.ok());
            check("success feedback locks second upload without Student instructions", !panel.pressUpload()
                    && text(panel.node()).contains("Đã ghi ảnh lên thẻ.")
                    && !text(panel.node()).contains("PIN sinh viên"));
            panel.onCard("ccdd");
            PhotoDraftAwait.await(panel.loadDraft(image));
            submit(panel);
            panel.onCard("eeff");
            submission.finished.accept(true);
            check("late completion cannot restore old card draft or success", !panel.hasDraft()
                    && !panel.state().cardHasPhoto() && !text(panel.node()).contains("Đã ghi ảnh lên thẻ."));
            return null;
        });
        submission.work.call();
        check("late worker still wipes captured PIN", allZero(submission.pin));
        fx(() -> {
            PhotoDraftAwait.await(panel.loadDraft(image));
            submit(panel);
            return null;
        });
        card.failTransport = true;
        try {
            submission.work.call();
            throw new AssertionError("expected transport failure");
        } catch (CardException expected) {
            check("worker exception wipes captured PIN", allZero(submission.pin));
        }
        fx(() -> {
            panel.setEnabled(false, "chưa kết nối thẻ");
            submission.finished.accept(false);
            check("failure stays gated and does not direct Staff to Student PIN", !panel.pressUpload()
                    && !panel.pressChoose() && text(panel.node()).contains("Không tự động ghi lại.")
                    && !text(panel.node()).contains("PIN sinh viên"));
            return null;
        });
    }

    private static void submit(PhotoUploadPanel panel) {
        char[] pin = randomPin();
        try {
            panel.fillAdminPin(pin);
            answerConfirmation(true);
            check("enabled upload action fires", panel.pressUpload());
        } finally {
            Arrays.fill(pin, '\0');
        }
    }

    private static void answerConfirmation(boolean confirm) {
        Platform.runLater(() -> {
            for (Window window : List.copyOf(Window.getWindows())) {
                if (window.isShowing() && window.getScene().getRoot() instanceof DialogPane pane) {
                    var type = pane.getButtonTypes().stream().filter(button -> button.getButtonData()
                            == (confirm ? ButtonBar.ButtonData.OK_DONE : ButtonBar.ButtonData.CANCEL_CLOSE))
                            .findFirst().orElseThrow();
                    ((Button) pane.lookupButton(type)).fire();
                    return;
                }
            }
            throw new AssertionError("missing photo confirmation dialog");
        });
    }

    private static byte[] converted(Path image) {
        try {
            return PhotoDraft.fromFile(image);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static char[] randomPin() {
        char[] pin = new char[PersonalizeRequest.ADMIN_PIN_LENGTH];
        SecureRandom random = new SecureRandom();
        for (int index = 0; index < pin.length; index++) {
            pin[index] = (char) ('0' + random.nextInt(10));
        }
        return pin;
    }

    private static boolean allZero(char[] value) {
        if (value == null) {
            return false;
        }
        for (char character : value) {
            if (character != '\0') {
                return false;
            }
        }
        return true;
    }

    private static String text(Parent parent) {
        return String.join(" ", nodes(parent, Label.class).stream()
                .filter(Label::isVisible).map(Label::getText).toList());
    }

    private static <T extends Node> List<T> nodes(Parent parent, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) {
                result.add(type.cast(child));
            }
            if (child instanceof Parent nested) {
                result.addAll(nodes(nested, type));
            }
        }
        return result;
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }

    private static void check(String label, boolean ok) {
        if (!ok) {
            throw new AssertionError(label);
        }
        checks++;
        System.out.println("PASS " + label);
    }

    private static final class Submission implements CardOpRunner {
        private Callable<CardOperationResult> work;
        private Consumer<Boolean> finished;
        private char[] pin;
        private boolean accepted = true;
        private boolean throwOnSubmit;

        @Override
        public boolean run(String label, Callable<CardOperationResult> operation, Consumer<Boolean> callback) {
            work = operation;
            finished = callback;
            List<char[]> pins = new ArrayList<>();
            try {
                for (Field field : operation.getClass().getDeclaredFields()) {
                    if (field.getType() == char[].class) {
                        field.setAccessible(true);
                        pins.add((char[]) field.get(operation));
                    } else if (field.getType() == char[][].class) {
                        field.setAccessible(true);
                        pins.addAll(Arrays.asList((char[][]) field.get(operation)));
                    }
                }
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
            check("runner captures exactly one nonzero owned Admin PIN", pins.size() == 1
                    && !allZero(pins.get(0)));
            pin = pins.get(0);
            if (throwOnSubmit) {
                throw new IllegalStateException("fixture rejected submission");
            }
            return accepted;
        }
    }

    private static CardGateway readyGateway(PhotoCard card) throws CardException {
        CardGateway gateway = new CardGateway(card);
        if (!gateway.identify().ok()) {
            throw new AssertionError("fixture must identify v2 card");
        }
        card.commands.clear();
        return gateway;
    }

    private static final class PhotoCard extends CardChannel {
        private byte[] image;
        private final List<Integer> commands = new ArrayList<>();
        private boolean failTransport;

        @Override
        public ResponseAPDU transmit(CommandAPDU command) throws CardException {
            if (failTransport) {
                throw new CardException("fixture transport failure");
            }
            int ins = command.getINS();
            if (ins == 0xA4) {
                return response(new byte[0]);
            }
            if (ins == 0x10) {
                byte[] aid = HexFormat.of().parseHex("F04C4142010101");
                ByteBuffer status = ByteBuffer.allocate(11 + aid.length + 9);
                status.put("LABACCESS".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                status.put((byte) 2).put((byte) aid.length).put(aid).put((byte) 1);
                status.putLong(1);
                return response(status.array());
            }
            commands.add(ins);
            if (ins == 0x37) {
                return response(new byte[] {1, 2, (byte) 180, (byte) 240, 0, 0, 0});
            } else if (ins == 0x32) {
                byte[] begin = command.getData();
                image = new byte[((begin[11] & 255) << 8) | (begin[12] & 255)];
            } else if (ins == 0x33) {
                byte[] chunk = command.getData();
                System.arraycopy(chunk, 0, image, (command.getP1() << 8) | command.getP2(), chunk.length);
            } else if (ins != 0x35) {
                throw new AssertionError("unexpected instruction " + ins);
            }
            return response(new byte[0]);
        }

        private static ResponseAPDU response(byte[] data) {
            byte[] response = Arrays.copyOf(data, data.length + 2);
            response[data.length] = (byte) 0x90;
            return new ResponseAPDU(response);
        }

        @Override
        public Card getCard() {
            return null;
        }

        @Override
        public int getChannelNumber() {
            return 0;
        }

        @Override
        public int transmit(ByteBuffer command, ByteBuffer response) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }
    }
}

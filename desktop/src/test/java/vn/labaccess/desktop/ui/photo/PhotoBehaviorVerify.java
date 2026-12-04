package vn.labaccess.desktop.ui.photo;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import javax.imageio.ImageIO;
import javax.smartcardio.Card;
import javax.smartcardio.CardChannel;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import vn.labaccess.desktop.card.CardGateway;
import vn.labaccess.desktop.card.PhotoData;
import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.ui.shared.PhotoRenderer;

/** Deterministic regression checks for typed photo data and asynchronous imports. */
public final class PhotoBehaviorVerify {
    private static int checks;

    private PhotoBehaviorVerify() {
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("labaccess-photo-behavior-");
        Path first = directory.resolve("first.png");
        Path second = directory.resolve("second.png");
        Path invalid = directory.resolve("invalid.png");
        BufferedImage image = new BufferedImage(180, 240, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(image, "png", first.toFile());
        image.setRGB(20, 20, 0xFF0000);
        ImageIO.write(image, "png", second.toFile());
        Files.writeString(invalid, "not an image");
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            protocolRouting();
            imports(first, second, invalid);
            System.out.println("PHOTO BEHAVIOR PASS: " + checks + " checks");
        } finally {
            Platform.exit();
            Files.deleteIfExists(first);
            Files.deleteIfExists(second);
            Files.deleteIfExists(invalid);
            Files.delete(directory);
        }
    }

    private static void protocolRouting() throws Exception {
        byte[] raw = new byte[4096];
        raw[0] = (byte) 0xFF;
        raw[1] = (byte) 0xD8;
        PhotoCard unsupported = new PhotoCard(1, raw);
        CardGateway gateway = new CardGateway(unsupported);
        check("outdated applet is rejected at identification", !gateway.identify().ok()
                && gateway.status() == null);
        check("unsupported applet cannot read or upload photos",
                !gateway.readPhoto("654321".toCharArray()).ok()
                        && !gateway.uploadPhoto(jpeg4096(), "12345678".toCharArray()).ok()
                        && unsupported.commands.isEmpty());
        boolean rejected = false;
        try {
            new PhotoData(raw, (byte) 1);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check("unsupported photo format cannot enter a typed snapshot", rejected);

        PhotoCard current = new PhotoCard(2, jpeg4096());
        gateway = current.gateway();
        check("a valid 4096-byte v2 JPEG is not confused with legacy RAW8",
                gateway.readPhoto("654321".toCharArray()).ok()
                        && gateway.lastPhotoData().format() == PhotoImage.FORMAT_JPEG
                        && Arrays.equals(current.image, gateway.lastPhoto()));
        check("v2 sends PHOTO_INFO before VERIFY and exact-length reads",
                current.commands.size() == 34 && current.commands.get(0) == 0x37
                        && current.commands.get(1) == 0x20);
        PhotoData jpegData = gateway.lastPhotoData();
        check("typed JPEG renderer preserves 180x240 dimensions", fx(() -> {
            var rendered = PhotoRenderer.render(jpegData);
            return rendered != null && rendered.getWidth() == 180 && rendered.getHeight() == 240;
        }));
        byte[] exposed = jpegData.bytes();
        exposed[0] ^= 1;
        check("typed photo owns defensive bytes", Arrays.equals(current.image, jpegData.bytes()));

        PhotoCard malformed = new PhotoCard(2, raw);
        gateway = malformed.gateway();
        check("malformed 4096-byte v2 JPEG never falls back to RAW8",
                !gateway.readPhoto("654321".toCharArray()).ok()
                        && gateway.lastPhotoData() == null && !gateway.photoAbsent());
        PhotoCard empty = new PhotoCard(2, new byte[0]);
        gateway = empty.gateway();
        check("absent v2 photo is distinct from a failed read and needs no VERIFY",
                !gateway.readPhoto("654321".toCharArray()).ok() && gateway.photoAbsent()
                        && empty.commands.equals(List.of(0x37)));
        PhotoCard corruptInfo = new PhotoCard(2, jpeg4096());
        corruptInfo.badInfo = true;
        gateway = corruptInfo.gateway();
        check("invalid PHOTO_INFO is not treated as an absent photo or raw fallback",
                !gateway.readPhoto("654321".toCharArray()).ok() && !gateway.photoAbsent()
                        && gateway.lastPhotoData() == null && corruptInfo.commands.equals(List.of(0x37)));
        PhotoCard unidentified = new PhotoCard(2, jpeg4096());
        check("unidentified session cannot guess photo format or send APDUs",
                !new CardGateway(unidentified).readPhoto("654321".toCharArray()).ok()
                        && unidentified.commands.isEmpty());
        check("untyped decode defaults to JPEG, never guesses raw by length",
                PhotoRenderer.render(raw) == null);
    }

    private static byte[] jpeg4096() {
        byte[] base = PhotoDraft.fromImage(new BufferedImage(180, 240, BufferedImage.TYPE_INT_RGB));
        int padding = 4096 - base.length - 4;
        if (padding < 0) {
            throw new AssertionError("fixture JPEG too large");
        }
        byte[] result = new byte[4096];
        result[0] = base[0];
        result[1] = base[1];
        result[2] = (byte) 0xFF;
        result[3] = (byte) 0xFE; // A legal JPEG comment pads the encoded length to exactly 4096.
        result[4] = (byte) ((padding + 2) >>> 8);
        result[5] = (byte) (padding + 2);
        System.arraycopy(base, 2, result, padding + 6, base.length - 2);
        return result;
    }

    private static void imports(Path first, Path second, Path invalid) throws Exception {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        AtomicLong epoch = new AtomicLong();
        List<String> log = new ArrayList<>();
        PhotoDraftPicker picker = fx(() -> {
            var value = new PhotoDraftPicker(log::add, () -> { }, queue::add);
            value.setSessionEpoch(epoch::get);
            return value;
        });
        CompletableFuture<Boolean> pending = fx(() -> picker.loadDraft(first));
        fx(() -> {
            check("import returns pending and leaves JavaFX responsive before file I/O",
                    picker.isProcessing() && !pending.isDone() && !picker.hasDraft()
                            && picker.label().equals("Đang xử lý ảnh…")
                            && picker.node().lookupAll(".button").stream()
                                    .anyMatch(node -> ((javafx.scene.control.Button) node).getText()
                                            .equals("Đang xử lý ảnh…")));
            return null;
        });
        queue.remove().run();
        check("queued import succeeds", pending.get(10, TimeUnit.SECONDS));
        byte[] original = fx(picker::draftBytes);

        fx(() -> {
            CompletableFuture<Boolean> old = picker.loadDraft(first);
            CompletableFuture<Boolean> newest = picker.loadDraft(second);
            check("new choice immediately cancels the previous completion", old.isDone() && !old.join());
            runWorker(queue.remove()); // Cancelled FutureTask must not read or publish anything.
            runWorker(queue.remove()); // Queues a completion while FX is still in this callback.
            check("old draft remains until the newest conversion publishes",
                    !newest.isDone() && Arrays.equals(original, picker.draftBytes()));
            return null;
        });
        byte[] expected = PhotoDraft.fromFile(second);
        fx(() -> {
            check("only newest choice publishes", !picker.isProcessing()
                    && Arrays.equals(expected, picker.draftBytes()));
            CompletableFuture<Boolean> reset = picker.loadDraft(first);
            runWorker(queue.remove());
            picker.clearDraft();
            check("reset completes in-flight import as cancelled", reset.isDone() && !reset.join());
            return null;
        });
        fx(() -> {
            check("conversion queued before reset cannot repopulate draft", !picker.hasDraft()
                    && !picker.isProcessing() && picker.label().equals("Chưa chọn ảnh"));
            picker.loadDraft(first);
            runWorker(queue.remove());
            epoch.incrementAndGet();
            return null;
        });
        fx(() -> {
            check("epoch change discards late conversion and clears processing", !picker.hasDraft()
                    && !picker.isProcessing());
            picker.loadDraft(invalid);
            runWorker(queue.remove());
            picker.clearDraft();
            return null;
        });
        fx(() -> {
            check("late failure after reset cannot restore old error", log.isEmpty()
                    && picker.node().lookupAll(".la-field-error").stream()
                            .allMatch(node -> ((javafx.scene.control.Label) node).getText().isEmpty()));
            Stage stage = new Stage();
            VBox root = new VBox(picker.node());
            stage.setScene(new Scene(root));
            stage.show();
            CompletableFuture<Boolean> closed = picker.loadDraft(first);
            runWorker(queue.remove());
            stage.hide();
            check("closing window cancels outstanding import", closed.isDone() && !closed.join());
            return null;
        });
        fx(() -> {
            check("closed window cannot regain a photo from queued callback", !picker.hasDraft()
                    && !picker.isProcessing());
            var rejected = new PhotoDraftPicker(log::add, () -> { }, task -> {
                throw new java.util.concurrent.RejectedExecutionException("fixture queue full");
            });
            CompletableFuture<Boolean> refused = rejected.loadDraft(first);
            check("executor rejection leaves no hung progress", refused.isDone() && !refused.join()
                    && !rejected.isProcessing() && !rejected.hasDraft());
            return null;
        });
    }

    private static void runWorker(Runnable task) throws Exception {
        Thread thread = new Thread(task, "photo-test-worker");
        thread.setDaemon(true);
        thread.start();
        thread.join(10000);
        if (thread.isAlive()) {
            throw new AssertionError("photo worker did not finish");
        }
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(15, TimeUnit.SECONDS);
    }

    private static void check(String label, boolean passed) {
        if (!passed) {
            throw new AssertionError(label);
        }
        checks++;
        System.out.println("PASS " + label);
    }

    private static final class PhotoCard extends CardChannel {
        private final int protocol;
        private final byte[] image;
        private final List<Integer> commands = new ArrayList<>();
        private boolean badInfo;

        private PhotoCard(int protocol, byte[] image) {
            this.protocol = protocol;
            this.image = image;
        }

        private CardGateway gateway() throws Exception {
            CardGateway result = new CardGateway(this);
            if (!result.identify().ok()) {
                throw new AssertionError("fixture identification failed");
            }
            commands.clear();
            return result;
        }

        @Override
        public ResponseAPDU transmit(CommandAPDU command) {
            int ins = command.getINS();
            if (ins == 0xA4) {
                return response(new byte[0]);
            }
            if (ins == 0x10) {
                byte[] aid = java.util.HexFormat.of().parseHex("F04C4142010101");
                return response(ByteBuffer.allocate(11 + aid.length + 9)
                        .put("LABACCESS".getBytes(StandardCharsets.US_ASCII))
                        .put((byte) protocol).put((byte) aid.length).put(aid).put((byte) 1).putLong(1).array());
            }
            commands.add(ins);
            if (ins == 0x37) {
                return response(new byte[] {1, (byte) (badInfo ? 1 : 2), (byte) 180, (byte) 240,
                        (byte) (image.length >>> 8), (byte) image.length, (byte) (image.length == 0 ? 0 : 1)});
            }
            if (ins == 0x34) {
                int offset = command.getP1() << 8 | command.getP2();
                return response(Arrays.copyOfRange(image, offset, offset + command.getNe()));
            }
            if (ins != 0x20) {
                throw new AssertionError("unexpected instruction " + ins);
            }
            return response(new byte[0]);
        }

        private static ResponseAPDU response(byte[] data) {
            byte[] encoded = Arrays.copyOf(data, data.length + 2);
            encoded[data.length] = (byte) 0x90;
            return new ResponseAPDU(encoded);
        }

        @Override public Card getCard() { return null; }
        @Override public int getChannelNumber() { return 0; }
        @Override public void close() { }
        @Override public int transmit(ByteBuffer command, ByteBuffer response) {
            throw new UnsupportedOperationException();
        }
    }
}

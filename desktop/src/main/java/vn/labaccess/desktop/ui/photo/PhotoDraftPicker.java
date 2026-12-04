package vn.labaccess.desktop.ui.photo;

import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.ui.shared.PhotoRenderer;
import vn.labaccess.desktop.ui.shared.PhotoPreview;
import vn.labaccess.desktop.ui.shared.UiLabels;

public final class PhotoDraftPicker {

    private static final String EMPTY_LABEL = "Chưa chọn ảnh";
    private static final String CHOOSE_CAPTION = "Chọn ảnh…";

    private final Consumer<String> log;
    private final Runnable onChanged;
    private final Executor importer;
    private final Button btnChoose = new Button(CHOOSE_CAPTION);
    private final Label draftError = UiLabels.fieldError();
    private final Label draftName = UiLabels.caption("Chưa chọn tệp");
    private final ImageView draftView = new ImageView();
    private final StackPane preview;
    private final VBox node;

    private byte[] draft;
    private String label = EMPTY_LABEL;
    private String chooseCaption = CHOOSE_CAPTION;
    private long revision;
    private boolean processing;
    private FutureTask<Void> importTask;
    private CompletableFuture<Boolean> completion;
    private LongSupplier sessionEpoch = () -> 0;

    public PhotoDraftPicker(Consumer<String> log, Runnable onChanged) {
        this(log, onChanged, PhotoDraftLoader::execute);
    }

    PhotoDraftPicker(Consumer<String> log, Runnable onChanged, Executor importer) {
        this.log = log;
        this.onChanged = onChanged;
        this.importer = importer;
        btnChoose.setOnAction(event -> choose());
        btnChoose.getStyleClass().add("la-action");
        UiLabels.apduHint(btnChoose, "chọn tệp trên máy, không gửi APDU");
        preview = previewFrame();
        node = new VBox(UiScale.SPACE_2, preview, draftName, btnChoose, draftError);
        node.setAlignment(Pos.TOP_LEFT);
        node.setMaxHeight(Double.MAX_VALUE);
        node.sceneProperty().addListener((observable, before, scene) -> {
            if (scene == null) {
                invalidateImport();
                changed();
            } else {
                observeWindow(scene.getWindow());
                scene.windowProperty().addListener((property, oldWindow, window) -> observeWindow(window));
            }
        });
    }

    private void observeWindow(Window window) {
        if (window != null) {
            window.addEventHandler(WindowEvent.WINDOW_HIDDEN, event -> {
                if (node.getScene() != null && node.getScene().getWindow() == window) {
                    invalidateImport();
                    changed();
                }
            });
        }
    }

    public void setSessionEpoch(LongSupplier epoch) {
        sessionEpoch = epoch;
    }

    public VBox node() {
        return node;
    }

    public void setEnabled(boolean enabled) {
        btnChoose.setDisable(!enabled);
    }

    void setChooseCaption(String caption) {
        chooseCaption = caption;
        refreshChooseCaption();
    }

    private void refreshChooseCaption() {
        btnChoose.setText(processing ? "Đang xử lý ảnh…" : chooseCaption);
    }

    boolean pressChoose() {
        if (btnChoose.isDisabled()) {
            return false;
        }
        btnChoose.fire();
        return true;
    }

    public CompletableFuture<Boolean> loadDraft(Path file) {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("Chọn ảnh phải được yêu cầu từ JavaFX thread");
        }
        invalidateImport();
        long requestedRevision = revision;
        long requestedEpoch = sessionEpoch.getAsLong();
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        completion = result;
        processing = true;
        refreshChooseCaption();
        UiLabels.clearFieldError(draftError);
        changed();
        importTask = new FutureTask<>(() -> {
            try {
                byte[] converted = PhotoDraft.fromFile(file);
                Platform.runLater(() -> finishImport(file, converted, null, requestedRevision, requestedEpoch, result));
            } catch (Exception failure) {
                Platform.runLater(() -> finishImport(file, null, failure, requestedRevision, requestedEpoch, result));
            }
            return null;
        });
        try {
            importer.execute(importTask);
        } catch (RuntimeException failure) {
            finishImport(file, null, failure, requestedRevision, requestedEpoch, result);
        }
        return result;
    }

    private void finishImport(Path file, byte[] converted, Exception failure, long requestedRevision,
            long requestedEpoch, CompletableFuture<Boolean> result) {
        if (requestedRevision != revision || requestedEpoch != sessionEpoch.getAsLong()) {
            if (requestedRevision == revision) {
                invalidateImport();
                changed();
            }
            result.complete(false);
            return;
        }
        processing = false;
        refreshChooseCaption();
        importTask = null;
        completion = null;
        var rendered = failure == null ? PhotoRenderer.render(converted) : null;
        if (rendered == null) {
            UiLabels.setFieldError(draftError, draft == null
                    ? "Không đọc được ảnh. Chọn tệp ảnh khác."
                    : "Không đọc được ảnh mới. Đang giữ ảnh nháp trước đó.");
            log.accept("[FAIL] PHOTO chọn ảnh: "
                    + (failure == null ? "Không giải mã được JPEG" : failure.getMessage()));
            changed();
            result.complete(false);
            return;
        }
        draft = converted;
        draftView.setImage(rendered);
        draftName.setText(String.valueOf(file.getFileName()));
        draftName.setTooltip(new Tooltip(draftName.getText()));
        label = "Bản nháp: " + draftName.getText() + " · JPEG " + converted.length
                + " byte · sha256 " + PhotoImage.fingerprint(converted);
        UiLabels.clearFieldError(draftError);
        changed();
        result.complete(true);
    }

    private void invalidateImport() {
        revision++;
        processing = false;
        refreshChooseCaption();
        if (importTask != null) {
            importTask.cancel(true);
            importTask = null;
        }
        if (completion != null) {
            completion.complete(false);
            completion = null;
        }
    }

    public void clearDraft() {
        invalidateImport();
        UiLabels.clearFieldError(draftError);
        draft = null;
        draftView.setImage(null);
        draftName.setText("Chưa chọn tệp");
        draftName.setTooltip(null);
        label = EMPTY_LABEL;
        changed();
    }

    public boolean isProcessing() {
        return processing;
    }

    public long revision() {
        return revision;
    }

    public boolean hasDraft() {
        return draft != null;
    }

    public byte[] draftBytes() {
        return draft == null ? null : draft.clone();
    }

    String label() {
        return processing ? "Đang xử lý ảnh…" : label;
    }

    public void setLabel(String text) {
        label = text;
    }

    private StackPane previewFrame() {
        Label placeholder = new Label("Chọn ảnh để xem trước");
        placeholder.getStyleClass().add("la-preview-empty");
        StackPane frame = PhotoPreview.frame(draftView, placeholder);
        draftName.setMinWidth(0);
        draftName.maxWidthProperty().bind(frame.widthProperty());
        draftName.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        return frame;
    }

    private void choose() {
        long chooserRevision = revision;
        long chooserEpoch = sessionEpoch.getAsLong();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Chọn ảnh (JPEG màu 180×240, tối đa 12 KiB)");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Ảnh", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"),
                new FileChooser.ExtensionFilter("Tất cả tệp", "*.*"));
        File file = chooser.showOpenDialog(node.getScene() == null ? null : node.getScene().getWindow());
        if (file != null && chooserRevision == revision && chooserEpoch == sessionEpoch.getAsLong()) {
            loadDraft(file.toPath());
        }
    }

    private void changed() {
        onChanged.run();
    }
}

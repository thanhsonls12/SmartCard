package vn.labaccess.desktop.ui.shared;

import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Window;

import vn.labaccess.desktop.ui.foundation.UiBrand;
import vn.labaccess.desktop.ui.foundation.UiScale;
import vn.labaccess.desktop.ui.foundation.UiSection;
import vn.labaccess.desktop.ui.foundation.UiTheme;

public final class UiDialogs {

    private static final String ATTACHED = "labaccess.dialog.attached";

    private UiDialogs() {
    }

    public static boolean confirm(Alert dialog, Node owner, String action) {
        ButtonType confirm = new ButtonType(action, ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Hủy", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getButtonTypes().setAll(cancel, confirm);
        attach(dialog, owner);
        return dialog.showAndWait().filter(confirm::equals).isPresent();
    }

    public static VBox details(String note, String... fields) {
        if (fields.length % 2 != 0) {
            throw new IllegalArgumentException("Mỗi nhãn phải có một giá trị");
        }
        GridPane grid = new GridPane(UiScale.SPACE_4, UiScale.SPACE_3);
        grid.setMinWidth(0);
        grid.getStyleClass().add("la-dialog-details");
        ColumnConstraints captions = new ColumnConstraints();
        captions.setPercentWidth(30);
        captions.setMinWidth(0);
        ColumnConstraints values = new ColumnConstraints();
        values.setPercentWidth(70);
        values.setMinWidth(0);
        values.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(captions, values);
        for (int index = 0; index < fields.length; index += 2) {
            Label caption = text(fields[index], "la-dialog-caption");
            Label value = text(fields[index + 1], "la-dialog-value");
            GridPane.setValignment(caption, VPos.TOP);
            GridPane.setValignment(value, VPos.TOP);
            grid.addRow(index / 2, caption, value);
        }
        VBox content = new VBox(UiScale.SPACE_4, grid);
        if (note != null && !note.isBlank()) {
            content.getChildren().add(text(note, "la-dialog-note"));
        }
        return content;
    }

    public static void attach(Dialog<?> dialog, Node ownerNode) {
        var pane = dialog.getDialogPane();
        if (pane.getProperties().putIfAbsent(ATTACHED, Boolean.TRUE) != null) {
            return;
        }
        Window owner = ownerNode == null || ownerNode.getScene() == null
                ? null : ownerNode.getScene().getWindow();
        if (owner != null && dialog.getOwner() == null) {
            dialog.initOwner(owner);
        }
        if (ownerNode != null && ownerNode.getScene() != null) {
            pane.getStylesheets().addAll(ownerNode.getScene().getStylesheets());
            if (ownerNode.getScene().getRoot().getStyleClass().contains("la-kiosk")) {
                pane.getStyleClass().add("la-kiosk");
            }
        }
        String stylesheet = UiDialogs.class.getResource("/vn/labaccess/desktop/labaccess.css").toExternalForm();
        if (!pane.getStylesheets().contains(stylesheet)) {
            pane.getStylesheets().add(stylesheet);
        }
        pane.getStyleClass().add("la-dialog");
        pane.setGraphic(null);
        VBox header = new VBox(UiScale.SPACE_2, text(dialog.getTitle(), "la-dialog-title"));
        header.getStyleClass().add("la-dialog-header");
        if (dialog.getHeaderText() != null && !dialog.getHeaderText().isBlank()) {
            header.getChildren().add(text(dialog.getHeaderText(), "la-dialog-description"));
        }
        pane.setHeader(header);
        var screens = owner == null ? java.util.List.<Screen>of()
                : Screen.getScreensForRectangle(owner.getX(), owner.getY(), owner.getWidth(), owner.getHeight());
        var screen = (screens.isEmpty() ? Screen.getPrimary() : screens.getFirst()).getVisualBounds();
        double width = Math.max(280, Math.min(560,
                Math.min(owner == null ? 560 : owner.getWidth() - 32, screen.getWidth() - 48)));
        double height = Math.max(80, Math.min(320,
                Math.min(owner == null ? 320 : owner.getHeight() - 200, screen.getHeight() - 240)));
        pane.setMinWidth(0);
        pane.setPrefWidth(width);
        dialog.setResizable(true);
        if (pane.getScene() != null) {
            UiTheme.followFocus(pane.getScene());
        } else {
            pane.sceneProperty().addListener((observable, was, now) -> {
                if (now != null) {
                    UiTheme.followFocus(now);
                }
            });
        }
        for (ButtonType type : pane.getButtonTypes()) {
            Button button = (Button) pane.lookupButton(type);
            button.getStyleClass().add("la-action");
            ButtonBar.setButtonUniformSize(button, false);
            button.setWrapText(true);
            if (type.getButtonData().isDefaultButton()) {
                button.getStyleClass().add("la-primary");
            }
            if (type == ButtonType.CANCEL) {
                button.setText("Hủy");
            } else if (type == ButtonType.OK) {
                button.setText("Đồng ý");
            }
        }
        if (pane.getContent() == null && pane.getContentText() != null) {
            pane.setContent(text(pane.getContentText(), "la-dialog-message"));
        }
        Node content = pane.getContent();
        if (content != null) {
            var scroll = UiSection.scroll(content);
            scroll.getStyleClass().add("la-dialog-scroll");
            scroll.setPrefViewportWidth(width - 48);
            scroll.setMaxHeight(height);
            pane.setContent(scroll);
            var showing = dialog.getOnShowing();
            dialog.setOnShowing(event -> {
                if (showing != null) {
                    showing.handle(event);
                }
                pane.applyCss();
                scroll.setPrefViewportHeight(Math.min(height,
                        Math.ceil(content.prefHeight(width - 48)) + UiScale.SPACE_1));
            });
        }
        var shown = dialog.getOnShown();
        dialog.setOnShown(event -> {
            UiBrand.applyWindowIcon(pane.getScene().getWindow());
            if (pane.lookup(".button-bar") instanceof ButtonBar bar) {
                bar.setButtonOrder(ButtonBar.BUTTON_ORDER_LINUX);
            }
            if (shown != null) {
                shown.handle(event);
            } else {
                TextInputControl input = firstInput(content);
                if (input != null) {
                    input.requestFocus();
                }
            }
        });
    }

    private static TextInputControl firstInput(Node node) {
        if (node instanceof TextInputControl input && input.isEditable() && !input.isDisabled()) {
            return input;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                TextInputControl input = firstInput(child);
                if (input != null) {
                    return input;
                }
            }
        }
        return null;
    }

    private static Label text(String value, String style) {
        Label label = new Label(value);
        label.setWrapText(true);
        label.setMinWidth(0);
        label.setMaxWidth(Double.MAX_VALUE);
        label.getStyleClass().add(style);
        return label;
    }
}

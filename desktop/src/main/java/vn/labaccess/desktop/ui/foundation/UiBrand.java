package vn.labaccess.desktop.ui.foundation;

import java.util.List;
import java.util.Objects;

import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;
import javafx.stage.Window;

public final class UiBrand {

    private static final String RESOURCE = "/vn/labaccess/desktop/brand/";
    private static final double VIEWBOX = 96;
    private static final String CARDLINE = "M76 38V26c0-8.8-7.2-16-16-16H34c-8.8 0-16 7.2-16 16"
            + "v44c0 8.8 7.2 16 16 16h26c8.8 0 16-7.2 16-16V58 M36 31v36h22";
    private static final List<Image> WINDOW_ICONS = List.of(16, 24, 32, 48, 64, 128, 256, 512).stream()
            .map(size -> new Image(Objects.requireNonNull(UiBrand.class.getResource(
                    RESOURCE + "icon-" + size + ".png"), "Không tìm thấy icon LabAccess").toExternalForm()))
            .toList();

    private UiBrand() {
    }

    public static Pane mark(double size) {
        SVGPath outline = new SVGPath();
        outline.setContent(CARDLINE);
        outline.setFill(null);
        outline.setStroke(Color.web("#0b7a6b"));
        outline.setStrokeWidth(8);
        outline.setStrokeLineCap(StrokeLineCap.ROUND);
        outline.setStrokeLineJoin(StrokeLineJoin.ROUND);
        outline.getTransforms().add(new Scale(size / VIEWBOX, size / VIEWBOX));
        outline.getStyleClass().add("la-brand-outline");
        Pane mark = new Pane(outline);
        mark.setMinSize(size, size);
        mark.setPrefSize(size, size);
        mark.setMaxSize(size, size);
        mark.setMouseTransparent(true);
        mark.getStyleClass().add("la-brand-mark");
        return mark;
    }

    public static Label label(String text) {
        Label label = new Label(text, mark(UiScale.SPACE_6));
        label.getStyleClass().addAll("la-brand", "la-brand-name");
        return label;
    }

    public static void followWindow(Scene scene) {
        applyWindowIcon(scene.getWindow());
        scene.windowProperty().addListener((observable, was, now) -> applyWindowIcon(now));
    }

    public static void applyWindowIcon(Window window) {
        if (window instanceof Stage stage && !stage.getIcons().equals(WINDOW_ICONS)) {
            stage.getIcons().setAll(WINDOW_ICONS);
        }
    }
}

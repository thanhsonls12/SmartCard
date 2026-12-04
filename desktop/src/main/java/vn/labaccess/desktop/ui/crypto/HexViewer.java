package vn.labaccess.desktop.ui.crypto;

import java.util.Arrays;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import vn.labaccess.desktop.card.EncryptedRecord;
import vn.labaccess.desktop.card.PhotoImage;
import vn.labaccess.desktop.ui.foundation.UiScale;

public final class HexViewer {

    private static final int WIDE_BYTES = 16;
    private static final int NARROW_BYTES = 8;
    private static final double CELL_WIDTH = 8.5;
    private static final double FIXED_CHARS = 10;

    private record Row(int offset, byte[] bytes, boolean record, boolean chunked, int total, int tagOffset,
            int changedOffset, int perLine) { }

    private final ListView<Row> rows = new ListView<>();
    private final ScrollPane node = new ScrollPane();
    private final VBox content;
    private byte[] source;
    private boolean record;
    private int changedOffset = -1;
    private int perLine = WIDE_BYTES;

    public HexViewer() {
        rows.getStyleClass().add("la-hex-viewer");
        rows.setPrefHeight(240);
        rows.setMinHeight(120);
        rows.setMinWidth(0);
        rows.setFixedCellSize(UiScale.FONT_BODY + UiScale.SPACE_2);
        rows.setAccessibleText("HEX: offset, byte theo dòng và cột ASCII");
        rows.setPlaceholder(new Label("Chưa có dữ liệu byte"));
        rows.setCellFactory(ignored -> new ListCell<>() {
            @Override
            protected void updateItem(Row row, boolean empty) {
                super.updateItem(row, empty);
                setText(null);
                setGraphic(empty || row == null ? null : line(row));
            }
        });
        content = new VBox(UiScale.SPACE_1, columns(perLine), rows);
        content.setFillWidth(true);
        applyWidth();
        node.setContent(content);
        node.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        node.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        node.setFitToWidth(true);
        node.setFitToHeight(true);
        node.setPrefHeight(276);
        node.setMinHeight(150);
        node.setMinWidth(0);
        node.getStyleClass().addAll("la-hex-panel", "la-scroll");
        node.widthProperty().addListener((observable, was, now) -> adapt(now.doubleValue()));
    }

    public Region node() { return node; }

    public void clear() {
        discardSource();
        zeroRows();
        rows.getItems().clear();
        rows.scrollTo(0);
    }

    public void show(byte[] bytes, boolean record, int changedOffset) {
        discardSource();
        this.source = bytes.clone();
        this.record = record;
        this.changedOffset = changedOffset;
        render();
    }

    private void adapt(double available) {
        int target = available >= lineWidth(WIDE_BYTES) + UiScale.SPACE_5 ? WIDE_BYTES : NARROW_BYTES;
        if (target != perLine) {
            perLine = target;
            content.getChildren().set(0, columns(perLine));
            applyWidth();
            if (source != null) {
                render();
            }
        }
    }

    private void render() {
        zeroRows();
        rows.getItems().clear();
        if (source == null) {
            return;
        }
        int tagOffset = record ? source.length - EncryptedRecord.TAG_LENGTH : source.length;
        for (int offset = 0; offset < source.length; offset += perLine) {
            rows.getItems().add(new Row(offset,
                    Arrays.copyOfRange(source, offset, Math.min(source.length, offset + perLine)),
                    record, record && source.length > 20 && source[0] == 2 && source[1] == 2,
                    source.length, tagOffset, changedOffset, perLine));
        }
        rows.scrollTo(0);
    }

    private void applyWidth() {
        content.setMinWidth(lineWidth(perLine) + UiScale.SPACE_5);
    }

    private void zeroRows() {
        rows.getItems().forEach(row -> Arrays.fill(row.bytes(), (byte) 0));
    }

    private void discardSource() {
        if (source != null) {
            Arrays.fill(source, (byte) 0);
            source = null;
        }
    }

    private static double lineWidth(int perLine) {
        return (4.0 * perLine + FIXED_CHARS) * CELL_WIDTH;
    }

    private static TextFlow columns(int perLine) {
        TextFlow header = new TextFlow();
        header.getStyleClass().add("la-hex-columns");
        StringBuilder indices = new StringBuilder("OFFSET  ");
        for (int column = 0; column < perLine; column++) {
            indices.append(String.format("%02X ", column));
        }
        header.getChildren().addAll(
                text(indices.append("  │").toString(), "la-hex-columns"),
                text(String.format("%-" + perLine + "s│", "ASCII"), "la-hex-columns"));
        return header;
    }

    private static TextFlow line(Row row) {
        TextFlow line = new TextFlow();
        line.getStyleClass().add("la-hex-line");
        line.getChildren().add(text(String.format("%04X  ", row.offset()), "la-hex-offset"));
        StringBuilder ascii = new StringBuilder("  │");
        for (int column = 0; column < row.perLine(); column++) {
            if (column >= row.bytes().length) {
                line.getChildren().add(text("   ", "la-hex-offset"));
                ascii.append(' ');
                continue;
            }
            int index = row.offset() + column;
            int value = row.bytes()[column] & 255;
            String style = byteStyle(row, index);
            Text cell = text(String.format("%02X ", value), style);
            if (index == row.changedOffset()) {
                cell.getStyleClass().add("la-hex-changed");
                cell.setText(String.format("[%02X]", value));
            }
            line.getChildren().add(cell);
            ascii.append(value >= 32 && value <= 126 ? (char) value : '.');
        }
        line.getChildren().add(text(ascii.append('│').toString(), "la-hex-offset"));
        double width = lineWidth(row.perLine());
        line.setMinWidth(width);
        line.setPrefWidth(width);
        return line;
    }

    private static String byteStyle(Row row, int index) {
        if (!row.record()) { return "la-hex-plain"; }
        if (row.chunked()) {
            if (index < PhotoImage.RECORD_HEADER_LENGTH) { return "la-hex-header"; }
            int relative = index - PhotoImage.RECORD_HEADER_LENGTH;
            int block = relative / (PhotoImage.BLOCK_LENGTH + PhotoImage.BLOCK_OVERHEAD);
            int start = PhotoImage.RECORD_HEADER_LENGTH + block * (PhotoImage.BLOCK_LENGTH
                    + PhotoImage.BLOCK_OVERHEAD);
            int end = Math.min(start + PhotoImage.BLOCK_LENGTH + PhotoImage.BLOCK_OVERHEAD, row.total());
            if (index < start + 12) { return "la-hex-nonce"; }
            return index < end - EncryptedRecord.TAG_LENGTH ? "la-hex-ciphertext" : "la-hex-tag";
        }
        return index < EncryptedRecord.NONCE_OFFSET ? "la-hex-header"
                : index < EncryptedRecord.HEADER_LENGTH ? "la-hex-nonce"
                : index < row.tagOffset() ? "la-hex-ciphertext" : "la-hex-tag";
    }

    private static Text text(String value, String style) {
        Text text = new Text(value);
        text.getStyleClass().add(style);
        return text;
    }
}

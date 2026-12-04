package vn.labaccess.desktop.card;

public record PhotoData(byte[] bytes, byte format) {
    public PhotoData {
        if (bytes == null || format != PhotoImage.FORMAT_JPEG
                || bytes.length < 4 || bytes.length > PhotoImage.LENGTH) {
            throw new IllegalArgumentException("Dữ liệu/định dạng ảnh không hợp lệ");
        }
        bytes = bytes.clone();
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }
}

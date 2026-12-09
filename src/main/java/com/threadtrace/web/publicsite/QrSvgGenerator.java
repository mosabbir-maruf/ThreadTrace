package com.threadtrace.web.publicsite;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;

final class QrSvgGenerator {
    private QrSvgGenerator() {}

    static String generate(String value) {
        try {
            var matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 29, 29);
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    if (matrix.get(x, y)) path.append("M").append(x).append(" ").append(y).append("h1v1h-1z");
                }
            }
            return """
                    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 %d %d" role="img" aria-label="QR code">
                    <rect width="100%%" height="100%%" fill="#f7f5f1"/>
                    <path d="%s" fill="#1c1a16"/>
                    </svg>
                    """.formatted(matrix.getWidth(), matrix.getHeight(), path);
        } catch (com.google.zxing.WriterException exception) {
            throw new IllegalStateException("Unable to generate QR code", exception);
        }
    }
}

package com.threadtrace.web.publicsite;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;

final class QrSvgGenerator {
    private static final QRCodeWriter WRITER = new QRCodeWriter();
    private static final Cache<String, String> SVG_CACHE = Caffeine.newBuilder().maximumSize(512).build();

    private QrSvgGenerator() {}

    static String generate(String value) {
        return SVG_CACHE.get(value, QrSvgGenerator::renderSvg);
    }

    private static String renderSvg(String value) {
        try {
            var matrix = WRITER.encode(value, BarcodeFormat.QR_CODE, 29, 29);
            StringBuilder path = new StringBuilder(matrix.getWidth() * matrix.getHeight() * 6);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    if (matrix.get(x, y)) path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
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

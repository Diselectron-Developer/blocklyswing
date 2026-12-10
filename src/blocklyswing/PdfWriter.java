/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Color;
import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;

/**
 * Minimal single-page PDF writer (no libraries): vector paths, Helvetica text
 * and embedded RGB images. Coordinates are top-left based like Java2D; the
 * writer flips them for PDF. Units are points (1/72 inch).
 */
public final class PdfWriter {

    public static final double A4_W = 595.28, A4_H = 841.89;

    private final double pageW, pageH;
    private final StringBuilder content = new StringBuilder();
    private final List<BufferedImage> images = new ArrayList<>();
    private static final Charset WIN1252 = Charset.forName("windows-1252");
    /** Transparency levels used on the page → ExtGState names. */
    private final java.util.LinkedHashMap<String, String> alphas = new java.util.LinkedHashMap<>();
    private String curAlpha = "1.00";

    /** Helvetica / Helvetica-Bold advance widths (1/1000 em) for WinAnsi codes 0–255. */
    private static final short[] HELV = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
            1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
            333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
            556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584, 350,
            556, 350, 222, 556, 333, 1000, 556, 556, 333, 1000, 667, 333, 1000, 350, 611, 350,
            350, 222, 222, 333, 333, 350, 556, 1000, 333, 1000, 500, 333, 944, 350, 500, 667,
            278, 333, 556, 556, 556, 556, 260, 556, 333, 737, 370, 556, 584, 333, 737, 333,
            400, 584, 333, 333, 333, 556, 537, 278, 333, 333, 365, 556, 834, 834, 834, 611,
            667, 667, 667, 667, 667, 667, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278,
            722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
            556, 556, 556, 556, 556, 556, 889, 500, 556, 556, 556, 556, 278, 278, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 584, 611, 556, 556, 556, 556, 500, 556, 500};
    private static final short[] HELV_BOLD = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
            975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
            333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
            611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584, 350,
            556, 350, 278, 556, 500, 1000, 556, 556, 333, 1000, 667, 333, 1000, 350, 611, 350,
            350, 278, 278, 500, 500, 350, 556, 1000, 333, 1000, 556, 333, 944, 350, 500, 667,
            278, 333, 556, 556, 556, 556, 280, 556, 333, 737, 370, 556, 584, 333, 737, 333,
            400, 584, 333, 333, 333, 611, 556, 278, 333, 333, 365, 556, 834, 834, 834, 611,
            722, 722, 722, 722, 722, 722, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278,
            722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
            556, 556, 556, 556, 556, 556, 889, 556, 556, 556, 556, 556, 278, 278, 278, 278,
            611, 611, 611, 611, 611, 611, 611, 584, 611, 611, 611, 611, 611, 556, 611, 556};

    public PdfWriter(double pageW, double pageH) {
        this.pageW = pageW;
        this.pageH = pageH;
    }

    public double width() {
        return pageW;
    }

    public double height() {
        return pageH;
    }

    private static String n(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private double flipH() {
        return pageH;
    }

    public void fillRect(double x, double y, double w, double h, Color c) {
        alpha(1);
        color(c, true);
        content.append(n(x)).append(' ').append(n(flipH() - y - h)).append(' ').append(n(w)).append(' ')
                .append(n(h)).append(" re f\n");
    }

    private void color(Color c, boolean fill) {
        content.append(n(c.getRed() / 255.0)).append(' ').append(n(c.getGreen() / 255.0)).append(' ')
                .append(n(c.getBlue() / 255.0)).append(fill ? " rg\n" : " RG\n");
    }

    /** Fill and/or stroke any Java2D shape (curves become Béziers). */
    public void shape(Shape s, Color fill, Color stroke, double lineWidth, float[] dash) {
        alpha(1);
        if (fill != null) {
            color(fill, true);
        }
        if (stroke != null) {
            color(stroke, false);
            content.append(n(lineWidth)).append(" w 1 J 1 j\n");
            if (dash != null) {
                content.append('[').append(n(dash[0])).append(' ').append(n(dash[1])).append("] 0 d\n");
            } else {
                content.append("[] 0 d\n");
            }
        }
        path(s);
        content.append(fill != null && stroke != null ? "B\n" : fill != null ? "f\n" : "S\n");
    }

    private void path(Shape s) {
        PathIterator it = s.getPathIterator(null);
        double[] c = new double[6];
        double lx = 0, ly = 0;
        while (!it.isDone()) {
            int t = it.currentSegment(c);
            switch (t) {
                case PathIterator.SEG_MOVETO:
                    content.append(n(c[0])).append(' ').append(n(flipH() - c[1])).append(" m\n");
                    lx = c[0];
                    ly = c[1];
                    break;
                case PathIterator.SEG_LINETO:
                    content.append(n(c[0])).append(' ').append(n(flipH() - c[1])).append(" l\n");
                    lx = c[0];
                    ly = c[1];
                    break;
                case PathIterator.SEG_QUADTO: { // quadratic → cubic
                    double c1x = lx + 2.0 / 3 * (c[0] - lx), c1y = ly + 2.0 / 3 * (c[1] - ly);
                    double c2x = c[2] + 2.0 / 3 * (c[0] - c[2]), c2y = c[3] + 2.0 / 3 * (c[1] - c[3]);
                    content.append(n(c1x)).append(' ').append(n(flipH() - c1y)).append(' ')
                            .append(n(c2x)).append(' ').append(n(flipH() - c2y)).append(' ')
                            .append(n(c[2])).append(' ').append(n(flipH() - c[3])).append(" c\n");
                    lx = c[2];
                    ly = c[3];
                    break;
                }
                case PathIterator.SEG_CUBICTO:
                    content.append(n(c[0])).append(' ').append(n(flipH() - c[1])).append(' ')
                            .append(n(c[2])).append(' ').append(n(flipH() - c[3])).append(' ')
                            .append(n(c[4])).append(' ').append(n(flipH() - c[5])).append(" c\n");
                    lx = c[4];
                    ly = c[5];
                    break;
                default:
                    content.append("h\n");
            }
            it.next();
        }
    }

    /** Helvetica text with its baseline at y. */
    public void text(String s, double x, double y, double size, boolean bold, Color c) {
        if (!encodable(s)) { // not in Helvetica (Sinhala, Tamil, symbols): draw outlines
            java.awt.Font f = Theme.fontFor(new java.awt.Font(java.awt.Font.SANS_SERIF,
                    bold ? java.awt.Font.BOLD : java.awt.Font.PLAIN, 12), s).deriveFont((float) size);
            Shape o = f.createGlyphVector(new java.awt.font.FontRenderContext(null, true, true), s)
                    .getOutline((float) x, (float) y);
            shape(o, c, null, 0, null);
            return;
        }
        alpha(1);
        color(c, true);
        content.append("BT /").append(bold ? "F2 " : "F1 ").append(n(size)).append(" Tf ")
                .append(n(x)).append(' ').append(n(flipH() - y)).append(" Td (").append(escape(s)).append(") Tj ET\n");
    }

    /** Width of text in Helvetica-like metrics (close enough for centring). */
    public static double textWidth(String s, double size, boolean bold) {
        if (encodable(s)) {
            return helveticaWidth(s, size, bold);
        }
        java.awt.Font f = Theme.fontFor(new java.awt.Font("SansSerif", bold ? java.awt.Font.BOLD : java.awt.Font.PLAIN, 100), s);
        double w = f.getStringBounds(s, new java.awt.font.FontRenderContext(null, true, true)).getWidth();
        return w * size / 100.0;
    }

    private static String escape(String s) {
        // Helvetica uses WinAnsi: map the text through windows-1252, octal-escape the rest
        byte[] b = s.replace('−', '-').getBytes(WIN1252);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            int v = x & 0xff;
            if (v == '(' || v == ')' || v == '\\') {
                sb.append('\\').append((char) v);
            } else if (v < 32 || v > 126) {
                sb.append('\\').append(String.format("%03o", v));
            } else {
                sb.append((char) v);
            }
        }
        return sb.toString();
    }

    // ── Lower-level drawing (used by PdfGraphics2D) ─────────────────────────
    /** Set fill + stroke transparency (1 = opaque). */
    void alpha(double a) {
        String key = n(Math.max(0, Math.min(1, a)));
        if (key.equals(curAlpha)) {
            return;
        }
        String gs = alphas.get(key);
        if (gs == null) {
            gs = "GS" + (alphas.size() + 1);
            alphas.put(key, gs);
        }
        content.append('/').append(gs).append(" gs\n");
        curAlpha = key;
    }

    /** Fill a shape given in page coordinates (top-left origin). */
    void fillPath(Shape s, Color c, double a, boolean evenOdd) {
        alpha(a);
        color(c, true);
        path(s);
        content.append(evenOdd ? "f*\n" : "f\n");
    }

    /** Stroke a shape given in page coordinates. */
    void strokePath(Shape s, Color c, double a, double width, int cap, int join, double miter, float[] dash, double phase) {
        alpha(a);
        color(c, false);
        content.append(n(Math.max(0.01, width))).append(" w ").append(cap).append(" J ").append(join).append(" j ")
                .append(n(Math.max(1, miter))).append(" M [");
        if (dash != null) {
            for (float d : dash) {
                content.append(n(d)).append(' ');
            }
        }
        content.append("] ").append(n(phase)).append(" d\n");
        path(s);
        content.append("S\n");
    }

    /** Text whose baseline starts at (x, y), squeezed/stretched horizontally by hScale (100 = normal). */
    void textRun(String s, double x, double y, double size, boolean bold, Color c, double a, double hScale) {
        alpha(a);
        color(c, true);
        content.append("BT /").append(bold ? "F2 " : "F1 ").append(n(size)).append(" Tf ")
                .append(n(hScale)).append(" Tz ")
                .append(n(x)).append(' ').append(n(flipH() - y)).append(" Td (").append(escape(s)).append(") Tj ET\n");
    }

    /** True when every character exists in Helvetica's WinAnsi encoding. */
    static boolean encodable(String s) {
        return WIN1252.newEncoder().canEncode(s.replace('\u2212', '-'));
    }

    /** Exact Helvetica advance width of s at the given size. */
    static double helveticaWidth(String s, double size, boolean bold) {
        short[] t = bold ? HELV_BOLD : HELV;
        double w = 0;
        for (byte b : s.replace('\u2212', '-').getBytes(WIN1252)) {
            w += t[b & 0xff];
        }
        return w * size / 1000.0;
    }

    /** Draw an image into the rectangle (x, y, w, h). */
    public void image(BufferedImage img, double x, double y, double w, double h) {
        alpha(1);
        images.add(img);
        content.append("q ").append(n(w)).append(" 0 0 ").append(n(h)).append(' ').append(n(x)).append(' ')
                .append(n(flipH() - y - h)).append(" cm /Im").append(images.size()).append(" Do Q\n");
    }

    // ── Output ───────────────────────────────────────────────────────────────
    public byte[] toBytes() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        int imgBase = 7;
        int total = 6 + images.size();

        write(out, "%PDF-1.4\n%âãÏÓ\n");
        // 1 catalog
        offsets.add(out.size());
        write(out, "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n");
        // 2 pages
        offsets.add(out.size());
        write(out, "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n");
        // 3 page
        StringBuilder xo = new StringBuilder();
        for (int i = 0; i < images.size(); i++) {
            xo.append("/Im").append(i + 1).append(' ').append(imgBase + i).append(" 0 R ");
        }
        offsets.add(out.size());
        write(out, "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 " + n(pageW) + " " + n(pageH) + "] "
                + "/Resources << /Font << /F1 5 0 R /F2 6 0 R >> /XObject << " + xo + ">> " + extGStates()
                + ">> /Contents 4 0 R >> endobj\n");
        // 4 content (deflated)
        byte[] raw = content.toString().getBytes(StandardCharsets.ISO_8859_1);
        byte[] z = deflate(raw);
        offsets.add(out.size());
        write(out, "4 0 obj << /Length " + z.length + " /Filter /FlateDecode >> stream\n");
        out.write(z);
        write(out, "\nendstream endobj\n");
        // 5, 6 fonts
        offsets.add(out.size());
        write(out, "5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >> endobj\n");
        offsets.add(out.size());
        write(out, "6 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >> endobj\n");
        // images
        for (int i = 0; i < images.size(); i++) {
            BufferedImage img = images.get(i);
            int w = img.getWidth(), h = img.getHeight();
            byte[] rgb = new byte[w * h * 3];
            int k = 0;
            for (int yy = 0; yy < h; yy++) {
                for (int xx = 0; xx < w; xx++) {
                    int p = img.getRGB(xx, yy);
                    int a = (p >>> 24);
                    int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
                    if (a < 255) { // composite on white
                        r = (r * a + 255 * (255 - a)) / 255;
                        g = (g * a + 255 * (255 - a)) / 255;
                        b = (b * a + 255 * (255 - a)) / 255;
                    }
                    rgb[k++] = (byte) r;
                    rgb[k++] = (byte) g;
                    rgb[k++] = (byte) b;
                }
            }
            byte[] zi = deflate(rgb);
            offsets.add(out.size());
            write(out, (imgBase + i) + " 0 obj << /Type /XObject /Subtype /Image /Width " + w + " /Height " + h
                    + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode /Length " + zi.length + " >> stream\n");
            out.write(zi);
            write(out, "\nendstream endobj\n");
        }
        int xref = out.size();
        StringBuilder x = new StringBuilder("xref\n0 " + (total + 1) + "\n0000000000 65535 f \n");
        for (int off : offsets) {
            x.append(String.format("%010d 00000 n \n", off));
        }
        x.append("trailer << /Size ").append(total + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        write(out, x.toString());
        return out.toByteArray();
    }

    private String extGStates() {
        if (alphas.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("/ExtGState << ");
        for (java.util.Map.Entry<String, String> e : alphas.entrySet()) {
            sb.append('/').append(e.getValue()).append(" << /Type /ExtGState /ca ").append(e.getKey())
                    .append(" /CA ").append(e.getKey()).append(" >> ");
        }
        return sb.append(">> ").toString();
    }

    private static void write(ByteArrayOutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static byte[] deflate(byte[] in) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(in);
        d.finish();
        ByteArrayOutputStream bo = new ByteArrayOutputStream(in.length / 2 + 64);
        byte[] buf = new byte[65536];
        while (!d.finished()) {
            int c = d.deflate(buf);
            bo.write(buf, 0, c);
        }
        d.end();
        return bo.toByteArray();
    }
}

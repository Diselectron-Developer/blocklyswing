/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;
import static blocklyswing.TestSupport.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class ExportTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(ExportTest.class);
    }


    private static String head(byte[] b) {
        return new String(b, 0, 8, StandardCharsets.ISO_8859_1);
    }

    @Test
    public void flowchartBuildsShapes() throws Exception {
        Workspace ws = load("examples/05 Timing and sound/button_modes.bsw");
        assertFalse(Flowchart.shapes(Flowchart.build(ws)).isEmpty());
    }

    @Test
    public void flowchartPdfSvgPng() throws Exception {
        Workspace ws = load("examples/05 Timing and sound/button_modes.bsw");
        byte[] a4 = Flowchart.toPdf(ws, Flowchart.Palette.LIGHT, true);
        assertTrue(head(a4).startsWith("%PDF-"));
        String tail = new String(a4, a4.length - 8, 8, StandardCharsets.ISO_8859_1);
        assertTrue(tail.contains("%%EOF"));
        String svg = Flowchart.toSvg(ws, Flowchart.Palette.DARK);
        assertTrue(svg.startsWith("<svg") || svg.startsWith("<?xml"));
        assertTrue(svg.trim().endsWith("</svg>"));
        BufferedImage img = Flowchart.toImage(ws, Flowchart.Palette.DARK, 1.0);
        assertTrue(img.getWidth() > 100 && img.getHeight() > 100);
    }

    @Test
    public void blockPictureHasTransparentBackground() throws Exception {
        BlockCanvas c = new BlockCanvas();
        c.setSize(1000, 700);
        c.setDefinitions(defs());
        Workspace ws = load("examples/05 Timing and sound/button_modes.bsw");
        c.loadWorkspace(ws.roots);
        BufferedImage img = c.renderImage(2.0, null, false);
        assertTrue(img.getWidth() > 200);
        assertEquals("corner transparent", 0, img.getRGB(0, 0) >>> 24);
        BufferedImage white = c.renderImage(1.0, Color.WHITE, false);
        assertEquals(0xFFFFFFFF, white.getRGB(0, 0));
    }

    @Test
    public void blockPdfIsVector() throws Exception {
        BlockCanvas c = new BlockCanvas();
        c.setSize(1000, 700);
        c.setDefinitions(defs());
        c.loadWorkspace(load("examples/05 Timing and sound/button_modes.bsw").roots);
        for (boolean a4 : new boolean[]{true, false}) {
            byte[] pdf = c.renderPdf(a4 ? null : new Color(0x1e1e2e), a4, false);
            String s = new String(pdf, StandardCharsets.ISO_8859_1);
            assertTrue(s.startsWith("%PDF-"));
            assertFalse("no embedded pictures", s.contains("/Subtype /Image"));
            assertTrue("shadows use transparency", s.contains("/ExtGState"));
        }
    }

    @Test
    public void sinhalaAndTamilTextExport() throws Exception {
        assertFalse(PdfWriter.encodable("\u0d86\u0dba\u0dd4"));
        assertTrue(PdfWriter.encodable("caf\u00e9 \u2026"));
        BlockCanvas c = new BlockCanvas();
        c.setSize(800, 600);
        c.setDefinitions(defs());
        Block loop = nb("loop");
        Block sp = nb("serial_println");
        sp.paramValues.put("value", "\"\u0d86\u0dba\u0dd4\u0db6\u0ddd\u0dc0\u0db1\u0dca \u0bb5\u0ba3\u0b95\u0bcd\u0b95\u0bae\u0bcd\"");
        sp.comment = "\u0dc3\u0da7\u0dc4\u0db1";
        sp.commentOpen = true;
        loop.putStmt("children", sp);
        c.loadWorkspace(java.util.Collections.singletonList(loop));
        assertTrue(new String(c.renderPdf(null, false, false), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
        Workspace ws = new Workspace();
        ws.roots.add(loop);
        assertTrue(new String(Flowchart.toPdf(ws, Flowchart.Palette.LIGHT, true), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }

    @Test
    public void helveticaWidthsAreExact() {
        // AFM: H = 722, space = 278 (regular)
        assertEquals(7.22, PdfWriter.helveticaWidth("H", 10, false), 1e-9);
        assertEquals(2.78, PdfWriter.helveticaWidth(" ", 10, false), 1e-9);
        assertEquals(7.22, PdfWriter.helveticaWidth("A", 10, true), 1e-9);
    }

    @Test
    public void pdfWriterProducesValidStructure() throws Exception {
        PdfWriter w = new PdfWriter(PdfWriter.A4_W, PdfWriter.A4_H);
        w.text("Hello é", 50, 50, 12, true, Color.BLACK);
        w.fillRect(10, 10, 100, 20, Color.RED);
        String s = new String(w.toBytes(), StandardCharsets.ISO_8859_1);
        assertTrue(s.startsWith("%PDF-"));
        assertTrue(s.contains("/Helvetica-Bold"));
        assertTrue(s.contains("xref"));
    }
}

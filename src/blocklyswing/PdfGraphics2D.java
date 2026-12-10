/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Image;
import java.awt.Paint;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.BufferedImageOp;
import java.awt.image.ImageObserver;
import java.awt.image.RenderedImage;
import java.awt.image.renderable.RenderableImage;
import java.text.AttributedCharacterIterator;
import java.util.Map;

/**
 * A Graphics2D that writes vector PDF through {@link PdfWriter}, so the normal
 * Swing painting code (block renderer, notes) produces a sharp, zoomable PDF.
 *
 * Text is written as real Helvetica text (selectable, searchable), squeezed or
 * stretched so it takes exactly the width the screen font would. Characters
 * Helvetica doesn't have (symbols, Sinhala, Tamil…) are drawn as vector
 * outlines from the screen font instead.
 */
final class PdfGraphics2D extends Graphics2D {

    private final PdfWriter pdf;
    /** Off-screen graphics used only for font metrics and hint bookkeeping. */
    private final Graphics2D scratch;
    private AffineTransform tx;
    private Area clip; // in page space; null = none
    private Paint paint = Color.BLACK;
    private Color background = Color.WHITE;
    private Stroke stroke = new BasicStroke(1f);
    private Composite composite = AlphaComposite.SrcOver;
    private Font font;

    PdfGraphics2D(PdfWriter pdf) {
        this(pdf, makeScratch(), new AffineTransform(), null);
    }

    private PdfGraphics2D(PdfWriter pdf, Graphics2D scratch, AffineTransform tx, Area clip) {
        this.pdf = pdf;
        this.scratch = scratch;
        this.tx = new AffineTransform(tx);
        this.clip = clip == null ? null : new Area(clip);
        this.font = scratch.getFont();
    }

    private static Graphics2D makeScratch() {
        Graphics2D g = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB).createGraphics();
        BlockRenderer.setup(g);
        return g;
    }

    // ── Colour / transparency ────────────────────────────────────────────────
    private Color color() {
        if (paint instanceof Color) {
            return (Color) paint;
        }
        if (paint instanceof GradientPaint) {
            return ((GradientPaint) paint).getColor1();
        }
        return Color.BLACK;
    }

    private double alpha() {
        double a = color().getAlpha() / 255.0;
        if (composite instanceof AlphaComposite) {
            a *= ((AlphaComposite) composite).getAlpha();
        }
        return a;
    }

    private static Color opaque(Color c) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue());
    }

    // ── Core: fill / draw ────────────────────────────────────────────────────
    @Override
    public void fill(Shape s) {
        if (alpha() <= 0.003) {
            return;
        }
        Shape d = tx.createTransformedShape(s);
        if (clip != null) {
            Area a = new Area(d);
            a.intersect(clip);
            if (a.isEmpty()) {
                return;
            }
            d = a;
        }
        boolean evenOdd = d.getPathIterator(null).getWindingRule() == PathIterator.WIND_EVEN_ODD;
        pdf.fillPath(d, opaque(color()), alpha(), evenOdd);
    }

    @Override
    public void draw(Shape s) {
        if (alpha() <= 0.003) {
            return;
        }
        if (clip == null && stroke instanceof BasicStroke && isUniform()) {
            BasicStroke bs = (BasicStroke) stroke;
            double k = scaleFactor();
            float[] dash = null;
            if (bs.getDashArray() != null) {
                dash = bs.getDashArray().clone();
                for (int i = 0; i < dash.length; i++) {
                    dash[i] *= k;
                }
            }
            int cap = bs.getEndCap() == BasicStroke.CAP_BUTT ? 0 : bs.getEndCap() == BasicStroke.CAP_ROUND ? 1 : 2;
            int join = bs.getLineJoin() == BasicStroke.JOIN_MITER ? 0 : bs.getLineJoin() == BasicStroke.JOIN_ROUND ? 1 : 2;
            pdf.strokePath(tx.createTransformedShape(s), opaque(color()), alpha(), bs.getLineWidth() * k,
                    cap, join, bs.getMiterLimit(), dash, bs.getDashPhase() * k);
        } else {
            fill(stroke.createStrokedShape(s));
        }
    }

    private boolean isUniform() {
        return Math.abs(tx.getShearX()) < 1e-9 && Math.abs(tx.getShearY()) < 1e-9
                && Math.abs(Math.abs(tx.getScaleX()) - Math.abs(tx.getScaleY())) < 1e-9;
    }

    private double scaleFactor() {
        return Math.sqrt(Math.abs(tx.getDeterminant()));
    }

    // ── Text ─────────────────────────────────────────────────────────────────
    @Override
    public void drawString(String str, float x, float y) {
        if (str == null || str.isEmpty() || alpha() <= 0.003) {
            return;
        }
        FontRenderContext frc = getFontRenderContext();
        double screenW = font.getStringBounds(str, frc).getWidth();
        boolean bold = font.isBold();
        double k = scaleFactor();
        double size = font.getSize2D() * k;
        if (clip == null && isUniform() && tx.getScaleX() > 0 && PdfWriter.encodable(str) && !str.trim().isEmpty()) {
            double helv = PdfWriter.helveticaWidth(str, font.getSize2D(), bold);
            double h = helv > 0 ? screenW / helv * 100 : 100;
            if (h > 55 && h < 160) {
                Point2D p = tx.transform(new Point2D.Double(x, y), null);
                pdf.textRun(str, p.getX(), p.getY(), size, bold, opaque(color()), alpha(), h);
                return;
            }
        }
        // Fallback: exact outlines from the screen font
        GlyphVector gv = font.createGlyphVector(frc, str);
        fill(gv.getOutline(x, y));
    }

    @Override
    public void drawString(String str, int x, int y) {
        drawString(str, (float) x, (float) y);
    }

    @Override
    public void drawString(AttributedCharacterIterator it, float x, float y) {
        TextLayout tl = new TextLayout(it, getFontRenderContext());
        fill(tl.getOutline(AffineTransform.getTranslateInstance(x, y)));
    }

    @Override
    public void drawString(AttributedCharacterIterator it, int x, int y) {
        drawString(it, (float) x, (float) y);
    }

    @Override
    public void drawGlyphVector(GlyphVector g, float x, float y) {
        fill(g.getOutline(x, y));
    }

    @Override
    public FontRenderContext getFontRenderContext() {
        return scratch.getFontRenderContext();
    }

    @Override
    public FontMetrics getFontMetrics(Font f) {
        return scratch.getFontMetrics(f);
    }

    @Override
    public Font getFont() {
        return font;
    }

    @Override
    public void setFont(Font f) {
        if (f != null) {
            font = f;
            scratch.setFont(f);
        }
    }

    // ── Images (rare in blocks; drawn as embedded pictures) ──────────────────
    private boolean image(Image img, double x, double y, double w, double h) {
        if (img == null) {
            return true;
        }
        int iw = img.getWidth(null), ih = img.getHeight(null);
        if (iw <= 0 || ih <= 0) {
            return false;
        }
        BufferedImage bi;
        if (img instanceof BufferedImage) {
            bi = (BufferedImage) img;
        } else {
            bi = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = bi.createGraphics();
            g.drawImage(img, 0, 0, null);
            g.dispose();
        }
        if (w < 0) {
            w = iw;
            h = ih;
        }
        Rectangle2D r = tx.createTransformedShape(new Rectangle2D.Double(x, y, w, h)).getBounds2D();
        pdf.image(bi, r.getX(), r.getY(), r.getWidth(), r.getHeight());
        return true;
    }

    @Override
    public boolean drawImage(Image img, int x, int y, ImageObserver o) {
        return image(img, x, y, -1, -1);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, int w, int h, ImageObserver o) {
        return image(img, x, y, w, h);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, Color bg, ImageObserver o) {
        return image(img, x, y, -1, -1);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, int w, int h, Color bg, ImageObserver o) {
        return image(img, x, y, w, h);
    }

    @Override
    public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2,
            ImageObserver o) {
        BufferedImage part = new BufferedImage(Math.max(1, Math.abs(sx2 - sx1)), Math.max(1, Math.abs(sy2 - sy1)),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = part.createGraphics();
        g.drawImage(img, 0, 0, part.getWidth(), part.getHeight(), sx1, sy1, sx2, sy2, null);
        g.dispose();
        return image(part, Math.min(dx1, dx2), Math.min(dy1, dy2), Math.abs(dx2 - dx1), Math.abs(dy2 - dy1));
    }

    @Override
    public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2,
            Color bg, ImageObserver o) {
        return drawImage(img, dx1, dy1, dx2, dy2, sx1, sy1, sx2, sy2, o);
    }

    @Override
    public boolean drawImage(Image img, AffineTransform xf, ImageObserver o) {
        AffineTransform old = tx;
        tx = new AffineTransform(tx);
        tx.concatenate(xf);
        image(img, 0, 0, -1, -1);
        tx = old;
        return true;
    }

    @Override
    public void drawImage(BufferedImage img, BufferedImageOp op, int x, int y) {
        image(op == null ? img : op.filter(img, null), x, y, -1, -1);
    }

    @Override
    public void drawRenderedImage(RenderedImage img, AffineTransform xf) {
        if (img instanceof BufferedImage) {
            drawImage((BufferedImage) img, xf, null);
        }
    }

    @Override
    public void drawRenderableImage(RenderableImage img, AffineTransform xf) {
        drawRenderedImage(img.createDefaultRendering(), xf);
    }

    // ── Simple shapes ────────────────────────────────────────────────────────
    @Override
    public void drawLine(int x1, int y1, int x2, int y2) {
        draw(new Line2D.Double(x1, y1, x2, y2));
    }

    @Override
    public void fillRect(int x, int y, int w, int h) {
        fill(new Rectangle(x, y, w, h));
    }

    @Override
    public void clearRect(int x, int y, int w, int h) {
        Paint p = paint;
        paint = background;
        fill(new Rectangle(x, y, w, h));
        paint = p;
    }

    @Override
    public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) {
        draw(new RoundRectangle2D.Double(x, y, w, h, aw, ah));
    }

    @Override
    public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) {
        fill(new RoundRectangle2D.Double(x, y, w, h, aw, ah));
    }

    @Override
    public void drawOval(int x, int y, int w, int h) {
        draw(new Ellipse2D.Double(x, y, w, h));
    }

    @Override
    public void fillOval(int x, int y, int w, int h) {
        fill(new Ellipse2D.Double(x, y, w, h));
    }

    @Override
    public void drawArc(int x, int y, int w, int h, int start, int extent) {
        draw(new Arc2D.Double(x, y, w, h, start, extent, Arc2D.OPEN));
    }

    @Override
    public void fillArc(int x, int y, int w, int h, int start, int extent) {
        fill(new Arc2D.Double(x, y, w, h, start, extent, Arc2D.PIE));
    }

    @Override
    public void drawPolyline(int[] xs, int[] ys, int n) {
        if (n < 2) {
            return;
        }
        Path2D.Double p = new Path2D.Double();
        p.moveTo(xs[0], ys[0]);
        for (int i = 1; i < n; i++) {
            p.lineTo(xs[i], ys[i]);
        }
        draw(p);
    }

    @Override
    public void drawPolygon(int[] xs, int[] ys, int n) {
        draw(new Polygon(xs, ys, n));
    }

    @Override
    public void fillPolygon(int[] xs, int[] ys, int n) {
        fill(new Polygon(xs, ys, n));
    }

    @Override
    public void copyArea(int x, int y, int w, int h, int dx, int dy) {
        // not possible in a vector document
    }

    // ── Clip ─────────────────────────────────────────────────────────────────
    @Override
    public void clip(Shape s) {
        if (s == null) {
            clip = null;
            return;
        }
        Area a = new Area(tx.createTransformedShape(s));
        if (clip == null) {
            clip = a;
        } else {
            clip.intersect(a);
        }
    }

    @Override
    public void clipRect(int x, int y, int w, int h) {
        clip(new Rectangle(x, y, w, h));
    }

    @Override
    public void setClip(int x, int y, int w, int h) {
        setClip(new Rectangle(x, y, w, h));
    }

    @Override
    public void setClip(Shape s) {
        clip = s == null ? null : new Area(tx.createTransformedShape(s));
    }

    @Override
    public Shape getClip() {
        if (clip == null) {
            return null;
        }
        try {
            return tx.createInverse().createTransformedShape(clip);
        } catch (NoninvertibleTransformException e) {
            return null;
        }
    }

    @Override
    public Rectangle getClipBounds() {
        Shape c = getClip();
        return c == null ? null : c.getBounds();
    }

    @Override
    public boolean hit(Rectangle rect, Shape s, boolean onStroke) {
        Shape sh = onStroke ? stroke.createStrokedShape(s) : s;
        return tx.createTransformedShape(sh).intersects(rect);
    }

    // ── Transform ────────────────────────────────────────────────────────────
    @Override
    public void translate(int x, int y) {
        tx.translate(x, y);
    }

    @Override
    public void translate(double x, double y) {
        tx.translate(x, y);
    }

    @Override
    public void rotate(double theta) {
        tx.rotate(theta);
    }

    @Override
    public void rotate(double theta, double x, double y) {
        tx.rotate(theta, x, y);
    }

    @Override
    public void scale(double sx, double sy) {
        tx.scale(sx, sy);
    }

    @Override
    public void shear(double shx, double shy) {
        tx.shear(shx, shy);
    }

    @Override
    public void transform(AffineTransform t) {
        tx.concatenate(t);
    }

    @Override
    public void setTransform(AffineTransform t) {
        tx = new AffineTransform(t);
    }

    @Override
    public AffineTransform getTransform() {
        return new AffineTransform(tx);
    }

    // ── State ────────────────────────────────────────────────────────────────
    @Override
    public Graphics create() {
        PdfGraphics2D g = new PdfGraphics2D(pdf, (Graphics2D) scratch.create(), tx, clip);
        g.paint = paint;
        g.background = background;
        g.stroke = stroke;
        g.composite = composite;
        g.font = font;
        return g;
    }

    @Override
    public void dispose() {
        // nothing to release; the PdfWriter outlives this graphics
    }

    @Override
    public Color getColor() {
        return color();
    }

    @Override
    public void setColor(Color c) {
        if (c != null) {
            paint = c;
        }
    }

    @Override
    public void setPaint(Paint p) {
        if (p != null) {
            paint = p;
        }
    }

    @Override
    public Paint getPaint() {
        return paint;
    }

    @Override
    public void setPaintMode() {
        composite = AlphaComposite.SrcOver;
    }

    @Override
    public void setXORMode(Color c) {
        // unsupported in PDF; ignored
    }

    @Override
    public void setComposite(Composite c) {
        if (c != null) {
            composite = c;
        }
    }

    @Override
    public Composite getComposite() {
        return composite;
    }

    @Override
    public void setStroke(Stroke s) {
        if (s != null) {
            stroke = s;
        }
    }

    @Override
    public Stroke getStroke() {
        return stroke;
    }

    @Override
    public void setBackground(Color c) {
        background = c;
    }

    @Override
    public Color getBackground() {
        return background;
    }

    @Override
    public GraphicsConfiguration getDeviceConfiguration() {
        return scratch.getDeviceConfiguration();
    }

    @Override
    public void setRenderingHint(RenderingHints.Key k, Object v) {
        scratch.setRenderingHint(k, v);
    }

    @Override
    public Object getRenderingHint(RenderingHints.Key k) {
        return scratch.getRenderingHint(k);
    }

    @Override
    public void setRenderingHints(Map<?, ?> hints) {
        scratch.setRenderingHints(hints);
    }

    @Override
    public void addRenderingHints(Map<?, ?> hints) {
        scratch.addRenderingHints(hints);
    }

    @Override
    public RenderingHints getRenderingHints() {
        return scratch.getRenderingHints();
    }
}

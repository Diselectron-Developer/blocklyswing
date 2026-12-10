/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.geom.GeneralPath;

/**
 * BlockShapes — all Blockly geras block geometry in one place.
 *
 * All values taken directly from Blockly v12.5.1 source:
 *   core/renderers/common/constants.ts  — numeric constants
 *   core/renderers/common/drawer.ts     — assembly order
 *
 * PUBLIC API:
 *   BlockShapes.build(block)            → GeneralPath for any block
 *   BlockShapes.isCBlock(block)         → shape classifier
 *   BlockShapes.isStatement(block)
 *   BlockShapes.isExpression(block)
 *   BlockShapes.isTerminal(block)
 *   BlockShapes.innerHeight(block)      → C-block body slot height
 *   BlockShapes.totalHeight(block)      → total rendered height
 *
 * PRIMITIVES (package-private):
 *   BlockShapes.notchL(p, nx, y)        → top notch L→R
 *   BlockShapes.notchR(p, bx, y)        → bottom tab R→L
 *   BlockShapes.tabUp(p, px, py)        → puzzle tab going UP (expression output)
 *   BlockShapes.tabDown(p, px, py)      → puzzle tab going DOWN (value input socket)
 */
public class BlockShapes {

    // ═══════════════════════════════════════════════════════════════════════
    //  EXACT BLOCKLY GERAS CONSTANTS
    //  Source: core/renderers/common/constants.ts
    // ═══════════════════════════════════════════════════════════════════════

    /** CORNER_RADIUS — all four outer corners */
    public static final double R      = 8;

    /** NOTCH_WIDTH — total width of prev/next connector trapezoid */
    public static final double NW     = 15;

    /** NOTCH_HEIGHT — how far the trapezoid dips downward */
    public static final double NH     = 4;

    /** Notch outer segment width = (NOTCH_WIDTH - innerWidth) / 2 = (15-3)/2 */
    public static final double NO     = 6;

    /** Notch inner (flat bottom) segment width */
    public static final double NI     = 3;

    /** NOTCH_OFFSET_LEFT — distance from block left edge to notch start */
    public static final double NOFF   = 15;

    /** TAB_WIDTH — puzzle tab protrusion depth (8px left or right) */
    public static final double TW     = 8;

    /** TAB_HEIGHT — total height of puzzle tab (15px) */
    public static final double TH     = 15;

    /** TAB_OFFSET_FROM_TOP — where tab starts from top of block row */
    public static final double TOFF   = 5;

    /** INSIDE_CORNERS radius — concave arcs in C-block body slot */
    public static final double IC     = 8;

    /** C-block indent — x distance of inner wall from block left edge */
    public static final double INDENT = 16;

    /** Minimum C-block inner body height (when no children) */
    public static final double MIN_INNER_H = 24;

    // ═══════════════════════════════════════════════════════════════════════
    //  SHAPE CLASSIFIERS
    // ═══════════════════════════════════════════════════════════════════════

    /** C-block: has a statement slot (setup/loop, if, while, for). */
    public static boolean isCBlock    (Block b) { return b.isContainer() && !b.collapsed; }

    /** Plain statement: top notch + bottom tab, no slot. */
    public static boolean isStatement (Block b) { return !b.isContainer() && b.hasPrev() && b.hasNext(); }

    /** Terminal: top notch, no bottom tab (return, break etc). */
    public static boolean isTerminal  (Block b) { return !b.isContainer() && b.hasPrev() && !b.hasNext(); }

    /** Expression: no notches, puzzle tab output on left side. */
    public static boolean isExpression(Block b) { return b.isExpression(); }

    public static double innerHeight(Block b) { return b.innerHeight(); }
    public static double totalHeight(Block b) { return b.totalHeight(); }

    // ═══════════════════════════════════════════════════════════════════════
    //  MAIN ENTRY POINT
    // ═══════════════════════════════════════════════════════════════════════

    /** Build the complete outline for any block (layout() must have run). */
    public static GeneralPath build(Block b) {
        if (isCBlock(b))     return buildCBlock(b);
        if (isExpression(b)) return buildExpression(b);
        return buildStatement(b);  // statement + terminal
    }

    /**
     * Build a value-input socket shape for a given block.
     * Used when a block has an inline value input slot on its right side.
     * Call this in addition to build() to get the socket cutout path.
     *
     * @param px  right edge x of the block (where socket sits)
     * @param py  y position of the row containing the socket
     */
    public static GeneralPath buildValueInputSocket(double px, double py) {
        GeneralPath p = new GeneralPath();
        p.moveTo(px, py);
        tabDown(p, px, py);   // c 0,10  -8,-8  -8,7.5  s 8,-2.5  8,7.5
        return p;
    }

    /**
     * Build an inline input hole path — a rectangular cutout with a
     * puzzle tab socket on its right side.
     * From drawInlineInput_(): drawn as a separate inlinePath_.
     *
     * @param holeX   left x of the hole
     * @param holeY   top y of the hole
     * @param holeW   width of the hole
     * @param holeH   height of the hole (should be >= TH + TOFF*2)
     */
    public static GeneralPath buildInlineHole(double holeX, double holeY,
                                               double holeW, double holeH) {
        double cr = holeX + holeW;  // right edge of hole (where socket is)

        GeneralPath p = new GeneralPath();
        // moveTo connectionRight, yPos
        p.moveTo(cr, holeY);
        // v connectionTop (= TOFF)
        p.lineTo(cr, holeY + TOFF);
        // pathDown — socket cutout
        tabDown(p, cr, holeY + TOFF);
        // v remaining height
        p.lineTo(cr, holeY + holeH);
        // h -width
        p.lineTo(holeX, holeY + holeH);
        // v -height (back up left side)
        p.lineTo(holeX, holeY);
        p.closePath();
        return p;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  SHAPE BUILDERS
    //  Assembly order matches Blockly drawer.ts draw*_() methods.
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * STATEMENT / TERMINAL block.
     *
     * Assembly from drawer.ts:
     *   drawTop_():    topLeft corner → [notchL if prev] → topRight corner → v
     *   drawBottom_(): V → [notchR if next] → bottomLeft corner
     *   drawLeft_():   close
     *
     * Notch pathLeft  (L→R): l 6,4   3,0   6,-4   (dips DOWN by NH=4px)
     * Notch pathRight (R→L): l -6,4  -3,0  -6,-4  (dips DOWN by NH=4px)
     */
    private static GeneralPath buildStatement(Block b) {
        double x = b.x, y = b.y, w = b.width, h = b.totalHeight();
        double nx = x + NOFF;        // top notch left edge
        double bx = x + NOFF + NW;   // bottom tab right edge

        GeneralPath p = new GeneralPath();
        p.moveTo(x, y + R);
        p.quadTo(x, y, x + R, y);
        if (b.hasPrev()) {
            p.lineTo(nx, y);
            notchL(p, nx, y);
        }
        if (b.collapsed) {
            jagged(p, x + w, y, h);
        } else {
            p.lineTo(x + w - R, y);
            p.quadTo(x + w, y, x + w, y + R);
            p.lineTo(x + w, y + h - R);
            p.quadTo(x + w, y + h, x + w - R, y + h);
        }
        if (b.hasNext()) {
            p.lineTo(bx, y + h);
            notchR(p, bx, y + h);
        }
        p.lineTo(x + R, y + h);
        p.quadTo(x, y + h, x, y + h - R);
        p.closePath();
        return p;
    }

    /** Zig-zag right edge used for collapsed blocks (ends at bottom-right). */
    private static void jagged(GeneralPath p, double right, double y, double h) {
        double zx = right - 8;
        p.lineTo(zx, y);
        int teeth = Math.max(2, (int) Math.round(h / 10));
        double step = h / teeth;
        for (int i = 0; i < teeth; i++) {
            p.lineTo(right, y + step * i + step / 2);
            p.lineTo(zx, y + step * (i + 1));
        }
    }

    /**
     * C-BLOCK with any number of rows / statement slots.
     *
     *   ┌─╮╭──────────────┐  row 0 (header)
     *   │ ┌─╮╭────────────┘  slot 0 (notch at C_ARM + NOFF)
     *   │ │
     *   │ └──────────────┐   row 1 ("else if …")
     *   │ ┌─╮╭───────────┘   slot 1
     *   │ └────────┐         bottom arm, or a footer row ("while …")
     *   └─╮╭───────┘
     */
    private static GeneralPath buildCBlock(Block b) {
        double x = b.x, y = b.y, w = b.width;
        double arm = Block.C_ARM;
        double bottom = y + b.totalHeight();
        double armRight = Math.max(x + arm + NOFF + NW + IC, x + Math.min(w, 120));
        java.util.List<Block.RowLayout> rows = b.rowLayouts;

        GeneralPath p = new GeneralPath();
        p.moveTo(x, y + R);
        p.quadTo(x, y, x + R, y);
        if (b.hasPrev()) {
            p.lineTo(x + NOFF, y);
            notchL(p, x + NOFF, y);
        }
        p.lineTo(x + w - R, y);
        p.quadTo(x + w, y, x + w, y + R);

        for (int i = 0; i < rows.size(); i++) {
            Block.RowLayout r = rows.get(i);
            double rowBot = y + r.y + r.h;
            boolean lastRow = i == rows.size() - 1;
            if (r.statement == null) {
                // label row: right edge continues (footer if last)
                if (lastRow) {
                    p.lineTo(x + w, bottom - R);
                    p.quadTo(x + w, bottom, x + w - R, bottom);
                } else {
                    p.lineTo(x + w, rowBot);
                }
                continue;
            }
            // right edge of the row, then into the slot
            p.lineTo(x + w, rowBot - R);
            p.quadTo(x + w, rowBot, x + w - R, rowBot);
            double slotTop = rowBot, slotBot = rowBot + r.slotH;
            double notchRight = x + arm + NOFF + NW;
            p.lineTo(notchRight, slotTop);
            notchR(p, notchRight, slotTop);
            p.lineTo(x + arm + IC, slotTop);
            p.quadTo(x + arm, slotTop, x + arm, slotTop + IC);
            p.lineTo(x + arm, slotBot - IC);
            p.quadTo(x + arm, slotBot, x + arm + IC, slotBot);
            if (lastRow) {
                // plain bottom arm
                p.lineTo(armRight - R, slotBot);
                p.quadTo(armRight, slotBot, armRight, slotBot + R);
                p.lineTo(armRight, bottom - R);
                p.quadTo(armRight, bottom, armRight - R, bottom);
            } else {
                // next row spans the full width again
                p.lineTo(x + w - R, slotBot);
                p.quadTo(x + w, slotBot, x + w, slotBot + R);
            }
        }
        if (b.hasNext()) {
            p.lineTo(x + NOFF + NW, bottom);
            notchR(p, x + NOFF + NW, bottom);
        }
        p.lineTo(x + R, bottom);
        p.quadTo(x, bottom, x, bottom - R);
        p.closePath();
        return p;
    }

    private static GeneralPath buildExpression(Block b) {
        if (b.collapsed) {
            GeneralPath p = new GeneralPath();
            double x = b.x, y = b.y, w = b.width, h = b.totalHeight();
            double tabBot = y + TOFF + TH;
            p.moveTo(x, y + R);
            p.quadTo(x, y, x + R, y);
            jagged(p, x + w, y, h);
            p.lineTo(x + R, y + h);
            p.quadTo(x, y + h, x, y + h - R);
            p.lineTo(x, tabBot);
            tabUp(p, x, tabBot);
            p.closePath();
            return p;
        }
        return expressionPath(b.x, b.y, b.width, b.totalHeight());
    }

    /**
     * Rounded box with the puzzle output tab on its left edge. Also used to
     * draw an empty value socket (the "ghost" of the block that fits there).
     */
    public static GeneralPath expressionPath(double x, double y, double w, double h) {
        double r = Math.max(2, Math.min(R, Math.min(h / 2, h - TOFF - TH)));
        double tabBot = y + TOFF + TH;
        GeneralPath p = new GeneralPath();
        p.moveTo(x, y + r);
        p.quadTo(x, y, x + r, y);
        p.lineTo(x + w - r, y);
        p.quadTo(x + w, y, x + w, y + r);
        p.lineTo(x + w, y + h - r);
        p.quadTo(x + w, y + h, x + w - r, y + h);
        p.lineTo(x + r, y + h);
        p.quadTo(x, y + h, x, y + h - r);
        p.lineTo(x, tabBot);
        tabUp(p, x, tabBot);
        p.closePath();
        return p;
    }

    /**
     * VALUE INPUT block — has a puzzle tab socket on the RIGHT side.
     * Used for blocks that accept an expression input (if/while condition etc).
     *
     * Assembly from drawer.ts drawValueInput_():
     *   Right side: V tabTop → pathDown → V remainder
     *
     * pathDown: c 0,10  -8,-8  -8,7.5   s 8,-2.5  8,7.5
     * Socket recess goes TW=8px LEFT of right edge.
     * Starts TOFF=5px from top. Height=TH=15px.
     *
     * This block still has prev/next notches (it IS a statement,
     * but with an extra value input socket on the right side).
     */
    public static GeneralPath buildValueInput(Block b) {
        double x = b.x, y = b.y, w = b.width, h = b.height;
        double nx     = x + NOFF;
        double bx     = nx + NW;
        double tabTop = y + TOFF;

        GeneralPath p = new GeneralPath();
        p.moveTo(x, y + R);
        p.quadTo(x, y, x + R, y);                     // topLeft corner

        if (b.hasPrev()) {
            p.lineTo(nx, y);
            notchL(p, nx, y);                         // prev notch
        }
        p.lineTo(x + w - R, y);
        p.quadTo(x + w, y, x + w, y + R);             // topRight corner

        // Right side: V tabTop → socket → V remainder
        p.lineTo(x + w, tabTop);
        tabDown(p, x + w, tabTop);                    // value input socket
        p.lineTo(x + w, y + h - R);
        p.quadTo(x + w, y + h, x + w - R, y + h);    // bottomRight corner

        if (b.hasNext()) {
            p.lineTo(bx, y + h);
            notchR(p, bx, y + h);                     // next notch
        }
        p.lineTo(x + R, y + h);
        p.quadTo(x, y + h, x, y + h - R);            // bottomLeft corner
        p.lineTo(x, y + R);
        p.closePath();
        return p;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  PRIMITIVES — exact SVG path translations from Blockly source
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Notch pathLeft — top connector, path travels LEFT→RIGHT.
     * From makeNotch(): l 6,4  3,0  6,-4
     * Trapezoid that dips DOWN by NH=4px.
     * Starts at (nx, y), ends at (nx+NW, y).
     */
    static void notchL(GeneralPath p, double nx, double y) {
        p.lineTo(nx + NO,       y + NH);  // l 6,4   — diagonal down-right
        p.lineTo(nx + NO + NI,  y + NH);  // l 3,0   — flat bottom
        p.lineTo(nx + NW,       y);       // l 6,-4  — diagonal up-right
    }

    /**
     * Notch pathRight — bottom connector, path travels RIGHT→LEFT.
     * From makeNotch(): l -6,4  -3,0  -6,-4
     * Trapezoid that dips DOWN by NH=4px.
     * Starts at (bx, y), ends at (bx-NW, y).
     */
    static void notchR(GeneralPath p, double bx, double y) {
        p.lineTo(bx - NO,       y + NH);  // l -6,4  — diagonal down-left
        p.lineTo(bx - NO - NI,  y + NH);  // l -3,0  — flat bottom
        p.lineTo(bx - NW,       y);       // l -6,-4 — diagonal up-left
    }

    /**
     * Puzzle tab pathUp — output connector on LEFT side, going UPWARD.
     * From makePuzzleTab(): c 0,-10  -8,8  -8,-7.5   s 8,2.5  8,-7.5
     *
     * Travels from (px, py) to (px, py-15). Protrudes TW=8px to the LEFT.
     *
     * Seg1 (cubic):  cp1=(px, py-10)  cp2=(px-8, py+8)  end=(px-8, py-7.5)
     * Seg2 (smooth cubic — reflected cp1):
     *   reflected = 2*end - cp2 = (px-8, py-23)
     *   explicit cp2 = (px, py-5)
     *   end = (px, py-15)
     */
    static void tabUp(GeneralPath p, double px, double py) {
        p.curveTo(px,     py-10,   px-TW,  py+8,    px-TW,  py-7.5);
        p.curveTo(px-TW,  py-23,   px,     py-5,    px,     py-15);
    }

    /**
     * Puzzle tab pathDown — value input socket on RIGHT side, going DOWNWARD.
     * From makePuzzleTab(): c 0,10  -8,-8  -8,7.5   s 8,-2.5  8,7.5
     *
     * Travels from (px, py) to (px, py+15). Socket recess goes TW=8px LEFT.
     *
     * Seg1 (cubic):  cp1=(px, py+10)  cp2=(px-8, py-8)  end=(px-8, py+7.5)
     * Seg2 (smooth cubic — reflected cp1):
     *   reflected = 2*end - cp2 = (px-8, py+23)
     *   explicit cp2 = (px, py+5)
     *   end = (px, py+15)
     */
    static void tabDown(GeneralPath p, double px, double py) {
        p.curveTo(px,     py+10,   px-TW,  py-8,    px-TW,  py+7.5);
        p.curveTo(px-TW,  py+23,   px,     py+5,    px,     py+15);
    }
}

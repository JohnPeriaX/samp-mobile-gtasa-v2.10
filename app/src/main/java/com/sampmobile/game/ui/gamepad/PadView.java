package com.sampmobile.game.ui.gamepad;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

/** DualShock 4 or Xbox-style drawing with a callout label per button; tapping a label (or the button itself) picks it. */
@SuppressLint("ViewConstructor")
final class PadView extends View {
    interface Labels {
        String text(int button);

        /** Grey label: a fixed meaning or a free button. */
        boolean dim(int button);

        /** Free button: a light tinted label. */
        default boolean free(int button) {
            return false;
        }
    }

    interface Listener {
        void onButtonTapped(int button);
    }

    private static final int[] LEFT = {GamepadConfig.L2, GamepadConfig.L1, GamepadConfig.DPAD_UP, GamepadConfig.DPAD_LEFT,
            GamepadConfig.DPAD_RIGHT, GamepadConfig.DPAD_DOWN, GamepadConfig.SHARE, GamepadConfig.L3};
    // Xbox: left stick above the D-pad.
    private static final int[] LEFT_XBOX = {GamepadConfig.L2, GamepadConfig.L1, GamepadConfig.SHARE, GamepadConfig.L3,
            GamepadConfig.DPAD_UP, GamepadConfig.DPAD_LEFT, GamepadConfig.DPAD_RIGHT, GamepadConfig.DPAD_DOWN};
    private static final int[] RIGHT = {GamepadConfig.R2, GamepadConfig.R1, GamepadConfig.TRIANGLE, GamepadConfig.CIRCLE,
            GamepadConfig.SQUARE, GamepadConfig.CROSS, GamepadConfig.OPTIONS, GamepadConfig.R3};
    // Art is drawn in a 1000 x 650 box.
    private static final float ART_W = 1000f, ART_H = 650f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path();
    private final Path xboxBody = new Path();
    private final RectF rect = new RectF();
    private final RectF[] labelRects = new RectF[GamepadConfig.BUTTON_COUNT];
    private final int accent;
    private Labels labels;
    private Listener listener;
    private int selected = -1;
    private int flash = -1;
    private long flashUntil;
    private float artX, artY, artScale;
    private float pulse; // 0..1, slow breathing of free buttons
    private static final int FREE_GREEN = Color.rgb(90, 210, 130);

    PadView(Context context, int accent) {
        super(context);
        this.accent = accent;
        buildBody();
        buildXboxBody();
    }

    void setLabels(Labels labels) {
        this.labels = labels;
        invalidate();
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setSelected(int button) {
        selected = button;
        invalidate();
    }

    void flash(int button) {
        flash = button;
        flashUntil = System.currentTimeMillis() + 700;
        invalidate();
        postDelayed(this::invalidate, 720);
    }

    private void buildBody() {
        body.moveTo(135, 178);
        body.cubicTo(140, 112, 185, 92, 250, 92);
        body.lineTo(750, 92);
        body.cubicTo(815, 92, 860, 112, 865, 178);
        body.cubicTo(915, 255, 965, 400, 978, 520);
        body.cubicTo(990, 615, 925, 655, 865, 628);
        body.cubicTo(815, 605, 790, 548, 752, 492);
        body.cubicTo(722, 452, 685, 440, 640, 440);
        body.lineTo(360, 440);
        body.cubicTo(315, 440, 278, 452, 248, 492);
        body.cubicTo(210, 548, 185, 605, 135, 628);
        body.cubicTo(75, 655, 10, 615, 22, 520);
        body.cubicTo(35, 400, 85, 255, 135, 178);
        body.close();
    }

    private void buildXboxBody() {
        xboxBody.moveTo(170, 150);
        xboxBody.cubicTo(200, 110, 260, 100, 330, 105);
        xboxBody.lineTo(670, 105);
        xboxBody.cubicTo(740, 100, 800, 110, 830, 150);
        xboxBody.cubicTo(900, 250, 960, 420, 965, 530);
        xboxBody.cubicTo(970, 620, 900, 650, 850, 615);
        xboxBody.cubicTo(800, 580, 760, 520, 720, 480);
        xboxBody.cubicTo(690, 455, 650, 450, 610, 450);
        xboxBody.lineTo(390, 450);
        xboxBody.cubicTo(350, 450, 310, 455, 280, 480);
        xboxBody.cubicTo(240, 520, 200, 580, 150, 615);
        xboxBody.cubicTo(100, 650, 30, 620, 35, 530);
        xboxBody.cubicTo(40, 420, 100, 250, 170, 150);
        xboxBody.close();
    }

    private static PointF anchor(int button) {
        if (GamepadText.isXboxLike()) {
            switch (button) {
                case GamepadConfig.SHARE: return new PointF(430, 205);
                case GamepadConfig.OPTIONS: return new PointF(570, 205);
                case GamepadConfig.PS: return new PointF(500, 150);
                case GamepadConfig.L3: return new PointF(285, 240);
                case GamepadConfig.R3: return new PointF(615, 375);
                case GamepadConfig.DPAD_UP: return new PointF(390, 330);
                case GamepadConfig.DPAD_DOWN: return new PointF(390, 420);
                case GamepadConfig.DPAD_LEFT: return new PointF(345, 375);
                case GamepadConfig.DPAD_RIGHT: return new PointF(435, 375);
                case GamepadConfig.TRIANGLE: return new PointF(720, 180);
                case GamepadConfig.CROSS: return new PointF(720, 300);
                case GamepadConfig.SQUARE: return new PointF(660, 240);
                case GamepadConfig.CIRCLE: return new PointF(780, 240);
                default: break; // shoulders as on the DualShock
            }
        }
        switch (button) {
            case GamepadConfig.L2: return new PointF(248, 36);
            case GamepadConfig.R2: return new PointF(752, 36);
            case GamepadConfig.L1: return new PointF(248, 80);
            case GamepadConfig.R1: return new PointF(752, 80);
            case GamepadConfig.SHARE: return new PointF(300, 150);
            case GamepadConfig.OPTIONS: return new PointF(700, 150);
            case GamepadConfig.TOUCHPAD: return new PointF(500, 175);
            case GamepadConfig.DPAD_UP: return new PointF(225, 205);
            case GamepadConfig.DPAD_DOWN: return new PointF(225, 305);
            case GamepadConfig.DPAD_LEFT: return new PointF(175, 255);
            case GamepadConfig.DPAD_RIGHT: return new PointF(275, 255);
            case GamepadConfig.TRIANGLE: return new PointF(775, 193);
            case GamepadConfig.CROSS: return new PointF(775, 317);
            case GamepadConfig.SQUARE: return new PointF(713, 255);
            case GamepadConfig.CIRCLE: return new PointF(837, 255);
            case GamepadConfig.L3: return new PointF(360, 380);
            case GamepadConfig.R3: return new PointF(640, 380);
            case GamepadConfig.PS: return new PointF(500, 365);
            default: return new PointF(500, 300);
        }
    }

    private float sx(float x) {
        return artX + x * artScale;
    }

    private float sy(float y) {
        return artY + y * artScale;
    }

    private void layoutArt(float width, float height, float top, float bottom, float columnW) {
        float maxW = width - 2 * columnW - width * 0.03f;
        artScale = Math.min(maxW / ART_W, (bottom - top) / ART_H);
        artX = (width - ART_W * artScale) / 2f;
        artY = top + ((bottom - top) - ART_H * artScale) / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        float rowGap = height / 8.6f;
        float labelH = Math.min(rowGap * 0.8f, height * 0.09f);
        float columnW = width * 0.25f;
        float top = labelH * 1.25f;
        layoutArt(width, height, top, height - labelH * 0.2f, columnW);
        boolean flashing = System.currentTimeMillis() < flashUntil;
        pulse = (float) (0.5 - 0.5 * Math.cos(System.currentTimeMillis() % 2600 / 2600.0 * 2 * Math.PI));
        drawPad(canvas, selected >= 0 ? selected : (flashing ? flash : -1));
        boolean anyFree = false;
        for (int button = 0; labels != null && button < GamepadConfig.PS; button++) anyFree |= labels.free(button);
        if (anyFree) postInvalidateOnAnimation();

        int[] left = GamepadText.isXboxLike() ? LEFT_XBOX : LEFT;
        for (int i = 0; i < 8; i++) {
            float y = top + (height - top) / 8f * i + ((height - top) / 8f - labelH) / 2f;
            drawLabel(canvas, left[i], new RectF(0, y, columnW, y + labelH), true, flashing);
            drawLabel(canvas, RIGHT[i], new RectF(width - columnW, y, width, y + labelH), false, flashing);
        }
        if (GamepadText.isXboxLike()) {
            labelRects[GamepadConfig.TOUCHPAD] = null; // no touchpad on these pads
        } else {
            float touchW = 500 * artScale;
            drawLabel(canvas, GamepadConfig.TOUCHPAD, new RectF(width / 2 - touchW / 2, 0, width / 2 + touchW / 2, labelH), false, flashing);
        }
    }

    private void drawLabel(Canvas canvas, int button, RectF box, boolean lineFromRight, boolean flashing) {
        labelRects[button] = box;
        boolean isSelected = selected == button;
        boolean isFlash = flashing && flash == button;
        boolean dim = labels != null && labels.dim(button);
        boolean free = labels != null && labels.free(button);
        float radius = box.height() * 0.28f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(isSelected ? withAlpha(accent, 70) : Color.argb(235, 23, 22, 26));
        canvas.drawRoundRect(box, radius, radius, paint);
        if (free && !isSelected) {
            paint.setColor(withAlpha(FREE_GREEN, 16));
            canvas.drawRoundRect(box, radius, radius, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(isSelected ? 3f : 1.5f);
        paint.setColor(isSelected || isFlash ? accent : free ? withAlpha(FREE_GREEN, 55) : Color.argb(36, 255, 255, 255));
        canvas.drawRoundRect(box, radius, radius, paint);

        RectF chip = new RectF(box.left + box.height() * 0.15f, box.top + box.height() * 0.18f,
                box.left + box.height() * 1.45f, box.bottom - box.height() * 0.18f);
        drawChip(canvas, chip, button);

        String value = labels == null ? "" : labels.text(button);
        text.setTextSize(box.height() * (dim ? 0.3f : 0.36f));
        text.setColor(dim ? Color.rgb(160, 156, 150) : Color.rgb(244, 242, 238));
        float textX = chip.right + box.height() * 0.18f;
        CharSequence fitted = TextUtils.ellipsize(value, text, box.right - textX - box.height() * 0.15f, TextUtils.TruncateAt.END);
        Paint.FontMetrics metrics = text.getFontMetrics();
        canvas.drawText(fitted, 0, fitted.length(), textX, box.centerY() - (metrics.ascent + metrics.descent) / 2f, text);

        PointF target = anchor(button);
        float fromX = lineFromRight ? box.right : box.left;
        float fromY = box.centerY();
        if (button == GamepadConfig.TOUCHPAD) {
            fromX = box.centerX();
            fromY = box.bottom;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(isSelected ? 3f : 1.5f);
        paint.setColor(withAlpha(accent, isSelected ? 240 : 110));
        canvas.drawLine(fromX, fromY, sx(target.x), sy(target.y), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(accent, 230));
        canvas.drawCircle(sx(target.x), sy(target.y), 4f, paint);
    }

    /** Small rounded chip with the button's symbol, also used by the binds list. */
    void drawChip(Canvas canvas, RectF chip, int button) {
        drawChip(canvas, chip, button, paint, text, accent);
    }

    static void drawChip(Canvas canvas, RectF chip, int button, Paint paint, TextPaint text, int accent) {
        float radius = chip.height() / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(245, 12, 11, 14));
        canvas.drawRoundRect(chip, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(withAlpha(accent, 190));
        canvas.drawRoundRect(chip, radius, radius, paint);
        float cx = chip.centerX();
        float cy = chip.centerY();
        float size = chip.height() * 0.3f;
        if (button >= GamepadConfig.CROSS && button <= GamepadConfig.TRIANGLE) {
            drawFace(canvas, paint, button, cx, cy, size, chip.height() * 0.09f);
        } else if (button >= GamepadConfig.DPAD_UP && button <= GamepadConfig.DPAD_RIGHT) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(244, 242, 238));
            canvas.drawPath(arrow(button, cx, cy, size * 0.85f), paint);
        } else {
            String label = shortName(button);
            text.setTextSize(chip.height() * (label.length() > 3 ? 0.36f : 0.5f));
            text.setColor(Color.rgb(244, 242, 238));
            float w = text.measureText(label);
            Paint.FontMetrics metrics = text.getFontMetrics();
            canvas.drawText(label, cx - w / 2f, cy - (metrics.ascent + metrics.descent) / 2f, text);
        }
    }

    static String shortName(int button) {
        if (GamepadText.isXboxLike()) {
            switch (button) {
                case GamepadConfig.L1: return "LB";
                case GamepadConfig.R1: return "RB";
                case GamepadConfig.L2: return "LT";
                case GamepadConfig.R2: return "RT";
                case GamepadConfig.L3: return "LS";
                case GamepadConfig.R3: return "RS";
                case GamepadConfig.SHARE: return GamepadText.viewName();
                case GamepadConfig.OPTIONS: return GamepadText.menuName();
                case GamepadConfig.PS: return GamepadText.homeName();
                default: break;
            }
        }
        switch (button) {
            case GamepadConfig.L1: return "L1";
            case GamepadConfig.R1: return "R1";
            case GamepadConfig.L2: return "L2";
            case GamepadConfig.R2: return "R2";
            case GamepadConfig.L3: return "L3";
            case GamepadConfig.R3: return "R3";
            case GamepadConfig.SHARE: return "Share";
            case GamepadConfig.OPTIONS: return "Opt";
            case GamepadConfig.TOUCHPAD: return GamepadText.t("Pad", "触控", "จอย", "Тач");
            case GamepadConfig.PS: return "PS";
            default: return "?";
        }
    }

    private static void drawFace(Canvas canvas, Paint paint, int button, float cx, float cy, float s, float stroke) {
        if (GamepadText.isXboxLike()) {
            String letter = button == GamepadConfig.CROSS ? "A" : button == GamepadConfig.CIRCLE ? "B" : button == GamepadConfig.SQUARE ? "X" : "Y";
            int color = button == GamepadConfig.CROSS ? Color.rgb(110, 200, 90) : button == GamepadConfig.CIRCLE ? Color.rgb(235, 85, 80)
                    : button == GamepadConfig.SQUARE ? Color.rgb(80, 145, 235) : Color.rgb(235, 200, 60);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setTextSize(s * 2.1f);
            paint.setFakeBoldText(true);
            Paint.FontMetrics metrics = paint.getFontMetrics();
            canvas.drawText(letter, cx - paint.measureText(letter) / 2f, cy - (metrics.ascent + metrics.descent) / 2f, paint);
            paint.setFakeBoldText(false);
            return;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        switch (button) {
            case GamepadConfig.CROSS:
                paint.setColor(Color.rgb(124, 178, 232));
                canvas.drawLine(cx - s, cy - s, cx + s, cy + s, paint);
                canvas.drawLine(cx - s, cy + s, cx + s, cy - s, paint);
                break;
            case GamepadConfig.CIRCLE:
                paint.setColor(Color.rgb(240, 98, 98));
                canvas.drawCircle(cx, cy, s, paint);
                break;
            case GamepadConfig.SQUARE:
                paint.setColor(Color.rgb(230, 140, 200));
                canvas.drawRect(cx - s * 0.85f, cy - s * 0.85f, cx + s * 0.85f, cy + s * 0.85f, paint);
                break;
            default:
                paint.setColor(Color.rgb(90, 210, 170));
                Path triangle = new Path();
                triangle.moveTo(cx, cy - s);
                triangle.lineTo(cx - s, cy + s * 0.75f);
                triangle.lineTo(cx + s, cy + s * 0.75f);
                triangle.close();
                canvas.drawPath(triangle, paint);
                break;
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private static Path arrow(int button, float cx, float cy, float s) {
        Path path = new Path();
        switch (button) {
            case GamepadConfig.DPAD_UP:
                path.moveTo(cx, cy - s); path.lineTo(cx - s, cy + s * 0.6f); path.lineTo(cx + s, cy + s * 0.6f);
                break;
            case GamepadConfig.DPAD_DOWN:
                path.moveTo(cx, cy + s); path.lineTo(cx + s, cy - s * 0.6f); path.lineTo(cx - s, cy - s * 0.6f);
                break;
            case GamepadConfig.DPAD_LEFT:
                path.moveTo(cx - s, cy); path.lineTo(cx + s * 0.6f, cy + s); path.lineTo(cx + s * 0.6f, cy - s);
                break;
            default:
                path.moveTo(cx + s, cy); path.lineTo(cx - s * 0.6f, cy - s); path.lineTo(cx - s * 0.6f, cy + s);
                break;
        }
        path.close();
        return path;
    }

    private void drawPad(Canvas canvas, int highlight) {
        int shell = Color.rgb(38, 40, 48);
        int shellEdge = Color.rgb(70, 74, 86);
        int part = Color.rgb(24, 25, 31);
        int partEdge = Color.rgb(88, 92, 104);
        canvas.save();
        canvas.translate(artX, artY);
        canvas.scale(artScale, artScale);

        // L2 / R2 behind, L1 / R1 in front
        fill(canvas, part, 180, 12, 318, 70, 24);
        fill(canvas, part, 682, 12, 820, 70, 24);
        stroke(canvas, partEdge, 180, 12, 318, 70, 24);
        stroke(canvas, partEdge, 682, 12, 820, 70, 24);
        fill(canvas, Color.rgb(30, 31, 38), 160, 62, 338, 104, 18);
        fill(canvas, Color.rgb(30, 31, 38), 662, 62, 840, 104, 18);
        stroke(canvas, partEdge, 160, 62, 338, 104, 18);
        stroke(canvas, partEdge, 662, 62, 840, 104, 18);

        boolean xbox = GamepadText.isXboxLike();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(shell);
        canvas.drawPath(xbox ? xboxBody : body, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(shellEdge);
        canvas.drawPath(xbox ? xboxBody : body, paint);
        if (xbox) {
            drawXboxParts(canvas, part, partEdge);
        } else {
            drawDualShockParts(canvas, part, partEdge);
        }
        drawFreeAndHighlight(canvas, highlight);
        canvas.restore();
    }

    private void drawXboxParts(Canvas canvas, int part, int partEdge) {
        // Guide button with the accent ring, View / Menu
        PointF home = anchor(GamepadConfig.PS);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(part);
        canvas.drawCircle(home.x, home.y, 26, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4f);
        paint.setColor(withAlpha(accent, 200));
        canvas.drawCircle(home.x, home.y, 26, paint);
        for (int button : new int[]{GamepadConfig.SHARE, GamepadConfig.OPTIONS}) {
            PointF c = anchor(button);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(part);
            canvas.drawCircle(c.x, c.y, 14, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(partEdge);
            canvas.drawCircle(c.x, c.y, 14, paint);
        }
        // D-pad as one cross
        PointF up = anchor(GamepadConfig.DPAD_UP);
        PointF left = anchor(GamepadConfig.DPAD_LEFT);
        float cx = up.x;
        float cy = left.y;
        fill(canvas, part, cx - 22, cy - 66, cx + 22, cy + 66, 8);
        fill(canvas, part, cx - 66, cy - 22, cx + 66, cy + 22, 8);
        stroke(canvas, partEdge, cx - 22, cy - 66, cx + 22, cy + 66, 8);
        stroke(canvas, partEdge, cx - 66, cy - 22, cx + 66, cy + 22, 8);
        for (int button = GamepadConfig.DPAD_UP; button <= GamepadConfig.DPAD_RIGHT; button++) {
            PointF c = anchor(button);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(150, 154, 166));
            canvas.drawPath(arrow(button, c.x, c.y, 10), paint);
        }
        drawFaceButtons(canvas, part, partEdge);
        drawSticks(canvas, part, partEdge);
    }

    private void drawDualShockParts(Canvas canvas, int part, int partEdge) {

        // Touchpad with the light bar along its top edge
        Path touchpad = new Path();
        touchpad.moveTo(335, 96);
        touchpad.lineTo(665, 96);
        touchpad.lineTo(650, 262);
        touchpad.quadTo(645, 280, 625, 280);
        touchpad.lineTo(375, 280);
        touchpad.quadTo(355, 280, 350, 262);
        touchpad.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(30, 32, 40));
        canvas.drawPath(touchpad, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(partEdge);
        canvas.drawPath(touchpad, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(accent, 200));
        canvas.drawRoundRect(new RectF(360, 92, 640, 100), 4, 4, paint);

        // Share / Options
        fill(canvas, part, 292, 128, 308, 172, 8);
        fill(canvas, part, 692, 128, 708, 172, 8);

        // D-pad: four separate arrow keys like on the DualShock
        for (int button = GamepadConfig.DPAD_UP; button <= GamepadConfig.DPAD_RIGHT; button++) {
            PointF c = anchor(button);
            boolean vertical = button == GamepadConfig.DPAD_UP || button == GamepadConfig.DPAD_DOWN;
            float halfW = vertical ? 22 : 30;
            float halfH = vertical ? 30 : 22;
            fill(canvas, part, c.x - halfW, c.y - halfH, c.x + halfW, c.y + halfH, 7);
            stroke(canvas, partEdge, c.x - halfW, c.y - halfH, c.x + halfW, c.y + halfH, 7);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(150, 154, 166));
            canvas.drawPath(arrow(button, c.x, c.y, 10), paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(32, 34, 42));
        canvas.drawCircle(225, 255, 24, paint);

        drawFaceButtons(canvas, part, partEdge);
        drawSticks(canvas, part, partEdge);
        PointF ps = anchor(GamepadConfig.PS);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(part);
        canvas.drawCircle(ps.x, ps.y, 17, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(partEdge);
        canvas.drawCircle(ps.x, ps.y, 17, paint);
    }

    private void drawFaceButtons(Canvas canvas, int part, int partEdge) {
        for (int button = GamepadConfig.CROSS; button <= GamepadConfig.TRIANGLE; button++) {
            PointF c = anchor(button);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(part);
            canvas.drawCircle(c.x, c.y, 28, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(partEdge);
            canvas.drawCircle(c.x, c.y, 28, paint);
            drawFace(canvas, paint, button, c.x, c.y, 11, 4.5f);
        }
    }

    private void drawSticks(Canvas canvas, int part, int partEdge) {
        for (int button : new int[]{GamepadConfig.L3, GamepadConfig.R3}) {
            PointF c = anchor(button);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(16, 17, 21));
            canvas.drawCircle(c.x, c.y, 58, paint);
            paint.setColor(part);
            canvas.drawCircle(c.x, c.y, 44, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(partEdge);
            canvas.drawCircle(c.x, c.y, 44, paint);
            canvas.drawCircle(c.x, c.y, 34, paint);
        }
    }

    private void drawFreeAndHighlight(Canvas canvas, int highlight) {
        for (int button = 0; labels != null && button < GamepadConfig.PS; button++) {
            if (!labels.free(button) || button == highlight || button == GamepadConfig.TOUCHPAD && GamepadText.isXboxLike()) continue;
            PointF c = anchor(button);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withAlpha(FREE_GREEN, Math.round(6 + 26 * pulse)));
            canvas.drawCircle(c.x, c.y, button == GamepadConfig.TOUCHPAD ? 70 : 34, paint);
        }
        if (highlight >= 0 && highlight < GamepadConfig.BUTTON_COUNT) {
            PointF c = anchor(highlight);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6f);
            paint.setColor(accent);
            canvas.drawCircle(c.x, c.y, highlight == GamepadConfig.TOUCHPAD ? 95 : 46, paint);
        }
    }

    private void fill(Canvas canvas, int color, float l, float t, float r, float b, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        rect.set(l, t, r, b);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    private void stroke(Canvas canvas, int color, float l, float t, float r, float b, float radius) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(color);
        rect.set(l, t, r, b);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) return true;
        if (event.getActionMasked() != MotionEvent.ACTION_UP || listener == null) return true;
        float x = event.getX();
        float y = event.getY();
        for (int button = 0; button < labelRects.length; button++) {
            if (labelRects[button] != null && labelRects[button].contains(x, y)) {
                listener.onButtonTapped(button);
                return true;
            }
        }
        int nearest = -1;
        float best = 60f * artScale * 60f * artScale;
        for (int button = 0; button < GamepadConfig.PS; button++) {
            if (button == GamepadConfig.TOUCHPAD && GamepadText.isXboxLike()) continue;
            PointF c = anchor(button);
            float dx = sx(c.x) - x;
            float dy = sy(c.y) - y;
            if (dx * dx + dy * dy < best) {
                best = dx * dx + dy * dy;
                nearest = button;
            }
        }
        if (nearest >= 0) listener.onButtonTapped(nearest);
        return true;
    }
}

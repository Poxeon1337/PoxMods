package dev.pox.poxhotbar.editor;

import dev.pox.poxhotbar.editor.DarkButton;
import dev.pox.poxhotbar.editor.Theme;
import dev.pox.poxhotbar.editor.Ui;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Drag any HUD element (vanilla and other mods) to a new place, scroll to resize, right-click to reset.
 * The real HUD is drawn underneath, so you see exactly what you move.
 * <p>
 * It is a chat screen on purpose: many mods (minimaps, Cobblemon's party bar ...) hide their HUD while any menu is
 * open but keep it while the chat is open - so they stay visible here and can be placed. The chat also shows all its
 * lines, which helps to size it. The chat's own input field is created (other mods may expect it) but hidden.
 */
public class HudEditorScreen extends net.minecraft.client.gui.screen.ChatScreen {
    private static final int PANEL_W = 156;
    private static final int ROW = 16;
    private static final int SNAP = 4;
    /** The screen centre pulls harder than other lines (it is the line people aim for and hard to hit by eye). */
    private static final int CENTER_SNAP = 12;
    private static final float MIN_SCALE = 0.25f, MAX_SCALE = 4f;

    // GLFW
    private static final int K_ESC = 256, K_ENTER = 257, K_KP_ENTER = 335, K_DELETE = 261, K_BACKSPACE = 259;
    private static final int K_RIGHT = 262, K_LEFT = 263, K_DOWN = 264, K_UP = 265;
    private static final int K_C = 67, K_H = 72, K_R = 82, K_Z = 90;

    /** Panel position survives closing the editor during this session. */
    private static int panelX = 6, panelY = 6;
    private static boolean collapsed;

    private final Screen parent;
    private final HudLayout layout = HudLayout.get();
    private final Deque<Map<String, HudLayout.Placement>> undo = new ArrayDeque<>();
    private final List<DarkButton> buttons = new ArrayList<>();
    private String selected;
    private String dragging;
    private float grabX, grabY;
    private boolean draggingPanel;
    private int panelGrabX, panelGrabY;
    private float listScroll;
    private Integer guideX, guideY;
    private boolean centreX, centreY;
    private long resetArmedAt;
    private String lastHover;
    private long lastScroll;
    /** last left click (double-click: focus on an element / show all again) */
    private long lastClickAt;
    private String lastClickOn;
    private static final String EMPTY = "";
    /** y of the help lines below the buttons (three button rows) */
    private static final int HINTS_Y = 92;
    private static final String[] HINTS = {"Drag: move   Scroll: size", "Right-click: reset", "H: hide/show   Arrows: nudge",
            "Shift: no snapping   Ctrl+Z: undo", "C: centre   Shift+C: middle height", "Alt+scroll: panel width",
            "Double-click: show only this"};

    public HudEditorScreen(Screen parent) {
        super("");
        this.parent = parent;
    }

    @Override
    public Text getTitle() {
        return Text.literal("HUD Editor");
    }

    @Override
    protected void init() {
        super.init(); // creates the (hidden) chat field, so mods that look at chat screens find one
        if (chatField != null) {
            chatField.setVisible(false);
            chatField.setFocused(false);
        }
        setFocused(null);
        HudSlots.editorOpen = true;
        buildButtons();
    }

    private boolean titlePreview, actionPreview;

    /** Selected elements that are not on screen right now are shown with sample content, where the game allows it. */
    @Override
    public void tick() {
        HudSlots.previewing = selected;
        if (client == null || client.inGameHud == null) return;
        var hud = client.inGameHud;
        var acc = (dev.pox.poxhotbar.editormixin.InGameHudAccessor) hud;
        if ("title".equals(selected)) {
            if (acc.poxhud$getTitle() == null || titlePreview) {
                hud.setTitleTicks(0, 40, 0);
                hud.setSubtitle(Text.literal("Subtitle"));
                hud.setTitle(Text.literal("Title"));
                titlePreview = true;
            }
        } else if (titlePreview) {
            hud.clearTitle();
            titlePreview = false;
        }
        if ("actionbar".equals(selected)) {
            if (acc.poxhud$getOverlayRemaining() <= 0 || actionPreview) {
                hud.setOverlayMessage(Text.literal("Action bar"), false);
                actionPreview = true;
            }
        } else if (actionPreview) {
            hud.setOverlayMessage(Text.literal(""), false);
            actionPreview = false;
        }
    }

    private void endPreviews() {
        HudSlots.previewing = null;
        if (client == null || client.inGameHud == null) return;
        if (titlePreview) client.inGameHud.clearTitle();
        if (actionPreview) client.inGameHud.setOverlayMessage(Text.literal(""), false);
        titlePreview = false;
        actionPreview = false;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return true; // nothing to type here
    }

    @Override
    protected void addElementNarrations(net.minecraft.client.gui.screen.narration.NarrationMessageBuilder builder) {
        builder.put(net.minecraft.client.gui.screen.narration.NarrationPart.TITLE, getTitle());
    }

    @Override
    public void removed() {
        endPreviews();
        super.removed();
        HudSlots.editorOpen = false;
        HudSlots.editorFocus = null;
        HudSlots.editorGroup = null;
        layout.save();
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ------------------------------------------------------------------ geometry

    private int panelH() {
        if (collapsed) return 20;
        int listH = listContent() + 8;
        return Math.min(height - 12, HINTS_Y + HINTS.length * 10 + 6 + listH);
    }

    private int groups() {
        List<String> g = new ArrayList<>();
        for (HudSlots.Element e : listed()) if (!g.contains(e.group)) g.add(e.group);
        return g.size();
    }

    /** Elements in the list: all, or the chosen mod's (filter). */
    private List<HudSlots.Element> listed() {
        List<HudSlots.Element> out = new ArrayList<>();
        for (HudSlots.Element e : HudSlots.editable()) if (HudSlots.editorGroup == null || e.group.equals(HudSlots.editorGroup)) out.add(e);
        return out;
    }

    /** Elements with a frame on screen: not left out by the focus or the mod filter. */
    private List<HudSlots.Element> shown() {
        List<HudSlots.Element> out = new ArrayList<>();
        for (HudSlots.Element e : HudSlots.editable()) if (!HudSlots.editorHides(e.id)) out.add(e);
        return out;
    }

    /** All groups (mods) that have elements, in list order. */
    private static List<String> allGroups() {
        List<String> g = new ArrayList<>();
        for (HudSlots.Element e : HudSlots.editable()) if (!g.contains(e.group)) g.add(e.group);
        return g;
    }

    /** Mod filter: all -> first mod -> ... -> all (back with right-click). */
    private void cycleGroup(int dir) {
        List<String> g = allGroups();
        int i = HudSlots.editorGroup == null ? -1 : g.indexOf(HudSlots.editorGroup);
        int n = g.size() + 1;
        int next = ((i + 1 + dir) % n + n) % n - 1;
        HudSlots.editorGroup = next < 0 ? null : g.get(next);
        HudSlots.editorFocus = null;
        listScroll = 0;
    }

    private void toggleFocus(String id) {
        HudSlots.editorFocus = id == null || id.equals(HudSlots.editorFocus) ? null : id;
        if (HudSlots.editorFocus != null) selected = id;
    }

    private boolean effect(HudSlots.Element e) {
        return HudSlots.screenEffect(e, width, height);
    }

    private void clampPanel() {
        panelX = Math.max(0, Math.min(width - PANEL_W, panelX));
        panelY = Math.max(0, Math.min(height - 20, panelY));
    }

    private void buildButtons() {
        buttons.clear();
        clampPanel();
        int bx = panelX + 6, by = panelY + 24, bw = (PANEL_W - 16) / 2;
        buttons.add(new DarkButton(bx, by, bw, 18, () -> "Done", this::close).activeWhen(() -> true));
        buttons.add(new DarkButton(bx + bw + 4, by, bw, 18, () -> "Undo", this::undo).enabledWhen(() -> !undo.isEmpty()));
        by += 22;
        buttons.add(new DarkButton(bx, by, bw, 18,
                () -> Util.getMeasuringTimeMs() - resetArmedAt < 3000 ? "Sure?" : "Reset all", this::resetAll)
                .enabledWhen(() -> !layout.elements.isEmpty()).danger());
        buttons.add(new DarkButton(bx + bw + 4, by, bw, 18, () -> layout.snap ? "Snap: On" : "Snap: Off", () -> {
            layout.snap = !layout.snap;
        }).activeWhen(() -> layout.snap));
        by += 22;
        // 2.14.0: mod filter (only that mod's parts shown and listed) and focus (only one part shown)
        buttons.add(new DarkButton(bx, by, bw, 18, () -> Ui.trim(textRenderer,
                HudSlots.editorGroup == null ? "Show: All" : "Show: " + HudSlots.editorGroup, bw - 8), () -> cycleGroup(1))
                .activeWhen(() -> HudSlots.editorGroup != null));
        buttons.add(new DarkButton(bx + bw + 4, by, bw, 18, () -> HudSlots.editorFocus != null ? "Focus: On" : "Focus: Off",
                () -> toggleFocus(HudSlots.editorFocus != null ? null : selected))
                .enabledWhen(() -> HudSlots.editorFocus != null || selected != null)
                .activeWhen(() -> HudSlots.editorFocus != null));
    }

    /** Final on-screen rectangle of an element, or null if it has no known place yet. */
    private float[] finalRect(HudSlots.Element e) {
        float[] n = e.nativeRect(width, height);
        if (n == null) return null;
        HudLayout.Placement p = layout.placement(e.id);
        float[] o = p == null ? new float[]{0, 0} : HudSlots.offset(e.id, p, width, height);
        float s = p == null ? 1 : HudSlots.scaleOf(o, p);
        return new float[]{o[0] + n[0] * s, o[1] + n[1] * s, n[2] * s, n[3] * s};
    }

    /** Smallest element under the mouse, so inner elements (hearts) can be picked inside bigger ones. */
    private HudSlots.Element elementAt(double mx, double my) {
        HudSlots.Element best = null;
        float bestArea = Float.MAX_VALUE;
        for (HudSlots.Element e : shown()) {
            if (effect(e) && !e.id.equals(selected)) continue; // whole-screen effects: picked from the list
            float[] r = finalRect(e);
            if (r == null) continue;
            if (mx >= r[0] - 1 && mx <= r[0] + r[2] + 1 && my >= r[1] - 1 && my <= r[1] + r[3] + 1) {
                float a = r[2] * r[3];
                if (a < bestArea) {
                    bestArea = a;
                    best = e;
                }
            }
        }
        return best;
    }

    private boolean overPanel(double mx, double my) {
        return Ui.inside(mx, my, panelX, panelY, PANEL_W, panelH());
    }

    // ------------------------------------------------------------------ editing

    private void pushUndo() {
        undo.push(layout.snapshot());
        while (undo.size() > 60) undo.removeLast();
    }

    // ------------------------------------------------------------------ Pox panels: width and rows

    private static final int SUB = 13;

    /** Sub-rows shown under the selected element when it is a Pox panel: "width" plus the rows it can switch off. */
    private List<String[]> subRows(String id) {
        List<String[]> out = new ArrayList<>();
        if (id == null || !id.equals(selected) || !dev.pox.poxhotbar.core.PoxPanel.isPanel(id)) return out;
        out.add(new String[]{"width", "Width"});
        dev.pox.poxhotbar.core.PoxPanel.Info info = dev.pox.poxhotbar.core.PoxPanel.info(id);
        if (info != null) for (dev.pox.poxhotbar.core.PoxPanel.RowInfo r : info.rows()) out.add(new String[]{r.id(), r.label()});
        return out;
    }

    private int listContent() {
        int n = listed().size() * ROW + groups() * 14;
        if (selected != null) n += subRows(selected).size() * SUB;
        return n;
    }

    private void changeWidth(String id, int delta) {
        // the panel's own width (screen size would include the mod's and the editor's scale: it shrank on every click)
        dev.pox.poxhotbar.core.PoxPanel.setWidth(id, panelWidth(id) + delta);
    }

    private static int panelWidth(String id) {
        if (dev.pox.poxhotbar.core.PoxPanel.hasWidth(id)) return dev.pox.poxhotbar.core.PoxPanel.width(id, dev.pox.poxhotbar.core.PoxPanel.DEFAULT_WIDTH);
        int w = dev.pox.poxhotbar.core.PoxPanel.lastWidth(id); // the mod's default, as drawn
        return w > 0 ? w : dev.pox.poxhotbar.core.PoxPanel.DEFAULT_WIDTH;
    }

    private void undo() {
        if (undo.isEmpty()) return;
        layout.restore(undo.pop());
    }

    private void resetAll() {
        if (Util.getMeasuringTimeMs() - resetArmedAt < 3000) {
            pushUndo();
            layout.elements.clear();
            for (dev.pox.poxhotbar.core.PoxPanel.Info i : dev.pox.poxhotbar.core.PoxPanel.declared()) dev.pox.poxhotbar.core.PoxPanel.reset(i.id());
            for (String id : dev.pox.poxhotbar.core.PoxPanel.drawnRecently()) dev.pox.poxhotbar.core.PoxPanel.reset(id);
            resetArmedAt = 0;
        } else {
            resetArmedAt = Util.getMeasuringTimeMs();
        }
    }

    private void reset(String id) {
        dev.pox.poxhotbar.core.PoxPanel.reset(id);
        if (layout.placement(id) == null) return;
        pushUndo();
        layout.elements.remove(id);
    }

    private void toggleHidden(String id) {
        pushUndo();
        HudLayout.Placement p = layout.edit(id);
        p.hidden = !p.hidden;
    }

    /** Moves an element so its on-screen top-left lands at (x, y). */
    private void moveTo(HudSlots.Element e, float x, float y) {
        float[] n = e.nativeRect(width, height);
        if (n == null) return;
        HudLayout.Placement p = layout.edit(e.id);
        HudSlots.bakeFit(p, width, height);
        p.x = Math.round(x - n[0] * p.scale);
        p.y = Math.round(y - n[1] * p.scale);
        HudSlots.stamp(e.id, p, width, height);
    }

    private void rescale(HudSlots.Element e, float delta) {
        float[] n = e.nativeRect(width, height);
        float[] r = finalRect(e);
        if (n == null || r == null) return;
        HudLayout.Placement p = layout.edit(e.id);
        HudSlots.bakeFit(p, width, height);
        float cx = r[0] + r[2] / 2f, cy = r[1] + r[3] / 2f;
        float s = Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, p.scale + delta)) * 100f) / 100f;
        p.scale = s;
        p.x = Math.round(cx - (n[0] + n[2] / 2f) * s);
        p.y = Math.round(cy - (n[1] + n[3] / 2f) * s);
        HudSlots.stamp(e.id, p, width, height);
    }

    /** Snaps a dragged rectangle to screen edges, the screen centre and other elements. */
    private float[] snap(HudSlots.Element moving, float x, float y, float w, float h) {
        guideX = null;
        guideY = null;
        centreX = centreY = false;
        if (!layout.snap || hasShiftDown()) return new float[]{x, y};
        List<Float> xs = new ArrayList<>(List.of(0f, width / 2f, (float) width));
        List<Float> ys = new ArrayList<>(List.of(0f, height / 2f, (float) height));
        for (HudSlots.Element e : shown()) {
            if (e == moving || effect(e)) continue;
            float[] r = finalRect(e);
            if (r == null || !(e.visibleNow() || layout.placement(e.id) != null)) continue;
            xs.add(r[0]);
            xs.add(r[0] + r[2]);
            xs.add(r[0] + r[2] / 2f);
            ys.add(r[1]);
            ys.add(r[1] + r[3]);
            ys.add(r[1] + r[3] / 2f);
        }
        float bestDx = SNAP + 1, bestDy = SNAP + 1, nx = x, ny = y;
        // screen centre first: an element whose middle is near the centre line is put exactly on it
        float cx = width / 2f, cy = height / 2f;
        centreX = Math.abs(cx - (x + w / 2f)) <= CENTER_SNAP;
        centreY = Math.abs(cy - (y + h / 2f)) <= CENTER_SNAP;
        if (centreX) {
            bestDx = 0;
            nx = cx - w / 2f;
            guideX = Math.round(cx);
            xs.clear();
        }
        if (centreY) {
            bestDy = 0;
            ny = cy - h / 2f;
            guideY = Math.round(cy);
            ys.clear();
        }
        float[] myX = {x, x + w, x + w / 2f};
        float[] myY = {y, y + h, y + h / 2f};
        for (float t : xs) {
            for (float m : myX) {
                float d = Math.abs(t - m);
                if (d < bestDx) {
                    bestDx = d;
                    nx = x + (t - m);
                    guideX = Math.round(t);
                }
            }
        }
        for (float t : ys) {
            for (float m : myY) {
                float d = Math.abs(t - m);
                if (d < bestDy) {
                    bestDy = d;
                    ny = y + (t - m);
                    guideY = Math.round(t);
                }
            }
        }
        if (bestDx > SNAP) guideX = null;
        if (bestDy > SNAP) guideY = null;
        return new float[]{bestDx <= SNAP ? nx : x, bestDy <= SNAP ? ny : y};
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void renderBackground(DrawContext ctx, int mx, int my, float delta) {
        // the HUD is already drawn underneath - only a light veil so the outlines read well
        ctx.fill(0, 0, width, height, 0x30000000);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        renderBackground(ctx, mx, my, delta);
        // like the normal chat screen: the chat with all its lines, so it can be placed and sized
        if (client != null && client.inGameHud != null) {
            client.inGameHud.getChatHud().render(ctx, client.inGameHud.getTicks(), mx, my, true);
        }
        // the chat draws its text raised; the editor's boxes and panel go above it
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 400f);
        HudSlots.Element hover = draggingPanel || overPanel(mx, my) ? null : elementAt(mx, my);
        if (dragging != null) hover = HudSlots.element(dragging);

        if (client.options.hudHidden) {
            Ui.textCentered(ctx, textRenderer, "The HUD is hidden (F1) - press F1 to see it while editing",
                    width / 2f, height / 2f + 20, 1f, Theme.opaque(Theme.CONFLICT));
        }

        // element boxes
        for (HudSlots.Element e : shown()) {
            float[] r = finalRect(e);
            if (r == null) continue;
            // a whole-screen effect (vignette, particles) gets a frame only while it is selected or focused
            if (effect(e) && !e.id.equals(selected) && !e.id.equals(HudSlots.editorFocus)) continue;
            HudLayout.Placement p = layout.placement(e.id);
            boolean hidden = p != null && p.hidden;
            boolean visible = e.visibleNow();
            if (!visible && !HudSlots.placeKnown(e) && !e.id.equals(selected) && hover != e) {
                continue; // never seen anywhere yet: only in the list (selecting it shows its usual place)
            }
            int x = Math.round(r[0]), y = Math.round(r[1]), w = Math.max(2, Math.round(r[2])), h = Math.max(2, Math.round(r[3]));
            boolean sel = e.id.equals(selected);
            int line = sel ? Theme.ACCENT : hover == e ? Theme.ACCENT_LIGHT : hidden ? Theme.CONFLICT : visible ? 0xC8CDD4 : Theme.TEXT_MUTED;
            int fill = sel || hover == e ? Theme.argb(0.22f, Theme.ACCENT) : Theme.argb(0.10f, 0xFFFFFF);
            Ui.rect(ctx, x, y, w, h, fill);
            if (visible && !hidden) {
                outline(ctx, x - 1, y - 1, w + 2, h + 2, Theme.opaque(line));
            } else {
                dashed(ctx, x - 1, y - 1, w + 2, h + 2, Theme.opaque(line));
            }
        }
        // labels on top of all boxes
        for (HudSlots.Element e : shown()) {
            boolean sel = e.id.equals(selected);
            if (!sel && hover != e) continue;
            float[] r = finalRect(e);
            if (r != null) label(ctx, e, r);
        }

        // snap guides
        if (dragging != null) {
            // the screen centre is always shown faintly while dragging, so it is easy to find
            if (!centreX) Ui.rect(ctx, width / 2, 0, 1, height, Theme.argb(0.18f, 0xFFFFFF));
            if (!centreY) Ui.rect(ctx, 0, height / 2, width, 1, Theme.argb(0.18f, 0xFFFFFF));
            HudSlots.Element de = HudSlots.element(dragging);
            float[] dr = de == null ? null : finalRect(de);
            if ((centreX || centreY) && dr != null) {
                String c = centreX && centreY ? "Centre" : centreX ? "Centred" : "Middle height";
                float ly = dr[1] - 11 < 2 ? dr[1] + dr[3] + 3 : dr[1] - 11;
                Ui.textCentered(ctx, textRenderer, c, dr[0] + dr[2] / 2f, ly, 1f, Theme.opaque(Theme.ACCENT_LIGHT));
            }
            if (guideX != null) Ui.rect(ctx, guideX, 0, 1, height, Theme.argb(0.8f, Theme.ACCENT));
            if (guideY != null) Ui.rect(ctx, 0, guideY, width, 1, Theme.argb(0.8f, Theme.ACCENT));
        }

        renderPanel(ctx, mx, my);
        // focus / filter: what is shown (above the panel, so it is never covered)
        String only = HudSlots.editorFocus != null ? nameOf(HudSlots.editorFocus) : HudSlots.editorGroup;
        if (only != null) {
            String t = "Only " + only + " is shown - " + (HudSlots.editorFocus != null ? "double-click empty space to show all" : "change it with \"Show\"");
            int tw = Math.min(width - 8, textRenderer.getWidth(t) + 10);
            int tx = width / 2 - tw / 2, tyy = height - 34;
            Ui.cutRect(ctx, tx, tyy, tw, 13, Theme.opaque(Theme.ACCENT));
            Ui.rect(ctx, tx + 1, tyy + 1, tw - 2, 11, Theme.opaque(Theme.PANEL));
            ctx.drawText(textRenderer, Ui.trim(textRenderer, t, tw - 10), tx + 5, tyy + 3, Theme.opaque(Theme.ACCENT_LIGHT), false);
        }

        ctx.getMatrices().pop();
        hoverSound(mx, my, hover);
    }

    private static String nameOf(String id) {
        HudSlots.Element e = HudSlots.element(id);
        return e == null ? id : e.name;
    }

    private void label(DrawContext ctx, HudSlots.Element e, float[] r) {
        HudLayout.Placement p = layout.placement(e.id);
        String text = e.name;
        if (p != null && p.scale != 1f) text += "  " + Math.round(p.scale * 100) + "%";
        if (effect(e)) text += "  (whole screen)";
        if (p != null && p.hidden) text += "  (hidden)";
        else if (!e.visibleNow()) text += "  (not shown right now)";
        int tw = textRenderer.getWidth(text) + 8;
        int lx = Math.max(0, Math.min(width - tw, Math.round(r[0]) - 1));
        int ly = Math.round(r[1]) - 14;
        if (ly < 0) ly = Math.round(r[1] + r[3]) + 2;
        Ui.cutRect(ctx, lx, ly, tw, 12, Theme.opaque(Theme.PANEL_BORDER));
        Ui.rect(ctx, lx + 1, ly + 1, tw - 2, 10, Theme.opaque(Theme.PANEL));
        ctx.drawText(textRenderer, text, lx + 4, ly + 2, Theme.opaque(e.id.equals(selected) ? 0xFFFFFF : Theme.TEXT), false);
    }

    private static void outline(DrawContext ctx, int x, int y, int w, int h, int c) {
        Ui.rect(ctx, x + 1, y, w - 2, 1, c);
        Ui.rect(ctx, x + 1, y + h - 1, w - 2, 1, c);
        Ui.rect(ctx, x, y + 1, 1, h - 2, c);
        Ui.rect(ctx, x + w - 1, y + 1, 1, h - 2, c);
    }

    private static void dashed(DrawContext ctx, int x, int y, int w, int h, int c) {
        for (int i = 1; i < w - 1; i += 4) {
            int len = Math.min(2, w - 1 - i);
            Ui.rect(ctx, x + i, y, len, 1, c);
            Ui.rect(ctx, x + i, y + h - 1, len, 1, c);
        }
        for (int i = 1; i < h - 1; i += 4) {
            int len = Math.min(2, h - 1 - i);
            Ui.rect(ctx, x, y + i, 1, len, c);
            Ui.rect(ctx, x + w - 1, y + i, 1, len, c);
        }
    }

    private void renderPanel(DrawContext ctx, int mx, int my) {
        clampPanel();
        int ph = panelH();
        Ui.panel(ctx, panelX, panelY, PANEL_W, ph, 1f);
        // title bar (drag handle)
        Ui.rect(ctx, panelX + 1, panelY + 1, PANEL_W - 2, 18, Theme.opaque(Theme.PANEL_LIGHT));
        Icons.draw(ctx, Icons.MOVE, panelX + 6, panelY + 5, Theme.opaque(Theme.ACCENT_LIGHT));
        ctx.drawText(textRenderer, "HUD EDITOR", panelX + 19, panelY + 6, Theme.opaque(0xFFFFFF), false);
        boolean colHover = Ui.inside(mx, my, panelX + PANEL_W - 17, panelY + 3, 14, 14);
        Icons.drawCentered(ctx, collapsed ? Icons.TRI_RIGHT : Icons.TRI_DOWN, panelX + PANEL_W - 10, panelY + 10,
                Theme.opaque(colHover ? 0xFFFFFF : Theme.TEXT_DIM));
        if (collapsed) return;

        buildButtons();
        for (DarkButton b : buttons) b.render(ctx, textRenderer, mx, my);

        int ty = panelY + HINTS_Y;
        for (String h : HINTS) {
            ctx.drawText(textRenderer, Ui.trim(textRenderer, h, PANEL_W - 12), panelX + 7, ty, Theme.opaque(Theme.TEXT_MUTED), false);
            ty += 10;
        }
        ty += 6;
        Ui.rect(ctx, panelX + 6, ty - 3, PANEL_W - 12, 1, Theme.opaque(Theme.PANEL_BORDER));

        // element list
        int listTop = ty, listBottom = panelY + ph - 4;
        int content = listContent();
        listScroll = Math.max(0, Math.min(Math.max(0, content - (listBottom - listTop)), listScroll));
        ctx.enableScissor(panelX + 1, listTop, panelX + PANEL_W - 1, listBottom);
        int ry = listTop - Math.round(listScroll);
        String group = null;
        for (HudSlots.Element e : listed()) {
            if (!e.group.equals(group)) {
                group = e.group;
                ctx.drawText(textRenderer, Ui.trim(textRenderer, group.toUpperCase(), PANEL_W - 16), panelX + 7, ry + 3,
                        Theme.opaque(Theme.TEXT_MUTED), false);
                ry += 14;
            }
            HudLayout.Placement p = layout.placement(e.id);
            boolean sel = e.id.equals(selected);
            boolean rowHover = my >= listTop && my < listBottom && Ui.inside(mx, my, panelX + 2, ry, PANEL_W - 8, ROW);
            if (sel || rowHover) {
                Ui.rect(ctx, panelX + 2, ry, PANEL_W - 8, ROW, Theme.opaque(sel ? Theme.darken(Theme.ACCENT, 0.55f) : Theme.ROW_HOVER));
            }
            boolean hidden = p != null && p.hidden;
            boolean eyeHover = rowHover && mx < panelX + 20;
            Icons.drawCentered(ctx, hidden ? Icons.EYE_OFF : Icons.EYE, panelX + 12, ry + 8,
                    Theme.opaque(eyeHover ? 0xFFFFFF : hidden ? Theme.CONFLICT : Theme.TEXT_DIM));
            int nameColor = sel ? 0xFFFFFF : e.visibleNow() && !HudSlots.editorHides(e.id) ? Theme.TEXT : Theme.TEXT_MUTED;
            String name = Ui.trim(textRenderer, e.name + (effect(e) ? " (screen)" : ""), PANEL_W - 42);
            ctx.drawText(textRenderer, name, panelX + 21, ry + 4, Theme.opaque(nameColor), false);
            if (p != null && !p.isDefault()) {
                Ui.rect(ctx, panelX + PANEL_W - 14, ry + 6, 4, 4, Theme.opaque(Theme.ACCENT));
            }
            ry += ROW;
            for (String[] sr : subRows(e.id)) {
                boolean subHover = my >= listTop && my < listBottom && Ui.inside(mx, my, panelX + 2, ry, PANEL_W - 8, SUB);
                if (subHover) Ui.rect(ctx, panelX + 2, ry, PANEL_W - 8, SUB, Theme.opaque(Theme.ROW_HOVER));
                Ui.rect(ctx, panelX + 14, ry, 1, SUB, Theme.opaque(Theme.PANEL_BORDER));
                if (sr[0].equals("width")) {
                    int w = panelWidth(e.id);
                    ctx.drawText(textRenderer, "Width " + w, panelX + 21, ry + 3, Theme.opaque(Theme.TEXT_DIM), false);
                    int bx = panelX + PANEL_W - 40;
                    for (int i = 0; i < 2; i++) {
                        boolean bh = subHover && mx >= bx + i * 16 && mx < bx + i * 16 + 14;
                        Ui.rect(ctx, bx + i * 16, ry + 1, 14, SUB - 2, Theme.opaque(bh ? Theme.ACCENT : Theme.PANEL_LIGHT));
                        Ui.textCentered(ctx, textRenderer, i == 0 ? "-" : "+", bx + i * 16 + 7, ry + 3, 1f, Theme.opaque(0xFFFFFF));
                    }
                } else {
                    boolean shown = dev.pox.poxhotbar.core.PoxPanel.rowShown(e.id, sr[0]);
                    Icons.drawCentered(ctx, shown ? Icons.EYE : Icons.EYE_OFF, panelX + 24, ry + 6,
                            Theme.opaque(subHover && mx < panelX + 32 ? 0xFFFFFF : shown ? Theme.TEXT_DIM : Theme.CONFLICT));
                    ctx.drawText(textRenderer, Ui.trim(textRenderer, sr[1], PANEL_W - 46), panelX + 33, ry + 3,
                            Theme.opaque(shown ? Theme.TEXT_DIM : Theme.TEXT_MUTED), false);
                }
                ry += SUB;
            }
        }
        ctx.disableScissor();
        if (content > listBottom - listTop) {
            int area = listBottom - listTop;
            int barH = Math.max(10, area * area / content);
            int barY = listTop + Math.round((area - barH) * (listScroll / Math.max(1, content - area)));
            Ui.rect(ctx, panelX + PANEL_W - 4, listTop, 2, area, Theme.opaque(Theme.PANEL_LIGHT));
            Ui.rect(ctx, panelX + PANEL_W - 4, barY, 2, barH, Theme.opaque(Theme.TEXT_MUTED));
        }
    }

    /** Element of the list row under the mouse; [0] = element id or null, [1] = "eye" when the eye was hit. */
    private String[] listHit(double mx, double my) {
        if (collapsed) return null;
        int ty = panelY + HINTS_Y + HINTS.length * 10 + 6;
        int listTop = ty, listBottom = panelY + panelH() - 4;
        if (my < listTop || my >= listBottom || mx < panelX + 2 || mx >= panelX + PANEL_W - 6) return null;
        float ry = listTop - listScroll;
        String group = null;
        for (HudSlots.Element e : listed()) {
            if (!e.group.equals(group)) {
                group = e.group;
                ry += 14;
            }
            if (my >= ry && my < ry + ROW) return new String[]{e.id, mx < panelX + 20 ? "eye" : "row"};
            ry += ROW;
            for (String[] sr : subRows(e.id)) {
                if (my >= ry && my < ry + SUB) {
                    if (sr[0].equals("width")) {
                        int bx = panelX + PANEL_W - 40;
                        String what = mx >= bx && mx < bx + 14 ? "narrower" : mx >= bx + 16 && mx < bx + 30 ? "wider" : "none";
                        return new String[]{e.id, what, "width"};
                    }
                    return new String[]{e.id, "panelrow", sr[0]};
                }
                ry += SUB;
            }
        }
        return null;
    }

    private void hoverSound(int mx, int my, HudSlots.Element hover) {
        String id = null;
        for (int i = 0; i < buttons.size(); i++) {
            if (!collapsed && buttons.get(i).contains(mx, my) && buttons.get(i).isEnabled()) id = "b" + i;
        }
        if (id == null) {
            String[] hit = listHit(mx, my);
            if (hit != null) id = "l" + hit[0];
        }
        if (id == null && hover != null && dragging == null) id = "e" + hover.id;
        if (id != null && !id.equals(lastHover)) Sounds.hover(false);
        lastHover = id;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (overPanel(mx, my)) {
            if (Ui.inside(mx, my, panelX + PANEL_W - 17, panelY + 3, 14, 14)) {
                collapsed = !collapsed;
                Sounds.key();
                return true;
            }
            if (my < panelY + 20) {
                draggingPanel = true;
                panelGrabX = (int) mx - panelX;
                panelGrabY = (int) my - panelY;
                return true;
            }
            if (!collapsed) {
                if (button == 1 && buttons.size() > 4 && buttons.get(4).contains(mx, my)) {
                    cycleGroup(-1); // the mod filter backwards
                    Sounds.key();
                    return true;
                }
                for (DarkButton b : buttons) {
                    if (b.click(mx, my)) {
                        Sounds.key();
                        return true;
                    }
                }
                String[] hit = listHit(mx, my);
                if (hit != null && hit.length > 2) {
                    if (hit[1].equals("narrower")) changeWidth(hit[0], -dev.pox.poxhotbar.core.PoxPanel.UNIT);
                    else if (hit[1].equals("wider")) changeWidth(hit[0], dev.pox.poxhotbar.core.PoxPanel.UNIT);
                    else if (hit[1].equals("panelrow"))
                        dev.pox.poxhotbar.core.PoxPanel.setRowShown(hit[0], hit[2], !dev.pox.poxhotbar.core.PoxPanel.rowShown(hit[0], hit[2]));
                    Sounds.key();
                    return true;
                }
                if (hit != null) {
                    if (hit[1].equals("eye")) {
                        toggleHidden(hit[0]);
                    } else if (button == 1) {
                        reset(hit[0]);
                    } else {
                        if (doubleClick(hit[0])) toggleFocus(hit[0]);
                        selected = hit[0];
                    }
                    Sounds.key();
                }
            }
            return true;
        }
        HudSlots.Element e = elementAt(mx, my);
        if (e == null) {
            if (button == 0 && doubleClick(EMPTY)) HudSlots.editorFocus = null; // everything shows again
            selected = null;
            return true;
        }
        if (button == 0 && doubleClick(e.id)) toggleFocus(e.id);
        selected = e.id;
        if (button == 1) {
            reset(e.id);
            Sounds.key();
            return true;
        }
        if (button == 0) {
            float[] r = finalRect(e);
            pushUndo();
            dragging = e.id;
            grabX = (float) mx - r[0];
            grabY = (float) my - r[1];
            Sounds.mouse();
        }
        return true;
    }

    /** A second left click on the same thing within 350 ms. */
    private boolean doubleClick(String on) {
        long now = Util.getMeasuringTimeMs();
        boolean dbl = on.equals(lastClickOn) && now - lastClickAt < 350;
        lastClickAt = dbl ? 0 : now;
        lastClickOn = on;
        return dbl;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingPanel) {
            panelX = (int) mx - panelGrabX;
            panelY = (int) my - panelGrabY;
            clampPanel();
            return true;
        }
        if (dragging == null) return false;
        HudSlots.Element e = HudSlots.element(dragging);
        float[] r = e == null ? null : finalRect(e);
        if (r == null) return false;
        float x = (float) mx - grabX, y = (float) my - grabY;
        // keep at least a corner on the screen
        x = Math.max(-r[2] + 8, Math.min(width - 8, x));
        y = Math.max(-r[3] + 8, Math.min(height - 8, y));
        float[] s = snap(e, x, y, r[2], r[3]);
        moveTo(e, s[0], s[1]);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingPanel = false;
        if (dragging != null) {
            dragging = null;
            guideX = null;
            guideY = null;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (overPanel(mx, my)) {
            listScroll -= (float) (vertical * ROW * 2);
            return true;
        }
        HudSlots.Element e = elementAt(mx, my);
        if (e == null && selected != null) e = HudSlots.element(selected);
        if (e == null || vertical == 0) return true;
        long now = Util.getMeasuringTimeMs();
        if (now - lastScroll > 600) pushUndo(); // one undo step per scroll gesture
        lastScroll = now;
        if (hasAltDown() && dev.pox.poxhotbar.core.PoxPanel.isPanel(e.id)) changeWidth(e.id, (int) Math.signum(vertical) * dev.pox.poxhotbar.core.PoxPanel.UNIT);
        else rescale(e, (float) Math.signum(vertical) * (hasShiftDown() ? 0.01f : 0.05f));
        selected = e.id;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scancode, int mods) {
        boolean ctrl = (mods & (2 | 8)) != 0;
        if (key == K_ESC || key == K_ENTER || key == K_KP_ENTER) {
            close();
            return true;
        }
        if (ctrl && key == K_Z) {
            undo();
            return true;
        }
        HudSlots.Element e = selected == null ? null : HudSlots.element(selected);
        if (e == null) return true;
        int step = hasShiftDown() ? 10 : 1;
        float[] r = finalRect(e);
        switch (key) {
            case K_LEFT, K_RIGHT, K_UP, K_DOWN -> {
                if (r == null) return true;
                pushUndo();
                float dx = key == K_LEFT ? -step : key == K_RIGHT ? step : 0;
                float dy = key == K_UP ? -step : key == K_DOWN ? step : 0;
                moveTo(e, r[0] + dx, r[1] + dy);
            }
            case K_C -> {
                // C: exactly centred left / right, Shift+C: up / down
                if (r == null) return true;
                pushUndo();
                if (hasShiftDown()) moveTo(e, r[0], height / 2f - r[3] / 2f);
                else moveTo(e, width / 2f - r[2] / 2f, r[1]);
            }
            case K_H -> toggleHidden(e.id);
            case K_R, K_DELETE, K_BACKSPACE -> reset(e.id);
            default -> {
            }
        }
        return true;
    }
}

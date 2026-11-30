package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.PoxKeyAtlasClient;
import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import dev.pox.poxkeyatlas.api.Assignment;
import dev.pox.poxkeyatlas.api.AtlasPage;
import dev.pox.poxkeyatlas.api.PoxKeyAtlasApi;
import dev.pox.poxkeyatlas.api.PageContext;
import dev.pox.poxkeyatlas.binding.BindingIndex;
import dev.pox.poxkeyatlas.binding.Combos;
import dev.pox.poxkeyatlas.layout.KeyDef;
import dev.pox.poxkeyatlas.layout.KeyLegends;
import dev.pox.poxkeyatlas.layout.KeyLegends.LegendSet;
import dev.pox.poxkeyatlas.layout.KeyboardLayout;
import dev.pox.poxkeyatlas.layout.LayoutManager;
import dev.pox.poxkeyatlas.layout.MouseLayout;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The keybind atlas: a keyboard and mouse showing what every key does. */
public class AtlasScreen extends Screen {
    static final int TOOLBAR_H = 30;
    static final int BOTTOM_H = 26;
    static final int SIDE_TOP = 0, SIDE_BOTTOM = 1, SIDE_LEFT = 2, SIDE_RIGHT = 3;
    static final String FILTER_CONFLICTS = "#conflicts";

    private static int rememberedPage = 0;

    final Screen parent;
    final PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
    final BindingIndex index = new BindingIndex();

    final List<VKey> keys = new ArrayList<>();
    final List<Group> groups = new ArrayList<>();
    final List<Label> labels = new ArrayList<>();
    final List<Chip> chips = new ArrayList<>();
    final Map<Long, Integer> pageOfId = new HashMap<>();
    final Map<Long, Long> flashes = new HashMap<>();
    final List<IconButton> toolbar = new ArrayList<>();
    IconButton prevPage, nextPage, filterButton;

    LegendSet legendSet = LegendSet.AUTO;
    int page = rememberedPage;
    int unit = 20;
    int chipsY;
    int chipOverflow;
    boolean pageHasExtraKeys;
    float focus;
    VKey lastHovered;
    long pageAnimAt;
    int pageAnimDir;
    long lastWheelPage;
    long lastFrame;
    String locateText;
    long locateAt;
    String filterMod;

    final List<AtlasPage> addonPages = PoxKeyAtlasApi.createPages();
    final Map<Long, List<Assignment>> extrasByKey = new HashMap<>();
    final PageCtx pageCtx = new PageCtx();
    AtlasPage activePage;

    KeyPopup popup;
    SettingsPanel settings;
    FilterPanel filter;

    public AtlasScreen(Screen parent) {
        super(Text.translatable("poxkeyatlas.title"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ model

    static final class Group {
        final List<VKey> keys = new ArrayList<>();
        boolean mouse;
        int x, y, x2, y2;

        void computeBounds() {
            x = Integer.MAX_VALUE;
            y = Integer.MAX_VALUE;
            x2 = Integer.MIN_VALUE;
            y2 = Integer.MIN_VALUE;
            for (VKey k : keys) {
                x = Math.min(x, k.x);
                y = Math.min(y, k.y);
                x2 = Math.max(x2, k.right());
                y2 = Math.max(y2, k.bottom());
                if (k.w2 > 0) {
                    x = Math.min(x, k.x2);
                    y = Math.min(y, k.y2);
                }
            }
        }
    }

    static final class VKey {
        KeyDef def;
        Group group;
        int x, y, w, h;
        int x2, y2, w2, h2;
        String legend = "";
        InputUtil.Key inputKey;
        long id = Long.MIN_VALUE;
        long altId = Long.MIN_VALUE;
        List<KeyBinding> binds = List.of();
        List<Assignment> extras = List.of();
        boolean conflict;
        float hover;

        int count() {
            return binds.size() + extras.size();
        }

        boolean any() {
            return !binds.isEmpty() || !extras.isEmpty();
        }
        Mask mask;
        List<Mask> panels = List.of();

        boolean contains(double mx, double my) {
            if (mask != null) {
                return mask.contains(mx, my);
            }
            if (Ui.inside(mx, my, x, y, w, h)) {
                return true;
            }
            return w2 > 0 && Ui.inside(mx, my, x2, y2, w2, h2);
        }

        boolean matchesId(long other) {
            return other == id || (altId != Long.MIN_VALUE && other == altId);
        }

        int right() {
            return w2 > 0 ? Math.max(x + w, x2 + w2) : x + w;
        }

        int bottom() {
            return w2 > 0 ? Math.max(y + h, y2 + h2) : y + h;
        }

        float cx() {
            return x + w / 2f;
        }

        float cy() {
            return y + h / 2f;
        }
    }

    static final class Label {
        VKey key;
        int side;
        int x, y, w, h;
        List<String> lines = new ArrayList<>();

        boolean contains(double mx, double my) {
            return Ui.inside(mx, my, x, y, w, h);
        }
    }

    static final class Chip {
        long id;
        InputUtil.Key key;
        List<KeyBinding> binds;
        String legend;
        String text;
        int x, y, w, h;

        boolean contains(double mx, double my) {
            return Ui.inside(mx, my, x, y, w, h);
        }
    }

    // ------------------------------------------------------------------ setup

    @Override
    protected void init() {
        KeyLegends.clearCache();
        if (!cfg.detected) {
            autoDetect();
            cfg.detected = true;
            cfg.save();
        }
        popup = null; // init() cleared all children, including the popup's search field
        if (settings != null) {
            settings = new SettingsPanel(this);
        }
        if (filter != null) {
            filter = new FilterPanel(this);
        }
        buildToolbar();
        pageCtx.fields.clear(); // init() removed all children
        if (page >= 2 && page - 2 < addonPages.size()) {
            activePage = addonPages.get(page - 2);
            activePage.init(pageCtx, 12, TOOLBAR_H + 4, width - 24, height - TOOLBAR_H - BOTTOM_H - 8);
        } else {
            activePage = null;
            if (page >= 2) page = 0;
        }
        rebuild();
    }

    int pageCount() {
        return 2 + addonPages.size();
    }

    /** First start: guess ISO vs ANSI from the system keyboard layout. */
    private void autoDetect() {
        String y = KeyLegends.systemName(GLFW.GLFW_KEY_Y);
        String q = KeyLegends.systemName(GLFW.GLFW_KEY_Q);
        if ("Z".equals(y) || "A".equals(q)) {
            cfg.iso = true; // QWERTZ and AZERTY boards are ISO boards
        }
    }

    private void buildToolbar() {
        toolbar.clear();
        // odd sizes so the odd-sized pixel icons sit exactly in the middle
        toolbar.add(new IconButton(6, 6, 19, Icons.CLOSE, "Close", () -> false, () -> true, this::close));
        int x = width - 25;
        toolbar.add(new IconButton(x, 6, 19, Icons.GEAR, "Settings", () -> settings != null, () -> true, this::toggleSettings));
        x -= 22;
        filterButton = new IconButton(x, 6, 19, Icons.FILTER, "Filter", () -> filter != null || filterMod != null, () -> true, this::toggleFilter);
        toolbar.add(filterButton);
        x -= 22;
        // the HUD editor lives in PoxHud now; the button is shown when it is installed
        if (dev.pox.poxkeyatlas.core.PoxHud.editorAvailable()) {
            toolbar.add(new IconButton(x, 6, 19, Icons.MOVE, "Move HUD", () -> false, () -> true,
                    () -> dev.pox.poxkeyatlas.core.PoxHud.openEditor(this)));
        }
        prevPage = new IconButton(width / 2 - 52, height - 21, 16, Icons.ARROW_LEFT, "Previous page", () -> false, () -> page > 0, () -> setPage(page - 1));
        nextPage = new IconButton(width / 2 + 36, height - 21, 16, Icons.ARROW_RIGHT, "Next page", () -> false, () -> page < pageCount() - 1, () -> setPage(page + 1));
    }

    void setPage(int p) {
        int target = Math.max(0, Math.min(pageCount() - 1, p));
        if (target != page) {
            pageAnimAt = Util.getMeasuringTimeMs();
            pageAnimDir = target > page ? 1 : -1;
        }
        if (activePage != null) {
            activePage.hide();
            pageCtx.clear();
            activePage = null;
        }
        page = Math.max(0, Math.min(pageCount() - 1, p));
        rememberedPage = page;
        closePopup();
        if (page >= 2) {
            activePage = addonPages.get(page - 2);
            activePage.init(pageCtx, 12, TOOLBAR_H + 4, width - 24, height - TOOLBAR_H - BOTTOM_H - 8);
        }
        rebuild();
    }

    /** Recomputes every key position and label. Call after any change to settings or bindings. */
    void rebuild() {
        keys.clear();
        groups.clear();
        labels.clear();
        chips.clear();
        pageOfId.clear();
        legendSet = LegendSet.parse(cfg.legends);

        KeyboardLayout layout = LayoutManager.current();
        List<KeyDef> main = new ArrayList<>();
        List<KeyDef> extra = new ArrayList<>();
        for (KeyDef d : layout.keys) {
            (d.section == 1 ? extra : main).add(d);
        }
        List<KeyDef> mouse = MouseLayout.build(cfg.mouseButtons);
        registerPage(main, 0);
        registerPage(extra, 1);
        registerPage(mouse, 1);
        pageHasExtraKeys = !extra.isEmpty();

        extrasByKey.clear();
        for (Assignment a : PoxKeyAtlasApi.assignments()) {
            if (a.key() != null && a.key().getCode() != InputUtil.UNKNOWN_KEY.getCode()) {
                extrasByKey.computeIfAbsent(BindingIndex.keyId(a.key()), k -> new ArrayList<>()).add(a);
            }
        }
        if (page >= 2) {
            return; // add-on page: no keyboard
        }

        List<List<KeyDef>> pageGroups = new ArrayList<>();
        if (page == 0) {
            if (!main.isEmpty()) {
                pageGroups.add(main);
            }
        } else {
            if (!extra.isEmpty()) {
                pageGroups.add(extra);
            }
            pageGroups.add(mouse);
        }

        buildChips();
        int chipsH = chips.isEmpty() ? 0 : 18;

        // Lay groups side by side in unit space, bottom-aligned
        int n = pageGroups.size();
        float[][] bb = new float[n][];
        float maxH = 0;
        for (int i = 0; i < n; i++) {
            bb[i] = KeyboardLayout.bounds(pageGroups.get(i));
            maxH = Math.max(maxH, bb[i][3] - bb[i][1]);
        }
        float[] offX = new float[n];
        float[] offY = new float[n];
        float cursor = 0;
        for (int i = 0; i < n; i++) {
            offX[i] = cursor - bb[i][0];
            offY[i] = (maxH - (bb[i][3] - bb[i][1])) - bb[i][1];
            cursor += (bb[i][2] - bb[i][0]) + 1.5f;
        }
        float totalW = Math.max(1f, cursor - 1.5f);
        float totalH = Math.max(1f, maxH);

        // Biggest key size that fits. The callout labels around the keyboard are always off (owner 2026-11-30:
        // too cluttered); a key's bindings show on hover / click.
        int[][] attempts = new int[][]{{0, 0, 0}};
        int lines = 0, lanes = 0, side = 0, band = 0, u = 8;
        for (int[] a : attempts) {
            int laneH = a[0] * 10 + 5;
            int bd = a[1] == 0 ? 0 : a[1] * laneH + 8;
            int availW = width - 24 - 2 * a[2];
            int availH = height - TOOLBAR_H - BOTTOM_H - chipsH - 2 * bd;
            int cand = (int) Math.floor(Math.min(availW / totalW, availH / totalH) * cfg.sizeFactor);
            lines = a[0];
            lanes = a[1];
            side = a[2];
            band = bd;
            u = cand;
            if (cand >= 16) {
                break;
            }
        }
        u = Math.max(6, Math.min(64, u));
        unit = u;
        int availH = height - TOOLBAR_H - BOTTOM_H - chipsH - 2 * band;
        int pxW = Math.round(totalW * u);
        int pxH = Math.round(totalH * u);
        int ox = (width - pxW) / 2;
        int oy = TOOLBAR_H + band + Math.max(0, (availH - pxH) / 2);
        int gap = Math.max(1, Math.round(u / 14f));

        for (int i = 0; i < n; i++) {
            Group g = new Group();
            g.mouse = pageGroups.get(i) == mouse;
            for (KeyDef d : pageGroups.get(i)) {
                VKey vk = makeVKey(d, offX[i], offY[i], ox, oy, u, gap);
                vk.group = g;
                g.keys.add(vk);
                keys.add(vk);
            }
            if (g.mouse) {
                shapeMouse(g, u);
            }
            g.computeBounds();
            groups.add(g);
        }

        chipsY = height - BOTTOM_H - chipsH + 2;
        layoutChips();
        if (lines > 0 && !keys.isEmpty()) {
            placeLabels(lines, lanes, side, lines * 10 + 5);
        }
    }

    /** Replaces the mouse's bounding boxes with real shapes that follow the body outline. */
    private void shapeMouse(Group g, int u) {
        VKey bodyKey = null;
        for (VKey vk : g.keys) {
            if (vk.def.isDeco()) {
                bodyKey = vk;
            }
        }
        if (bodyKey == null) {
            return;
        }
        if (bodyKey.w % 2 == 1) {
            bodyKey.w -= 1; // even width keeps body, groove and cable on the same centre line
        }
        MouseShapes.Style style = MouseShapes.Style.parse(cfg.mouseStyle);
        Mask body = MouseShapes.body(style, bodyKey.x, bodyKey.y, bodyKey.w, bodyKey.h);
        bodyKey.mask = body;
        bodyKey.panels = MouseShapes.panels(style, body, bodyKey.x, bodyKey.y, bodyKey.w, bodyKey.h);
        for (VKey vk : g.keys) {
            if (!vk.def.isMouse()) {
                continue;
            }
            Mask m = MouseShapes.button(style, vk.def.code, body, bodyKey.x, bodyKey.y, bodyKey.w, bodyKey.h, u);
            vk.mask = m;
            vk.x = m.minX();
            vk.y = m.firstRow();
            vk.w = Math.max(1, m.maxX() - vk.x);
            vk.h = Math.max(1, m.lastRow() - vk.y);
        }
    }

    private void registerPage(List<KeyDef> defs, int p) {
        for (KeyDef d : defs) {
            if (!d.isInteractive()) {
                continue;
            }
            InputUtil.Type type = d.isMouse() ? InputUtil.Type.MOUSE : InputUtil.Type.KEYSYM;
            pageOfId.putIfAbsent(BindingIndex.keyId(type, d.code), p);
            if (d.altCode >= 0 && !d.isMouse()) {
                pageOfId.putIfAbsent(BindingIndex.keyId(InputUtil.Type.KEYSYM, d.altCode), p);
            }
        }
    }

    private VKey makeVKey(KeyDef d, float offX, float offY, int ox, int oy, int u, int gap) {
        VKey vk = new VKey();
        vk.def = d;
        int g = d.isDeco() ? 0 : gap;
        float gx = d.x + offX, gy = d.y + offY;
        vk.x = ox + Math.round(gx * u);
        vk.y = oy + Math.round(gy * u);
        vk.w = ox + Math.round((gx + d.w) * u) - vk.x - g;
        vk.h = oy + Math.round((gy + d.h) * u) - vk.y - g;
        if (d.hasExtra()) {
            float ex = d.x2 + offX, ey = d.y2 + offY;
            vk.x2 = ox + Math.round(ex * u);
            vk.y2 = oy + Math.round(ey * u);
            vk.w2 = ox + Math.round((ex + d.w2) * u) - vk.x2 - g;
            vk.h2 = oy + Math.round((ey + d.h2) * u) - vk.y2 - g;
            if (Math.abs(d.y2 - (d.y + d.h)) < 0.01f) {
                vk.h += g; // join the two halves (ISO Enter)
            }
        }
        vk.mask = Mask.rect(vk.x, vk.y, vk.w, vk.h, true);
        if (d.hasExtra()) {
            vk.mask = Mask.union(vk.mask, Mask.rect(vk.x2, vk.y2, vk.w2, vk.h2, true));
        }
        vk.legend = KeyLegends.legendFor(d, legendSet);
        if (d.isInteractive()) {
            vk.inputKey = d.isMouse() ? InputUtil.Type.MOUSE.createFromCode(d.code) : InputUtil.Type.KEYSYM.createFromCode(d.code);
            vk.id = BindingIndex.keyId(vk.inputKey);
            List<KeyBinding> b = new ArrayList<>(index.at(vk.id));
            if (d.altCode >= 0 && !d.isMouse()) {
                vk.altId = BindingIndex.keyId(InputUtil.Type.KEYSYM, d.altCode);
                b.addAll(index.at(vk.altId));
            }
            vk.binds = b;
            List<Assignment> ex = new ArrayList<>(extrasByKey.getOrDefault(vk.id, List.of()));
            if (vk.altId != Long.MIN_VALUE) {
                ex.addAll(extrasByKey.getOrDefault(vk.altId, List.of()));
            }
            vk.extras = ex;
            // a real conflict = two things on the same key with the same extra keys
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (KeyBinding kb : b) {
                if (!seen.add(Combos.signature(kb))) vk.conflict = true;
            }
            for (Assignment a : ex) {
                if (!seen.add(signature(a.modifiers()))) vk.conflict = true;
            }
        }
        return vk;
    }

    static String signature(List<InputUtil.Key> keys) {
        List<String> parts = new ArrayList<>();
        for (InputUtil.Key k : keys) parts.add(k.getTranslationKey());
        java.util.Collections.sort(parts);
        return String.join("+", parts);
    }

    /** Display name of a binding including its key combination, e.g. "Alt + Open Map". */
    String displayName(KeyBinding kb) {
        return Combos.prefix(kb, legendSet) + BindingIndex.name(kb);
    }

    String displayName(Assignment a) {
        return Combos.prefix(a.modifiers(), legendSet) + a.group() + ": " + a.name();
    }

    private void buildChips() {
        for (Map.Entry<Long, List<KeyBinding>> e : index.byKey.entrySet()) {
            if (pageOfId.containsKey(e.getKey()) || e.getValue().isEmpty()) {
                continue;
            }
            Chip c = new Chip();
            c.id = e.getKey();
            c.binds = e.getValue();
            c.key = KeyBindingHelper.getBoundKeyOf(c.binds.get(0));
            c.legend = KeyLegends.shortName(c.key, legendSet);
            chips.add(c);
        }
        chips.sort(Comparator.comparing(c -> c.legend, String.CASE_INSENSITIVE_ORDER));
    }

    private void layoutChips() {
        chipOverflow = 0;
        if (chips.isEmpty()) {
            return;
        }
        int x = 12 + textRenderer.getWidth("Not on this layout:") + 6;
        int limit = width - 12;
        for (Chip c : chips) {
            String first = BindingIndex.name(c.binds.get(0));
            String more = c.binds.size() > 1 ? " +" + (c.binds.size() - 1) : "";
            c.text = c.legend + "  " + Ui.trim(textRenderer, first, 110) + more;
            c.w = textRenderer.getWidth(c.text) + 8;
            c.h = 13;
            c.y = chipsY;
            if (x + c.w > limit - 40) {
                c.w = 0;
                chipOverflow++;
                continue;
            }
            c.x = x;
            x += c.w + 4;
        }
    }

    // ------------------------------------------------------------------ labels

    private void placeLabels(int lines, int lanes, int sideW, int laneH) {
        int kbTop = Integer.MAX_VALUE, kbBottom = Integer.MIN_VALUE;
        for (Group g : groups) {
            kbTop = Math.min(kbTop, g.y);
            kbBottom = Math.max(kbBottom, g.y2);
        }
        List<Label> top = new ArrayList<>();
        List<Label> bottom = new ArrayList<>();
        for (int gi = 0; gi < groups.size(); gi++) {
            Group g = groups.get(gi);
            boolean leftmost = gi == 0;
            boolean rightmost = gi == groups.size() - 1;
            List<Label> left = new ArrayList<>();
            List<Label> right = new ArrayList<>();
            for (VKey vk : g.keys) {
                if (!vk.any() || !matchesFilter(vk)) {
                    continue;
                }
                int side = sideFor(vk, g, leftmost, rightmost);
                int maxW = (side == SIDE_LEFT || side == SIDE_RIGHT) ? sideW - 14 : 124;
                Label lb = makeLabel(vk, side, lines, maxW);
                switch (side) {
                    case SIDE_LEFT -> left.add(lb);
                    case SIDE_RIGHT -> right.add(lb);
                    case SIDE_TOP -> top.add(lb);
                    default -> bottom.add(lb);
                }
            }
            stackSide(left, g.x - 10, true);
            stackSide(right, g.x2 + 10, false);
        }
        placeLanes(top, true, kbTop, lanes, laneH);
        placeLanes(bottom, false, kbBottom, lanes, laneH);
    }

    private int sideFor(VKey vk, Group g, boolean leftmost, boolean rightmost) {
        if (g.mouse) {
            int c = vk.def.code;
            if ((c == 1 || c == 6 || c == 7) && rightmost) {
                return SIDE_RIGHT;
            }
            return c <= 2 || c == 5 ? SIDE_TOP : SIDE_BOTTOM;
        }
        boolean first = true, last = true;
        for (VKey o : g.keys) {
            if (o == vk || Math.abs(o.def.y - vk.def.y) > 0.01f) {
                continue;
            }
            if (o.def.x < vk.def.x) first = false;
            if (o.def.x > vk.def.x) last = false;
        }
        if (first && leftmost && vk.x - g.x <= unit / 2) {
            return SIDE_LEFT;
        }
        if (last && rightmost && g.x2 - vk.right() <= unit / 2) {
            return SIDE_RIGHT;
        }
        return vk.cy() < (g.y + g.y2) / 2f ? SIDE_TOP : SIDE_BOTTOM;
    }

    private Label makeLabel(VKey vk, int side, int lines, int maxW) {
        Label lb = new Label();
        lb.key = vk;
        lb.side = side;
        List<String> names = new ArrayList<>();
        for (KeyBinding kb : vk.binds) {
            names.add(displayName(kb));
        }
        for (Assignment a : vk.extras) {
            names.add(displayName(a));
        }
        int n = names.size();
        if (lines <= 1 || n == 1) {
            String suffix = n > 1 ? " +" + (n - 1) : "";
            lb.lines.add(Ui.trim(textRenderer, names.get(0), maxW - textRenderer.getWidth(suffix)) + suffix);
        } else {
            lb.lines.add(Ui.trim(textRenderer, names.get(0), maxW));
            String suffix = n > 2 ? " +" + (n - 2) : "";
            lb.lines.add(Ui.trim(textRenderer, names.get(1), maxW - textRenderer.getWidth(suffix)) + suffix);
        }
        int w = 0;
        for (String s : lb.lines) {
            w = Math.max(w, textRenderer.getWidth(s));
        }
        lb.w = w + 8;
        lb.h = lb.lines.size() * 10 + 3;
        return lb;
    }

    private void stackSide(List<Label> list, int edgeX, boolean leftSide) {
        if (list.isEmpty()) {
            return;
        }
        list.sort(Comparator.comparingDouble(l -> l.key.cy()));
        int minY = TOOLBAR_H + 2;
        int maxY = (chips.isEmpty() ? height - BOTTOM_H : chipsY - 2) - 2;
        int prev = minY;
        for (Label l : list) {
            l.y = Math.max(prev, Math.round(l.key.cy() - l.h / 2f));
            prev = l.y + l.h + 2;
            l.x = leftSide ? edgeX - l.w : edgeX;
            l.x = Math.max(2, Math.min(width - l.w - 2, l.x));
        }
        int limit = maxY;
        for (int i = list.size() - 1; i >= 0; i--) {
            Label l = list.get(i);
            if (l.y + l.h > limit) {
                l.y = limit - l.h;
            }
            limit = l.y - 2;
        }
        labels.addAll(list);
    }

    private void placeLanes(List<Label> list, boolean isTop, int edge, int lanes, int laneH) {
        list.sort(Comparator.comparingDouble(l -> l.key.cx()));
        List<List<int[]>> occupied = new ArrayList<>();
        for (int i = 0; i < lanes; i++) {
            occupied.add(new ArrayList<>());
        }
        for (Label l : list) {
            int desired = Math.max(4, Math.min(width - 4 - l.w, Math.round(l.key.cx() - l.w / 2f)));
            int bestLane = -1, bestX = 0, bestD = Integer.MAX_VALUE;
            for (int lane = 0; lane < lanes; lane++) {
                Integer x = findSpot(occupied.get(lane), desired, l.w);
                if (x == null) {
                    continue;
                }
                int d = Math.abs(x - desired);
                if (d <= l.w / 2 + 8) {
                    bestLane = lane;
                    bestX = x;
                    bestD = d;
                    break;
                }
                if (d < bestD) {
                    bestD = d;
                    bestLane = lane;
                    bestX = x;
                }
            }
            if (bestLane < 0 || bestD > l.w + 40) {
                continue; // no room: the hover tooltip still shows this key
            }
            l.x = bestX;
            l.y = isTop ? edge - 6 - bestLane * laneH - l.h : edge + 6 + bestLane * laneH;
            occupied.get(bestLane).add(new int[]{bestX, bestX + l.w});
            labels.add(l);
        }
    }

    private Integer findSpot(List<int[]> occupied, int desired, int w) {
        List<Integer> candidates = new ArrayList<>();
        candidates.add(desired);
        for (int[] o : occupied) {
            candidates.add(o[1] + 4);
            candidates.add(o[0] - 4 - w);
        }
        Integer best = null;
        int bestD = Integer.MAX_VALUE;
        for (int c : candidates) {
            if (c < 4 || c + w > width - 4) {
                continue;
            }
            boolean free = true;
            for (int[] o : occupied) {
                if (c < o[1] + 4 && c + w > o[0] - 4) {
                    free = false;
                    break;
                }
            }
            int d = Math.abs(c - desired);
            if (free && d < bestD) {
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ state changes

    void onBindingsChanged() {
        index.rebuild();
        rebuild();
    }

    void onSettingsChanged() {
        cfg.save();
        KeyLegends.clearCache();
        rebuild();
    }

    boolean matchesFilter(VKey vk) {
        if (filterMod == null) {
            return true;
        }
        if (FILTER_CONFLICTS.equals(filterMod)) {
            return vk.conflict;
        }
        for (KeyBinding kb : vk.binds) {
            if (filterMod.equals(index.modOf(kb))) {
                return true;
            }
        }
        return false;
    }

    private void toggleSettings() {
        filter = null;
        settings = settings == null ? new SettingsPanel(this) : null;
    }

    private void toggleFilter() {
        settings = null;
        filter = filter == null ? new FilterPanel(this) : null;
    }

    void openPopup(InputUtil.Key key, List<Long> ids, String legend, int ax, int ay, int aw, int ah) {
        closePopup();
        settings = null;
        filter = null;
        popup = new KeyPopup(this, key, ids, legend, ax, ay, aw, ah);
        addSelectableChild(popup.search);
        setFocused(null); // the search bar only takes input after it has been clicked
    }

    void closePopup() {
        if (popup != null) {
            remove(popup.search);
            popup = null;
            setFocused(null);
        }
    }

    void focusField(TextFieldWidget field) {
        setFocused(field);
    }

    private void openPopupFor(VKey vk) {
        List<Long> ids = new ArrayList<>();
        ids.add(vk.id);
        if (vk.altId != Long.MIN_VALUE) {
            ids.add(vk.altId);
        }
        openPopup(vk.inputKey, ids, vk.legend, vk.x, vk.y, vk.w, vk.h);
    }

    @Override
    public void close() {
        if (activePage != null) {
            activePage.hide();
        }
        cfg.save();
        if (client != null) {
            client.setScreen(parent);
        }
    }

    // ------------------------------------------------------------------ input

    VKey findKey(double mx, double my) {
        for (int i = keys.size() - 1; i >= 0; i--) {
            VKey vk = keys.get(i);
            if (vk.def.isInteractive() && vk.contains(mx, my)) {
                return vk;
            }
        }
        for (Label l : labels) {
            if (l.contains(mx, my)) {
                return l.key;
            }
        }
        return null;
    }

    private Chip findChip(double mx, double my) {
        for (Chip c : chips) {
            if (c.w > 0 && c.contains(mx, my)) {
                return c;
            }
        }
        return null;
    }

    private VKey keyById(long id) {
        for (VKey vk : keys) {
            if (vk.def.isInteractive() && vk.matchesId(id)) {
                return vk;
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (popup != null) {
            if (popup.capturing()) {
                popup.captureMouse(button); // mouse buttons can be part of a combination too
                return true;
            }
            if (popup.contains(mx, my)) {
                popup.mouseClicked(mx, my, button);
                return true;
            }
            closePopup();
            // fall through: clicking another key opens its popup straight away
        }
        if (settings != null) {
            if (settings.contains(mx, my)) {
                settings.mouseClicked(mx, my, button);
                return true;
            }
            settings = null;
            if (toolbar.get(1).contains(mx, my)) {
                return true;
            }
        }
        if (filter != null) {
            if (filter.contains(mx, my)) {
                filter.mouseClicked(mx, my, button);
                return true;
            }
            filter = null;
            if (filterButton.contains(mx, my)) {
                return true;
            }
        }
        for (IconButton b : toolbar) {
            if (b.click(mx, my)) {
                return true;
            }
        }
        if (prevPage.click(mx, my) || nextPage.click(mx, my)) {
            return true;
        }
        if (activePage != null) {
            if (!activePage.mouseClicked(mx, my, button)) {
                setFocused(null);
            }
            return true;
        }
        VKey vk = findKey(mx, my);
        if (vk != null) {
            if (vk.def.isMouse()) {
                Sounds.mouse();
            } else {
                Sounds.key();
            }
            openPopupFor(vk);
            return true;
        }
        Chip chip = findChip(mx, my);
        if (chip != null) {
            if (chip.key != null && chip.key.getCategory() == InputUtil.Type.MOUSE) {
                Sounds.mouse();
            } else {
                Sounds.key();
            }
            openPopup(chip.key, List.of(chip.id), chip.legend, chip.x, chip.y, chip.w, chip.h);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (settings != null && settings.mouseDragged(mx, my)) {
            return true;
        }
        if (activePage != null && activePage.mouseDragged(mx, my, button)) {
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (popup != null && popup.capturing()) {
            popup.captureRelease(-1, -1);
            return true;
        }
        if (settings != null && settings.mouseReleased()) {
            return true;
        }
        if (activePage != null && activePage.mouseReleased(mx, my, button)) {
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (popup != null && popup.contains(mx, my)) {
            popup.mouseScrolled(mx, my, vertical);
            return true;
        }
        if (settings != null && settings.contains(mx, my)) {
            settings.mouseScrolled(vertical);
            return true;
        }
        if (filter != null && filter.contains(mx, my)) {
            filter.mouseScrolled(vertical);
            return true;
        }
        if (activePage != null && activePage.mouseScrolled(mx, my, vertical)) {
            return true;
        }
        // mouse wheel flips through the pages
        long now = Util.getMeasuringTimeMs();
        if (vertical != 0 && now - lastWheelPage > 180) {
            int next = page + (vertical < 0 ? 1 : -1);
            if (next >= 0 && next < pageCount()) {
                lastWheelPage = now;
                Sounds.hover(false);
                setPage(next);
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (popup != null && popup.capturing()) {
            popup.captureKey(keyCode, scanCode);
            return true;
        }
        if (activePage != null && popup == null && settings == null && filter == null
                && (keyCode != GLFW.GLFW_KEY_ESCAPE || activePage.capturesEscape())) {
            if (activePage.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            Element f = getFocused();
            if (f != null && keyCode != GLFW.GLFW_KEY_ESCAPE) {
                return f.keyPressed(keyCode, scanCode, modifiers);
            }
            if (keyCode != GLFW.GLFW_KEY_ESCAPE) {
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (activePage != null && getFocused() != null) {
                setFocused(null);
            } else if (popup != null) {
                closePopup();
            } else if (settings != null || filter != null) {
                settings = null;
                filter = null;
            } else {
                close();
            }
            return true;
        }
        if (popup != null) {
            if (popup.search.isFocused()) {
                popup.search.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }
        KeyBinding open = PoxKeyAtlasClient.openKey();
        if (open != null && !open.isUnbound() && open.matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        locate(keyCode);
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (popup != null && popup.capturing()) {
            popup.captureRelease(keyCode, scanCode);
            return true;
        }
        if (activePage != null && activePage.keyReleased(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (popup != null) {
            return !popup.capturing() && popup.search.isFocused() && popup.search.charTyped(chr, modifiers);
        }
        if (activePage != null) {
            if (activePage.charTyped(chr, modifiers)) {
                return true;
            }
            Element f = getFocused();
            return f != null && f.charTyped(chr, modifiers);
        }
        return super.charTyped(chr, modifiers);
    }

    /** "Press any key to find it": flashes the key and switches to its page. */
    private void locate(int keyCode) {
        long id = BindingIndex.keyId(InputUtil.Type.KEYSYM, keyCode);
        String legend = KeyLegends.legendForCode(keyCode, legendSet);
        String name = InputUtil.Type.KEYSYM.createFromCode(keyCode).getLocalizedText().getString();
        Integer p = pageOfId.get(id);
        if (p != null && p != page) {
            setPage(p);
        }
        flashes.put(id, Util.getMeasuringTimeMs());
        Sounds.key();
        int count = index.at(id).size();
        String what = count == 0 ? "unassigned" : count == 1 ? BindingIndex.name(index.at(id).get(0)) : count + " functions";
        locateText = (legend.equals(name) ? legend : legend + " (" + name + ")") + "  -  " + what
                + (p == null ? "  -  not on this layout" : "");
        locateAt = Util.getMeasuringTimeMs();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (client != null && client.world == null) {
            renderPanoramaBackground(ctx, delta);
        }
        if (cfg.blur) {
            applyBlur(delta);
        }
        ctx.fill(0, 0, width, height, Theme.argb(cfg.dim, Theme.BG));
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        long now = Util.getMeasuringTimeMs();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;

        boolean overPanel = (settings != null && settings.contains(mx, my))
                || (filter != null && filter.contains(mx, my))
                || (popup != null && popup.contains(mx, my));
        VKey hovered = overPanel ? null : findKey(mx, my);
        Chip hoveredChip = overPanel || hovered != null ? null : findChip(mx, my);
        VKey focusKey = popup != null ? (popup.ids.isEmpty() ? null : keyById(popup.ids.get(0))) : hovered;
        if (hovered != null && hovered != lastHovered) {
            Sounds.hover(hovered.def.isMouse());
        }
        lastHovered = hovered;

        float k = cfg.animations ? Math.min(1f, dt * 14f * Math.max(0.1f, cfg.animationSpeed)) : 1f;
        for (VKey vk : keys) {
            float target = vk == focusKey ? 1f : 0f;
            vk.hover += (target - vk.hover) * k;
        }
        float focusTarget = focusKey != null ? 1f : 0f;
        focus += (focusTarget - focus) * k;

        // page change: the new page slides in from the side it came from
        float slide = 0f;
        float fade = 0f; // 1 = page still invisible, 0 = fully shown
        if (!"OFF".equals(cfg.pageTransition) && pageAnimAt != 0) {
            float duration = 240f / Math.max(0.1f, cfg.animationSpeed);
            float t = (now - pageAnimAt) / duration;
            if (t < 1f) {
                float ease = 1f - (1f - t) * (1f - t) * (1f - t);
                fade = 1f - ease;
                if ("SLIDE".equals(cfg.pageTransition)) {
                    slide = (1f - ease) * pageAnimDir * 60f;
                }
            }
        }
        MatrixStack pageMatrices = ctx.getMatrices();
        pageMatrices.push();
        pageMatrices.translate(slide, 0f, 0f);
        if (fade > 0f) {
            ctx.draw(); // flush what is already drawn, then draw the page see-through
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f - fade);
        }
        if (activePage != null) {
            activePage.render(ctx, mx, my, delta);
        } else if (keys.isEmpty()) {
            Ui.textCentered(ctx, textRenderer, "This page has no keys. Use the layout editor to add some.",
                    width / 2f, height / 2f, 1f, Theme.opaque(Theme.TEXT_DIM));
        }

        for (VKey vk : keys) {
            if (vk != focusKey) {
                drawVKey(ctx, vk, now);
            }
        }
        if (focusKey != null) {
            drawVKey(ctx, focusKey, now);
        }
        drawLabels(ctx, focusKey);
        drawChips(ctx, hoveredChip);
        if (fade > 0f) {
            ctx.draw();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
        pageMatrices.pop();
        drawToolbar(ctx, mx, my, now);
        drawBottomBar(ctx, mx, my);

        if (popup == null && settings == null && filter == null) {
            if (hovered != null) {
                drawKeyTooltip(ctx, hovered.legend, hovered.inputKey, hovered.binds, hovered.extras, hovered.conflict, mx, my);
            } else if (hoveredChip != null) {
                drawKeyTooltip(ctx, hoveredChip.legend, hoveredChip.key, hoveredChip.binds, List.of(), false, mx, my);
            } else {
                drawButtonTooltip(ctx, mx, my);
            }
        }

        MatrixStack m = ctx.getMatrices();
        if (settings != null) {
            m.push();
            m.translate(0f, 0f, 300f);
            settings.render(ctx, mx, my);
            m.pop();
        }
        if (filter != null) {
            m.push();
            m.translate(0f, 0f, 300f);
            filter.render(ctx, mx, my);
            m.pop();
        }
        if (popup != null) {
            m.push();
            m.translate(0f, 0f, 300f);
            popup.render(ctx, mx, my, delta);
            m.pop();
        }
    }

    int keyFill(VKey vk) {
        if (!vk.any()) {
            return Theme.KEY_FILL;
        }
        if (conflictColored(vk)) {
            return Theme.CONFLICT;
        }
        if (vk.binds.isEmpty()) {
            return vk.extras.get(0).color();
        }
        if (cfg.colorByMod) {
            return Theme.modColor(index.modOf(vk.binds.get(0)));
        }
        return Theme.ACCENT;
    }

    private boolean conflictColored(VKey vk) {
        return !cfg.colorByMod && vk.conflict;
    }

    private int lift(VKey vk) {
        return Math.round(vk.hover * Math.max(1f, unit / 10f));
    }

    private void drawVKey(DrawContext ctx, VKey vk, long now) {
        KeyDef d = vk.def;
        float dim = focus * 0.6f * (1f - vk.hover);
        if (filterMod != null && !matchesFilter(vk)) {
            dim = Math.max(dim, 0.72f);
        }
        if (d.isDeco()) {
            drawMouseBody(ctx, vk, dim);
            return;
        }
        boolean bound = vk.any();
        boolean conflict = conflictColored(vk);
        int fill = keyFill(vk);
        int text = conflict ? 0x2A1A00 : bound ? 0xFFFFFF : Theme.KEY_TEXT;
        if (!d.isInteractive()) {
            fill = Theme.KEY_DISABLED;
            text = Theme.TEXT_MUTED;
        }
        fill = Theme.mix(fill, Theme.BG, dim);
        text = Theme.mix(text, Theme.BG, dim);
        int lift = lift(vk);
        Mask shape = vk.mask.offset(0, -lift);

        // glow and drop shadow follow the key's real outline
        if (vk.hover > 0.02f) {
            if (lift > 0) {
                vk.mask.offset(0, 1).fill(ctx, Theme.argb(0.55f * vk.hover, 0x000000));
            }
            int glow = bound ? Theme.lighten(fill, 0.35f) : Theme.ACCENT_LIGHT;
            float[] alpha = {0.12f, 0.18f, 0.32f};
            for (int i = 3; i >= 1; i--) {
                shape.grow(i).fill(ctx, Theme.argb(vk.hover * alpha[3 - i], glow));
            }
        }

        if (d.isMouse()) {
            KeyRenderer.drawMaskKey(ctx, textRenderer, shape, fill, text, null, 0, 0, 0);
            drawMouseLegend(ctx, vk, shape, fill, text, bound, dim);
        } else {
            drawBoardKey(ctx, vk, shape, lift, fill, text);
        }

        // several mods on one key: coloured stripe segments along the bottom
        if (cfg.colorByMod && vk.binds.size() > 1 && !d.isMouse()) {
            Set<Integer> colors = new LinkedHashSet<>();
            for (KeyBinding kb : vk.binds) {
                colors.add(Theme.modColor(index.modOf(kb)));
            }
            if (colors.size() > 1) {
                int sh = Math.max(2, vk.h / 7);
                int segW = Math.max(1, (vk.w - 4) / colors.size());
                int sx = vk.x + 2;
                for (int c : colors) {
                    Ui.rect(ctx, sx, vk.y - lift + vk.h - sh - 2, segW, sh, Theme.opaque(Theme.mix(c, Theme.BG, dim)));
                    sx += segW;
                }
            }
        }

        // number of functions on this key
        if (vk.count() > 1) {
            drawBadge(ctx, vk, lift, conflict, dim);
        }

        // flash after "press a key to find it"
        Long flashedAt = flashes.get(vk.id);
        if (flashedAt == null && vk.altId != Long.MIN_VALUE) {
            flashedAt = flashes.get(vk.altId);
        }
        if (flashedAt != null) {
            float t = (now - flashedAt) / 1600f;
            if (t >= 1f) {
                flashes.remove(vk.id);
                flashes.remove(vk.altId);
            } else {
                float pulse = (float) (0.5 + 0.5 * Math.cos(t * Math.PI * 6)) * (1f - t);
                Mask outer = shape.grow(2);
                Mask ring = shape.grow(1);
                outer.fill(ctx, Theme.argb(pulse * 0.45f, 0xFFFFFF));
                ring.fill(ctx, Theme.argb(pulse * 0.6f, 0xFFFFFF));
                if (d.isMouse()) {
                    KeyRenderer.drawMaskKey(ctx, textRenderer, shape, fill, text, null, 0, 0, 0);
                    drawMouseLegend(ctx, vk, shape, fill, text, bound, dim);
                } else {
                    drawBoardKey(ctx, vk, shape, lift, fill, text);
                }
            }
        }
    }

    /** Normal keys as rectangles; shaped keys (ISO Enter) as one closed shape with the legend in the upper part. */
    private void drawBoardKey(DrawContext ctx, VKey vk, Mask shape, int lift, int fill, int text) {
        if (vk.w2 > 0) {
            KeyRenderer.drawMaskKey(ctx, textRenderer, shape, fill, text, vk.legend, vk.x + vk.w / 2f, vk.y - lift + vk.h / 2f - 1, vk.w, vk.h);
        } else {
            KeyRenderer.drawKey(ctx, textRenderer, vk.x, vk.y - lift, vk.w, vk.h, 0, 0, 0, 0, fill, text, vk.legend);
        }
    }

    /** Round-cornered counter sitting on the key's top-right corner, number optically centred. */
    private void drawBadge(DrawContext ctx, VKey vk, int lift, boolean conflict, float dim) {
        String count = vk.count() > 9 ? "9+" : String.valueOf(vk.count());
        float scale = unit >= 22 ? 1f : 0.75f;
        int textW = Math.round((textRenderer.getWidth(count) - 1) * scale);
        int textH = Math.round(7 * scale);
        int bh = textH + 6;                      // 3 px above and below the digits
        int bw = Math.max(bh, textW + 6);
        if ((bw - textW) % 2 != 0) {
            bw++;                                // equal margin left and right
        }
        int bx = vk.x + vk.w - bw + Math.round(bw * 0.35f);
        int by = vk.y - lift - Math.round(bh * 0.4f);
        // orange = real conflict; neutral = several functions on different key combinations
        int fill, ring, text;
        if (conflict) {
            fill = 0x1F2227; ring = Theme.CONFLICT; text = 0xFFC54D;
        } else if (vk.conflict) {
            fill = Theme.CONFLICT; ring = Theme.darken(Theme.CONFLICT, 0.55f); text = 0x241600;
        } else {
            fill = 0x1F2227; ring = 0x6B7280; text = 0xE6E8EB;
        }
        Mask outer = Mask.capsule(bx - 1, by - 1, bw + 2, bh + 2, Math.min(4, (bh + 2) / 2));
        outer.fill(ctx, Theme.opaque(Theme.mix(ring, Theme.BG, dim)));
        Mask inner = Mask.capsule(bx, by, bw, bh, Math.min(3, bh / 2));
        inner.fill(ctx, Theme.opaque(Theme.mix(fill, Theme.BG, dim)));
        float tx = bx + (bw - textW) / 2f;
        float ty = by + (bh - textH) / 2f;
        if (scale == 1f) {
            ctx.drawText(textRenderer, count, Math.round(tx), Math.round(ty), Theme.opaque(Theme.mix(text, Theme.BG, dim)), false);
        } else {
            Ui.text(ctx, textRenderer, count, tx, ty, scale, Theme.opaque(Theme.mix(text, Theme.BG, dim)));
        }
    }

    /**
     * Mouse button legend. Centred on the shape's visual centre when it fits; otherwise (thin side buttons)
     * it is printed on the shell right next to the button. The wheel's ridges leave room for the text.
     */
    private void drawMouseLegend(DrawContext ctx, VKey vk, Mask shape, int fill, int text, boolean bound, float dim) {
        String legend = vk.legend;
        int code = vk.def.code;
        boolean hasText = legend != null && !legend.isEmpty();
        boolean sideButton = code == 3 || code == 4 || code == 6 || code == 7;
        float tw = hasText ? textRenderer.getWidth(legend) - 1 : 0;
        float cx = shape.centroidX();
        float cy = shape.centroidY();

        // shrink the legend until it fits inside the button (never below half size)
        float scale = 0f;
        if (hasText && !sideButton) {
            int margin = code == 2 || code == 5 ? 2 : 4;
            float availW = shape.widthAt(Math.round(cy)) - margin;
            float availH = (shape.lastRow() - shape.firstRow()) - margin;
            scale = Math.min(1f, Math.min(availW / tw, availH / 7f));
            boolean centreButton = code == 2 || code == 5; // wheel and button 6 always keep their label inside
            scale = scale >= 1f ? 1f : scale >= 0.75f ? 0.75f : (scale >= 0.5f || centreButton) ? 0.5f : 0f;
        }
        float th = 7f * scale;
        float ty = cy - th / 2f;

        if (code == 2) {
            // grip ridges, with a clear band where the legend sits
            int ridge = Theme.argb(0.55f, Theme.darken(fill, 0.6f));
            for (int y = shape.firstRow() + 2; y < shape.lastRow() - 3; y += 2) {
                if (scale > 0 && y >= ty - 2 && y <= ty + th + 1) continue;
                int i = y - shape.top;
                if (i < 0 || i >= shape.rows() || shape.rowEmpty(i)) continue;
                ctx.fill(shape.x0[i] + 1, y, shape.x1[i] - 1, y + 1, ridge);
            }
        }
        if (!hasText) {
            return;
        }
        if (scale > 0) {
            drawScaled(ctx, legend, cx - tw * scale / 2f, ty, scale, Theme.opaque(text));
            return;
        }
        // side buttons (or anything too small): number on the shell beside the button, scaled with the mouse
        float s = unit >= 20 ? 1f : unit >= 14 ? 0.75f : 0.5f;
        int color = Theme.opaque(Theme.mix(bound ? Theme.ACCENT_LIGHT : Theme.TEXT_MUTED, Theme.BG, dim));
        boolean rightFlank = code == 6 || code == 7;
        float lx = rightFlank ? shape.minX() - 3 - tw * s : shape.maxX() + 3;
        drawScaled(ctx, legend, lx, cy - 3.5f * s, s, color);
    }

    private void drawScaled(DrawContext ctx, String text, float x, float y, float scale, int color) {
        if (scale == 1f) {
            ctx.drawText(textRenderer, text, Math.round(x), Math.round(y), color, false);
        } else {
            Ui.text(ctx, textRenderer, text, x, y, scale, color);
        }
    }

    private void drawMouseBody(DrawContext ctx, VKey vk, float dim) {
        Mask body = vk.mask;
        int cx = vk.x + vk.w / 2;
        int cableLen = Math.round(unit * 0.6f);
        Ui.rect(ctx, cx - 1, body.firstRow() - cableLen, 2, cableLen + 1, Theme.opaque(Theme.mix(0x3A3E46, Theme.BG, dim)));
        // outline, the seam colour that shows between parts, then the shell panels lit from the top
        body.fill(ctx, Theme.opaque(Theme.mix(0x07080A, Theme.BG, dim)));
        Mask inner = body.shrink(1);
        inner.fill(ctx, Theme.opaque(Theme.mix(0x131418, Theme.BG, dim)));
        int top = body.firstRow(), height = Math.max(1, body.lastRow() - top);
        for (Mask p : vk.panels) {
            for (int i = 0; i < p.rows(); i++) {
                if (p.rowEmpty(i)) continue;
                float t = (p.top + i - top) / (float) height;
                int c = Theme.mix(0x2A2D33, 0x18191D, t);
                ctx.fill(p.x0[i], p.top + i, p.x1[i], p.top + i + 1, Theme.opaque(Theme.mix(c, Theme.BG, dim)));
            }
            p.fillTopEdge(ctx, Theme.argb(0.35f * (1f - dim), 0x5A606A));
        }
        // rim light on the left flank, shade on the right flank
        for (int i = 0; i < inner.rows(); i++) {
            if (inner.rowEmpty(i)) continue;
            float t = (inner.top + i - top) / (float) height;
            ctx.fill(inner.x0[i], inner.top + i, inner.x0[i] + 1, inner.top + i + 1, Theme.argb((0.45f - 0.35f * t) * (1f - dim), 0x8A93A3));
            ctx.fill(inner.x1[i] - 1, inner.top + i, inner.x1[i], inner.top + i + 1, Theme.argb(0.5f * (1f - dim), 0x000000));
        }
    }

    private void drawLabels(DrawContext ctx, VKey focusKey) {
        for (int i = 0; i < labels.size(); i++) {
            Label l = labels.get(i);
            boolean hot = l.key == focusKey;
            float dim = hot ? 0f : focus * 0.6f;
            int color = hot ? Theme.ACCENT_LIGHT : (cfg.altLineColors && i % 2 == 1 ? Theme.LINE_B : Theme.LINE_A);
            drawLeaderLine(ctx, l, Theme.opaque(Theme.mix(color, Theme.BG, dim)));
        }
        for (int i = 0; i < labels.size(); i++) {
            Label l = labels.get(i);
            boolean hot = l.key == focusKey;
            float dim = hot ? 0f : focus * 0.6f;
            int border = hot ? Theme.ACCENT : Theme.mix(conflictColored(l.key) ? Theme.darken(Theme.CONFLICT, 0.3f) : Theme.PANEL_BORDER, Theme.BG, dim);
            Ui.cutRect(ctx, l.x, l.y, l.w, l.h, Theme.argb(Math.max(0.85f, cfg.panelOpacity), border));
            Ui.rect(ctx, l.x + 1, l.y + 1, l.w - 2, l.h - 2, Theme.argb(cfg.panelOpacity, hot ? Theme.ROW_HOVER : Theme.mix(Theme.PANEL, Theme.BG, dim)));
            int textColor = Theme.opaque(Theme.mix(hot ? 0xFFFFFF : Theme.TEXT, Theme.BG, dim));
            for (int j = 0; j < l.lines.size(); j++) {
                ctx.drawText(textRenderer, l.lines.get(j), l.x + 4, l.y + 2 + j * 10, textColor, false);
            }
        }
    }

    private void drawLeaderLine(DrawContext ctx, Label l, int c) {
        VKey vk = l.key;
        int lift = lift(vk);
        switch (l.side) {
            case SIDE_TOP -> {
                int kx = Math.round(vk.cx());
                int ky = vk.y - lift - 1;
                int ly = l.y + l.h;
                int ax = Math.max(l.x + 3, Math.min(l.x + l.w - 4, kx));
                if (ax == kx) {
                    Ui.vLine(ctx, kx, ly, ky, c);
                } else {
                    int ey = ly + 3;
                    Ui.vLine(ctx, kx, ey, ky, c);
                    Ui.hLine(ctx, kx, ax, ey, c);
                    Ui.vLine(ctx, ax, ly, ey, c);
                }
            }
            case SIDE_BOTTOM -> {
                int kx = Math.round(vk.cx());
                int ky = vk.bottom() - lift;
                int ly = l.y - 1;
                int ax = Math.max(l.x + 3, Math.min(l.x + l.w - 4, kx));
                if (ax == kx) {
                    Ui.vLine(ctx, kx, ky, ly, c);
                } else {
                    int ey = ly - 3;
                    Ui.vLine(ctx, kx, ky, ey, c);
                    Ui.hLine(ctx, kx, ax, ey, c);
                    Ui.vLine(ctx, ax, ey, ly, c);
                }
            }
            case SIDE_LEFT -> {
                int kx = vk.x - 1;
                int ky = Math.round(vk.cy()) - lift;
                int lx = l.x + l.w;
                int ly = l.y + l.h / 2;
                if (ly == ky) {
                    Ui.hLine(ctx, lx, kx, ky, c);
                } else {
                    int ex = lx + 3;
                    Ui.hLine(ctx, lx, ex, ly, c);
                    Ui.vLine(ctx, ex, ly, ky, c);
                    Ui.hLine(ctx, ex, kx, ky, c);
                }
            }
            default -> {
                int kx = vk.right();
                int ky = Math.round(vk.cy()) - lift;
                int lx = l.x - 1;
                int ly = l.y + l.h / 2;
                if (ly == ky) {
                    Ui.hLine(ctx, kx, lx, ky, c);
                } else {
                    int ex = lx - 3;
                    Ui.hLine(ctx, kx, ex, ky, c);
                    Ui.vLine(ctx, ex, ky, ly, c);
                    Ui.hLine(ctx, ex, lx, ly, c);
                }
            }
        }
    }

    private void drawChips(DrawContext ctx, Chip hovered) {
        if (chips.isEmpty()) {
            return;
        }
        ctx.drawText(textRenderer, "Not on this layout:", 12, chipsY + 3, Theme.opaque(Theme.TEXT_MUTED), false);
        int lastX = 0;
        for (Chip c : chips) {
            if (c.w == 0) {
                continue;
            }
            boolean hot = c == hovered;
            Ui.cutRect(ctx, c.x, c.y, c.w, c.h, Theme.opaque(hot ? Theme.ACCENT : Theme.PANEL_BORDER));
            Ui.rect(ctx, c.x + 1, c.y + 1, c.w - 2, c.h - 2, Theme.argb(cfg.panelOpacity, hot ? Theme.ROW_HOVER : Theme.PANEL));
            ctx.drawText(textRenderer, c.text, c.x + 4, c.y + 3, Theme.opaque(hot ? 0xFFFFFF : Theme.TEXT_DIM), false);
            lastX = c.x + c.w;
        }
        if (chipOverflow > 0) {
            ctx.drawText(textRenderer, "+" + chipOverflow + " more", lastX + 6, chipsY + 3, Theme.opaque(Theme.TEXT_MUTED), false);
        }
    }

    String pageName() {
        if (activePage != null) {
            return activePage.title();
        }
        if (page == 0) {
            return "Keyboard";
        }
        return pageHasExtraKeys ? "Navigation & Mouse" : "Mouse";
    }

    private void drawToolbar(DrawContext ctx, int mx, int my, long now) {
        for (IconButton b : toolbar) {
            b.render(ctx, mx, my, cfg.panelOpacity);
        }
        String title = "PoxKeyAtlas";
        String sub = "  -  " + pageName();
        int tw = textRenderer.getWidth(title) + textRenderer.getWidth(sub);
        int tx = (width - tw) / 2;
        ctx.drawText(textRenderer, title, tx, 8, Theme.opaque(Theme.TEXT), false);
        ctx.drawText(textRenderer, sub, tx + textRenderer.getWidth(title), 8, Theme.opaque(Theme.TEXT_MUTED), false);
        if (locateText != null && now - locateAt < 3500) {
            float a = Math.min(1f, (3500 - (now - locateAt)) / 600f);
            String s = Ui.trim(textRenderer, locateText, width - 220);
            ctx.drawText(textRenderer, s, (width - textRenderer.getWidth(s)) / 2, 19, Theme.argb(a, Theme.ACCENT_LIGHT), false);
        }
    }

    private void drawBottomBar(DrawContext ctx, int mx, int my) {
        int y = height - 18;
        int x = 12;
        int maxX = width / 2 - 64;
        if (cfg.colorByMod) {
            Set<String> mods = new LinkedHashSet<>();
            for (VKey vk : keys) {
                for (KeyBinding kb : vk.binds) {
                    mods.add(index.modOf(kb));
                }
            }
            for (String mod : mods) {
                String name = BindingIndex.modName(mod);
                int w = 10 + textRenderer.getWidth(name);
                if (x + w > maxX) {
                    ctx.drawText(textRenderer, "...", x, y, Theme.opaque(Theme.TEXT_MUTED), false);
                    break;
                }
                x = legendItem(ctx, x, y, Theme.modColor(mod), name);
            }
        } else {
            x = legendItem(ctx, x, y, Theme.ACCENT, "Assigned");
            x = legendItem(ctx, x, y, Theme.CONFLICT, "Multiple");
            legendItem(ctx, x, y, Theme.KEY_FILL, "Unused");
        }

        prevPage.render(ctx, mx, my, cfg.panelOpacity);
        nextPage.render(ctx, mx, my, cfg.panelOpacity);
        String pg = (page + 1) + " / " + pageCount();
        ctx.drawText(textRenderer, pg, width / 2 - textRenderer.getWidth(pg) / 2, y, Theme.opaque(Theme.TEXT_DIM), false);

        String hint = activePage != null ? "" : "Press any key to find it";
        if (textRenderer.getWidth(hint) < width / 2 - 70) {
            Ui.textRight(ctx, textRenderer, hint, width - 12, y, Theme.opaque(Theme.TEXT_MUTED));
        }
    }

    private int legendItem(DrawContext ctx, int x, int y, int color, String text) {
        Ui.cutRect(ctx, x, y, 8, 8, Theme.opaque(Theme.darken(color, 0.5f)));
        Ui.rect(ctx, x + 1, y + 1, 6, 6, Theme.opaque(color));
        ctx.drawText(textRenderer, text, x + 11, y, Theme.opaque(Theme.TEXT_DIM), false);
        return x + 11 + textRenderer.getWidth(text) + 10;
    }

    private void drawKeyTooltip(DrawContext ctx, String legend, InputUtil.Key key, List<KeyBinding> binds,
                                List<Assignment> extras, boolean conflict, int mx, int my) {
        String title = legend == null || legend.isEmpty() ? "Key" : legend;
        String sub = key == null ? "" : (key.getCategory() == InputUtil.Type.MOUSE
                ? MouseLayout.buttonName(key.getCode())
                : key.getLocalizedText().getString());
        if (sub.equals(title)) {
            sub = "";
        }
        List<String[]> rows = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        int w = textRenderer.getWidth(title) + (sub.isEmpty() ? 0 : 8 + textRenderer.getWidth(sub));
        for (KeyBinding kb : binds) {
            String mod = index.modOf(kb);
            String name = Ui.trim(textRenderer, displayName(kb), 200);
            String modName = Ui.trim(textRenderer, BindingIndex.modName(mod), 90);
            rows.add(new String[]{name, modName});
            colors.add(Theme.modColor(mod));
            w = Math.max(w, 10 + textRenderer.getWidth(name) + 12 + textRenderer.getWidth(modName));
        }
        for (Assignment a : extras) {
            String name = Ui.trim(textRenderer, Combos.prefix(a.modifiers(), legendSet) + a.name(), 200);
            String group = Ui.trim(textRenderer, a.group(), 90);
            rows.add(new String[]{name, group});
            colors.add(a.color());
            w = Math.max(w, 10 + textRenderer.getWidth(name) + 12 + textRenderer.getWidth(group));
        }
        boolean empty = binds.isEmpty() && extras.isEmpty();
        String footer = empty ? "Not assigned - click to add a function" : conflict ? "Conflict: same keys used twice - click to edit" : "Click to edit";
        w = Math.max(w, textRenderer.getWidth(footer)) + 12;
        int h = 16 + Math.max(0, rows.size()) * 11 + 14;
        int x = mx + 12;
        int y = my - 6;
        if (x + w > width - 4) x = mx - 12 - w;
        if (y + h > height - 4) y = height - 4 - h;
        x = Math.max(4, x);
        y = Math.max(4, y);

        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(0f, 0f, 400f);
        Ui.panel(ctx, x, y, w, h, Math.max(0.94f, cfg.panelOpacity));
        Ui.rect(ctx, x + 1, y + 1, w - 2, 1, Theme.opaque(empty ? Theme.PANEL_BORDER : conflict ? Theme.CONFLICT : Theme.ACCENT));
        ctx.drawText(textRenderer, title, x + 6, y + 5, Theme.opaque(0xFFFFFF), false);
        if (!sub.isEmpty()) {
            ctx.drawText(textRenderer, sub, x + 6 + textRenderer.getWidth(title) + 8, y + 5, Theme.opaque(Theme.TEXT_MUTED), false);
        }
        int ry = y + 17;
        for (int i = 0; i < rows.size(); i++) {
            Ui.rect(ctx, x + 6, ry + 2, 4, 4, Theme.opaque(colors.get(i)));
            ctx.drawText(textRenderer, rows.get(i)[0], x + 14, ry, Theme.opaque(Theme.TEXT), false);
            Ui.textRight(ctx, textRenderer, rows.get(i)[1], x + w - 6, ry, Theme.opaque(colors.get(i)));
            ry += 11;
        }
        ctx.drawText(textRenderer, footer, x + 6, y + h - 11, Theme.opaque(Theme.TEXT_MUTED), false);
        m.pop();
    }

    private void drawButtonTooltip(DrawContext ctx, int mx, int my) {
        IconButton hovered = null;
        for (IconButton b : toolbar) {
            if (b.contains(mx, my)) hovered = b;
        }
        if (prevPage.contains(mx, my) && prevPage.isEnabled()) hovered = prevPage;
        if (nextPage.contains(mx, my) && nextPage.isEnabled()) hovered = nextPage;
        if (hovered == null) {
            return;
        }
        String text = hovered.tooltip;
        int w = textRenderer.getWidth(text) + 10;
        int x = Math.max(4, Math.min(width - w - 4, mx - w / 2));
        int y = hovered.y < height / 2 ? hovered.y + hovered.size + 4 : hovered.y - 18;
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(0f, 0f, 400f);
        Ui.panel(ctx, x, y, w, 14, 0.95f);
        ctx.drawText(textRenderer, text, x + 5, y + 3, Theme.opaque(Theme.TEXT), false);
        m.pop();
    }

    /** What add-on pages can use from the atlas. */
    final class PageCtx implements PageContext {
        final List<TextFieldWidget> fields = new ArrayList<>();

        @Override
        public TextRenderer textRenderer() {
            return textRenderer;
        }

        @Override
        public void addField(TextFieldWidget field) {
            fields.add(field);
            addSelectableChild(field);
        }

        @Override
        public void removeField(TextFieldWidget field) {
            fields.remove(field);
            remove(field);
        }

        void clear() {
            for (TextFieldWidget f : fields) {
                remove(f);
            }
            fields.clear();
            setFocused(null);
        }

        @Override
        public void focus(Element element) {
            setFocused(element);
        }

        @Override
        public Element focused() {
            return getFocused();
        }

        @Override
        public void refreshAtlas() {
            rebuild();
        }

        @Override
        public float panelOpacity() {
            return cfg.panelOpacity;
        }

        @Override
        public int screenWidth() {
            return width;
        }

        @Override
        public int screenHeight() {
            return height;
        }
    }
}

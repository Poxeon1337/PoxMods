package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/** After the two clicks of {@link CopyBuild}: name, height, save - and then place a copy right away. */
public class CaptureScreen extends Screen {
    private final List<W> widgets = new ArrayList<>();
    private int px, py, pw, ph;
    private String name;
    private TextInput nameBox;
    /** What was saved, null before. */
    private String saved, saving;
    private Object lastHover;
    private W tipOf;
    private long tipSince;
    private String counted;
    private int count;

    public CaptureScreen() {
        super(Text.literal("Save this build"));
        name = Blueprint.free("My build");
        // corner by corner, so bottom and top can be changed on their own
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        if (a != null && b != null) {
            ShapeManager.markA = new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])};
            ShapeManager.markB = new int[]{Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
        }
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        widgets.clear();
        pw = Math.min(width - 16, 236);
        px = 8;
        int x = px + 8, w = pw - 16, y = 30;
        if (saved != null) {
            y += 14;
            row(y, new Btn("Place a copy", () -> {
                Shape s = ShapeManager.placeBlueprintAhead(saved);
                client.setScreen(null);
                if (s != null) ShapeManager.sayPlaced(s);
            }).icon(Icon.DOWNLOAD).accent().tipped("Shows it as cubes where you look, in front of you"));
            y += 22;
            row(y, new Btn("Library...", () -> client.setScreen(new LibraryScreen(null))).icon(Icon.FOLDER).tipped("All your blueprints: folders, tags, export"),
                    new Btn("Done", this::close));
            y += 22;
        } else {
            nameBox = new TextInput(() -> name, v -> name = v, 32).labeled("Name", "e.g. Windmill");
            nameBox.tip("Name of the blueprint");
            nameBox.at(x, y, w, 18);
            widgets.add(nameBox);
            y += 22 + 12;                // the size stands here
            W lo = new Num("Bottom", () -> ShapeManager.markA[1], v -> ShapeManager.markA[1] = Math.min((int) Math.round(v), ShapeManager.markB[1]), 1, true).tip("Lowest layer that is saved. Did you click the ground? One up leaves it out");
            lo.at(x, y, w, 18);
            widgets.add(lo);
            y += 22;
            W hi = new Num("Top", () -> ShapeManager.markB[1], v -> ShapeManager.markB[1] = Math.max((int) Math.round(v), ShapeManager.markA[1]), 1, true).tip("Highest layer that is saved");
            hi.at(x, y, w, 18);
            widgets.add(hi);
            y += 22;
            row(y, new Btn("Up to the roof", this::raise).icon(Icon.UP).tipped("Goes up as long as there are blocks above the marked area"),
                    new Btn("Move walls...", () -> LiveEditorScreen.openAreaTool(null)).icon(Icon.SELECT).tipped("The live editor: hold a wall of the box and pull it. Save it there with \"Save blueprint\""));
            y += 22;
            W pl = new Toggle("Include plants & water", () -> Settings.capturePlants, v -> { Settings.capturePlants = v; ShapeManager.markDirty(); counted = null; })
                    .tip("Also save flowers, grass, carpets, snow and fluids");
            pl.at(x, y, w, 18);
            widgets.add(pl);
            y += 22 + 11;                // the warning stands here
            row(y, new Btn(() -> ShapeManager.capturing() ? "Saving " + ShapeManager.captureProgress() + "%" : "Save", this::save).icon(Icon.SAVE).accent().enabled(() -> !ShapeManager.capturing() && !typed().isEmpty()),
                    new Btn("Again", CopyBuild::start).icon(Icon.RESET).tipped("Click two new corners"),
                    new Btn("Cancel", this::close));
            y += 22;
        }
        ph = y - 8 + 4;
        py = 8;
    }

    private void row(int y, Btn... b) {
        int x = px + 8, w = pw - 16, gap = 4, bw = (w - gap * (b.length - 1)) / b.length;
        for (int i = 0; i < b.length; i++) {
            b[i].at(x, y, i == b.length - 1 ? px + pw - 8 - x : bw, 18);
            widgets.add(b[i]);
            x += bw + gap;
        }
    }

    private String typed() { return (nameBox != null && nameBox.editing ? nameBox.buf : name).trim(); }

    private void save() {
        if (nameBox.focused()) nameBox.blur();
        name = typed();
        if (name.isEmpty() || ShapeManager.markA == null || ShapeManager.markB == null) return;
        ShapeManager.startCapture(name, Settings.capturePlants);
        saving = name;
    }

    @Override
    public void tick() {
        super.tick();
        if (ShapeManager.markA == null || ShapeManager.markB == null) { if (saved == null) close(); return; }
        if (saving != null && !ShapeManager.capturing()) {
            if (Blueprint.get(saving) != null) { saved = saving; ShapeManager.markA = ShapeManager.markB = null; init(); }
            saving = null;
        }
    }

    /** Layer by layer up while there is something in it. */
    private void raise() {
        ClientWorld w = client.world;
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int n = 0; n < 160 && b[1] < w.getTopY() - 1; n++) {
            boolean any = false;
            for (int x = a[0]; x <= b[0] && !any; x++) for (int z = a[2]; z <= b[2] && !any; z++) any = !w.getBlockState(p.set(x, b[1] + 1, z)).isAir();
            if (!any) break;
            b[1]++;
        }
    }

    private String size() {
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        int x = b[0] - a[0] + 1, y = b[1] - a[1] + 1, z = b[2] - a[2] + 1;
        String s = x + " × " + y + " × " + z;
        if ((long) x * y * z > 400_000) return s;
        String key = java.util.Arrays.toString(a) + java.util.Arrays.toString(b) + Settings.capturePlants;
        if (!key.equals(counted)) {
            counted = key;
            count = 0;
            BlockPos.Mutable p = new BlockPos.Mutable();
            for (int yy = a[1]; yy <= b[1]; yy++) for (int xx = a[0]; xx <= b[0]; xx++) for (int zz = a[2]; zz <= b[2]; zz++) {
                var st = client.world.getBlockState(p.set(xx, yy, zz));
                if (!st.isAir() && (Settings.capturePlants || !ShapeManager.isDecoration(st))) count++;
            }
        }
        return s + "   ·   " + Ui.num(count) + (count == 1 ? " block" : " blocks");
    }

    @Override public void renderBackground(DrawContext c, int mx, int my, float delta) { }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        Ui.box(c, px, py, pw, ph, a(PANEL, 0xF6), a(ACCENT));
        Ui.icon(c, saved != null ? Icon.CHECK : Icon.SAVE, px + 7, py + 5, 12, saved != null ? GOOD : WHITE, saved != null ? GOOD : ACCENT);
        Ui.text(c, saved != null ? "Saved" : "Save this build", px + 24, py + 7, WHITE);
        c.fill(px + 1, py + 18, px + pw - 1, py + 19, a(PANEL_BORDER));
        if (saved != null) Ui.text(c, Ui.fit("\"" + saved + "\" is in your blueprints.", pw - 16), px + 8, 32, TEXT);
        else if (ShapeManager.markA != null && ShapeManager.markB != null) {
            Ui.text(c, size(), px + 8, 53, ACCENT_LIGHT);
            boolean there = Blueprint.get(typed()) != null && saving == null;
            if (there) Ui.text(c, Ui.fit("Replaces the one with this name", pw - 16), px + 8, 152, CONFLICT);
        }
        W hov = null;
        for (W w : widgets) {
            boolean h = w.over(mx, my);
            if (h) hov = w;
            w.render(c, mx, my, h);
        }
        if (hov != lastHover) { if (hov != null) Sounds.hover(); lastHover = hov; }
        if (hov != tipOf) { tipOf = hov; tipSince = System.currentTimeMillis(); }
        if (Settings.tooltips && hov != null && hov.tip != null && System.currentTimeMillis() - tipSince > 450) {
            List<String> l = Ui.wrap(hov.tip, 220);
            int w = 0;
            for (String s : l) w = Math.max(w, Ui.width(s));
            int x = Math.min(mx + 10, width - w - 14), y = Math.min(my + 12, height - l.size() * 10 - 8);
            c.getMatrices().push();
            c.getMatrices().translate(0f, 0f, 300f);
            Ui.box(c, x, y, w + 10, l.size() * 10 + 6, a(BG), a(PANEL_BORDER));
            for (int i = 0; i < l.size(); i++) Ui.text(c, l.get(i), x + 5, y + 4 + i * 10, TEXT);
            c.getMatrices().pop();
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (W w : new ArrayList<>(widgets)) {
            if (w.over(mx, my)) { if (w.click(mx, my, button)) return true; }
            else if (w.focused()) w.blur();
        }
        return mx < px + pw && my < py + ph;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        for (W w : widgets) if (w.focused() && w.key(key, mods)) {
            if ((key == 257 || key == 335) && w == nameBox && !ShapeManager.capturing()) save();       // Enter after the name: done
            return true;
        }
        if (key == 256) { close(); return true; }
        if ((key == 257 || key == 335) && saved == null && !ShapeManager.capturing()) { save(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        for (W w : widgets) if (w.focused() && w.chr(ch)) return true;
        return super.charTyped(ch, mods);
    }

    @Override
    public void close() {
        ShapeManager.markA = ShapeManager.markB = null;
        client.setScreen(null);
    }
}

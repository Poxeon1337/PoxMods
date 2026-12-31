package dev.poxshapes;

import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeRuntime;
import dev.poxshapes.shape.Voxels;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

/**
 * Layer plan as a PNG: every layer of a shape from above, side by side like a building manual, with a grid, the
 * layer below shown faintly and a colour legend with block counts. Light background so it can be printed.
 */
public final class LayerPlan {
    private LayerPlan() {}

    public static BufferedImage render(String title, Voxels v, int ox, int oy, int oz, String[] names, int[] colors, int fallbackColor) {
        if (v == null || v.size == 0) return null;
        int sx = v.sizeX(), sy = v.sizeY(), sz = v.sizeZ();
        // grid of [layer][z][x] = palette index + 1 (0 = empty, -1 = block without palette)
        int[][] cells = new int[sy][sx * sz];
        Map<Integer, Integer> counts = new TreeMap<>();
        for (int i = 0; i < v.size; i++) {
            int x = v.x(i) - v.minX, y = v.y(i) - v.minY, z = v.z(i) - v.minZ;
            int t = v.tag(i);
            int key = t > 0 && colors != null && t - 1 < colors.length ? t : -1;
            cells[y][z * sx + x] = key;
            counts.merge(key, 1, Integer::sum);
        }
        int span = Math.max(sx, sz);
        int c = Math.max(3, Math.min(18, 720 / Math.max(1, span)));
        int head = 18, gap = 14, margin = 16;
        int tw = sx * c, th = sz * c + head;
        int cols = Math.max(1, Math.min(sy, (int) Math.ceil(Math.sqrt(sy * (double) th / Math.max(1, tw)) * 1.3)));
        while (cols > 1 && cols * (tw + gap) > 7000) cols--;
        int rows = (sy + cols - 1) / cols;
        while (c > 2 && (long) rows * (th + gap) > 7000) {
            c--;
            tw = sx * c; th = sz * c + head;
        }
        int legendCols = Math.max(1, Math.min(4, (Math.max(520, margin * 2 + cols * (tw + gap) - gap) - 2 * margin) / 250));
        int legendRows = (counts.size() + legendCols - 1) / legendCols;
        int top = 44;
        int W = Math.max(520, margin * 2 + cols * (tw + gap) - gap);
        int H = top + rows * (th + gap) + 24 + legendRows * 16 + margin;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0xF4F5F7));
        g.fillRect(0, 0, W, H);
        g.setColor(new Color(0x17191D));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g.drawString(title, margin, 24);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        g.setColor(new Color(0x6B717B));
        g.drawString(sx + " × " + sz + " blocks, " + sy + " layers, " + v.size + " blocks  ·  north is up  ·  origin "
                + (ox + v.minX) + " " + (oy + v.minY) + " " + (oz + v.minZ), margin, 38);
        Font small = new Font(Font.SANS_SERIF, Font.BOLD, 11);
        for (int L = 0; L < sy; L++) {
            int bx = margin + (L % cols) * (tw + gap), by = top + (L / cols) * (th + gap);
            int n = 0;
            for (int k : cells[L]) if (k != 0) n++;
            g.setFont(small);
            g.setColor(new Color(0x17191D));
            g.drawString("Layer " + (L + 1) + "  (Y " + (oy + v.minY + L) + ")", bx, by + 12);
            g.setColor(new Color(0x6B717B));
            String cnt = n + " blocks";
            g.drawString(cnt, bx + tw - g.getFontMetrics().stringWidth(cnt), by + 12);
            int gy = by + head;
            g.setColor(Color.WHITE);
            g.fillRect(bx, gy, tw, sz * c);
            for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
                int k = cells[L][z * sx + x];
                int px = bx + x * c, py = gy + z * c;
                if (k != 0) {
                    int rgb = k > 0 ? colors[k - 1] : fallbackColor;
                    if (rgb == 0) rgb = 0x9CA3AF;
                    g.setColor(new Color(rgb));
                    g.fillRect(px, py, c, c);
                } else if (L > 0 && cells[L - 1][z * sx + x] != 0) {
                    g.setColor(new Color(0xDDE0E5));
                    g.fillRect(px, py, c, c);
                }
            }
            if (c >= 4) {
                for (int x = 0; x <= sx; x++) {
                    g.setColor(new Color(x % 5 == 0 ? 0x9CA3AF : 0xD5D8DD));
                    g.drawLine(bx + x * c, gy, bx + x * c, gy + sz * c);
                }
                for (int z = 0; z <= sz; z++) {
                    g.setColor(new Color(z % 5 == 0 ? 0x9CA3AF : 0xD5D8DD));
                    g.drawLine(bx, gy + z * c, bx + tw, gy + z * c);
                }
            }
            g.setColor(new Color(0x30343B));
            g.drawRect(bx, gy, tw, sz * c);
        }
        // legend
        int ly = top + rows * (th + gap) + 8;
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        int colW = (W - 2 * margin) / legendCols, i = 0;
        List<Map.Entry<Integer, Integer>> es = new ArrayList<>(counts.entrySet());
        es.sort((a, b) -> b.getValue() - a.getValue());
        for (Map.Entry<Integer, Integer> e : es) {
            int k = e.getKey();
            int x = margin + (i % legendCols) * colW, y = ly + (i / legendCols) * 16;
            int rgb = k > 0 ? colors[k - 1] : fallbackColor;
            g.setColor(new Color(rgb == 0 ? 0x9CA3AF : rgb));
            g.fillRect(x, y, 12, 12);
            g.setColor(new Color(0x30343B));
            g.drawRect(x, y, 12, 12);
            String nm = k > 0 && names != null && k - 1 < names.length ? names[k - 1] : "Block";
            g.setColor(new Color(0x17191D));
            g.drawString(nm + "  ×" + e.getValue() + stacks(e.getValue()), x + 18, y + 10);
            i++;
        }
        g.dispose();
        return img;
    }

    static String stacks(int n) {
        if (n < 64) return "";
        int st = n / 64, r = n % 64;
        return "  (" + st + " st" + (r > 0 ? " + " + r : "") + ")";
    }

    /** Writes the plan of a shape to .minecraft/screenshots/PoxShapes. @return the file or null */
    public static Path export(Shape s) {
        ShapeRuntime rt = s.rt;
        if (rt.vox == null || rt.vox.size == 0) { Stats.toast("The shape has no blocks yet"); return null; }
        try {
            BufferedImage img = render(s.name, rt.vox, rt.ox, rt.oy, rt.oz, rt.paletteNames, rt.paletteColors, s.color & 0xFFFFFF);
            Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toAbsolutePath().getParent().resolve("screenshots").resolve("PoxShapes");
            Files.createDirectories(dir);
            String base = s.name.replaceAll("[^\\p{L}\\p{N}_\\- ]", "").trim();
            if (base.isEmpty()) base = "shape";
            Path f = dir.resolve(base + " layers.png");
            for (int n = 2; Files.exists(f); n++) f = dir.resolve(base + " layers " + n + ".png");
            ImageIO.write(img, "png", f.toFile());
            Stats.toast("Saved screenshots/PoxShapes/" + f.getFileName());
            return f;
        } catch (Throwable e) {
            PoxShapes.LOG.warn("PoxShapes: layer plan failed: {}", e.toString());
            Stats.toast("Could not save the layer plan");
            return null;
        }
    }
}

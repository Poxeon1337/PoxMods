package dev.poxshapes.render;

import com.mojang.blaze3d.systems.VertexSorter;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.util.BufferAllocator;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A GPU vertex buffer holding the cubes of one section. Render thread only. */
public final class Mesh {
    private VertexBuffer vb;

    private static VertexFormat.DrawMode quads;
    private static VertexBuffer.Usage staticUsage;

    /** QUADS draw mode, found by its properties (enum constant names are not stable across mappings). */
    public static VertexFormat.DrawMode quads() {
        if (quads == null) {
            for (VertexFormat.DrawMode m : VertexFormat.DrawMode.values()) {
                if (m.firstVertexCount == 4 && m.additionalVertexCount == 4 && !m.shareVertices) { quads = m; break; }
            }
            if (quads == null) throw new IllegalStateException("PoxShapes: QUADS draw mode not found");
        }
        return quads;
    }

    static VertexBuffer.Usage usage() {
        if (staticUsage == null) staticUsage = VertexBuffer.Usage.values()[0]; // STATIC
        return staticUsage;
    }

    /** Uploads and takes ownership of {@code data}. */
    public void upload(BuiltBuffer data) {
        if (vb == null) vb = new VertexBuffer(usage());
        vb.bind();
        vb.upload(data);
        VertexBuffer.unbind();
    }

    // ------------------------------------------------------------------ see-through blocks (glass, ice ...)
    private BuiltBuffer.SortState sort;
    private Vector3f sorted;
    /** Time left for sorting in this picture: turning a big glass dome must not cost frames, the rest follows in the next ones. */
    private static long sortUntil;

    /** Call once before the see-through meshes of a picture are drawn. */
    public static void sortBudget() { sortUntil = System.nanoTime() + 3_000_000L; }

    /** Like {@link #upload}, but the faces can be put in order (far ones first) with {@link #sortAlong} / {@link #sortFrom}. */
    public void uploadSortable(BuiltBuffer data) {
        try (BufferAllocator a = new BufferAllocator(8192)) {
            sort = data.sortQuads(a, VertexSorter.BY_Z);
            sorted = null;
            upload(data);
        }
    }

    /** Far faces first for a view without perspective. {@code to}: unit vector towards the viewer, in mesh coordinates. */
    public void sortAlong(Vector3f to) {
        if (sorted != null && sorted.dot(to) > 0.9994f) return;          // turned by less than 2 degrees
        order(new Vector3f(to), VertexSorter.of(v -> -v.dot(to)));
    }

    /** Far faces first for a viewer at this place, in mesh coordinates. */
    public void sortFrom(Vector3f eye) {
        if (sorted != null && sorted.distanceSquared(eye) < 1f) return;  // walked less than a block
        order(new Vector3f(eye), VertexSorter.byDistance(eye));
    }

    private void order(Vector3f view, VertexSorter by) {
        if (vb == null || sort == null || (sorted != null && System.nanoTime() > sortUntil)) return;
        sorted = view;
        try (BufferAllocator a = new BufferAllocator(Math.max(1024, sort.centroids().length * 24))) {
            BufferAllocator.CloseableBuffer b = sort.sortAndStore(a, by);
            if (b == null) return;
            vb.bind();
            vb.uploadIndexBuffer(b);
            VertexBuffer.unbind();
        }
    }

    public void draw(Matrix4f modelView, Matrix4f projection, ShaderProgram shader) {
        if (vb == null) return;
        vb.bind();
        vb.draw(modelView, projection, shader);
        VertexBuffer.unbind();
    }

    public void close() {
        if (vb != null) { vb.close(); vb = null; }
        sort = null;
    }
}

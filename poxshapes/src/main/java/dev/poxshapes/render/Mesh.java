package dev.poxshapes.render;

import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.VertexFormat;
import org.joml.Matrix4f;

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

    public void draw(Matrix4f modelView, Matrix4f projection, ShaderProgram shader) {
        if (vb == null) return;
        vb.bind();
        vb.draw(modelView, projection, shader);
        VertexBuffer.unbind();
    }

    public void close() {
        if (vb != null) { vb.close(); vb = null; }
    }
}

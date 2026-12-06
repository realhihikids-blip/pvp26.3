package com.pvpclient.util;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Immediate-style world drawing for 26.3 (boxes, outlines, lines). Modules queue shapes during level extraction;
 * this class turns them into one staged vertex buffer and draws it from LevelRendererMixin. Everything is drawn
 * without a depth test (visible through walls), following the official Fabric 26.3 custom-pipeline example.
 */
public final class WorldDraw {
    private static final RenderPipeline FILLED_THROUGH_WALLS = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("pvpclient", "pipeline/filled_through_walls"))
                    .withDepthStencilState(Optional.empty())
                    .build());

    private static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3f MODEL_OFFSET = new Vector3f();
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();
    private static final StagedVertexBuffer STAGED = new StagedVertexBuffer(() -> "pvpclient world draw", RenderType.SMALL_BUFFER_SIZE);

    private record Box(double x0, double y0, double z0, double x1, double y1, double z1, float r, float g, float b, float a) {}
    private record Seg(Vec3 a, Vec3 b, float w, float r, float g, float bl, float al) {}

    private static final List<Box> boxes = new ArrayList<>();
    private static final List<Seg> segs = new ArrayList<>();
    private static volatile List<Box> frameBoxes = List.of();
    private static volatile List<Seg> frameSegs = List.of();
    private static StagedVertexBuffer.Draw draw;

    private WorldDraw() {}

    // ------------------------------------------------------------------ queue API (call during level extraction)

    public static void begin() { boxes.clear(); segs.clear(); }

    public static void end() {
        frameBoxes = new ArrayList<>(boxes);
        frameSegs = new ArrayList<>(segs);
    }

    public static void filledBox(AABB b, int rgb, float alpha) {
        boxes.add(new Box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, r(rgb), g(rgb), bl(rgb), alpha));
    }

    public static void line(Vec3 a, Vec3 b, int rgb, float alpha, float width) {
        segs.add(new Seg(a, b, width, r(rgb), g(rgb), bl(rgb), alpha));
    }

    /** The 12 edges of a box as thin quads. */
    public static void outline(AABB b, int rgb, float alpha, float width) {
        double[] xs = {b.minX, b.maxX}, ys = {b.minY, b.maxY}, zs = {b.minZ, b.maxZ};
        for (int i = 0; i < 4; i++) {
            double y = ys[i & 1], z = zs[i >> 1];
            line(new Vec3(xs[0], y, z), new Vec3(xs[1], y, z), rgb, alpha, width);
            double x = xs[i & 1];
            z = zs[i >> 1];
            line(new Vec3(x, ys[0], z), new Vec3(x, ys[1], z), rgb, alpha, width);
            double y2 = ys[i & 1];
            x = xs[i >> 1];
            line(new Vec3(x, y2, zs[0]), new Vec3(x, y2, zs[1]), rgb, alpha, width);
        }
    }

    private static float r(int c) { return ((c >> 16) & 255) / 255f; }
    private static float g(int c) { return ((c >> 8) & 255) / 255f; }
    private static float bl(int c) { return (c & 255) / 255f; }

    // ------------------------------------------------------------------ registration

    public static void init() {
        LevelRenderEvents.BEFORE_RENDER_PASS.register(WorldDraw::prepare);
        LevelRenderEvents.END_MAIN.register(_ -> STAGED.endFrame());
    }

    public static void close() { STAGED.close(); }

    private static void prepare(LevelTerrainRenderContext context) {
        draw = null;
        List<Box> bs = frameBoxes;
        List<Seg> ss = frameSegs;
        if (bs.isEmpty() && ss.isEmpty()) return;

        VertexFormat format = FILLED_THROUGH_WALLS.getVertexFormatBinding(0);
        if (format == null) return;
        PrimitiveTopology primitive = FILLED_THROUGH_WALLS.getPrimitiveTopology();
        StagedVertexBuffer.Draw d = STAGED.appendDraw(format, primitive,
                primitive == PrimitiveTopology.QUADS ? RenderSystem.getProjectionType().vertexSorting() : null);

        Vec3 cam = context.levelState().cameraRenderState.pos;
        Matrix4f m = new Matrix4f().translate((float) -cam.x, (float) -cam.y, (float) -cam.z);
        VertexConsumer vc = STAGED.getVertexBuilder(d);

        for (Box b : bs) box(m, vc, (float) b.x0(), (float) b.y0(), (float) b.z0(), (float) b.x1(), (float) b.y1(), (float) b.z1(), b.r(), b.g(), b.b(), b.a());
        for (Seg s : ss) segment(m, vc, cam, s);

        STAGED.upload();
        draw = d;
    }

    private static void segment(Matrix4f m, VertexConsumer vc, Vec3 cam, Seg s) {
        Vec3 d = s.b().subtract(s.a());
        if (d.lengthSqr() < 1.0E-8) return;
        Vec3 mid = s.a().add(s.b()).scale(0.5).subtract(cam);
        Vec3 side = d.cross(mid);
        if (side.lengthSqr() < 1.0E-10) return;
        side = side.normalize().scale(s.w() * 0.5);
        float ax = (float) s.a().x, ay = (float) s.a().y, az = (float) s.a().z;
        float bx = (float) s.b().x, by = (float) s.b().y, bz = (float) s.b().z;
        float sx = (float) side.x, sy = (float) side.y, sz = (float) side.z;
        // both windings, so the quad is visible whatever the culling state is
        float[][] q = {{ax - sx, ay - sy, az - sz}, {ax + sx, ay + sy, az + sz}, {bx + sx, by + sy, bz + sz}, {bx - sx, by - sy, bz - sz}};
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                float[] p = q[pass == 0 ? i : 3 - i];
                vc.addVertex(m, p[0], p[1], p[2]).setColor(s.r(), s.g(), s.bl(), s.al());
            }
        }
    }

    private static void box(Matrix4f m, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                            float r, float g, float b, float a) {
        quad(m, vc, r, g, b, a, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(m, vc, r, g, b, a, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        quad(m, vc, r, g, b, a, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(m, vc, r, g, b, a, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        quad(m, vc, r, g, b, a, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(m, vc, r, g, b, a, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
    }

    private static void quad(Matrix4f m, VertexConsumer vc, float r, float g, float b, float a, float... p) {
        for (int i = 0; i < 4; i++) vc.addVertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).setColor(r, g, b, a);
    }

    /** Called from LevelRendererMixin inside the translucent-terrain render pass. */
    public static void drawNow(RenderPass pass) {
        if (draw == null) return;
        StagedVertexBuffer.ExecuteInfo info = STAGED.getExecuteInfo(draw);
        if (info == null) return;

        GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrixCopy(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);

        pass.pushDebugGroup(() -> "pvpclient world draw");
        pass.setPipeline(RenderSystem.getCompiledPipeline(FILLED_THROUGH_WALLS));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", dynamicTransforms);
        pass.setVertexBuffer(0, info.vertexBuffer().slice());
        pass.setIndexBuffer(info.indexBuffer(), info.indexType());
        pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
        pass.popDebugGroup();
    }
}

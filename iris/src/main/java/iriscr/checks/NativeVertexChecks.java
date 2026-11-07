package iriscr.checks;

import static iriscr.checks.IrisGlChecks.require;

import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.rendering.BlockMaterialAttribute;
import com.gtnewhorizons.angelica.rendering.StateAwareTessellator;
import iriscr.vertices.NativeBufferContext;
import iriscr.vertices.NativeVertexData;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.coderbot.iris.gbuffer_overrides.matching.InputAvailability;
import net.coderbot.iris.gl.framebuffer.GlFramebuffer;
import com.gtnewhorizons.angelica.glsm.shader.ShaderType;
import net.coderbot.iris.gl.shader.GlShader;
import net.coderbot.iris.gl.shader.ProgramCreator;
import com.gtnewhorizons.angelica.glsm.texture.InternalTextureFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelType;
import net.coderbot.iris.pipeline.transform.PatchShaderType;
import net.coderbot.iris.pipeline.transform.TransformPatcher;
import net.coderbot.iris.rendertarget.RenderTarget;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.coderbot.iris.uniforms.ItemMaterialHelper;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.block_rendering.NbtConditionalIdMap;
import net.coderbot.iris.shaderpack.materialmap.NamespacedId;
import net.coderbot.iris.shaderpack.materialmap.PropertiesTokenizer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** GPU readback of real BufferBuilder/uploader writes, including sorted/cached batched object attribution. */
public final class NativeVertexChecks {
    private static final String VERTEX = """
        #version 120
        attribute vec4 mc_Entity;
        attribute vec4 mc_midTexCoord;
        attribute vec4 at_tangent;
        uniform int entityId;
        uniform int blockEntityId;
        uniform int currentRenderedItemId;
        varying vec4 normalMaterial;
        varying vec4 midpoint;
        varying vec4 tangent;
        varying vec4 ids;
        void main() {
            gl_Position = gl_Vertex;
            normalMaterial = vec4(gl_Normal, mc_Entity.x);
            midpoint = vec4(mc_midTexCoord.xy, 0.0, 1.0);
            tangent = at_tangent;
            ids = vec4(float(entityId), float(blockEntityId), float(currentRenderedItemId), 1.0);
        }
        """;
    private static final String FRAGMENT = """
        #version 120
        varying vec4 normalMaterial;
        varying vec4 midpoint;
        varying vec4 tangent;
        varying vec4 ids;
        void main() {
            gl_FragData[0] = normalMaterial;
            gl_FragData[1] = midpoint;
            gl_FragData[2] = tangent;
            gl_FragData[3] = ids;
        }
        """;

    public static void run() {
        checkBlockItemMaterial();
        final BufferBuilder probe = new BufferBuilder(256);
        require(probe instanceof StateAwareTessellator && probe instanceof NativeBufferContext, "native BufferBuilder contracts absent");
        final int read = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        final int draw = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        final int active = GLSMPrograms.getActiveProgram();
        final CapturedRenderingState state = CapturedRenderingState.INSTANCE;
        state.pushCurrentEntityAndItem(); state.pushCurrentBlockEntity(); BlockMaterialAttribute.push();
        GLSMAttribStack.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLSMAttribStack.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        final GlFramebuffer framebuffer = new GlFramebuffer();
        final List<RenderTarget> targets = new ArrayList<>();
        GlShader vertex = null, fragment = null;
        int program = 0;
        try {
            final Map<PatchShaderType, String> patched = TransformPatcher.patchAttributes(VERTEX, null, null, null, FRAGMENT, InputAvailability.BOTH);
            vertex = new GlShader(ShaderType.VERTEX, "ir6-native-vertices.vsh", patched.get(PatchShaderType.VERTEX));
            fragment = new GlShader(ShaderType.FRAGMENT, "ir6-native-vertices.fsh", patched.get(PatchShaderType.FRAGMENT));
            program = ProgramCreator.create("ir6-native-vertices", vertex, fragment);
            for (int i = 0; i < 4; i++) {
                final RenderTarget target = RenderTarget.builder().setDimensions(8, 4).setInternalFormat(InternalTextureFormat.RGBA32F)
                    .setPixelFormat(PixelFormat.RGBA).setPixelType(PixelType.FLOAT).build();
                targets.add(target);
                framebuffer.addColorAttachment(i, target.getMainTexture());
            }
            framebuffer.drawBuffers(new int[]{0, 1, 2, 3});
            require(framebuffer.isComplete(), "native vertex readback framebuffer incomplete");
            framebuffer.bind();
            GL11.glViewport(0, 0, 8, 4);
            GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GLSMPrograms.glUseProgram(program);
            // This raw ProgramCreator program has no ProgramBuilder uniform manager: the transformed
            // fragment shader otherwise defaults to alpha function 0 (NEVER) and discards every fragment.
            final int alphaFunction = GLSMPrograms.glGetUniformLocation(program, "iris_currentAlphaFunc");
            require(alphaFunction >= 0, "native vertex probe alpha-test uniform missing");
            GLSMPrograms.glUniform1i(alphaFunction, 7);
            final VertexFormat floatNormal = new VertexFormat()
                .addElement(DefaultVertexFormats.TEX_2F).addElement(DefaultVertexFormats.POSITION_3F)
                .addElement(new VertexFormatElement(0, VertexFormatElement.EnumType.FLOAT, VertexFormatElement.EnumUsage.NORMAL, 3));
            final VertexFormat[] formats = {DefaultVertexFormats.BLOCK, DefaultVertexFormats.ITEM, floatNormal};
            final float[][] expectedNormals = {{0, 0, 1}, {0, 1, 0}, {0, 0, -1}};
            for (int f = 0; f < formats.length; f++) {
                final BufferBuilder built = new BufferBuilder(512);
                built.begin(GL11.GL_QUADS, formats[f]);
                final StateAwareTessellator attributes = (StateAwareTessellator) built;
                state.setCurrentEntityAndItem(501, 601); state.setCurrentBlockEntity(105);
                attributes.angelica$setAppliedAo(true); attributes.angelica$setNoDirectionalShading(true);
                attributes.angelica$setShaderOverrideBlockId((short) 7);
                quad(built, false, expectedNormals[f]);
                state.setCurrentEntityAndItem(502, 602); state.setCurrentBlockEntity(104);
                attributes.angelica$setAppliedAo(false); attributes.angelica$setNoDirectionalShading(false);
                attributes.angelica$setShaderOverrideBlockId(StateAwareTessellator.UNMAPPED_SHADER_BLOCK_ID);
                quad(built, true, expectedNormals[f]);
                require(((NativeBufferContext) built).iriscr$vertexData().size() == 8, "native write capture count");
                built.sortVertexData(0, 0, 0);
                final NativeVertexData data = ((NativeBufferContext) built).iriscr$vertexData();
                require(data.materialId(0) == -1 && data.materialId(4) == 7, "quad attribution not sorted with geometry");
                require(data.states()[0] == 0 && data.states()[4] == 3, "AO/directional flags not sorted with geometry");
                final BufferBuilder.State cached = built.getVertexState();
                built.finishDrawing(); built.reset();
                final BufferBuilder restored = new BufferBuilder(512);
                restored.begin(GL11.GL_QUADS, formats[f]); restored.setVertexState(cached); restored.finishDrawing();
                require(((NativeBufferContext) restored).iriscr$vertexData().materialId(4) == 7, "cached state lost attribution");
                state.setCurrentEntityAndItem(-1, 0); state.setCurrentBlockEntity(0); BlockMaterialAttribute.reset();
                GL11.glClearColor(-9, -9, -9, -9); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                new WorldVertexBufferUploader().draw(restored);
                IrisGlChecks.noError();
                for (int q = 0; q < 2; q++) {
                    final float[] normal = pixel(framebuffer, 0, q == 0 ? 2 : 6);
                    for (int c = 0; c < 3; c++) near(normal[c], expectedNormals[f][c], "native normal format" + f + "/quad" + q + "/" + c);
                    near(normal[3], q == 0 ? 7 : -1, "native material attribute");
                    final float[] mid = pixel(framebuffer, 1, q == 0 ? 2 : 6);
                    near(mid[0], q == 0 ? 0.15f : 0.55f, "native midpoint U");
                    near(mid[1], q == 0 ? 0.15f : 0.65f, "native midpoint V");
                    final float[] tangent = pixel(framebuffer, 2, q == 0 ? 2 : 6);
                    near(Math.abs(tangent[0]), 1, "native tangent X"); near(tangent[1], 0, "native tangent Y");
                    near(tangent[2], 0, "native tangent Z"); near(Math.abs(tangent[3]), 1, "native tangent handedness");
                    final float[] ids = pixel(framebuffer, 3, q == 0 ? 2 : 6);
                    near(ids[0], q == 0 ? 501 : 502, "batched entity ID");
                    near(ids[1], q == 0 ? 105 : 104, "batched block entity ID");
                    near(ids[2], q == 0 ? 601 : 602, "batched item ID");
                }
                require(((NativeBufferContext) restored).iriscr$vertexData().size() == 0, "uploader reset retained old attribution");
            }
            LogManager.getLogger("iriscr-checks").info("IR6 native vertices: BLOCK/ITEM/reordered float-normal formats, normals/midUV/tangent/material and batched IDs through actual uploader match; sort/cache/reset preserve ownership");
        } finally {
            if (program != 0) GLSMPrograms.glDeleteProgram(program);
            if (vertex != null) vertex.destroy();
            if (fragment != null) fragment.destroy();
            framebuffer.destroy(); for (RenderTarget target : targets) target.destroy();
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GLSMAttribStack.glPopClientAttrib(); GLSMAttribStack.glPopAttrib();
            state.popCurrentBlockEntity(); state.popCurrentEntityAndItem(); BlockMaterialAttribute.pop();
            GLSMPrograms.glUseProgram(active);
        }
    }

    private static void checkBlockItemMaterial() {
        final BlockRenderingSettings settings = new BlockRenderingSettings();
        final IBlockState state = Blocks.STONE.getStateFromMeta(0);
        final Reference2IntOpenHashMap<IBlockState> ids = new Reference2IntOpenHashMap<>();
        ids.defaultReturnValue(-1);
        ids.put(state, 0);
        final NbtConditionalIdMap<IBlockState> blockNbt = new NbtConditionalIdMap<>();
        blockNbt.addCondition(state, Map.of("blockMarker", new PropertiesTokenizer.NbtValue("1", false)), 7, null);
        settings.setBlockStateMatches(ids, blockNbt);
        final ItemStack stack = new ItemStack(Blocks.STONE);
        require(ItemMaterialHelper.getBlockMaterialId(stack, settings) == 0, "mapped block material zero lost");
        require(ItemMaterialHelper.getBlockMaterialId(new ItemStack(Blocks.DIRT), settings) == -1, "unmapped block material sentinel lost");

        final BlockRenderingSettings global = BlockRenderingSettings.INSTANCE;
        final NbtConditionalIdMap<NamespacedId> previous = global.getItemNbtMap();
        final NbtConditionalIdMap<NamespacedId> itemNbt = new NbtConditionalIdMap<>();
        final net.minecraft.util.ResourceLocation name = Item.REGISTRY.getNameForObject(stack.getItem());
        itemNbt.addCondition(new NamespacedId(name.getNamespace(), name.getPath()),
            Map.of("itemMarker", new PropertiesTokenizer.NbtValue("1", false)), 42, null);
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("itemMarker", 1);
        stack.setTagCompound(tag);
        global.setItemNbtMap(itemNbt);
        try {
            require(ItemMaterialHelper.getMaterialId(stack) == 42, "item NBT ID test setup");
            require(ItemMaterialHelper.getBlockMaterialId(stack, settings) == 0, "item NBT ID contaminated block material");
            final NBTTagCompound tileTag = new NBTTagCompound();
            tileTag.setInteger("blockMarker", 1);
            tag.setTag("BlockEntityTag", tileTag);
            require(ItemMaterialHelper.getBlockMaterialId(stack, settings) == 7, "block entity NBT did not select block material");
            require(ItemMaterialHelper.getMaterialId(stack) == 42, "block NBT changed item ID");
        } finally {
            global.setItemNbtMap(previous);
        }
    }

    private static void quad(BufferBuilder buffer, boolean right, float[] normal) {
        final float minX = right ? 0 : -1, maxX = right ? 1 : 0, z = right ? 0.75f : 0.25f;
        final double minU = right ? 0.5 : 0.1, minV = right ? 0.6 : 0.1;
        final double[][] vertices = {{minX, -1, minU, minV}, {maxX, -1, minU + 0.1, minV},
            {maxX, 1, minU + 0.1, minV + 0.1}, {minX, 1, minU, minV + 0.1}};
        for (double[] v : vertices) {
            for (VertexFormatElement element : buffer.getVertexFormat().getElements()) {
                switch (element.getUsage()) {
                    case POSITION -> buffer.pos(v[0], v[1], z);
                    case COLOR -> buffer.color(255, 255, 255, 255);
                    case UV -> { if (element.getIndex() == 0) buffer.tex(v[2], v[3]); else buffer.lightmap(240, 240); }
                    case NORMAL -> buffer.normal(normal[0], normal[1], normal[2]);
                    default -> {}
                }
            }
            buffer.endVertex();
        }
    }

    private static float[] pixel(GlFramebuffer framebuffer, int attachment, int x) {
        framebuffer.readBuffer(attachment);
        final FloatBuffer data = BufferUtils.createFloatBuffer(4);
        GLSMFramebuffer.glReadPixels(x, 2, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, data);
        final float[] values = new float[4]; data.get(values); return values;
    }

    private static void near(float actual, float expected, String label) {
        require(Math.abs(actual - expected) < 0.002f, label + ": " + actual + " != " + expected);
    }

    private NativeVertexChecks() {}
}

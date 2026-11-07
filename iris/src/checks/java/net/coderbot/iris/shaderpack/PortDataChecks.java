package net.coderbot.iris.shaderpack;

import com.google.common.collect.ImmutableSet;
import com.gtnewhorizons.angelica.compat.mojang.NativeImage;
import iriscr.platform.AtlasSpriteFrames;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.LinkedHashMap;
import com.gtnewhorizons.angelica.glsm.shader.UniformType;
import kroppeb.stareval.function.FunctionReturn;
import net.coderbot.iris.block_rendering.NbtConditionalIdMap;
import net.coderbot.iris.gl.uniform.FloatSupplier;
import net.coderbot.iris.gl.uniform.LocationalUniformHolder;
import net.coderbot.iris.gl.uniform.Uniform;
import net.coderbot.iris.gl.uniform.UniformHolder;
import net.coderbot.iris.gl.uniform.UniformUpdateFrequency;
import net.coderbot.iris.rendertarget.ParityFlipState;
import net.coderbot.iris.shaderpack.materialmap.PropertiesTokenizer.NbtValue;
import net.coderbot.iris.uniforms.custom.cached.FloatCachedUniform;
import net.coderbot.iris.uniforms.custom.CustomUniforms;
import net.minecraft.client.resources.data.AnimationFrame;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.nbt.NBTTagCompound;

/** Behavioral checks on the compiled port, without a game process or a substitute Minecraft API. */
public final class PortDataChecks {
    private static void require(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
    }

    private static void dimensions() {
        Map<String, String> legacy = Map.of("Overworld", "world0", "Nether", "world-1", "The End", "world1");
        Set<String> folders = Set.of("world0", "world-1", "world1", "world7");
        require("world0".equals(ShaderPack.resolveDimensionFolder(legacy, folders, "world0", "Moon", -28)), "legacy fallback");
        require("world7".equals(ShaderPack.resolveDimensionFolder(legacy, folders, "world0", "Forest", 7)), "numeric folder");
        require("world-1".equals(ShaderPack.resolveDimensionFolder(legacy, folders, "world0", "Nether", -1)), "named dimension");
        require("world1".equals(ShaderPack.resolveDimensionFolder(Map.of("*", "world1"), folders, "world0", "Custom", 34)), "wildcard dimension");
        require(ShaderPack.resolveDimensionFolder(Map.of("Moon", "absent"), folders, "world0", "Moon", -28) == null, "missing mapped folder");
        require(ShaderPack.resolveDimensionFolder(Map.of(), Set.of("world-1"), null, "Other", 900) == null, "base program set fallback");
        Map<String, String> pack = Map.of("*", "world0",
            DimensionFlatteningMap.toLegacyName("minecraft:the_nether"), "world-1",
            DimensionFlatteningMap.toLegacyName("minecraft:the_end"), "world1");
        require("world-1".equals(ShaderPack.resolveDimensionFolder(pack, folders, null,
            DimensionFlatteningMap.toLegacyName("the_nether"), -1)), "Forge Nether wins over the wildcard");
        require("world1".equals(ShaderPack.resolveDimensionFolder(pack, folders, null,
            DimensionFlatteningMap.toLegacyName("the_end"), 1)), "Forge End wins over the wildcard");
        require("world0".equals(ShaderPack.resolveDimensionFolder(pack, folders, null,
            DimensionFlatteningMap.toLegacyName("twilight_forest"), 7)), "mod dimension keeps pack wildcard precedence");
        require("Nether".equals(DimensionFlatteningMap.toLegacyName("minecraft:nether"))
            && "The End".equals(DimensionFlatteningMap.toLegacyName("minecraft:end")), "alternate archive aliases");
        require("Overworld".equals(DimensionFlatteningMap.toLegacyName("overworld"))
            && "galacticraft:moon".equals(DimensionFlatteningMap.toLegacyName("galacticraft:moon")), "vanilla and modded names");
        System.out.println("Dimension folders: name, ID, legacy default, wildcard, absent -> base — PASS");
    }

    private static void parity() {
        ParityFlipState state = new ParityFlipState(true);
        state.finalizeParitySet(ImmutableSet.of(1, 2, 7), IntArrayList.of(2));
        require(state.parityBuffers().equals(ImmutableSet.of(1, 7)), "cleared attachment excluded");
        ImmutableSet<Integer> original = ImmutableSet.of(1, 3);
        require(state.resolve(original).equals(original), "even frame");
        state.onFrameStart();
        require(state.resolve(original).equals(ImmutableSet.of(3, 7)), "odd attachment parity");
        state.onFrameStart();
        require(state.resolve(original).equals(original), "second frame restores parity");
        state.reset();
        require(!state.isOdd(), "reload resets parity");
        System.out.println("Render-target parity: clear exclusions, two frames, reload reset — PASS");
    }

    private static void nbt() {
        NBTTagCompound data = new NBTTagCompound();
        data.setByte("b", (byte) -7); data.setShort("s", (short) 300); data.setInteger("i", 70000);
        data.setLong("l", 4_000_000_000L); data.setFloat("f", 3.5f); data.setDouble("d", 7.25);
        data.setString("text", "blade");
        String[][] cases = {{"b", "-7"}, {"s", "300"}, {"i", "70000"}, {"l", "4000000000"},
                            {"f", "3.5"}, {"d", "7.25"}, {"text", "blade"}};
        for (int i = 0; i < cases.length; i++) {
            NbtConditionalIdMap<String> map = new NbtConditionalIdMap<>();
            map.addCondition("item", Map.of(cases[i][0], new NbtValue(cases[i][1], true)), i + 10, Set.of(3));
            require(map.resolve("item", data, 3) == i + 10, "native NBT type " + cases[i][0]);
            require(map.resolve("item", data, 4) == -1, "metadata mismatch " + cases[i][0]);
        }
        NBTTagCompound display = new NBTTagCompound(); display.setString("Name", "Pointy Stick"); data.setTag("display", display);
        NbtConditionalIdMap<String> nested = new NbtConditionalIdMap<>();
        nested.addCondition("item", Map.of("display.Name", new NbtValue("Pointy Stick", true)), 99, Set.of());
        require(nested.resolve("item", data) == 99, "nested NBT path");
        display.setString("Name", "Changed"); require(nested.resolve("item", data) == -1, "changed NBT invalidates match");
        System.out.println("Native Minecraft NBT: seven value types, metadata filter, nested path — PASS");
    }

    private static void animationFrames() {
        NativeImage image = new NativeImage(2, 4, false), mip = new NativeImage(1, 2, false);
        for (int y = 0; y < 4; y++) for (int x = 0; x < 2; x++) image.setRGB(x, y, y < 2 ? 0xffff0000 : 0xff00ff00);
        mip.setRGB(0, 0, 0xffff0000); mip.setRGB(0, 1, 0xff00ff00);
        AnimationMetadataSection animation = new AnimationMetadataSection(
                List.of(new AnimationFrame(1, 3), new AnimationFrame(0, 2)), 2, 2, 5, true);
        AtlasSpriteFrames.Frames result = AtlasSpriteFrames.extract(new NativeImage[]{image, mip}, animation, 2, 2);
        require(result.pixels().size() == 2, "two animation frames");
        require(result.pixels().get(0)[0][0] == 0xffff0000 && result.pixels().get(1)[0][0] == 0xff00ff00, "base frame pixels");
        require(result.pixels().get(0)[1][0] == 0xffff0000 && result.pixels().get(1)[1][0] == 0xff00ff00, "mip frame pixels");
        require(result.animation().getFrameIndex(0) == 1 && result.animation().getFrameTimeSingle(0) == 3, "schedule retained");
        require(result.animation().isInterpolate(), "interpolation flag retained");
        AtlasSpriteFrames.Frames single = AtlasSpriteFrames.extract(new NativeImage[]{new NativeImage(2, 2, false)},
                new AnimationMetadataSection(List.of(), -1, -1, 1, false), 2, 2);
        require(single.animation() == null && single.pixels().size() == 1, "static sprite has no animation ticker");
        boolean rejected = false;
        try {
            AtlasSpriteFrames.extract(new NativeImage[]{image}, new AnimationMetadataSection(List.of(new AnimationFrame(7, 1)), 2, 2, 1, false), 2, 2);
        } catch (IllegalArgumentException expected) { rejected = true; }
        require(rejected, "invalid frame index rejected");
        System.out.println("PBR frames: pixels/mips, order/times, interpolation, static image, invalid metadata — PASS");
    }

    private static void uniformGenerations() {
        float[] value = {5f};
        FloatCachedUniform uniform = new FloatCachedUniform("check", UniformUpdateFrequency.CUSTOM, () -> value[0]);
        uniform.update(); int first = uniform.valueGen();
        uniform.update(); require(uniform.valueGen() == first, "unchanged uniform skips upload generation");
        value[0] = 6f; uniform.update(); require(uniform.valueGen() == first + 1, "changed uniform advances generation");
        System.out.println("Custom uniform cache: stable generation and value update — PASS");
    }

    private static final class RecordingUniformHolder implements LocationalUniformHolder {
        final Map<String, UniformType> locations = new LinkedHashMap<>();

        @Override public OptionalInt location(String name, UniformType type) {
            require(!locations.containsKey(name), "duplicate location registration: " + name);
            locations.put(name, type);
            return OptionalInt.of(locations.size());
        }
        @Override public LocationalUniformHolder addUniform(UniformUpdateFrequency frequency, Uniform uniform) { return this; }
        @Override public UniformHolder externallyManagedUniform(String name, UniformType type) { return this; }
    }

    private static float floatValue(CustomUniforms uniforms, String name) {
        FunctionReturn result = new FunctionReturn();
        uniforms.getVariable(name).evaluateTo(uniforms, result);
        return result.floatReturn;
    }

    private static void customUniformOverrides() {
        float[] source = {2f};
        int[] shadowedReads = {0};
        CustomUniforms.Builder builder = new CustomUniforms.Builder();
        builder.addVariable("float", "isEyeInCave", "source * 3.0", true);
        builder.addVariable("float", "isEyeInCave", "99.0", true);
        builder.addVariable("float", "intermediate", "isEyeInCave + 1.0", false);
        builder.addVariable("float", "result", "intermediate * 2.0", true);
        builder.addVariable("bool", "switchValue", "1.0 > 0.0", false);
        builder.addVariable("float", "typedResult", "if(switchValue, 7.0, 8.0)", true);
        CustomUniforms uniforms = builder.build(holder -> {
            holder.uniform1f(UniformUpdateFrequency.PER_FRAME, "source", (FloatSupplier) () -> source[0]);
            holder.uniform1f(UniformUpdateFrequency.PER_FRAME, "isEyeInCave", (FloatSupplier) () -> { shadowedReads[0]++; return 90f; });
            holder.uniform1f(UniformUpdateFrequency.PER_FRAME, "switchValue", (FloatSupplier) () -> { shadowedReads[0]++; return 0f; });
        });

        RecordingUniformHolder target = new RecordingUniformHolder();
        uniforms.assignTo(target);
        require(target.locations.keySet().equals(Set.of("source", "isEyeInCave", "result", "typedResult")),
            "fixed and declared uniform locations only: " + target.locations);
        require(target.locations.get("isEyeInCave") == UniformType.FLOAT, "pack override location type");
        uniforms.optimise();
        uniforms.update();
        require(floatValue(uniforms, "isEyeInCave") == 6f, "pack expression overrides fixed input and duplicate declaration");
        require(floatValue(uniforms, "result") == 14f, "dependent expression uses overridden value");
        require(floatValue(uniforms, "typedResult") == 7f, "resolver uses overridden pack type");
        require(shadowedReads[0] == 0, "shadowed fixed suppliers must not update");
        source[0] = 4f;
        uniforms.update();
        require(floatValue(uniforms, "result") == 26f, "dependencies update in order on later frames");

        CustomUniforms.Builder invalidBuilder = new CustomUniforms.Builder();
        invalidBuilder.addVariable("float", "overridden", "unknownInput", true);
        invalidBuilder.addVariable("float", "dependent", "overridden + 1.0", true);
        CustomUniforms invalid = invalidBuilder.build(holder -> holder.uniform1f(
            UniformUpdateFrequency.PER_FRAME, "overridden", (FloatSupplier) () -> 42f));
        RecordingUniformHolder invalidTarget = new RecordingUniformHolder();
        invalid.assignTo(invalidTarget);
        require(!invalid.hasVariable("overridden") && !invalidTarget.locations.containsKey("dependent")
            && !invalidTarget.locations.containsKey("overridden"), "invalid override must not fall back to fixed input");

        CustomUniforms.Builder cyclicBuilder = new CustomUniforms.Builder();
        cyclicBuilder.addVariable("float", "loop", "loop + 1.0", true);
        boolean cycleRejected = false;
        try {
            cyclicBuilder.build(holder -> holder.uniform1f(UniformUpdateFrequency.PER_FRAME, "loop", (FloatSupplier) () -> 42f));
        } catch (IllegalStateException expected) {
            cycleRejected = expected.getMessage().contains("Circular reference");
        }
        require(cycleRejected, "overridden fixed input must not hide a circular reference");
        System.out.println("Custom uniforms: pack overrides, declared types, dependency updates, output registration, duplicate names — PASS");
    }

    private static void clearColourDirectives() {
        final DispatchingDirectiveHolder holder = new DispatchingDirectiveHolder();
        final org.joml.Vector4f[] colour = {null};
        holder.acceptConstVec4Directive("colortex1ClearColor", value -> colour[0] = value);
        for (float scalar : new float[]{0f, 0.25f, -0.125f}) {
            holder.processDirective(ConstDirectiveParser.findDirectiveInLine(
                "const vec4 colortex1ClearColor = vec4(" + scalar + ");").orElseThrow());
            require(colour[0].equals(new org.joml.Vector4f(scalar)), "vec4 scalar clear colour " + scalar);
        }
        holder.processDirective(ConstDirectiveParser.findDirectiveInLine(
            "const vec4 colortex1ClearColor = vec4(0.25, 0.5, 0.75, 1.0);").orElseThrow());
        require(colour[0].equals(new org.joml.Vector4f(0.25f, 0.5f, 0.75f, 1f)), "vec4 component clear colour");
        for (String invalid : new String[]{"vec4(1.0, 2.0)", "vec4(1.0,)", "vec4()", "vec4(1,2,3,4,5)", "missing", "vec4 1.0"}) {
            colour[0] = null;
            holder.processDirective(ConstDirectiveParser.findDirectiveInLine("const vec4 colortex1ClearColor = " + invalid + ";").orElseThrow());
            require(colour[0] == null, "malformed vec4 directive accepted: " + invalid);
        }
        System.out.println("Clear colour directives: vec4 scalar broadcast, four components, malformed arity/constructor — PASS");
    }

    private static void externalUniformTypes() throws ReflectiveOperationException {
        final java.lang.reflect.Method compatible = net.coderbot.iris.gl.program.ProgramUniforms.class.getDeclaredMethod(
            "isCompatibleExternalType", com.gtnewhorizons.angelica.glsm.shader.UniformType.class, int.class);
        compatible.setAccessible(true);
        final var bool = com.gtnewhorizons.angelica.glsm.shader.UniformType.BOOL;
        final var integer = com.gtnewhorizons.angelica.glsm.shader.UniformType.INT;
        require((Boolean) compatible.invoke(null, bool, org.lwjgl.opengl.GL20.GL_BOOL), "external GLSL bool accepts BOOL");
        require((Boolean) compatible.invoke(null, integer, org.lwjgl.opengl.GL20.GL_BOOL), "external GLSL bool accepts integer upload");
        require(!(Boolean) compatible.invoke(null, bool, org.lwjgl.opengl.GL11.GL_INT), "BOOL must not mask a GLSL int mismatch");
        require(!(Boolean) compatible.invoke(null, bool, org.lwjgl.opengl.GL11.GL_FLOAT), "BOOL must not mask a GLSL float mismatch");
        require(!(Boolean) compatible.invoke(null, com.gtnewhorizons.angelica.glsm.shader.UniformType.VEC3,
            org.lwjgl.opengl.GL20.GL_BOOL), "GLSL bool rejects vector upload");
        System.out.println("External uniform types: GLSL bool / integer carrier compatibility, real type mismatches rejected — PASS");
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        externalUniformTypes();
        clearColourDirectives();
        var propertyList = net.coderbot.iris.shaderpack.materialmap.BlockEntry.parse("minecraft:planks:variant=oak,birch");
        require(propertyList.stateProperties().equals(Map.of("variant", "oak,birch")), "property value list retained");
        var properties = net.coderbot.iris.shaderpack.materialmap.BlockEntry.parse("minecraft:log:axis=x,y,variant=oak");
        require(properties.stateProperties().equals(Map.of("axis", "x,y", "variant", "oak")), "value list and second property");
        var metadata = net.coderbot.iris.shaderpack.materialmap.BlockEntry.parse("minecraft:wool:0,14");
        require(metadata.metas().equals(Set.of(0, 14)), "numeric metadata list retained");
        System.out.println("Material tokenizer: property value lists, multiple properties, numeric metadata lists — PASS");
        String[][] versions = {{"3.30 NVIDIA via Cg compiler", "330"}, {"4.60 NVIDIA", "460"},
            {"4.6.0 NVIDIA 615.78.08", "460"}, {"3.3 Mesa", "330"}, {"1.20", "120"},
            {"OpenGL ES 3.2 Mesa", "320"}, {"OpenGL ES GLSL ES 3.20", "320"}};
        for (String[] version : versions) require(iriscr.platform.GlVersions.parse(version[0]).equals(version[1]), "driver version " + version[0]);
        boolean invalidVersion = false;
        try { iriscr.platform.GlVersions.parse("not a driver version"); }
        catch (IllegalStateException expected) { invalidVersion = true; }
        require(invalidVersion, "invalid GL version rejected");
        System.out.println("GL/GLSL driver versions: decimal precision, vendor/patch suffix, ES, invalid input — PASS");
        net.coderbot.iris.compat.dh.DHCompat.run();
        require(!net.coderbot.iris.compat.dh.DHCompat.isPresent(), "absent DH before FML mod discovery");
        System.out.println("Early optional integration detection without a populated FML mod index — PASS");
        dimensions(); parity(); nbt(); animationFrames(); uniformGenerations(); customUniformOverrides();
    }
}

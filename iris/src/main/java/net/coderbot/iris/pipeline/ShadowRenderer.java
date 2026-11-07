package net.coderbot.iris.pipeline;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizons.angelica.compat.mojang.Camera;
import com.gtnewhorizons.angelica.compat.mojang.GameModeUtil;
import com.gtnewhorizons.angelica.compat.toremove.MatrixStack;
import iriscr.config.IrisSettings;
import iriscr.checks.ShadowPassChecks;
import com.gtnewhorizons.angelica.glsm.GLDebug;
import com.gtnewhorizons.angelica.glsm.GLSMCurrentAttribs;
import com.gtnewhorizons.angelica.glsm.GLSMDepthStencilAlpha;
import com.gtnewhorizons.angelica.glsm.GLSMEnable;
import com.gtnewhorizons.angelica.glsm.GLSMMatrices;
import com.gtnewhorizons.angelica.glsm.GLSMRasterizer;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import com.gtnewhorizons.angelica.glsm.profiling.Tracy;
import com.gtnewhorizons.angelica.glsm.RenderSystem;
import com.gtnewhorizons.angelica.rendering.RenderingState;
import org.taumc.celeritas.impl.render.terrain.VintageRenderSectionManager;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import lombok.Setter;
import net.coderbot.iris.Iris;
import net.coderbot.iris.compat.dh.DHCompat;
import net.coderbot.iris.gui.option.IrisVideoSettings;
import net.coderbot.iris.layer.GbufferPrograms;
import net.coderbot.iris.shaderpack.PackDirectives;
import net.coderbot.iris.shaderpack.PackShadowDirectives;
import net.coderbot.iris.shaderpack.ProgramSource;
import net.coderbot.iris.shaderpack.ShadowCullState;
import net.coderbot.iris.shadow.ShadowMatrices;
import net.coderbot.iris.shadows.CullingDataCache;
import net.coderbot.iris.shadows.ShadowCompositeRenderer;
import net.coderbot.iris.shadows.ShadowGraphGate;
import net.coderbot.iris.shadows.ShadowRenderTargets;
import net.coderbot.iris.shadows.frustum.BoxCuller;
import net.coderbot.iris.shadows.frustum.CullEverythingFrustum;
import net.coderbot.iris.shadows.frustum.FrustumHolder;
import net.coderbot.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum;
import net.coderbot.iris.shadows.frustum.advanced.SafeZoneCullingFrustum;
import net.coderbot.iris.shadows.frustum.fallback.BoxCullingFrustum;
import net.coderbot.iris.shadows.frustum.fallback.NonCullingFrustum;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.coderbot.iris.uniforms.CelestialUniforms;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.ViewportProvider;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBTextureSwizzle;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public class ShadowRenderer {
	private static final long P_SHADOW_ENTITIES_RENDERED = Tracy.plotHandle("shadow.entitiesRendered");
	private static final Tracy.ZoneId Z_GEN_MIPMAP = Tracy.zoneId("genMipmap", Tracy.COLOR_IRIS);
	private static final Tracy.ZoneId Z_SHADOW_FRUSTUM = Tracy.zoneId("shadowFrustum", Tracy.COLOR_IRIS);
	private static final Tracy.ZoneId Z_SHADOW_VIEWPORT = Tracy.zoneId("shadowViewport", Tracy.COLOR_IRIS);
	private static final Tracy.ZoneId Z_SHADOW_MODEL_PARTS = Tracy.zoneId("shadowModelParts", Tracy.COLOR_IRIS);
	private static final Tracy.ZoneId Z_SHADOW_GRAPH_JOIN = Tracy.zoneId("shadowGraphJoin", Tracy.COLOR_IRIS);

	public static final Matrix4f MODELVIEW = new Matrix4f();
    public static final FloatBuffer MODELVIEW_BUFFER = BufferUtils.createFloatBuffer(16);
	public static final Matrix4f PROJECTION = new Matrix4f();
	public static final List<List<TileEntity>> visibleTileEntities = new ArrayList<>();
	public static final List<List<TileEntity>> globalTileEntities = new ArrayList<>();
	public static boolean ACTIVE = false;

	public static Frustum FRUSTUM;

	private static final Comparator<Entity> ENTITY_CLASS_COMPARATOR = Comparator.comparingInt(a -> System.identityHashCode(a.getClass()));
	private static final NonCullingFrustum NON_CULLING_FRUSTUM = new NonCullingFrustum();
	private static final CullEverythingFrustum CULL_EVERYTHING_FRUSTUM = new CullEverythingFrustum();

	public static ShadowRenderTargets CURRENT_TARGETS = null;
	private static Viewport playerViewport;

	/** Binds the viewport captured from the actual player frustum for the duration of a shadow pass. */
	public static Viewport setPlayerViewport(Viewport viewport) {
		Viewport previous = playerViewport;
		playerViewport = viewport;
		return previous;
	}
	private final float halfPlaneLength;
	private final float voxelDistance;
	private final float renderDistanceMultiplier;
	private final float entityShadowDistanceMultiplier;
	private final int resolution;
	private final float intervalSize;
	private final Float fov;
	private final ShadowRenderTargets targets;
	private final ShadowCullState packCullingState;
	private final ShadowCompositeRenderer compositeRenderer;
	private boolean packHasVoxelization;

	private final boolean shouldRenderTerrain;
	private final boolean shouldRenderTranslucent;
	private final boolean shouldRenderEntities;
	private final boolean shouldRenderPlayer;
	private final boolean shouldRenderBlockEntities;
	private final boolean shouldRenderLightBlockEntities;
	private final float sunPathRotation;
	private final List<MipmapPass> mipmapPasses = new ArrayList<>();
	private final String debugStringOverall;
	private FrustumHolder terrainFrustumHolder;
	private FrustumHolder entityFrustumHolder;
	private int renderedShadowEntities = 0;
	private int renderedShadowTileEntities = 0;
	private Profiler profiler;
	private final ObjectArrayList<Entity> renderedEntitiesList = new ObjectArrayList<>(64);
	private final MatrixStack shadowModelView = new MatrixStack();
	private final CelestialUniforms celestialUniforms;


	private static final class MemoizedBoxCuller {
		private BoxCuller culler;
		private double lastDistance;

		BoxCuller get(double distance) {
			if (culler == null) {
				culler = new BoxCuller(distance);
				lastDistance = distance;
			} else if (lastDistance != distance) {
				culler.setMaxDistance(distance);
				lastDistance = distance;
			}
			return culler;
		}
	}

	private static final class FrustumCaches {
		final AdvancedShadowCullingFrustum advancedFrustum = new AdvancedShadowCullingFrustum();
		final MemoizedBoxCuller boxCuller = new MemoizedBoxCuller();
		final MemoizedBoxCuller advancedBoxCuller = new MemoizedBoxCuller();
		final MemoizedBoxCuller safeZoneDistanceCuller = new MemoizedBoxCuller();
		SafeZoneCullingFrustum safeZoneFrustum;
		BoxCullingFrustum boxCullingFrustum;
		String distanceInfo = "(unavailable)";
		String cullingInfo = "(unavailable)";
		int infoBranch = -1;
		double infoDistance = Double.NaN;
		int infoRenderDistanceBlocks = -1;
		boolean infoHasSafeZone;
		boolean infoPackSetter;
	}

	private static final int INFO_BRANCH_DISTANCE_ONLY = 0;
	private static final int INFO_BRANCH_ADVANCED = 1;

	private static final long SHADOW_RELAY_MAX_AGE_NANOS = 250_000_000L;

	public static boolean SHADOW_TERRAIN_RELAID = true;
	private static float activeShadowAngle = Float.NaN;

	private final FrustumCaches terrainFrustumCaches = new FrustumCaches();
	private final FrustumCaches entityFrustumCaches = new FrustumCaches();
	private float lastGraphShadowAngle = Float.NaN;
	private float relayShadowAngle = Float.NaN;
	/** A shadow search was submitted by the last shadow pass; with async occlusion its lists are published by this pass's join. */
	private boolean shadowSearchPending;
	private float searchedShadowAngle = Float.NaN;

	private float shadowAngleDelta() {
		final Vector4f light = celestialUniforms.getShadowLightPositionInWorldSpace();
		final float x = light.x(), y = light.y(), z = light.z();
		final float length = (float) Math.sqrt(x * x + y * y + z * z);
		return ShadowGraphGate.deltaForElevation(length > 0.0f ? y / length : 1.0f,
			ShadowGraphGate.degreesToRotation(IrisSettings.shadowGraphAngleDelta),
			IrisSettings.shadowGraphHorizonScale);
	}

	private long lastRelayNanos;
    private int frameCounter;
	private final Vector3f shadowLightVectorCache = new Vector3f();
	private final MemoizedBoxCuller tileEntityCuller = new MemoizedBoxCuller();
	private final boolean shouldRenderDH;
	private final float nearPlane, farPlane;
	private final BooleanSupplier packUsesShadowtex1;

	public ShadowRenderer(ProgramSource shadow, PackDirectives directives, ShadowRenderTargets shadowRenderTargets, ShadowCompositeRenderer compositeRenderer, BooleanSupplier packUsesShadowtex1) {

		this.profiler = Minecraft.getMinecraft().profiler;
		SHADOW_TERRAIN_RELAID = true;
		activeShadowAngle = Float.NaN;

		final PackShadowDirectives shadowDirectives = directives.getShadowDirectives();
		this.nearPlane = shadowDirectives.getNearPlane();
		this.farPlane = shadowDirectives.getFarPlane();

		this.halfPlaneLength = shadowDirectives.getDistance();
		this.voxelDistance = shadowDirectives.getVoxelDistance();
		this.renderDistanceMultiplier = shadowDirectives.getDistanceRenderMul();
		this.entityShadowDistanceMultiplier = shadowDirectives.getEntityShadowDistanceMul();
		this.resolution = shadowDirectives.getResolution();
		this.intervalSize = shadowDirectives.getIntervalSize();
		this.shouldRenderTerrain = shadowDirectives.shouldRenderTerrain();
		this.shouldRenderTranslucent = shadowDirectives.shouldRenderTranslucent();
		this.shouldRenderEntities = shadowDirectives.shouldRenderEntities();
		this.shouldRenderPlayer = shadowDirectives.shouldRenderPlayer();
		this.shouldRenderBlockEntities = shadowDirectives.shouldRenderBlockEntities();
		this.shouldRenderLightBlockEntities = shadowDirectives.shouldRenderLightBlockEntities();
		this.shouldRenderDH = shadowDirectives.isDhShadowEnabled().orElse(false);
		this.packUsesShadowtex1 = packUsesShadowtex1;

		this.compositeRenderer = compositeRenderer;

		debugStringOverall = "half plane = " + halfPlaneLength + " meters @ " + resolution + "x" + resolution;

		this.terrainFrustumHolder = new FrustumHolder("terrain");
		this.entityFrustumHolder = new FrustumHolder("entity");

		this.fov = shadowDirectives.getFov();
		this.targets = shadowRenderTargets;

		if (shadow != null) {
			// Assume that the shader pack is doing voxelization if a geometry shader is detected.
			// Also assume voxelization if image load / store is detected.
			this.packHasVoxelization = shadow.getGeometrySource().isPresent();
			this.packCullingState = shadowDirectives.getCullingState();
		} else {
			this.packHasVoxelization = false;
			this.packCullingState = ShadowCullState.DEFAULT;
		}

		this.sunPathRotation = directives.getSunPathRotation();
		this.celestialUniforms = new CelestialUniforms(this.sunPathRotation);

//		this.buffers = new RenderBuffers();
//
//		if (this.buffers instanceof RenderBuffersExt) {
//			this.renderBuffersExt = (RenderBuffersExt) buffers;
//		} else {
//			this.renderBuffersExt = null;
//		}

		configureSamplingSettings(shadowDirectives);
	}

	public void setUsesImages(boolean usesImages) {
		this.packHasVoxelization = packHasVoxelization || usesImages;
		this.shadowWritesImages = usesImages;
	}

	private boolean shadowWritesImages;

	public boolean shadowTerrainAlwaysRelays() {
		return !shouldRenderTerrain || voxelizationActive() || shadowWritesImages;
	}

	public static boolean shadowGraphGateIsNotBypassed() {
		return !(Iris.getPipelineManager().getPipelineNullable() instanceof DeferredWorldRenderingPipeline deferred)
            || deferred.getShadowRenderer() == null || !deferred.getShadowRenderer().shadowTerrainAlwaysRelays();
	}

    public static MatrixStack createShadowModelView(float sunPathRotation, float intervalSize) {
		// Use entity position for shadow matrix
		final Vector3d entityPos = Camera.INSTANCE.getEntityPos();

		final float angle = Float.isNaN(activeShadowAngle) ? getShadowAngle() : activeShadowAngle;

		// Set up our modelview matrix stack
		final MatrixStack modelView = new MatrixStack();
		ShadowMatrices.createModelViewMatrix(modelView, angle, intervalSize, sunPathRotation, entityPos.x, entityPos.y, entityPos.z);

		return modelView;
	}

	private MatrixStack getShadowModelView(float shadowAngle) {
		final Vector3d entityPos = Camera.INSTANCE.getEntityPos();

		shadowModelView.reset();
		ShadowMatrices.createModelViewMatrix(shadowModelView, shadowAngle, this.intervalSize, this.sunPathRotation, entityPos.x, entityPos.y, entityPos.z);
		return shadowModelView;
	}

	private static WorldClient getLevel() {
		return Objects.requireNonNull(Minecraft.getMinecraft().world);
	}

	private static float getSkyAngle() {
        return Minecraft.getMinecraft().world.getCelestialAngle(CapturedRenderingState.INSTANCE.getTickDelta());
	}

	private static float getSunAngle() {
		final float skyAngle = getSkyAngle();

		if (skyAngle < 0.75F) {
			return skyAngle + 0.25F;
		} else {
			return skyAngle - 0.75F;
		}
	}

	private static float getShadowAngle() {
		float shadowAngle = getSunAngle();

		if (!CelestialUniforms.isDay()) {
			shadowAngle -= 0.5F;
		}

		return shadowAngle;
	}

	private void configureSamplingSettings(PackShadowDirectives shadowDirectives) {
		final ImmutableList<PackShadowDirectives.DepthSamplingSettings> depthSamplingSettings =
			shadowDirectives.getDepthSamplingSettings();

		final ImmutableList<PackShadowDirectives.SamplingSettings> colorSamplingSettings =
			shadowDirectives.getColorSamplingSettings();

		GLSMTextures.glActiveTexture(GL13.GL_TEXTURE4);

		configureDepthSampler(targets.getDepthTexture().getTextureId(), depthSamplingSettings.get(0));

		configureDepthSampler(targets.getDepthTextureNoTranslucents().getTextureId(), depthSamplingSettings.get(1));

		for (int i = 0; i < Math.min(colorSamplingSettings.size(), targets.getNumColorTextures()); i++) {
			if (targets.get(i) == null) continue;
			int glTextureId = targets.get(i).getMainTexture();

			configureSampler(glTextureId, colorSamplingSettings.get(i));
		}

		GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0);
	}

    private final IntBuffer swizzleBuf = BufferUtils.createIntBuffer(4);
	private void configureDepthSampler(int glTextureId, PackShadowDirectives.DepthSamplingSettings settings) {
		configureDepthCompareMode(glTextureId, settings.getHardwareFiltering());

		// Workaround for issues with old shader packs like Chocapic v4.
		// They expected the driver to put the depth value in z, but it's supposed to only
		// be available in r. So we set up the swizzle to fix that.
        swizzleBuf.rewind();
        swizzleBuf.put(new int[] { GL11.GL_RED, GL11.GL_RED, GL11.GL_RED, GL11.GL_ONE }).rewind();
		RenderSystem.texParameteriv(glTextureId, GL11.GL_TEXTURE_2D, ARBTextureSwizzle.GL_TEXTURE_SWIZZLE_RGBA, swizzleBuf);

		configureSampler(glTextureId, settings);
	}

	public static void configureDepthCompareMode(int glTextureId, boolean hardwareFiltering) {
		if (hardwareFiltering && !RenderSystem.supportsSamplerObjects()) {
			// We have to do this or else shadow hardware filtering breaks entirely!
			RenderSystem.texParameteri(glTextureId, GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
		} else {
			// A texture may be read by both sampler2D and sampler2DShadow. Sampler
			// objects supply comparison per binding; the texture default must stay raw.
			RenderSystem.texParameteri(glTextureId, GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
		}
	}

	private void configureSampler(int glTextureId, PackShadowDirectives.SamplingSettings settings) {
		if (settings.getMipmap()) {
			final int filteringMode = settings.getNearest() ? GL11.GL_NEAREST_MIPMAP_NEAREST : GL11.GL_LINEAR_MIPMAP_LINEAR;
			mipmapPasses.add(new MipmapPass(glTextureId, filteringMode));
		}

		if (!settings.getNearest()) {
			// Make sure that things are smoothed
			RenderSystem.texParameteri(glTextureId, GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
			RenderSystem.texParameteri(glTextureId, GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		} else {
			RenderSystem.texParameteri(glTextureId, GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			RenderSystem.texParameteri(glTextureId, GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
		}
	}

	private void generateMipmaps() {
		GLSMTextures.glActiveTexture(GL13.GL_TEXTURE4);

		for (MipmapPass mipmapPass : mipmapPasses) {
			setupMipmappingForTexture(mipmapPass.getTexture(), mipmapPass.getTargetFilteringMode());
		}

		GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0);
	}

	private void setupMipmappingForTexture(int texture, int filteringMode) {
		if (Tracy.ENABLED) {
			Tracy.beginZone(Z_GEN_MIPMAP);
			Tracy.zoneValue(texture);
		}
		try {
			RenderSystem.generateMipmaps(texture, GL11.GL_TEXTURE_2D);
		} finally {
			if (Tracy.ENABLED) Tracy.endZone();
		}
		RenderSystem.texParameteri(texture, GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filteringMode);
	}

	private FrustumHolder createShadowFrustum(float renderMultiplier, FrustumHolder holder, FrustumCaches caches) {
		// TODO: Cull entities / block entities with Advanced Frustum Culling even if voxelization is detected.
		final int renderDistanceBlocks = Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16;

		if ((packCullingState == ShadowCullState.DISTANCE || packHasVoxelization) && packCullingState != ShadowCullState.ADVANCED && packCullingState != ShadowCullState.SAFE_ZONE) {
			final double distance = halfPlaneLength * renderMultiplier;
			final boolean packSetter = packCullingState == ShadowCullState.DISTANCE;
			final boolean capped = distance <= 0 || distance > renderDistanceBlocks;

			if (infoInputsChanged(caches, INFO_BRANCH_DISTANCE_ONLY, distance, renderDistanceBlocks, false, packSetter)) {
				final String reason = packSetter ? "(set by shader pack)" : "(voxelization detected)";

				if (capped) {
					caches.distanceInfo = renderDistanceBlocks + " blocks (capped by normal render distance)";
					caches.cullingInfo = "disabled " + reason;
				} else {
					caches.distanceInfo = distance + " blocks (set by shader pack)";
					caches.cullingInfo = "distance only " + reason;
				}
			}

			if (capped) {
				return applyInfo(holder, NON_CULLING_FRUSTUM, caches);
			}

			return applyInfo(holder, getOrCreateBoxCullingFrustum(distance, caches), caches);
		} else {
			final boolean hasSafeZone = packCullingState == ShadowCullState.SAFE_ZONE;

			if (hasSafeZone && renderMultiplier < 0) renderMultiplier = 1.0f;

			final boolean userSetter = renderMultiplier < 0;
			double distance = (hasSafeZone ? voxelDistance : halfPlaneLength) * renderMultiplier;

			if (userSetter) {
                // TODO: GUI
				distance = IrisVideoSettings.shadowDistance * 16; // can be zero :(
			}

			final boolean capped = distance >= renderDistanceBlocks && !hasSafeZone;
			final boolean cullEverything = !capped && distance == 0.0 && !hasSafeZone;

			if (infoInputsChanged(caches, INFO_BRANCH_ADVANCED, distance, renderDistanceBlocks, hasSafeZone, !userSetter)) {
				if (capped) {
					caches.distanceInfo = renderDistanceBlocks + " blocks (capped by normal render distance)";
				} else {
					caches.distanceInfo = distance + " blocks " + (userSetter ? "(set by user)" : "(set by shader pack)");
				}

				if (cullEverything) {
					caches.cullingInfo = "no shadows rendered";
				} else {
					caches.cullingInfo = hasSafeZone ? "Safe Zone Frustum Culling enabled" : "Advanced Occlusion Culling enabled";
				}
			}

			if (cullEverything) {
				return applyInfo(holder, CULL_EVERYTHING_FRUSTUM, caches);
			}

			final BoxCuller boxCuller = capped ? null : caches.advancedBoxCuller.get(distance);

			final Vector4f shadowLightPosition = celestialUniforms.getShadowLightPositionInWorldSpace();
			shadowLightVectorCache.set(shadowLightPosition.x(), shadowLightPosition.y(), shadowLightPosition.z());
			shadowLightVectorCache.normalize();

			final Matrix4fc projView = ((shouldRenderDH && DHCompat.hasRenderingEnabled()) ? DHCompat.getProjection() : RenderingState.INSTANCE.getProjectionMatrix());

			if (hasSafeZone) {
				if (caches.safeZoneFrustum == null) {
					caches.safeZoneFrustum = new SafeZoneCullingFrustum();
				}
				caches.safeZoneFrustum.init(RenderingState.INSTANCE.getModelViewMatrix(), projView, shadowLightVectorCache,
					boxCuller, caches.safeZoneDistanceCuller.get(halfPlaneLength * renderMultiplier));
				return applyInfo(holder, caches.safeZoneFrustum, caches);
			} else {
				caches.advancedFrustum.init(RenderingState.INSTANCE.getModelViewMatrix(), projView, shadowLightVectorCache, boxCuller);
				return applyInfo(holder, caches.advancedFrustum, caches);
			}
		}
	}

	private static boolean infoInputsChanged(FrustumCaches caches, int branch, double distance, int renderDistanceBlocks, boolean hasSafeZone, boolean packSetter) {
		if (caches.infoBranch == branch && caches.infoDistance == distance
			&& caches.infoRenderDistanceBlocks == renderDistanceBlocks
			&& caches.infoHasSafeZone == hasSafeZone && caches.infoPackSetter == packSetter) {
			return false;
		}

		caches.infoBranch = branch;
		caches.infoDistance = distance;
		caches.infoRenderDistanceBlocks = renderDistanceBlocks;
		caches.infoHasSafeZone = hasSafeZone;
		caches.infoPackSetter = packSetter;
		return true;
	}

	private static FrustumHolder applyInfo(FrustumHolder holder, Frustum frustum, FrustumCaches caches) {
		final boolean changed = !caches.cullingInfo.equals(holder.getCullingInfo())
			|| !caches.distanceInfo.equals(holder.getDistanceInfo());
		holder.setInfo(frustum, caches.distanceInfo, caches.cullingInfo);

		if (changed) {
			Iris.logger.info("Shadow culling ({}): {}, {}", holder.getRole(), caches.cullingInfo, caches.distanceInfo);
		}

		return holder;
	}

	private static BoxCullingFrustum getOrCreateBoxCullingFrustum(double distance, FrustumCaches caches) {
		final BoxCuller culler = caches.boxCuller.get(distance);

		if (caches.boxCullingFrustum == null) {
			caches.boxCullingFrustum = new BoxCullingFrustum(culler);
		}
		return caches.boxCullingFrustum;
	}

	private void setupGlState(Matrix4f projMatrix) {
		GLSMRasterizer.glViewport(0, 0, resolution, resolution);

		// Set up our projection matrix and load it into the legacy matrix stack
		RenderSystem.setupProjectionMatrix(projMatrix);

		// Disable backface culling
		// This partially works around an issue where if the front face of a mountain isn't visible, it casts no
		// shadow.
		//
		// However, it only partially resolves issues of light leaking into caves.
		//
		// TODO: Better way of preventing light from leaking into places where it shouldn't
		GLSMRasterizer.disableCull();
	}

	private void restoreGlState() {
		// Restore backface culling
        GLSMRasterizer.enableCull();

		// Make sure to unload the projection matrix
		RenderSystem.restoreProjectionMatrix();

		GLSMDepthStencilAlpha.glDepthFunc(GL11.GL_LEQUAL);
		GLSMDepthStencilAlpha.glClearDepth(1.0);

		// Restore main framebuffer and viewport
		Minecraft mc = Minecraft.getMinecraft();
		mc.getFramebuffer().bindFramebuffer(false);
		GLSMRasterizer.glViewport(0, 0, mc.displayWidth, mc.displayHeight);
	}

	private void copyPreTranslucentDepth() {
		if (!packUsesShadowtex1.getAsBoolean()) {
			return;
		}

		profiler.endStartSection("iris_shadow_translucent_depth_copy");

		targets.copyPreTranslucentDepth();
	}

	private void renderEntities(EntityRenderer levelRenderer, Frustum frustum, Object bufferSource, MatrixStack modelView, double cameraX, double cameraY, double cameraZ, float tickDelta) {
		profiler.startSection("iris_shadow_cull");
        try {

		renderedEntitiesList.clear();

		final boolean playerIsSpectator = GameModeUtil.isSpectator();
		final EntityPlayer player = Minecraft.getMinecraft().player;

		for (Entity entity : getLevel().loadedEntityList) {
			if (playerIsSpectator && entity == player) continue;

			if (!entity.ignoreFrustumCheck && !frustum.isBoundingBoxInFrustum(entity.getEntityBoundingBox())) continue;

			renderedEntitiesList.add(entity);
		}

		profiler.endStartSection("iris_shadow_sort");

		renderedEntitiesList.unstableSort(ENTITY_CLASS_COMPARATOR);

		profiler.endStartSection("iris_shadow_build_geometry");

		setupEntityShadowState(modelView, cameraX, cameraY, cameraZ);
		try {
			for (Entity entity : renderedEntitiesList) {
				final long start = Tracy.ENABLED ? System.nanoTime() : 0L;
				boolean completed = false;
				try {
					Minecraft.getMinecraft().getRenderManager().renderEntityStatic(entity, tickDelta, false);
                    completed = true;
				} finally {
				}
			}
		} finally {
			try {
                flushShadowModelParts();
            } finally {
                teardownEntityShadowState();
            }
		}

		renderedShadowEntities = renderedEntitiesList.size();
		if (Tracy.ENABLED) Tracy.plotInt(P_SHADOW_ENTITIES_RENDERED, renderedShadowEntities);

        } finally {
		    profiler.endSection();
        }
	}

	private boolean entityFrustumConstrained;

	private Frustum createEntityShadowFrustum(double entityX, double entityY, double entityZ) {
        // Shader packs can shrink the entity shadow distance so faraway entities skip the shadow pass
        entityFrustumConstrained = false;
		if (Tracy.ENABLED) Tracy.beginZone(Z_SHADOW_FRUSTUM);
		try {
			if (entityShadowDistanceMultiplier == 1.0F || entityShadowDistanceMultiplier < 0.0F) {
				entityFrustumHolder.setInfo(terrainFrustumHolder.getFrustum(), terrainFrustumHolder.getDistanceInfo(), terrainFrustumHolder.getCullingInfo());
				return entityFrustumHolder.getFrustum();
			}

			entityFrustumConstrained = true;
			entityFrustumHolder = createShadowFrustum(renderDistanceMultiplier * entityShadowDistanceMultiplier, entityFrustumHolder, entityFrustumCaches);
			final Frustum frustum = entityFrustumHolder.getFrustum();
			frustum.setPosition(entityX, entityY, entityZ);
			return frustum;
		} finally {
			if (Tracy.ENABLED) Tracy.endZone();
		}
	}

	private void applyEntityShadowViewport(Frustum entityShadowFrustum) {
		if (Tracy.ENABLED) Tracy.beginZone(Z_SHADOW_VIEWPORT);
		try {
			((iriscr.mixin.CeleritasWorldRendererAccess) CeleritasWorldRenderer.instance()).iriscr$setCurrentViewport(((ViewportProvider) entityShadowFrustum).sodium$createViewport());
		} finally {
			if (Tracy.ENABLED) Tracy.endZone();
		}
	}

	private void renderShadowEntitiesAndPlayer(EntityRenderer levelRenderer, Frustum entityShadowFrustum, MatrixStack modelView, double entityX, double entityY, double entityZ, float tickDelta) {
		if (shouldRenderEntities) {
			renderEntities(levelRenderer, entityShadowFrustum, null, modelView, entityX, entityY, entityZ, tickDelta);
		} else if (shouldRenderPlayer) {
			renderPlayerEntity(levelRenderer, entityShadowFrustum, null, modelView, entityX, entityY, entityZ, tickDelta);
		}
	}

	private static boolean voxelizationActive() {
		return Iris.getPipelineManager().getPipelineNullable() instanceof DeferredWorldRenderingPipeline deferred && deferred.getShadowVoxelizationCompute() != null;
	}

	private void renderSolidShadowTerrain(Minecraft mc, RenderGlobal rg, Camera playerCamera) {
		// Render all opaque terrain unless pack requests not to
		if (shouldRenderTerrain) {
			mc.renderEngine.bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
			Vector3d origin = playerCamera.getEntityPos();
            CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instance();
            renderer.drawChunkLayer(net.minecraft.util.BlockRenderLayer.SOLID, origin.x, origin.y, origin.z);
            renderer.drawChunkLayer(net.minecraft.util.BlockRenderLayer.CUTOUT_MIPPED, origin.x, origin.y, origin.z);
            renderer.drawChunkLayer(net.minecraft.util.BlockRenderLayer.CUTOUT, origin.x, origin.y, origin.z);
		}

		// Reset viewport in case terrain rendering changed it
		GLSMRasterizer.glViewport(0, 0, resolution, resolution);
	}

	// Saved RenderManager position for shadow pass
    private double savedRenderPosX, savedRenderPosY, savedRenderPosZ;

    /** Flushes deferred shadow-pass geometry while GL_POLYGON_OFFSET_FILL is still enabled. */
    private static void flushShadowModelParts() {
        if (Tracy.ENABLED) Tracy.beginZone(Z_SHADOW_MODEL_PARTS);
        try {
        } finally {
            if (Tracy.ENABLED) Tracy.endZone();
        }
    }

    private void setupEntityShadowState(MatrixStack modelView, double cameraX, double cameraY, double cameraZ) {
        savedRenderPosX = ((iriscr.mixin.RenderManagerAccess) Minecraft.getMinecraft().getRenderManager()).iriscr$getRenderPosX();
        savedRenderPosY = ((iriscr.mixin.RenderManagerAccess) Minecraft.getMinecraft().getRenderManager()).iriscr$getRenderPosY();
        savedRenderPosZ = ((iriscr.mixin.RenderManagerAccess) Minecraft.getMinecraft().getRenderManager()).iriscr$getRenderPosZ();

        Minecraft.getMinecraft().getRenderManager().setRenderPosition(cameraX, cameraY, cameraZ);

        GLSMEnable.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GLSMRasterizer.glPolygonOffset(1.0f, 1.0f);

        GLSMMatrices.glPushMatrix();
        MODELVIEW_BUFFER.clear().rewind();
        modelView.peek().getModel().get(MODELVIEW_BUFFER);
        GLSMMatrices.glLoadMatrix(MODELVIEW_BUFFER);
    }

    private void teardownEntityShadowState() {
        GLSMMatrices.glPopMatrix();

        GLSMEnable.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        GLSMRasterizer.glPolygonOffset(0.0f, 0.0f);

        Minecraft.getMinecraft().getRenderManager().setRenderPosition(savedRenderPosX, savedRenderPosY, savedRenderPosZ);
    }

	private void renderPlayerEntity(EntityRenderer levelRenderer, Frustum frustum, Object bufferSource, MatrixStack modelView, double cameraX, double cameraY, double cameraZ, float tickDelta) {
		profiler.startSection("iris_shadow_cull");
        try {

		EntityPlayer player = Minecraft.getMinecraft().player;

		// Skip if spectating or outside frustum
		if (GameModeUtil.isSpectator()) {
			renderedShadowEntities = 0;
			return;
		}

		if (!player.ignoreFrustumCheck && !frustum.isBoundingBoxInFrustum(player.getEntityBoundingBox())) {
			renderedShadowEntities = 0;
			return;
		}

		profiler.endStartSection("iris_shadow_build_geometry");

		int shadowEntities = 0;

		setupEntityShadowState(modelView, cameraX, cameraY, cameraZ);
		try {
			for (Entity passenger : player.getPassengers()) {
                Minecraft.getMinecraft().getRenderManager().renderEntityStatic(passenger, tickDelta, false);
				shadowEntities++;
			}

			if (player.getRidingEntity() != null) {
				Minecraft.getMinecraft().getRenderManager().renderEntityStatic(player.getRidingEntity(), tickDelta, false);
				shadowEntities++;
			}
			Minecraft.getMinecraft().getRenderManager().renderEntityStatic(player, tickDelta, false);
			shadowEntities++;
		} finally {
			try {
                flushShadowModelParts();
            } finally {
                teardownEntityShadowState();
            }
		}

		renderedShadowEntities = shadowEntities;

        } finally {
		    profiler.endSection();
        }
	}

    private void renderTileEntity(TileEntity tile, double cameraX, double cameraY, double cameraZ, float partialTicks) {
        final double distSq = tile.getDistanceSq(cameraX, cameraY, cameraZ);
        if (distSq >= tile.getMaxRenderDistanceSquared()) {
            return;
        }
        if (IrisSettings.cullShadowTileEntities) {
            final int maxD = IrisSettings.shadowTileEntityMaxDistance;
            if (distSq >= (double) maxD * maxD) {
                return;
            }
            if (IrisSettings.shadowSkipInMeshTileEntities) {
                final Block block = tile.getBlockType();
                if (block != null && block.getDefaultState().getRenderType() != net.minecraft.util.EnumBlockRenderType.INVISIBLE) {
                    return;
                }
            }
        }
        final World world = tile.getWorld();
        int brightness = world.getCombinedLight(tile.getPos(), 0);
        GLSMCurrentAttribs.setLightmapTextureCoords(GL13.GL_TEXTURE1, (float) brightness % 65536, (float) brightness / 65536);
        GLSMCurrentAttribs.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        TileEntityRendererDispatcher.instance.render(tile,
            (double)tile.getPos().getX() - cameraX,
            (double)tile.getPos().getY() - cameraY,
            (double)tile.getPos().getZ() - cameraZ,
            partialTicks
        );
    }

	private static boolean emitsLight(TileEntity tile) {
		return tile.getWorld().getBlockState(tile.getPos()).getLightValue(tile.getWorld(), tile.getPos()) > 0;
	}

	private void renderTileEntities(Object bufferSource, MatrixStack modelView, double cameraX, double cameraY, double cameraZ, float partialTicks, boolean hasEntityFrustum, boolean lightsOnly) {
		profiler.startSection("iris_shadow_build_blockentities");
        try {
		int shadowTileEntities = 0;
		BoxCuller culler = null;
		if (hasEntityFrustum) {
			double distance = halfPlaneLength * (renderDistanceMultiplier * entityShadowDistanceMultiplier);
			culler = tileEntityCuller.get(distance);
			culler.setPosition(cameraX, cameraY, cameraZ);
		}

        GLSMMatrices.glPushMatrix();
        try {
        MODELVIEW_BUFFER.clear().rewind();
        modelView.peek().getModel().get(MODELVIEW_BUFFER);
        GLSMMatrices.glLoadMatrix(MODELVIEW_BUFFER);

        GbufferPrograms.beginBlockEntities();
        try {
        GbufferPrograms.setBlockEntityDefaults();

		for (int b = 0, bn = visibleTileEntities.size(); b < bn; b++) {
			final List<TileEntity> bucket = visibleTileEntities.get(b);
			for (int i = 0, n = bucket.size(); i < n; i++) {
				final TileEntity tileEntity = bucket.get(i);
				if (hasEntityFrustum && (culler.isCulled(tileEntity.getPos().getX() - 1, tileEntity.getPos().getY() - 1, tileEntity.getPos().getZ() - 1, tileEntity.getPos().getX() + 1, tileEntity.getPos().getY() + 1, tileEntity.getPos().getZ() + 1))) {
					continue;
				}
				if (lightsOnly && !emitsLight(tileEntity)) {
					continue;
				}
				renderTileEntity(tileEntity, cameraX, cameraY, cameraZ, partialTicks);

				shadowTileEntities++;
			}
		}
		for (int b = 0, bn = globalTileEntities.size(); b < bn; b++) {
			final List<TileEntity> bucket = globalTileEntities.get(b);
			for (int i = 0, n = bucket.size(); i < n; i++) {
				final TileEntity tileEntity = bucket.get(i);
				if (hasEntityFrustum && (culler.isCulled(tileEntity.getPos().getX() - 1, tileEntity.getPos().getY() - 1, tileEntity.getPos().getZ() - 1, tileEntity.getPos().getX() + 1, tileEntity.getPos().getY() + 1, tileEntity.getPos().getZ() + 1))) {
					continue;
				}
				if (lightsOnly && !emitsLight(tileEntity)) {
					continue;
				}
				renderTileEntity(tileEntity, cameraX, cameraY, cameraZ, partialTicks);

				shadowTileEntities++;
			}
		}
        } finally {
            try {
                flushShadowModelParts();
            } finally {
                GbufferPrograms.endBlockEntities();
            }
        }
        } finally {
            GLSMMatrices.glPopMatrix();
        }

		renderedShadowTileEntities = shadowTileEntities;
        } finally {
		    profiler.endSection();
        }
	}

    public void renderShadows(EntityRenderer levelRenderer, Camera playerCamera) {
        Minecraft mc = Minecraft.getMinecraft();
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instance();
        final float tickDelta = CapturedRenderingState.INSTANCE.getTickDelta();
        profiler = mc.profiler;
        profiler.startSection("iris_shadows");
        ACTIVE = true;
        CURRENT_TARGETS = targets;
        SHADOW_TERRAIN_RELAID = true;
        boolean glStateSet = false;
        Viewport savedViewport = renderer.getLastViewport();
        try {
            renderer.getRenderSectionManager().finishAllGraphUpdates();
            activeShadowAngle = getShadowAngle();
            MatrixStack modelView = getShadowModelView(activeShadowAngle);
            MODELVIEW.set(modelView.peek().getModel());
            PROJECTION.set(fov != null ? ShadowMatrices.createPerspectiveMatrix(fov)
                    : ShadowMatrices.createOrthoMatrix(halfPlaneLength,
                        nearPlane < 0 ? -DHCompat.getRenderDistance() : nearPlane,
                        farPlane < 0 ? DHCompat.getRenderDistance() : farPlane));
            terrainFrustumHolder = createShadowFrustum(renderDistanceMultiplier, terrainFrustumHolder, terrainFrustumCaches);
            FRUSTUM = terrainFrustumHolder.getFrustum();
            Vector3d origin = playerCamera.getEntityPos();
            FRUSTUM.setPosition(origin.x, origin.y, origin.z);
            Viewport mainViewport = Objects.requireNonNull(playerViewport, "Player viewport must be bound for the shadow pass");
            Viewport shadowViewport = ((ViewportProvider) FRUSTUM).sodium$createViewport();
            renderer.setupShadowTerrain(mainViewport, shadowViewport,
                    CeleritasWorldRenderer.captureCameraState(tickDelta), frameCounter++, GameModeUtil.isSpectator());
            visibleTileEntities.clear();
            globalTileEntities.clear();
            java.util.List<TileEntity> localTiles = new java.util.ArrayList<>();
            java.util.List<TileEntity> globalTiles = new java.util.ArrayList<>();
            for (TileEntity tile : mc.world.loadedTileEntityList) {
                var tesr = TileEntityRendererDispatcher.instance.getRenderer(tile);
                if (tesr == null) continue;
                if (tesr.isGlobalRenderer(tile)) globalTiles.add(tile);
                else if (FRUSTUM.isBoundingBoxInFrustum(tile.getRenderBoundingBox())) localTiles.add(tile);
            }
            visibleTileEntities.add(localTiles);
            globalTileEntities.add(globalTiles);
            glStateSet = true;
            setupGlState(PROJECTION);
            renderSolidShadowTerrain(mc, mc.renderGlobal, playerCamera);
            TileEntityRendererDispatcher.instance.prepare(mc.world, mc.getTextureManager(), mc.fontRenderer,
                    mc.getRenderViewEntity(), mc.objectMouseOver, tickDelta);
            mc.getRenderManager().cacheActiveRenderInfo(mc.world, mc.fontRenderer,
                    mc.getRenderViewEntity(), mc.pointedEntity, mc.gameSettings, tickDelta);
            Entity viewer = mc.getRenderViewEntity();
            TileEntityRendererDispatcher.staticPlayerX = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * tickDelta;
            TileEntityRendererDispatcher.staticPlayerY = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * tickDelta;
            TileEntityRendererDispatcher.staticPlayerZ = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * tickDelta;
            Frustum entityFrustum = createEntityShadowFrustum(origin.x, origin.y, origin.z);
            applyEntityShadowViewport(entityFrustum);
            renderShadowEntitiesAndPlayer(levelRenderer, entityFrustum, modelView, origin.x, origin.y, origin.z, tickDelta);
            if (shouldRenderBlockEntities || shouldRenderLightBlockEntities) {
                renderTileEntities(null, modelView, origin.x, origin.y, origin.z, tickDelta,
                        entityFrustumConstrained, !shouldRenderBlockEntities);
            }
            copyPreTranslucentDepth();
            if (shouldRenderTranslucent) {
                renderer.drawChunkLayer(net.minecraft.util.BlockRenderLayer.TRANSLUCENT, origin.x, origin.y, origin.z);
            }
            ShadowPassChecks.sample();
            generateMipmaps();
        } finally {
            try {
                try {
                    if (glStateSet) restoreGlState();
                } finally {
                    ((iriscr.mixin.CeleritasWorldRendererAccess) renderer).iriscr$setCurrentViewport(savedViewport);
                }
            } finally {
                ACTIVE = false;
                CURRENT_TARGETS = null;
                profiler.endSection();
            }
        }
        if (compositeRenderer != null) compositeRenderer.renderAll();
    }


	public void addDebugText(List<String> messages) {
		messages.add("[" + Iris.MODNAME + " - Shadow Pass]");
		messages.add("  Shadow Maps: " + debugStringOverall);
		messages.add("  Shadow Distance Terrain: " + terrainFrustumHolder.getDistanceInfo() + " Entity: " + entityFrustumHolder.getDistanceInfo());
		messages.add("  Shadow Culling Terrain: " + terrainFrustumHolder.getCullingInfo() + " Entity: " + entityFrustumHolder.getCullingInfo());
		messages.add("  Shadow Terrain: " + CeleritasWorldRenderer.instance().getChunksDebugString() + (shouldRenderTerrain ? "" : " (no terrain) ") + (shouldRenderTranslucent ? "" : "(no translucent)"));
		messages.add("  Shadow Entities: " + getEntitiesDebugString());
		messages.add("  Shadow Block Entities: " + getTileEntitiesDebugString());

//		if (buffers instanceof DrawCallTrackingRenderBuffers drawCallTracker && (shouldRenderEntities || shouldRenderPlayer)) {
//            messages.add("[" + Iris.MODNAME + "] Shadow Entity Batching: " + BatchingDebugMessageHelper.getDebugMessage(drawCallTracker));
//		}
	}

	private String getEntitiesDebugString() {
		return (shouldRenderEntities || shouldRenderPlayer) ? (renderedShadowEntities + "/" + Minecraft.getMinecraft().world.loadedEntityList.size()) : "disabled by pack";
	}

	private String getTileEntitiesDebugString() {
		return (shouldRenderBlockEntities || shouldRenderLightBlockEntities) ? (renderedShadowTileEntities + "/" + Minecraft.getMinecraft().world.loadedTileEntityList.size()) : "disabled by pack";
	}

	private static class MipmapPass {
		private final int texture;
		private final int targetFilteringMode;

		public MipmapPass(int texture, int targetFilteringMode) {
			this.texture = texture;
			this.targetFilteringMode = targetFilteringMode;
		}

		public int getTexture() {
			return texture;
		}

		public int getTargetFilteringMode() {
			return targetFilteringMode;
		}
	}
    public void setPlayerReflectionCaptureEnabled(boolean enabled) {
        if (enabled) throw new UnsupportedOperationException("playerAtlas_img capture requires the Angelica player capture renderer, which this port does not provide");
    }

}

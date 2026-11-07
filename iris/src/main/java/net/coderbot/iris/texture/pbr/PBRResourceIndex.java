package net.coderbot.iris.texture.pbr;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/** Caches existence through the real resource manager, including resource-pack priority. */
public final class PBRResourceIndex {
    private static IResourceManager owner;
    private static final Map<ResourceLocation, Boolean> answers = new HashMap<>();

    public static synchronized void start(IResourceManager manager) {
        owner = manager;
        answers.clear();
    }

    public static synchronized boolean mayExist(IResourceManager manager, ResourceLocation location) {
        if (manager != owner) start(manager);
        Boolean answer = answers.get(location);
        if (answer != null) return answer;
        try (IResource resource = manager.getResource(location)) {
            answers.put(location, true);
            return true;
        } catch (FileNotFoundException missing) {
            answers.put(location, false);
            return false;
        } catch (IOException uncertain) {
            return true;
        }
    }
    private PBRResourceIndex() {}
}

package dev.javaruntime.stability;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class StabilityPlugin implements IMixinConfigPlugin {
    private static final String WORKER_MIXIN = "dev.javaruntime.client.mixin.BackgroundWorkerMixin";

    private static final String LIMIT_MIXIN = "dev.javaruntime.client.mixin.BackgroundParallelismMixin";
    private final StabilityConfig.Policy policy;
    private final int cap;

    private final EntityPackHooks entities;
    private final boolean palette;
    static final String PACK = "dev.javaruntime.client.mixin.PalettePackMixin";
    static final String CONTAINER = "net.minecraft.world.level.chunk.PalettedContainer";

    public StabilityPlugin() {
        this(StabilityConfig.policy(), StabilityConfig.backgroundCap(), StabilityConfig.entities(),
                FabricLoader.getInstance().isModLoaded("lithium") || Boolean.getBoolean("jrt.disable_palette_workspace"));
    }
    StabilityPlugin(StabilityConfig.Policy policy) { this(policy, 0); }

    StabilityPlugin(StabilityConfig.Policy policy, int cap) {
        this(policy, cap, EntityPackHooks.NONE);
    }

    StabilityPlugin(StabilityConfig.Policy policy, int cap, EntityPackHooks entities) {
        this(policy, cap, entities, false);
    }

    StabilityPlugin(StabilityConfig.Policy policy, int cap, EntityPackHooks entities, boolean excluded) {
        palette = !excluded && (policy == StabilityConfig.Policy.OFF || policy == StabilityConfig.Policy.ENABLED);
        this.entities = policy == StabilityConfig.Policy.DEDICATED || policy == StabilityConfig.Policy.INVALID
                ? EntityPackHooks.NONE : entities;
        this.policy = policy;
        this.cap = cap;
    }

    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (PACK.equals(mixin)) return palette && CONTAINER.equals(target);
        if (EntityPackHooks.ETF_HOOK.equals(mixin)) return entities.etf() && EntityPackHooks.ETF.equals(target);
        if (EntityPackHooks.EMF_HOOK.equals(mixin)) return entities.emf() && EntityPackHooks.EMF.equals(target);
        if (LIMIT_MIXIN.equals(mixin)) {
            return "net.minecraft.util.Util".equals(target) && cap > 0
                    && (policy == StabilityConfig.Policy.ENABLED || policy == StabilityConfig.Policy.OFF);
        }
        if (!WORKER_MIXIN.equals(mixin)) return true;
        // Policy is frozen before transformation. C2ME and ServerCore take precedence over all flags.
        return "net.minecraft.util.Util".equals(target) && policy == StabilityConfig.Policy.ENABLED;
    }

    @Override public void onLoad(String pkg) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> targets, Set<String> other) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String name, ClassNode target, String mixin, IMixinInfo info) {}
    @Override public void postApply(String name, ClassNode target, String mixin, IMixinInfo info) {}
}

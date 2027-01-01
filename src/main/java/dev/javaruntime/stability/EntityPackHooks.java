package dev.javaruntime.stability;

import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;

/** Client compatibility by metadata. Never resolve an optional class from the common entrypoint. */
public record EntityPackHooks(boolean etf, boolean emf) {
    static final EntityPackHooks NONE = new EntityPackHooks(false, false);
    static final String ETF = "traben.entity_texture_features.features.property_reading.properties.optifine_properties.BlocksProperty";
    static final String EMF = "traben.entity_model_features.models.parts.EMFModelPart";
    static final String ETF_HOOK = "dev.javaruntime.client.mixin.EtfBlockNameMixin";
    static final String EMF_HOOK = "dev.javaruntime.client.mixin.EmfChildrenMixin";

    static EntityPackHooks detect(StabilityConfig config, FabricLoader loader) {
        return select(config, id -> loader.isModLoaded(id) ? loader.getModContainer(id).orElseThrow()
                .getMetadata().getVersion().getFriendlyString() : null);
    }

    static EntityPackHooks select(StabilityConfig config, Function<String, String> version) {
        if (!"3.0.1+26.3".equals(version.apply("continuity"))
                || !"7.2.11".equals(version.apply("entity_texture_features"))
                || !"3.3.17".equals(version.apply("entity_model_features"))) return NONE;
        return new EntityPackHooks(config.etfBlockNames(), config.emfEmptyChildren());
    }

    public String status() {
        return "Patrix · reglas ETF=" + etf + " · hojas EMF=" + emf;
    }
}

package dev.javaruntime.api;

/** Implement this entrypoint in a separate optional adapter, loaded only by the provider. */
@FunctionalInterface
public interface RuntimeCompanionSpi {
    String ENTRYPOINT = "java-runtime-companion:spi";

    /** Called once during common initialization, never from the sampling path. */
    void onRuntimeReady(RuntimePressureSnapshot pressure);
}

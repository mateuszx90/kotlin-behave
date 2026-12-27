package io.mcol.behave.runner

/**
 * wasmJs has no synchronous filesystem/classpath resource access, so there is no runtime fallback:
 * feature content must come from [FeatureRegistry]. The KSP-generated `*GherkinTest` registers its
 * embedded `.feature` text automatically, so this actual is only reached if a feature was neither
 * registered nor embedded — which is a configuration error worth failing loudly on.
 */
internal actual fun readResource(path: String): String = error(
    "readResource is unavailable on wasmJs — feature '$path' must be provided via " +
        "FeatureRegistry (the generated *GherkinTest embeds and registers it automatically).",
)

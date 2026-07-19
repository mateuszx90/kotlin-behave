package io.mcol.behave.ksp

import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider

/**
 * KSP entry point (registered via `META-INF/services`): hands the framework a [BehaveProcessor]
 * for each compilation. Consumers never reference this directly — they add the `:ksp` artifact to
 * the `ksp`/`kspTest` configuration and KSP service-loads it.
 */
public class BehaveProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor = BehaveProcessor(
        codeGenerator = environment.codeGenerator,
        logger = environment.logger,
        options = environment.options,
        projectDir = environment.options["behave.projectDir"] ?: ".",
    )
}

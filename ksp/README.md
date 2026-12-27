# :ksp

The KSP processor. For every `@BehaveFeature` class it reads the `.feature` file at build time and generates:

- `<Name>StepsSpec`: an interface with one function per step
- `generated<Name>Steps`: the step table
- `<Name>GherkinTest`: the test class, in the flavour of the target (Kotest, JUnit 4 or `kotlin.test`)

The [Gradle plugins](../docs/gradle-plugin.md) add and configure it. Manual setup, generated names, `@Type`,
`@BehaveType`, all options and all errors: [docs/ksp.md](../docs/ksp.md).

The names, parameters and expressions come from `:gherkin` (`StepSignature`, `StepExpressions`), the same code
`suggestSignature` uses at run time.

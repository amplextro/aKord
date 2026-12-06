# Compiler API notes

The confusing parts of the Kotlin compiler plugin API used in aKord, and the pitfalls hit so far. Written against the primary version,
**Kotlin 2.4.21**. aKord also supports every release from 2.2.0 on; what differs is in
[Differences between Kotlin versions](#differences-between-kotlin-versions).

## Check the API against the real thing

The compiler plugin API is not stable and changes shape between versions. Do not write it from memory or from examples for other
versions; check the real thing before using it.

- Signatures: `javap -cp ~/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compiler/2.4.21/*/kotlin-compiler-2.4.21.jar <class name>`.
  Check the same class in the oldest supported version too (`-Pakord.kotlinVersion=2.2.0` downloads it)
- Examples: the `v2.4.21` tag of the JetBrains/kotlin repository. `plugins/plugin-sandbox/` has examples of checkers and declaration
  generation, and `docs/fir/fir-plugins.md` describes the constraints of each extension point

## FIR

### Checkers and diagnostics

- Checkers use context parameters:
  `context(context: CheckerContext, reporter: DiagnosticReporter) override fun check(declaration: ...)`.
  Report with `reporter.reportOn(source, AkordErrors.XXX, arguments...)`
- Diagnostics are defined in a `KtDiagnosticsContainer` and registered with `registerDiagnosticContainers` in
  `CompatFirExtensionRegistrar` (how they are registered differs by version)
- Single quotes in diagnostic messages: messages with arguments go through MessageFormat, so write `''`; messages without arguments use `'`
- Per-function checkers are `DeclarationCheckers.namedFunctionCheckers` (`FirDeclarationChecker<FirNamedFunction>`)

### Reading declarations and expressions

- `FirRegularClass.declarations` needs `@OptIn(DirectDeclarationsAccess::class)`, and `symbol.fir` needs `@OptIn(SymbolInternals::class)`.
  In the IDE there is reportedly no guarantee that other functions' bodies are resolved (KT-75498). No problem in the CLI; to be checked
  when supporting the IDE
- Both `fun f() = e` and `fun f() { return e }` become "a block containing only `return e`". There is no node for parentheses
- `ConeKotlinType.classId` ignores nullability: `Rule?` has the class id of `Rule`. Check `isMarkedNullable` as well
- A class's `declarations` hold only what is written in it, but a call can resolve to a member that is not: a delegated member
  (`object G : Shared by impl`, origin `Delegated`) and an inherited member the compiler copies for the class (origin
  `SubstitutionOverride` / `IntersectionOverride`, `origin.fromSupertypes`) both name that class as their containing class.
  So "a member of this class" needs the origin too, or a checker accepts a call to a function it never looked at
  (`isWrittenInItsClass`)
- The `value` of an integer literal comes as `Long`, so read it as `Number`
- Give up silently on unresolved references (not a `FirResolvedNamedReference`, or a `FirResolvedErrorReference`).
  The compiler itself has already reported an error
- Annotation arguments omitted in favor of their default value are not in the argument table (`getBooleanArgument` returns null).
  Use the `getBooleanArgument` overload that takes only the name
- Declarations from compiled libraries have `symbol.fir.body == null`. They can be told apart with `symbol.origin.fromSource`

### Declaration generation

- `generateFunctions` / `generateProperties` of `FirDeclarationGenerationExtension` can be called in the STATUS phase.
  Design on the assumption that function bodies cannot be read. Types may not be resolved yet either, but declaration names can be read
- Select targets by registering a `LookupPredicate` with `registerPredicates` and checking `session.predicateBasedProvider.matches`
- If a generated declaration and a user declaration have the same signature, FIR reports no duplicate error (only the JVM's
  `CONFLICTING_JVM_DECLARATIONS` on the whole object). aKord's generator looks at the names of user declarations and steps aside,
  and a checker reports a dedicated diagnostic

### Conventions inside aKord

- A rule's identity is its `CallableId` (class + name)
- Diagnostics are reported only for the rules of the object being checked (`isOwn`). When rules of other objects are loaded, their
  diagnostics are dropped with `SilentReporter`; mistakes there are reported when that object is checked

## IR

### Functions and calls

- Generated functions have `origin` `GeneratedByPlugin(key)`. Tell them apart by the key and fill in their bodies
- Look up runtime functions and classes with `pluginContext.finderForBuiltins().findFunctions(CallableId)` / `findClass(ClassId)`.
  `referenceFunctions` is deprecated (not IC-friendly)
- Call arguments are `arguments[i]`, counting dispatch / extension receivers from index 0 (`matches(<this>, input)`)
- The argument of a `vararg` parameter is one `IrVararg`, built with `irVararg(elementType, values)` (the same in every supported
  version). It takes one index like any other parameter, also when a lambda parameter follows it. Pass it when it is empty too
- Comparisons and additions use `irBuiltIns.lessFunByOperandType[intClass]`, `intPlusSymbol`, and so on. There are no dedicated nodes
  for `&&` or `!`; they come from FIR as if expressions (`WHEN`) too, so generated code is built with `irIfThenElse(boolean, a, b, false)`
- When calling a generic function (`nestedSingle<T>`), make the call expression's type concrete as well as the `typeArguments`
  (`irCall(symbol, type)`). Leaving `T` causes an IR validation error (`references a type parameter`)
- Functions added in IR are invisible to FIR, so Kotlin code cannot call them
- `IrClass.functions` also lists what the class did not write: inherited members as fake overrides (`isFakeOverride`, no body)
  and delegated members (`origin == DELEGATED_MEMBER`, the body calls the delegate). FIR's `declarations` has neither, so a
  condition written once for FIR and once for IR disagrees exactly there. A fake override cannot be given a metadata-visible
  annotation either: "FAKE_OVERRIDE declarations are not preserved in metadata and should not be marked with annotations"
- A class added in IR is not among the `sealedSubclasses` of a sealed interface it implements. The JVM backend writes
  `PermittedSubclasses` from that list (JVM target 17 and later), so loading the class fails with `IncompatibleClassChangeError`.
  aKord rejects a sealed `Match` in FIR

### Creating declarations

- `createDispatchReceiverParameter()` is deprecated. `createDispatchReceiverParameterWithClassParent()` only creates the parameter,
  so add it yourself with `parameters += ...`
- There is no helper for lambdas. Build one by hand with `buildFun` (origin `LOCAL_FUNCTION_FOR_LAMBDA`, name `SpecialNames.ANONYMOUS`,
  visibility `LOCAL`, parent = the enclosing function) and `IrFunctionExpressionImpl` (origin `LAMBDA`, type
  `functionN(n).typeWith(parameters..., return type)`). Values of the outer function can be referenced directly (a later phase converts
  closures)
- Steps to create a class in IR only (`Match$Impl`): `buildClass` → `parent` and `declarations.add` → `superTypes` →
  `createThisReceiverParameter()` → `addField` / `addConstructor` (body: `irDelegatingConstructorCall(Any's constructor)` and
  `IrInstanceInitializerCallImpl`) → properties with `addProperty` / `addGetter`, setting `overriddenSymbols` →
  finally `addFakeOverrides(IrTypeSystemContextImpl(irBuiltIns))`
- Annotations are `IrAnnotation`, created with `irAnnotation(constructorSymbol)` (not `irCallConstructor`)

### Making things visible to other modules

- An annotation added in IR with just `declaration.annotations += ...` appears in the class file, but the "has annotations" flag in
  Kotlin metadata is not set, so FIR in other modules does not read it.
  Register it with `pluginContext.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(...)`
- `registerFunctionAsMetadataVisible` on the same registrar puts a function added in IR into metadata.
  On the consumer side, such a function can be found in `functions` as a member of the external class stub
  (`IR_EXTERNAL_DECLARATION_STUB`). It can be found from IR even with `@Deprecated(HIDDEN)`
- Types read from a library and built-in types are not necessarily the same instances. Compare signatures by class name and nullability
- The metadata klib of a KMP shared source set (`commonMain` and so on) is produced by FIR alone; IR does not run. Neither annotations
  nor functions added in IR end up in it. There is no way in at the FIR stage either: `FirAdditionalMetadataProvider` is passed as `null`
  when the metadata klib is written (`MetadataKlibInMemorySerializerPhase`). `FirMetadataSerializerPlugin` can write a custom extension
  into the proto, but the reading side (`ClassDeserialization`) reads only kotlinx.serialization's extension, and
  `FirDeserializationExtension` has no hook that receives the proto.
  Whether this is a shared source set can be told with `session.moduleData.platform.isMultiPlatform()` (more than one target)

### Incremental compilation

- An incremental build compiles only the changed files and the files that depend on what changed. The other files of the same module
  come as class files: in FIR their functions have no body (`symbol.fir.body == null`, the same as a library), and the IR module
  fragment holds only the files being compiled. A check or a generator that assumes "everything in this module is here" is wrong only
  in incremental builds, and the compiler test infrastructure never runs one. Try it with a real Gradle project: build, change one
  file, build again, and compare with a clean build
- The class files of a source file are deleted and written again only when that file is compiled. A class generated into a class of
  file A because of something in file B disappears when A alone is compiled again
- What a plugin computes from several files and writes into the class file of one of them goes out of date when the others change.
  In a build that changes two files, the first compilation round checks the changed files against the old class files of the rest;
  an error reported there stops the build before the rest is compiled again, so the same error comes back on every incremental
  build until a clean one
- An incremental build decides what to compile again from the Kotlin metadata: it finds the names of the members that changed, and
  compiles the files that looked those names up. On JVM, annotations are in the metadata only with the language feature
  `AnnotationsInMetadata` (`-Xannotations-in-metadata`; the default from language version 2.4, not from the 2.4.0 compiler: 2.4.21
  with `languageVersion = 2.3` behaves like 2.3). Without it, a change in the arguments of an annotation on a function does not
  make the callers of the function compile again, in the same module or in modules that depend on it. What counts is the flag on
  the compilation whose annotation changes. Klibs always have annotations in the metadata (JS and Wasm notice the change on 2.2.0),
  Native compiles everything again, and so does a change in a common source set of a multiplatform project (KT-62686).
  The aKord Gradle plugin adds the flag for JVM and Android compilations below language version 2.4
- Things that old compilers do notice, tried with plain Kotlin on 2.2.0: a change in a parameter name of an overload with the same
  name as the function the callers call. Not noticed: a change in another member (a function or a `const val` with another name)

### Others

- A `suspend` function that calls another one cannot be given a generated caller that does not suspend: the JVM backend fails with
  "has no continuation". aKord rejects `suspend` rules in FIR
- The compiler flag `-Xcompiler-plugin-order` exists from 2.3.0. Older compilers warn about a flag they do not know on every
  compilation (a warning that `allWarningsAsErrors` does not turn into an error), so the Gradle plugin passes it only from 2.3.0

## Test infrastructure

- `// MODULE: lib` / `// MODULE: main(lib)` writes multi-module tests. In both diagnostic and box tests, the dependency is treated as
  already compiled with the plugin (its bodies cannot be read)
- To add common sources to tests, register an `AdditionalSourceProvider` with `useAdditionalSourceProviders`
- A default JUnit timeout can be set through Gradle's `systemProperty`. CPU loops do not respond to interrupts, so
  `junit.jupiter.execution.timeout.thread.mode.default=SEPARATE_THREAD` is needed

## Differences between Kotlin versions

The compiler plugin is compiled once per generation of the compiler API, with this build's own Kotlin but against the first Kotlin
version of the generation. The code that differs lives in `compiler-plugin/compat/<first version>/` (and `compat-test-fixtures/`
for the tests); a version uses the directory with the greatest version not above it. Common code calls the `Compat…` declarations
and never the API that differs. The jar holds every generation, and a loader picks one by the compiler it runs in
(see [Architecture](architecture.md#kotlin-versions)).

What the loader relies on, checked with `javap` in 2.2.0, 2.3.0 and 2.4.21:

- `CompilerPluginRegistrar` has the same `registerExtensions(ExtensionStorage, CompilerConfiguration)` and `getSupportsK2()`.
  `getPluginId()` is abstract from 2.3.0 and does not exist before, so the loader declares `pluginId` without `override`
  (it is compiled against 2.2.0) and the newer compilers find it as the implementation
- `CommandLineProcessor` keeps `getPluginId`, `getPluginOptions` and `processOption(AbstractCliOption, …)`.
  `processOption(CliOption, …)` is gone in 2.4
- `KotlinCompilerVersion.VERSION` is a `static final String` but not a compile-time constant, so it is read from the running
  compiler and not copied into the loader. The loader calls `getVersion()` to be sure
- The services files (`META-INF/services/…`) name the loader. A generation's classes are under `META-INF/akord/<generation>/`
  with their normal names, so a class loader that finds them only there keeps the generations apart without renaming packages

- The API changes in x.y.0 and x.y.20 releases, not in bugfix releases (x.y.10, x.y.21). Even so, every supported version is built and
  tested: do not assume a release keeps the API of the one before
- To find what changed, compile against each version and compare signatures with `javap` (see the top of this file)

What differs, by the version where it changed:

| Since | Change |
|---|---|
| 2.2.20 | `KtDiagnosticsContainer` and `registerDiagnosticContainers` (before: renderers registered with `RootDiagnosticRendererFactory.registerFactory`) |
| 2.2.20 | `CheckerContext.containingDeclarations` holds symbols (before: declarations). Comparing a declaration with a symbol still compiles and is always false, so this broke silently |
| 2.3.0 | `CompilerPluginRegistrar.pluginId` is abstract (before: absent) |
| 2.3.0 | `toRegularClassSymbol` gained a context-parameter overload, and a call from a checker becomes ambiguous in 2.3.0 and 2.3.10. aKord looks classes up with `symbolProvider.getClassLikeSymbolByClassId` instead |
| 2.3.20 | `FirNamedFunction` (before: `FirSimpleFunction`), `IrPluginContext.finderForBuiltins()` (before: `referenceClass` / `referenceFunctions`), `irAnnotation` and `IrAnnotation` (before: annotations are `IrConstructorCall`s from `irCallConstructor`) |
| 2.3.20 | `DiagnosticReporter.hasErrors` is abstract. The `KtDiagnosticFactoryToRendererMap` constructor is internal; use the `KtDiagnosticFactoryToRendererMap(name) { }` function (from 2.2.20) |
| 2.4.0 | `getBooleanArgument(name, session)` is gone (use `getBooleanArgument(name)`). `DiagnosticReporter.hasWarningsForWError` is abstract |
| 2.4.20 | Function checkers are `namedFunctionCheckers` (before: `simpleFunctionCheckers`) |

`ExtensionRegistrarContext` (the receiver of `FirExtensionRegistrar.configurePlugin`) is protected, so version-specific registration
lives in a base class (`CompatFirExtensionRegistrar`) rather than in an extension function.

Test infrastructure:

| Since | Change |
|---|---|
| 2.2.20 | `FirDiagnosticsDirectives.DISABLE_GENERATED_FIR_TAGS` (before: no generated FIR tags) |
| 2.3.0 | The test generator DSL moved to `org.jetbrains.kotlin.generators.dsl` (before: `org.jetbrains.kotlin.generators`) |
| 2.4.20 | `AbstractJvmBlackBoxCodegenTestBase(FirParser)` without a type parameter (before: use `AbstractFirBlackBoxCodegenTestBase`) |
| 2.4.20 | Expected files are `*.diag.txt` / `*.ir.txt` with `line:column` positions (before: `*.fir.diag.txt` / `*.fir.ir.txt` with offsets), and the IR and FIR dumps render some annotation arguments differently |
| 2.4.20 | Diagnostic tests with only warnings may stop at `FRONTEND` (before: the infrastructure asks to raise `RUN_PIPELINE_TILL` to `BACKEND`; `TestPhaseDirectives.DISABLE_NEXT_PHASE_SUGGESTION` turns that off) |

Because of the last two, expected dumps and `*.diag.txt` are compared on the primary version only, and the other versions run on a copy
of `testData/` without them. A copy, because the test infrastructure deletes expected files it was not asked to compare (for example
a `*.fir.txt` when `FIR_DUMP` is off).

The runtime and the test classpath:

- A compiler reads metadata (and klibs) at most one version newer than itself. The runtime is built with the oldest supported Kotlin
  for this reason, and the plugin tests put the target version's stdlib on the classpath of the compiler under test (with a newer
  stdlib, even `listOf` fails with `INCOMPATIBLE_CLASS`)
- `coreLibrariesVersion` cannot lower the stdlib for JS / Wasm targets: the compiler rejects a stdlib klib whose ABI version differs from
  its own
- The Kotlin Gradle plugin of 2.2.0 names the ABI check `checkLegacyAbi` and does not add it to `check`
- Gradle 7.6 compiles build scripts with Kotlin 1.7. With the Gradle plugin compiled for language version 2.4 (`apiVersion` 2.2) in
  the build script classpath, it failed with "Protocol message contained an invalid tag (zero)"; with language version 2.0 it works.
  2.0 is also the lowest Kotlin 2.4 accepts (1.9 and earlier are rejected)
- Without an explicit `jvmTarget`, Kotlin targets the JDK the build runs on (21 here), and the jars cannot be loaded on older JDKs.
  Everything published sets Java 8, like Kotlin itself
- Gradle seems to place a build included from a directory inside another build under that build (`project ':akord:akord-runtime'`),
  and the Kotlin/JS setup of the including build then looks for npm tasks in the outer build's root project. That is why `sample/`
  uses published artifacts from `build/test-repo` instead of `includeBuild("..")`

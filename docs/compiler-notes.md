# Compiler API notes

The confusing parts of the Kotlin compiler plugin API used in aKord, and the pitfalls hit so far. Target: **Kotlin 2.4.21**.

## Check the API against the real thing

The compiler plugin API is not stable and changes shape between versions. Do not write it from memory or from examples for other
versions; check the real thing before using it.

- Signatures: `javap -cp ~/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compiler/2.4.21/*/kotlin-compiler-2.4.21.jar <class name>`
- Examples: the `v2.4.21` tag of the JetBrains/kotlin repository. `plugins/plugin-sandbox/` has examples of checkers and declaration
  generation, and `docs/fir/fir-plugins.md` describes the constraints of each extension point

## FIR

### Checkers and diagnostics

- Checkers use context parameters:
  `context(context: CheckerContext, reporter: DiagnosticReporter) override fun check(declaration: ...)`.
  Report with `reporter.reportOn(source, AkordErrors.XXX, arguments...)`
- Diagnostics are defined in a `KtDiagnosticsContainer` and registered with `registerDiagnosticContainers` in `AkordFirExtensionRegistrar`
- Single quotes in diagnostic messages: messages with arguments go through MessageFormat, so write `''`; messages without arguments use `'`
- Per-function checkers are `DeclarationCheckers.namedFunctionCheckers` (`FirDeclarationChecker<FirNamedFunction>`)

### Reading declarations and expressions

- `FirRegularClass.declarations` needs `@OptIn(DirectDeclarationsAccess::class)`, and `symbol.fir` needs `@OptIn(SymbolInternals::class)`.
  In the IDE there is reportedly no guarantee that other functions' bodies are resolved (KT-75498). No problem in the CLI; to be checked
  when supporting the IDE
- Both `fun f() = e` and `fun f() { return e }` become "a block containing only `return e`". There is no node for parentheses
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
- Comparisons and additions use `irBuiltIns.lessFunByOperandType[intClass]`, `intPlusSymbol`, and so on. There are no dedicated nodes
  for `&&` or `!`; they come from FIR as if expressions (`WHEN`) too, so generated code is built with `irIfThenElse(boolean, a, b, false)`
- When calling a generic function (`nestedSingle<T>`), make the call expression's type concrete as well as the `typeArguments`
  (`irCall(symbol, type)`). Leaving `T` causes an IR validation error (`references a type parameter`)
- Functions added in IR are invisible to FIR, so Kotlin code cannot call them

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

## Test infrastructure

- `// MODULE: lib` / `// MODULE: main(lib)` writes multi-module tests. In both diagnostic and box tests, the dependency is treated as
  already compiled with the plugin (its bodies cannot be read)
- To add common sources to tests, register an `AdditionalSourceProvider` with `useAdditionalSourceProviders`
- A default JUnit timeout can be set through Gradle's `systemProperty`. CPU loops do not respond to interrupts, so
  `junit.jupiter.execution.timeout.thread.mode.default=SEPARATE_THREAD` is needed

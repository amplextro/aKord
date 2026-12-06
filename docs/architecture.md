# Architecture

How aKord works inside. For usage, see the [README](../README.md); for the reasons behind the design, see
[Design decisions](design.md).

## Modules

| Module | Contents |
|---|---|
| `runtime` | Annotations (`@Grammar` `@Ruleset` `@Start` `@Memoize`), the DSL (`Rule` and functions such as `lit`), the interpreter for `Rule` values, and the API used only by generated code. A separate Gradle build, built with the oldest supported Kotlin |
| `compiler-plugin` | The compiler plugin itself (K2 / FIR and IR). One jar that holds a build for each generation of the compiler API, and a loader that picks one |
| `gradle-plugin` | Applies the plugin from Gradle: checks the project's Kotlin version, adds the compiler plugin and the runtime, and the compiler flags aKord needs |
| `sample` | A project that uses the published artifacts the way users do (a library module and an app module). Integration test |

### Files

```
runtime/src/commonMain/kotlin/io/github/amplextro/akord/
  Annotations.kt               @Grammar @Ruleset @Start @Memoize
  Rule.kt                      Rule (the expression tree) and the DSL. RuleRef is the lazy reference
  Matching.kt                  Rule.matches and the interpreter
  AkordInternalApi.kt          API used only by generated code (ruleRef, @AkordRuleInfo)
  MatchState.kt                State of one matching run (capture records and memo). Used only by generated code
compiler-plugin/
  src/io/github/amplextro/akord/compiler/
    grammar/                   Grammar model and analysis. Plain Kotlin with no dependency on FIR or IR
      GrammarModel.kt            RuleExpr (the expression tree), RuleDef, GrammarModel
      GrammarAnalysis.kt         nullable (least fixed point), left recursion (graph cycles), reachability, dead alternatives, match counts
      MatchCount.kt              Match counts [min, max] (2 or more collapse to MANY) and capture types
    fir/                       The bridge to FIR
      GrammarExtractor.kt        Call tree of a rule body → RuleExpr. Also follows rules of other objects
      GrammarChecker.kt          Checks @Grammar / @Ruleset classes and reports diagnostics
      CaptureChecker.kt          Shape of interface Match, and matching property types against match counts
      RuleAccessChecker.kt       Error when a @Grammar rule other than @Start is called from outside
      MemoizeChecker.kt          Where @Memoize may be used
      StartChecker.kt            @Start outside a @Grammar / @Ruleset object
      MatchesGenerator.kt        Adds matches / matchEntire declarations to @Grammar objects
      AkordErrors.kt             Diagnostic definitions and messages
      AkordNames.kt              ClassIds / CallableIds of runtime declarations
      AkordCheckersExtension.kt  Registers the checkers
    ir/                        IR generation and rewriting. AkordIrGenerationExtension decides the order
      RuleInfoAnnotator.kt       Adds @AkordRuleInfo to rules. Reads IR bodies back into the grammar/ model and analyzes them
      RuleMatcherGenerator.kt    Adds a matcher function ruleName$match per rule. Reads the call tree of the rule body directly
      StateSymbols.kt            Symbols around MatchState, and the list of captures (record key = the rule's fully qualified name)
      MatchesBodyGenerator.kt    Body of the generated matches
      MatchEntireGenerator.kt    Body of matchEntire and Match$Impl (an implementation class that exists only in IR). It also creates
                                 other grammars' Match$Impl, so it prepares all classes first and then fills in the getters (2 passes)
      LazyRuleCallTransformer.kt Rule calls inside rule bodies → ruleRef { ... }
      RuleFunctions.kt           Which IR functions are rules (the same condition as in FIR), and reading a rule body
  compat/<first version>/      Code for the compiler API that differs between Kotlin versions (see "Kotlin versions" below)
  loader/                      The entry point the compiler sees, the same for every Kotlin version: picks and loads a generation
  testData/                    Test data (see below)
  test/                        Unit tests written by hand (the generated test classes go to build/test-gen)
  test-fixtures/               Test infrastructure
  compat-test-fixtures/<first version>/  The same for the test infrastructure
gradle-plugin/                 The plugin applied from Gradle
sample/                        Integration test: grammars (a library) and app, built from build/test-repo
```

### Source layout

Some parts differ from a usual Gradle layout.

- `runtime` is Kotlin Multiplatform (JVM, JS, Wasm, Native). All code lives in `runtime/src/commonMain/kotlin/`.
  `explicitApi()` is enabled, so public declarations need an explicit `public`.
  It is a separate build (`runtime/settings.gradle.kts`) included by the root build, because it uses another Kotlin version: the first
  of `akord.kotlinVersions` in `gradle.properties`. Its tasks are still `:akord-runtime:…`
- `compiler-plugin` uses `src/` (main), `test/`, `test-fixtures/`, and `testData/` (test resources) directly as source directories.
  There is no `src/main/kotlin`
- Test classes are generated into `build/test-gen` before `compileTestKotlin` by the `generateTests` task (`GenerateTests.kt` scans
  `testData/`). When you add a test infrastructure class, register it in `testGroup` in `GenerateTests.kt`

`grammar/` does not depend on FIR. The same analysis is used both from the FIR checkers (checking grammars in the same module) and
from IR (keeping rule properties for when the module is used as a library).

## Overall flow

1. **FIR: declaration generation** (`fir/MatchesGenerator.kt`)
   Adds `matches(input)` to `@Grammar` objects, and `matchEntire(input): Match?` if there is an `interface Match`.
   Declaration generation can run before function bodies are resolved, so it only looks at annotations and names.
2. **FIR: checks** (`fir/GrammarChecker.kt` and others)
   Converts the call tree of each rule body into the `grammar/` model (`RuleExpr`), analyzes it, and reports diagnostics.
   It also follows the bodies of rules in other objects into the same model (left recursion can span objects).
3. **IR: generation and rewriting** (`ir/AkordIrGenerationExtension.kt` decides the order)
   1. `RuleInfoAnnotator`: adds `@AkordRuleInfo(nullable, alwaysSucceeds, leftCalls)` to rules (for callers that see the rule
      compiled: other modules, and other files in an incremental build)
   2. `RuleMatcherGenerator`: adds a matcher function `ruleName$match` per rule
   3. `MatchesBodyGenerator`: fills in the body of `matches`
   4. `MatchEntireGenerator`: fills in the body of `matchEntire` and adds the implementation class of `Match`
   5. `LazyRuleCallTransformer`: rewrites rule calls inside rule bodies into lazy references (for the interpreter)

   1 and 2 read rule bodies, so they run before 5, which rewrites them.

## Generated code

### Matcher functions

For each rule, the following function is added to the same object. It is added in IR, so FIR does not see it and Kotlin code cannot
call it.

```kotlin
fun ruleName$match(input: CharSequence, pos: Int, state: MatchState): Int
```

It returns the next position on success and -1 on failure. The body is the call tree of the rule body, expanded into character
comparisons and `while` loops. A call to another rule becomes a call to that rule's `$match`.

The body of `matches(input)` is `start$match(input, 0, MatchState(recording = false)) == input.length`.

### State of one matching run (`MatchState`)

Every matcher function receives a `MatchState` and passes it on to the rules it calls. It holds two things.

- **Capture records**: each time a capturing rule matches, "key, start, end" is pushed.
  Records are rolled back when an earlier alternative of a choice fails, when the last iteration of a repetition fails, and after a
  lookahead (whether it succeeded or not).
  A rule is pushed after the rules it called, and its record also holds the number of records there were when it began. So the
  records form a tree: the records pushed inside the match of record `i` are those from that number up to `i`
- **Memo**: for `@Memoize` rules, "the result of trying from this position". It is looked up on entry; on a hit, the result is returned
  without matching. A success is memoized together with the records pushed in the meantime; a failure keeps none (whatever
  handles the failure rolls back what the rule had pushed, with or without the memo).
  While matching, the records of a memoized result are one entry, a group: a hit pushes that group, and the memo of an
  enclosing rule holds it instead of a copy of its records. A recursive memoized rule would otherwise copy the records of
  the inner levels again at every level. When the start rule has matched, `finish()` replaces the groups with their records,
  once, and drops the memo; the records are read only after that

Both are keyed by the rule's fully qualified name (`lib.Uri.authority`). It is unique on the classpath, so rules from other modules
mixed in do not collide.

### Capture

`matchEntire(input)` matches with a `MatchState` set to record, and returns a `Match$Impl` on success.
`Match$Impl` is a view of the records `from` until `to` (a range of records, not of positions in the input); each property getter
reads the records when it is called. The getter of a nested `Match` (`val uri: Uri.Match`) creates an implementation of `Uri`'s
`Match` for each match of that rule, over the records pushed inside that match.

A `Match` does not see inside the `Match`es it nests. Every getter passes the keys of all nested captures of its `Match` to the
reader, which walks the records backwards and jumps over what was pushed inside a record with one of those keys. The checker
counts the same way (`GrammarAnalysis.matchCounts`): a call to a rule captured as a nested `Match` counts as one match of that
rule, and what the rule calls is not followed. This is what lets a grammar nest its own `Match` (a tree): the same keys appear at
every level, and each `Match` reads one level.

The implementation classes of `Match` are generated in IR, each as a nested class of its grammar. When the nested `Match` belongs to
a grammar that is not compiled in the same run (a library grammar, or in an incremental build a grammar in a file that is not
compiled again), its implementation is created as a nested class of the grammar that nests it, named after the other grammar
(`lib_Uri$Match$Impl`). `Match` is a public interface and property name = rule name, so the record keys are known there too.

### The interpreter and lazy references

`matches` on a `Rule` value is handled by the runtime's interpreter (`Matching.kt`), which interprets the `Rule` tree.
A rule function builds its `Rule` tree as soon as it is called, so as is, a recursive grammar would never finish being built.
IR rewrites rule calls inside rule bodies into `ruleRef("Owner.name") { call }`, delaying expansion until it is needed during matching.
The interpreter does not memoize. It stays naive and is used to check the generated code (differential tests).

## Other modules (compiled libraries)

The bodies of library rules cannot be read. So when a library is compiled, the following are kept.

- `@AkordRuleInfo(nullable, alwaysSucceeds, leftCalls)`: used by the consumer's FIR for analysis. `leftCalls` lists the rules the
  rule can call before consuming input. Module dependencies have no cycles, so library rules never call consumer rules, and the
  first two are enough across modules; `leftCalls` is for incremental builds (below)
- The matcher functions `$match` are put into metadata (`registerFunctionAsMetadataVisible`) and hidden from users with
  `@Deprecated(HIDDEN)` and `@AkordInternalApi`. The consumer's generated code calls them directly

An annotation added in IR must be registered with `IrPluginContext.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement`;
otherwise the "has annotations" flag in Kotlin metadata is not set and the consumer's FIR does not read it.

### Incremental builds

An incremental build compiles only the files that changed (and the files that depend on what changed). The other files of the same
module come as class files, so their rules look like library rules: FIR cannot read the bodies, and IR does not see the classes.

- Analysis uses their `@AkordRuleInfo`, like for a library. Unlike library rules, these can call back into the rules being compiled,
  so the extractor follows their `leftCalls` and left recursion through them is still found
- Generated code for a grammar goes only into classes of that grammar, because the class files of a file are written again only when
  that file is compiled. This is why the implementation of another grammar's `Match` lives in the grammar that nests it
- The files that call a rule are compiled again when the rule's `@AkordRuleInfo` changes, which is how an error that a change
  causes in another file gets reported. The build notices the change through the Kotlin metadata, so for JVM and Android
  compilations with a language version below 2.4 the Gradle plugin adds `-Xannotations-in-metadata`
  (see [compiler-notes.md](compiler-notes.md#incremental-compilation))

When a `$match` is not found (compiled with another version of aKord), only that rule falls back to the interpreter with
`Lib.rule().matchAt(input, pos)`.

## Kotlin versions

`akord.kotlinVersions` in `gradle.properties` lists the supported Kotlin versions; the last is the primary version, the Kotlin the root
build itself uses (`gradle/libs.versions.toml`).

- **compat directories** are named after the first Kotlin version they apply to (`k2_3_20` = 2.3.20 up to the next directory):
  one per generation of the compiler API. Common code calls `Compat…` declarations
  (`CompatNamedFunction`, `SymbolFinder`, `compatAnnotation`, `CompatFirExtensionRegistrar`, …). What differs is listed in
  [compiler-notes.md](compiler-notes.md#differences-between-kotlin-versions)
- **compiler-plugin** is one jar. Each generation is a source set of its own (`src/` plus its `compat/` directory), compiled against
  the first Kotlin version it serves, and the jar holds their classes under `META-INF/akord/<generation>/`, where they are not on
  the class path. The main source set is `loader/`: `AkordPluginLoader` is the registrar the compiler finds. It reads the
  compiler's version (`KotlinCompilerVersion`), picks the generation with the greatest first version not above it
  (`Generations.kt`; the list comes from `META-INF/akord/generations`, which the build writes from the `compat/` directories), and
  loads that generation's registrar with `GenerationClassLoader`, a child of the jar's own class loader. The loader may use only
  what is the same in every supported compiler, and is compiled against the oldest
- **The plugin tests** run on one version at a time: `-Pakord.kotlinVersion=2.2.0` (the default is the primary version). That
  switches the test infrastructure, the stdlib given to the compiler under test, and which generation's classes are tested. The
  tests register that generation's plugin directly, without the loader, so the later versions of a generation run classes that
  were compiled against its first version
- **gradle-plugin** reads the project's Kotlin version from the Kotlin Gradle plugin and stops the build if aKord does not support
  it. The list of versions is compiled into it (`BuildConfig.KOTLIN_VERSIONS`). It also adds two compiler flags where they
  are needed: `-Xcompiler-plugin-order` (from Kotlin 2.3.0) and `-Xannotations-in-metadata` (JVM and Android, language version below 2.4; see
  "Incremental builds")
- **runtime** is built with the oldest version, so that every supported compiler can read it and it never raises a project's stdlib

To support a new Kotlin version: add it to `akord.kotlinVersions` (and bump `kotlin` in `gradle/libs.versions.toml` if it becomes the
primary version), run the plugin tests with `-Pakord.kotlinVersion=<version>`, and add a `compat/` directory if the API changed
(and the new generation to `GenerationsTest`).
When the primary version changes, regenerate the dumps and `.diag.txt` with `-PupdateTestData` (they are pinned to the primary
version) and check the diff by eye.

## Tests

```sh
./gradlew build                                         # build everything and run the tests
./gradlew :akord-compiler-plugin:test                   # plugin tests (diagnostic, box, differential) on the primary Kotlin version
./gradlew :akord-compiler-plugin:test -Pakord.kotlinVersion=2.2.0  # the same on another supported Kotlin version
./gradlew :akord-compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :akord-runtime:jvmTest                        # runtime tests (JVM)
./gradlew :akord-runtime:allTests                       # runtime tests (every target this host can run)
./gradlew :akord-runtime:updateLegacyAbi                # update the runtime's public API dump (runtime/api/)
./gradlew publishToTestRepo && ./gradlew -p sample build  # integration test (add -Pakord.kotlinVersion=… to the second for another version)
./gradlew :akord-compiler-plugin:test -PupdateTestData  # overwrite expected output with the actual output
```

The plugin tests use the Kotlin compiler's test infrastructure. Test classes are generated by scanning `testData/`
(`GenerateTests.kt`), so adding a file under `testData/` is enough to add a test. The unit tests in `test/` are ordinary test
classes and run in the same `test` task, on every Kotlin version.

| Kind | Location | What it checks |
|---|---|---|
| Diagnostic | `testData/diagnostics/` | `<!LEFT_RECURSION!>...<!>` marks where a diagnostic is reported. The full messages are in the `*.diag.txt` next to it |
| Box | `testData/box/` | Compiles and runs with the plugin, and checks that `box()` returns `"OK"`. The `*.fir.txt` / `*.ir.txt` next to it are FIR and IR dumps that pin the generated declarations and rewrites |
| Differential | `testData/differential/` | Matches the same grammar with generated code (`Grammar.matches`) and the interpreter (`Grammar.start().matches`), and checks that the results agree. Inputs are all short strings over a small alphabet, plus longer strings added by hand |
| Unit | `test/` | Tests `grammar/` directly, for what test data cannot express: an incremental build, where rules of the same module come compiled (`CompiledRuleTest`). Written by hand, with JUnit and `kotlin.test` |

Writing test data:

- Diagnostic tests start with `// RUN_PIPELINE_TILL: FRONTEND`. Message texts are pinned by `*.diag.txt` too
- A box test succeeds when `fun box(): String` returns `"OK"`. On failure, return which input went wrong
- A differential test lists `differential(name, alphabet, maxLength, Grammar::matches, { Grammar.start().matches(it) })` calls and
  returns `allOk(...)`. Mix characters that appear in the grammar and characters that appear nowhere into the alphabet.
  If every input is accepted, or every input is rejected, the comparison means nothing, so that is a failure. If that happens, add
  longer accepted inputs to `extra`
- The comparison functions for differential tests are in `testData/helpers/differential.kt` and are added to each test as an
  additional source (in multi-module tests, only to `main`)
- Test code can use the runtime with `import io.github.amplextro.akord.*`
- `// MODULE: lib` / `// MODULE: main(lib)` writes multi-module tests. The dependency is treated as already compiled with the plugin
- The README examples are pinned by `testData/box/readme.kt` and `testData/diagnostics/readme.kt`. Update them when the README changes
- Always check by eye that expected output rewritten by `-PupdateTestData` (markers, `.diag.txt`, dumps) is what you intended.
  A run that rewrites expected output is reported as failed, so also check that a normal run passes afterwards.
  Rewrite expected output on the primary version only
- Dumps (`.fir.txt`, `.ir.txt`) and `.diag.txt` are compared on the primary Kotlin version only; their format changes between versions.
  With `-Pakord.kotlinVersion`, the tests run on a copy of `testData/` without them (`build/testData-<version>/`), and check behavior
  and the diagnostic markers
- Plugin tests have a time limit (2 minutes by default, override with `-PtestTimeout=10s`). The JUnit settings run them on a separate
  thread, so that a generated-code bug that never terminates still comes back as a failure
- KMP shared source sets (`compileCommonMainKotlinMetadata`) cannot be reproduced in the plugin's test infrastructure. `sample/`
  builds them (its modules are KMP)

CI (`.github/workflows/build.yml`) runs on Linux (ubuntu-latest) with JDK 21, except for one job on macOS:

- `build`: `./gradlew build --continue` on the primary Kotlin version (the plugin tests, the runtime tests, the ABI check)
- `runtime (every target, on macOS)`: builds every target of the runtime and puts together its publications, which is what the
  release does before it uploads
- `compiler-plugin (Kotlin …)`: the plugin tests on each of the other supported versions
- `sample (Kotlin …)`: `publishToTestRepo` and the sample build, on every supported version. This is where the compiler plugin
  jar is used the way users get it, through its loader
- `sample (…, Gradle 7.6.3, JDK 17)`: the sample on the oldest Gradle the Kotlin Gradle plugin supports, with the oldest Kotlin

Runtime tests run on the targets that run on Linux (jvm, js, wasmJs, wasmWasi, linuxX64). linuxArm64 and mingwX64 are only
compiled. Linux cannot build the Apple targets (their tasks are skipped there), so the macOS job compiles them. It does not run
their tests: the runtime has only common code.
`test-report.yml` turns the test results of all jobs into one check.

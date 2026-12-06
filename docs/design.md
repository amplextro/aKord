# Design decisions

The decisions behind the spec, and the alternatives that were rejected. For usage, see the [README](../README.md); for how it works, see
[Architecture](architecture.md).

## General

- **A compiler plugin, not KSP.** KSP cannot see function bodies, so it cannot analyze the DSL
- **`matches` is both generated code and an interpreter.** A `@Grammar` is fixed at compile time, so it is matched by generated code.
  A `Rule` value may have been built at runtime, so it is matched by the interpreter. The types tell the two apart, so there is a single API.
  `@Start` rules can be called from outside, so `Version.version().matches(s)` matches the same grammar with the interpreter
- **The interpreter stays naive (no memoization either).** It is the reference for checking the generated code (differential tests),
  so being trustworthy comes first
- **Published names are prefixed with `akord-`** (`akord-runtime`, `akord-compiler-plugin`, `akord-gradle-plugin`), so that the jar
  file name alone says what it is. The KMP runtime becomes several artifacts such as `akord-runtime-jvm`, and overriding their names one
  by one afterwards is awkward, so the subprojects themselves are named `akord-…` (the directories stay `runtime/` and so on).
  Because the names match the coordinates, Gradle substitutes the dependencies automatically in builds that use includeBuild
- **The runtime's public API is pinned by an ABI dump** (the ABI validation built into the Kotlin Gradle plugin, `runtime/api/`).
  `@AkordInternalApi` declarations are included: generated code already compiled into libraries calls them, so they need to stay
  compatible even though users do not write them
- **Annotations use BINARY retention.** The plugin only reads metadata, and there is no reason to expose them to reflection.
  Widening BINARY to RUNTIME later breaks nothing; narrowing does
- **The Gradle plugin has no configuration block (`akord { }`).** There is nothing to configure yet. Adding one later breaks nothing
- **Each aKord release supports every Kotlin release from 2.2.0 on (`akord.kotlinVersions` in `gradle.properties`).** The compiler
  plugin API changes between Kotlin releases, including between x.y.0 and x.y.20, so the same classes cannot serve them all. The
  plugin is compiled once per API generation; the differences live in `compiler-plugin/compat/<first version>/`, one directory per
  generation. So far the API changed only in x.y.0 and x.y.20 releases, but nothing promises that, so every release is tested on
  its own. Rejected: one Kotlin version per aKord release (projects and libraries on an older Kotlin could not use the current aKord)
- **The compiler plugin is one artifact for every Kotlin version, and picks its build when it is loaded.** The jar holds the plugin
  of every generation next to each other, off the class path, and a small loader that looks at the version of the compiler it runs
  in and loads the matching one with a class loader of its own. The first release (0.9.0-beta.1) published an artifact per Kotlin
  version instead, `akord-compiler-plugin:<Kotlin version>-<aKord version>`, picked by the Gradle plugin. That was simpler, and a
  wrong pick was impossible, but Maven Central limits how many releases and files an organization publishes a month: twelve
  artifacts were thirteen releases for one aKord release, above the limit at once, and the number grows with every Kotlin release.
  One artifact stays the same size in files however many Kotlin versions are supported. What the old form guarded against is now
  checked instead: the loader's choice has a unit test that lists every supported version, the plugin tests run the classes of a
  generation on every Kotlin version it serves (they are compiled against the first), and the sample is built through the real jar
  on every supported version. Rejected: one artifact per generation (half the files, but still growing); relocating each
  generation into its own package (a bytecode rewrite in the build, for what a class loader does at run time)
- **Unsupported Kotlin versions stop the build.** A compiler plugin built for another version breaks in unpredictable ways, so the
  Gradle plugin reports the supported versions instead. `akord.kotlinVersionCheck=false` turns the error into a warning, and the
  compiler plugin uses its build for the nearest older supported version, so users can try a new patch release before aKord
  supports it. A version older than the oldest supported one has no such build and stays an error
- **The runtime is built with the oldest supported Kotlin.** A compiler reads metadata and klibs at most one version newer than itself,
  and the runtime's stdlib dependency becomes the project's stdlib version. A runtime built with newer Kotlin (even with a lower
  `languageVersion`) breaks projects on older Kotlin, and for klib targets there is no option to build for an older compiler. So the
  runtime is a separate Gradle build (`runtime/`) whose Kotlin is the first of `akord.kotlinVersions`
- **The Gradle plugin is built once, with the newest Kotlin, language version 2.0 and the stdlib of the oldest supported version.** It
  does not depend on the compiler API. It cannot be built with the oldest Kotlin itself (recent Gradle bundles a newer Kotlin standard
  library), and it runs next to the Kotlin Gradle plugin of whatever version the project uses, on any Gradle that plugin supports
  (7.6.3 and later). The Kotlin DSL of Gradle 7.6 cannot read class files written for a newer language version, and 2.0 is the lowest
  the current compiler accepts
- **All published jars target Java 8, like Kotlin itself** (the standard library, the compiler and the Kotlin Gradle plugin). The
  runtime runs in users' applications, and the plugins run in users' builds on whatever JDK those use. The build itself runs on JDK 21
- **Dumps are pinned for the primary Kotlin version only.** The format of FIR / IR dumps and of the full diagnostic text changes between
  Kotlin versions. The other versions run the same tests for behavior (box and differential tests) and the diagnostic markers
- **One branch (`master`), released by tags.** A maintenance branch for an older release is created only when one needs a fix
- **The runtime and the compiler plugins go to Maven Central; the Gradle plugin only to the Gradle Plugin Portal.** The Plugin Portal is
  where Gradle looks for plugins by default, so users need no repository setup, and the plugin pulls the rest from Maven Central.
  A release starts from a pushed tag and waits for approval before publishing (see `docs/releasing.md`). The POM names the developer by
  GitHub account only, without an email address
- **The lazy reference `ruleRef` is an internal API.** Generated code calls it, so it is public, but `@AkordInternalApi` (opt-in required)
  keeps users from writing it. Recursion is written by just calling functions, and that should stay so

## Writing grammars

- **No annotation marks a rule (`@Rule`).** Every function that returns `Rule` inside a `@Grammar` / `@Ruleset` is a rule.
  This favors how it reads when many small rules are lined up. `@Memoize` does not decide which functions are rules; it is an optional
  setting on a rule, so it is a different thing. A function that returns `Rule?` is not a rule: it may return no rule at all
- **Two levels: `@Grammar` (a format) and `@Ruleset` (a place for shared parts).** A single annotation for both was rejected:
  "the entry point of matching" and "shared parts" would be mixed on one level and the meaning would blur
- **No inheritance (both are limited to `object`).** Ordered choice removes ambiguity, so narrowing a part does not necessarily narrow the
  whole. Inheritance that cannot guarantee is-a is not allowed. Kotlin's `by` delegation does not work either, because overrides do not
  apply to calls made inside the delegate
- **Only functions written in the object are rules.** An object can still have supertypes (it may implement an ordinary interface),
  and a member it inherits or delegates can return `Rule`. Such a member is an ordinary function: it has no grammar expression in the
  object to check or to generate a matcher from, and using it in a rule body is an error. That error has its own diagnostic
  (`NOT_A_RULE`, also for a function outside a `@Grammar` / `@Ruleset` object that returns `Rule`): the function looks like a rule
  to the person who wrote it, and "only the DSL and calls to rules are allowed" does not say why it is not one. An override
  written in the object is a rule. A call through the supertype (`val shared: Shared = Grammar; shared.part()`) resolves to the
  supertype's member, so it is not checked as a call to a rule of the grammar, even when `part` is not `@Start`: declaring the
  rule in a public supertype is what exposes it, and the call only builds a `Rule` value for the interpreter
- **`@Start` outside a `@Grammar` / `@Ruleset` object is an error (`START_OUTSIDE_GRAMMAR`).** Without it, an object whose
  `@Grammar` was forgotten gets no aKord diagnostic at all; the only sign is that `matches` does not exist
- **Narrowing is written with lookahead.** `ahead(condition) + OtherGrammar's @Start`. What follows the lookahead is the original format
  itself, so the way it is written alone guarantees a subset
- **Repetition counts use the `*` operator (`digit() * 4`, `digit() * (2..4)`).** It is short and binds tighter than `+` and `or`, so,
  like `\d{4}` in a regex, it applies only to the expression right before it. Forgetting the parentheses (`digit() * 2..4`) does not
  type-check and is a compile error, so the meaning never changes silently. A prefix function (`repeat(4, digit())`) is easily confused
  with stdlib's `repeat`
- **Count ranges accept `..` and `..<`.** The runtime's `times(IntRange)` takes both as the same `IntRange`, so the checker does the same.
  `until` is not accepted: it is the older form that Kotlin recommends replacing with `..<`. `charIn` accepts only `..` (there is no case
  for a character range that excludes its end)
- **Lookahead is named `ahead` / `notAhead`.** Short like the rest of the DSL (`many`, `some`, `opt`), and the negation is camelCase
  like `anyChar`. `followedBy` / `notFollowedBy` are names for something placed after another thing, and read badly at the start,
  where narrowing puts them. `lookahead` / `negativeLookahead` are long and not parallel. PEG's `and` / `not`, next to the choice
  operator `or`, are easily read as "matches both"
- **No rules with parameters (macros).** A function that returns `Rule` and takes parameters is an error
- **The arguments of `lit` and `charIn` must be literals.** A range that is reused can be a rule (`fun digit() = charIn('0'..'9')`).
  An unusual set of characters is defined by joining named rules with `or`. With literals only, the generated code is just comparisons
  with constants, and checks such as empty ranges and dead alternatives become possible
- **That a `@Grammar`'s internal rules cannot be called from outside is enforced by a checker.** Making them truly private with Kotlin
  visibility might also work, but it has not been tried
- **`matches` and `matchEntire` are reserved names.** Declaring them yourself is an error. The generator only looks at names and steps
  aside (types may not be resolved yet at declaration generation), and the checker reports it precisely. Allowing overloads would make
  the generated one disappear silently, so the whole name is reserved

## Checks

- **Dead alternatives are reported only in forms that are certain.** A complete check is impossible. Only three cases are reported, with
  approximations that have no false positives: "the earlier alternative never fails", "the earlier one is a prefix of the later one",
  and "the earlier range covers the first character of the later one". "Can match empty" is not the same as "never fails"
  (`ahead(x)` and `eof()` can match empty but can also fail), so it is computed separately

## Capture

- **Users write the types and the compiler verifies them.** Declaration generation can run before function bodies are resolved, so the
  types cannot be derived from the grammar
- **A type that is too narrow is an error; too wide is a warning.** The only types are `String` / `String?` / `List<String>` (and the
  same with another grammar's `Match` as the element)
- **Nothing inside a lookahead is captured.** The input is matched as a whole, so whatever a lookahead peeks at is always consumed by
  another expression and can be captured there. Capturing it would capture the same text twice
- **`Match` cannot be sealed.** Its implementation is generated after the compiler has decided which subclasses a sealed
  interface has, so a `when` over it would not cover the implementation, and on the JVM the class could not even be loaded
- **Properties are only for the grammar's own rules.** If another grammar's rules could be captured by name, a `@Grammar`'s internal
  rules would become public API. Another grammar's content is captured by nesting that grammar's `Match`. The called grammar decides
  what to expose, with its own `Match`
- **Records are keyed by the rule's fully qualified name.** A per-module sequence number would collide when records of rules from
  another module are mixed in
- **The implementation of a library grammar's `Match` is created on the consumer side.** Publishing the library's implementation class
  would put the class and its constructor into the library's ABI. `Match` is a public interface and property name = rule name, so the
  consumer side knows the record keys too
- **That implementation is a nested class of the grammar that nests the `Match`.** Rejected: one class per module, placed in whichever
  grammar comes first. An incremental build that compiles only that grammar's file does not see the grammar that needs the class,
  writes the file's classes again without it, and the program then fails with `NoClassDefFoundError`. Several grammars that nest the
  same library `Match` each get their own class
- **A nested `Match` is told apart by which records were pushed inside its match, not by positions in the input.** Each record
  remembers where the records of its rule begin, so the records form a tree. Rejected: giving a nested `Match` the records whose
  positions lie inside the range its rule matched. An empty match lies on the border of two neighbors (the empty `text` of the
  second field in `a;;` starts where the first field ends), so it showed up in both
- **A `Match` does not see inside the `Match`es it nests.** What matched inside a rule captured as a nested `Match` belongs to
  the nested one: the reads skip it, and the capture types count one level. With another grammar's `Match` it already
  appeared to work this way, because that grammar's rules have other names. It matters when a grammar nests its own `Match`, directly or through another grammar,
  to read a tree: before, `child: List<Tree.Match>` listed every descendant and the node's own label had to be a `List`, and a
  `Match` has neither positions nor equality to rebuild the tree from such lists. Which rules hide what is inside them is decided by the
  `Match` being read (the properties it declares with a `Match` type), not by the record. A grammar that nests nothing then gets
  the same flat lists whatever the grammars it calls declare, and its checker does not have to read their `Match`es. It follows
  that the type of a property depends on which of the other properties are nested, and that two grammars that call each other
  both have to nest the other's `Match` for everything to be reachable. Rejected: keeping the flat lists and documenting them
  (changing it after a release would change results silently); an error for a grammar that nests its own `Match`, to decide
  later (the tree is what recursive grammars need most); skipping only inside matches of the same rule, which needs no change
  to the readers (with `left` and `right`, the right child of the left child would still show up)

## Memoization

- **The user opts in.** Simple grammars need not care, and it is enough to be able to add it when needed.
  Memoizing costs memory and table lookups, so memoizing everything always would make simple grammars slower
- **Memoization is attached to rules (`@Memoize`, `memoize = true`).** An alternative was "the calling grammar memoizes every call inside
  it", but then the granularity is limited to a whole grammar. Sometimes only some rules of a `@Ruleset` should be memoized, so it is
  per rule. Whether a library's rule is memoized is up to the library's author; a caller can memoize it by wrapping it in its own rule
- **The name is `memoize`.** It makes sense to people who do not know PEG. The grammar-wide setting is `memoize = true` to match
- **A memoized result is shared, not copied.** The records of a memoized result count as one entry until the matching is
  finished, and the result of an enclosing rule refers to it, the way a packrat parser keeps the node of a syntax tree in
  its memo. A copy of the records in every result was simpler (the records stayed one flat list all along), but a recursive
  rule then copied the records of the inner levels at every level: memory, and the time to push them again, grew with the
  square of the depth. Rejected: sharing only inside the memo and keeping the flat list while matching, which needs no extra
  step at the end. Using a result would still push all of its records again, and the `Match` would keep the memo alive
- **No mechanism for left recursion (seed growing).** Left recursion is rejected by the checker

## Other modules

- **Rule properties are passed through a hidden annotation.** When a library is compiled, `@AkordRuleInfo(nullable, alwaysSucceeds,
  leftCalls)` is added. Module dependencies have no cycles, so a left-recursion cycle never spans modules, and the first two are
  enough for the analysis across modules. Without it (compiled without aKord) it is `RULE_FROM_LIBRARY`
- **The annotation also lists the rules a rule can call before consuming input (`leftCalls`).** In an incremental build, the files of
  the same module that are not compiled again are seen as class files, exactly like a library, but their rules can call back into the
  rules being compiled. Without the calls, left recursion across files went unreported after an incremental build and overflowed the
  stack at runtime. Only the direct calls are kept; the checker follows them from rule to rule. It is one string because the plugin
  is the only reader, and a string is read the same way in every supported compiler
- **For JVM and Android compilations with a language version below 2.4, the Gradle plugin adds `-Xannotations-in-metadata`.** An incremental
  build compiles the callers of a rule again when the Kotlin metadata of the rule changes. On JVM, annotations are in the metadata
  only from language version 2.4, so before that a change in `@AkordRuleInfo` alone went unnoticed, in the same module and across
  modules, and errors in the callers (left recursion, empty repetitions) were not reported. The flag turns on, early, what
  language version 2.4 does by default, and it can be dropped again without touching the ABI. It affects the whole compilation and
  is experimental on those versions, so `akord.annotationsInMetadata=false` leaves it out. Rejected: for every rule, a hidden
  overload of the rule function whose parameter name changes with the rule's properties (callers look the rule's name up, so old
  compilers notice it too; tried, and it works without any flag). It would stay in the ABI of every grammar for good, to work around
  something that newer language versions do not need
- **What an incremental build still gets wrong is left to a clean build, and documented** (README, Troubleshooting). Two things
  differ. What is not in the rule
  info is not checked across files (the shape a rule matches, for dead alternatives; what a rule calls, for capture counts). And the
  rule info of a file is computed from other files too, so when two files change together, one can be checked against the other's
  info from before the change, and report an error that is not there until the other is compiled again. Rejected: writing the whole
  rule body into `@AkordRuleInfo` instead of computed properties. Nothing would be out of date or left out, but an error that
  belongs to a file that is not compiled still goes unreported; the format of the body would become part of the ABI; and the
  computed properties are what tells the build (their change is what makes the callers compile again), so they would have
  to stay anyway
- **The library's matcher functions are called directly.** They are put into metadata and hidden from users with both
  `@Deprecated(HIDDEN)` and `@AkordInternalApi`. Their signatures become part of the library's ABI, so when one is missing or its
  signature differs, only that rule falls back to the interpreter. It can break at runtime only when, after compiling, the library alone
  is replaced with one built by a different version of aKord
- **Nesting a library grammar's `Match` is an error if the library has no matcher function.** The interpreter does not record captures,
  so it cannot stand in
- **In KMP shared source sets, library rules whose properties cannot be read are allowed.** The metadata of a shared source set carries
  neither `@AkordRuleInfo` nor matcher functions (both are added in IR, and there is no way to add them at the FIR stage). The same
  sources are checked again, with the properties read, in each target's compilation, so in a shared source set such a rule is assumed
  to not match empty and to not always succeed, and `RULE_FROM_LIBRARY` and `NESTED_CAPTURE_FROM_LIBRARY` are not reported.
  The assumed properties lean toward no false positives for empty repetitions and dead alternatives

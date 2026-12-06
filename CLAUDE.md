# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# aKord

A Kotlin compiler plugin (K2 / FIR and IR) that lets you write recursive PEG-style grammars as Kotlin functions, detects mistakes in
them at compile time, and generates matching code. Supports every Kotlin release from **2.2.0** on (`akord.kotlinVersions` in
`gradle.properties`, the last is the primary version); the compiler plugin is one jar that holds a build per generation of the compiler API.

The name is `aKord`. The spelling follows the convention of each place: `akord` for packages and project names (the package is
`io.github.amplextro.akord`), `Akord…` for class names.

## Map of the docs

| File | Contents |
|---|---|
| `README.md` (English) | **The source of truth for the spec.** For users: the DSL, `@Grammar` / `@Ruleset`, matching, capture, memoization, other modules, the list of diagnostics |
| `README.ja.md` | Japanese version of the README |
| `COMPATIBILITY.md` (English), `COMPATIBILITY.ja.md` | What aKord works with (Kotlin, targets, build tools, libraries, incremental builds, shrinkers) and how each is tested |
| `docs/architecture.md` | How it works: modules and files, the FIR and IR flow, generated code, source layout, kinds of tests and how to write them |
| `docs/design.md` | Design decisions and rejected alternatives (imported below) |
| `docs/compiler-notes.md` | Notes on the Kotlin compiler plugin API, the pitfalls hit so far, and what differs between Kotlin versions |
| `docs/releasing.md` | How a release is published (Maven Central, the Gradle Plugin Portal, the release workflow) |

- When the spec changes, always update both `README.md` and `README.ja.md`. `COMPATIBILITY.md` and `COMPATIBILITY.ja.md` are
  kept in sync the same way. Keep the README for users; write how things work in
  `docs/architecture.md`
- The README examples are pinned by `testData/box/readme.kt` and `testData/diagnostics/readme.kt`. Update them when the README examples change

## Commands

```sh
./gradlew build                                          # build everything and run the tests
./gradlew :akord-compiler-plugin:test                    # plugin tests (diagnostic, box, differential)
./gradlew :akord-compiler-plugin:test -Pakord.kotlinVersion=2.2.0  # plugin tests on another supported Kotlin version
./gradlew :akord-compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :akord-compiler-plugin:test --tests "*JvmBoxTestGenerated.testArithmetic"
./gradlew :akord-compiler-plugin:test --tests "*JvmDifferentialTestGenerated*"
./gradlew :akord-runtime:jvmTest                         # runtime tests (JVM)
./gradlew :akord-runtime:allTests                        # runtime tests (every target this host can run)
./gradlew :akord-runtime:updateLegacyAbi                 # update the runtime's public API dump (runtime/api/)
./gradlew publishToTestRepo && ./gradlew -p sample build # integration test (sample/ uses the artifacts in build/test-repo)
./gradlew :akord-compiler-plugin:test -PupdateTestData   # overwrite expected output with the actual output
./gradlew :akord-compiler-plugin:test -PtestTimeout=10s  # override the time limit (2 minutes by default)
```

- A `-PupdateTestData` run that rewrites expected output is reported as failed. Run again normally and check that it passes
- Always check rewritten `<!...!>` markers and `.diag.txt`, and box tests' `.fir.txt` / `.ir.txt`, by eye to make sure they are intended
- Rewrite expected output on the primary version only. Dumps and `.diag.txt` are compared on the primary version only
- How to write test data and how the tests work: "Tests" in `docs/architecture.md`; supporting several Kotlin versions: "Kotlin versions"

## Working rules

- **Do not write compiler API code from memory.** The API is unstable and changes shape between versions. Before writing code that
  uses the compiler API, read `docs/compiler-notes.md`, and check the APIs you use against the real thing with `javap` or similar
  (how to do it is in the same file). Add newly hit pitfalls to `docs/compiler-notes.md`
- **The compiler API differs between supported Kotlin versions.** Code that differs goes into `compiler-plugin/compat/<first version>/`
  for every API generation; common code calls only the `Compat…` declarations. Run the plugin tests with
  `-Pakord.kotlinVersion=` the oldest version as well, and add what differs to the table in `docs/compiler-notes.md`
- **`compiler-plugin/loader/` is loaded by every supported compiler.** It may use only what is the same in all of them (check with
  `javap` in the oldest and the newest), and a new `compat/` directory also goes into `GenerationsTest`
- **Confirm anything that affects the spec or the API with the user before implementing it.** Add decisions to `docs/design.md`
- Keep `grammar/` independent of both FIR and IR (the same analysis is used from the FIR checkers and from IR)
- When the runtime's public API (including `@AkordInternalApi`) changes, `checkLegacyAbi` (part of `build`) fails.
  If the change is intended, update `runtime/api/` with `updateLegacyAbi` and check the diff by eye.
  runtime is a separate build that uses the oldest supported Kotlin: do not use newer language features or stdlib APIs there
- Add user-visible changes to `CHANGELOG.md` under `[Unreleased]`
- Adding a diagnostic: definition and message in `AkordErrors.kt` → cases in `testData/diagnostics/` → the diagnostics table in the
  README (English and Japanese)

## Conventions

- Comments, docs, and comments in test data are in English, as are identifiers, diagnostic messages, and the README (default).
  `README.ja.md` is the Japanese version of the README
- Comments say *why* things are done. They also serve as explanations for people reading the repository

## Settled design decisions

Decided after discussion. These alternatives were rejected for a reason; do not reopen them.

@docs/design.md

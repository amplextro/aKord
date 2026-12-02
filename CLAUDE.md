# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# aKord

A Kotlin compiler plugin (K2 / FIR and IR) that lets you write recursive PEG-style grammars as Kotlin functions, detects mistakes in
them at compile time, and generates matching code. Targets **Kotlin 2.4.21** only.

The name is `aKord`. The spelling follows the convention of each place: `akord` for packages and project names (the package is
`io.github.amplextro.akord`), `Akord…` for class names.

## Map of the docs

| File | Contents |
|---|---|
| `README.md` (English) | **The source of truth for the spec.** For users: the DSL, `@Grammar` / `@Ruleset`, matching, capture, memoization, other modules, the list of diagnostics |
| `README.ja.md` | Japanese version of the README |
| `docs/architecture.md` | How it works: modules and files, the FIR and IR flow, generated code, source layout, kinds of tests and how to write them |
| `docs/design.md` | Design decisions and rejected alternatives (imported below) |
| `docs/compiler-notes.md` | Notes on the Kotlin 2.4.21 compiler plugin API, and the pitfalls hit so far |

- When the spec changes, always update both `README.md` and `README.ja.md`. Keep the README for users; write how things work in
  `docs/architecture.md`
- The README examples are pinned by `testData/box/readme.kt` and `testData/diagnostics/readme.kt`. Update them when the README examples change

## Commands

```sh
./gradlew build                                          # build everything and run the tests
./gradlew :akord-compiler-plugin:test                    # plugin tests (diagnostic, box, differential)
./gradlew :akord-compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :akord-compiler-plugin:test --tests "*JvmBoxTestGenerated.testArithmetic"
./gradlew :akord-compiler-plugin:test --tests "*JvmDifferentialTestGenerated*"
./gradlew :akord-runtime:jvmTest                         # runtime tests (JVM)
./gradlew :akord-runtime:allTests                        # runtime tests (every target this host can run)
./gradlew :akord-runtime:updateKotlinAbi                 # update the runtime's public API dump (runtime/api/)
./gradlew :akord-compiler-plugin:test -PupdateTestData   # overwrite expected output with the actual output
./gradlew :akord-compiler-plugin:test -PtestTimeout=10s  # override the time limit (2 minutes by default)
```

- A `-PupdateTestData` run that rewrites expected output is reported as failed. Run again normally and check that it passes
- Always check rewritten `<!...!>` markers and `.diag.txt`, and box tests' `.fir.txt` / `.ir.txt`, by eye to make sure they are intended
- How to write test data and how the tests work: "Tests" in `docs/architecture.md`

## Working rules

- **Do not write compiler API code from memory.** The API is unstable and changes shape between versions. Before writing code that
  uses the compiler API, read `docs/compiler-notes.md`, and check the APIs you use against the real thing with `javap` or similar
  (how to do it is in the same file). Add newly hit pitfalls to `docs/compiler-notes.md`
- **Confirm anything that affects the spec or the API with the user before implementing it.** Add decisions to `docs/design.md`
- Keep `grammar/` independent of both FIR and IR (the same analysis is used from the FIR checkers and from IR)
- When the runtime's public API (including `@AkordInternalApi`) changes, `checkKotlinAbi` (part of `build`) fails.
  If the change is intended, update `runtime/api/` with `updateKotlinAbi` and check the diff by eye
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

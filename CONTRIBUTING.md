# Contributing to aKord

Thanks for your interest in aKord.

## Before you start

- **Bug fixes and small improvements**: open a pull request directly.
- **Changes to the spec or the public API** (the DSL, annotations, diagnostics, generated declarations, the Gradle plugin):
  open an issue first so we can agree on the design. Many alternatives have already been considered and rejected;
  see [Design decisions](docs/design.md) before proposing one.
- **Questions**: use [GitHub Discussions](https://github.com/amplextro/aKord/discussions).
- **Security issues**: do not open a public issue. See [SECURITY.md](SECURITY.md).

## How the project is organized

- [Architecture](docs/architecture.md): modules, what the FIR and IR parts do, the generated code, and the tests
- [Design decisions](docs/design.md): the decisions behind the spec, and the alternatives that were rejected
- [Compatibility](COMPATIBILITY.md): what aKord works with, what has to match what, and how each is tested
- [Compiler API notes](docs/compiler-notes.md): pitfalls of the Kotlin compiler plugin API found while building aKord,
  and what differs between Kotlin versions

aKord supports every Kotlin release from 2.2.0 on (`akord.kotlinVersions` in `gradle.properties`); the last one is the primary version
this build uses. The compiler plugin is tested on each, and API that differs between versions goes into
`compiler-plugin/compat/` (see [Kotlin versions](docs/architecture.md#kotlin-versions)). `compiler-plugin/loader/` is loaded by every
supported compiler, so it may use only what is the same in all of them. The compiler plugin API is not stable, so
check the APIs you use against the compiler jar (see [Compiler API notes](docs/compiler-notes.md)) rather than examples for other
Kotlin versions, and run the plugin tests on the oldest version too.

## Building and testing

You need JDK 21.

```sh
./gradlew build                                         # build everything and run all tests
./gradlew :akord-compiler-plugin:test                   # plugin tests (diagnostic, box, differential)
./gradlew :akord-compiler-plugin:test -Pakord.kotlinVersion=2.2.0  # plugin tests on another supported Kotlin version
./gradlew :akord-compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :akord-runtime:jvmTest                        # runtime tests (JVM)
./gradlew :akord-runtime:allTests                       # runtime tests on every target this host can run
./gradlew :akord-compiler-plugin:test -PupdateTestData  # overwrite expected output with the actual output
./gradlew :akord-runtime:updateLegacyAbi                # after an intended change to the runtime's public API
./gradlew publishToTestRepo && ./gradlew -p sample build  # integration test with the published artifacts
```

Plugin tests are generated from the files under `compiler-plugin/testData/`, so adding a file there adds a test.
A few unit tests written by hand are in `compiler-plugin/test/`.
How to write each kind of test is described in [Architecture](docs/architecture.md#tests).

## Pull request checklist

- `./gradlew build` passes, and so do the plugin tests with `-Pakord.kotlinVersion=` the oldest supported version
  (CI runs every supported version).
- New behavior is covered by tests. For changes to generated code, the differential tests compare it with the interpreter.
- If you used `-PupdateTestData`, you checked every rewritten marker, `.diag.txt`, `.fir.txt` and `.ir.txt` by eye.
- If the runtime's public API changed on purpose, `runtime/api/` is updated with `updateLegacyAbi`.
- If the spec changed, both `README.md` and `README.ja.md` are updated (and `COMPATIBILITY.md` with `COMPATIBILITY.ja.md`,
  when what aKord works with changed). The README examples are pinned by
  `compiler-plugin/testData/box/readme.kt` and `compiler-plugin/testData/diagnostics/readme.kt`.
- User-visible changes are listed under `[Unreleased]` in [CHANGELOG.md](CHANGELOG.md).
- A new diagnostic has a definition and message in `AkordErrors.kt`, cases in `testData/diagnostics/`,
  and a row in the diagnostics table of both READMEs.

## Conventions

- Code, comments, docs and diagnostic messages are in English. `README.ja.md` and `COMPATIBILITY.ja.md` are the Japanese
  versions of the README and of COMPATIBILITY.md.
- Comments explain *why* the code does what it does.

## License

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE.txt).

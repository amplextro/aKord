# Compatibility

English | [日本語](COMPATIBILITY.ja.md)

What aKord works with, and what has to match what. For the reasons behind these choices, see [Design decisions](docs/design.md);
for how the Kotlin versions are built and tested, see [Architecture](docs/architecture.md#kotlin-versions).

## aKord versions

Which aKord to pick for a project. A row is added when a release changes what is supported; the releases in between support the
same as the row above them. The rest of this document describes the newest row. The older rows link to a copy of this document
from that time, kept in `docs/compatibility/`.

| aKord | Kotlin | Gradle | Java (runtime) | Details |
|---|---|---|---|---|
| 0.9.0-beta.1 | 2.2.0 – 2.4.21 | 7.6.3 and later | 8 and later | this document |

"Checked by hand" means it was tried once when it was added and is not run in CI.

## Kotlin

| | Supported | Notes |
|---|---|---|
| Kotlin compiler | every release from 2.2.0, up to 2.4.21 for aKord 0.9.0 (`akord.kotlinVersions` in `gradle.properties`) | K2 only. One compiler plugin artifact serves all of them: it holds a build for each generation of the compiler API and picks one by the compiler it runs in. Every release is tested. (0.9.0-beta.1 had an artifact per Kotlin version instead, `<Kotlin version>-0.9.0-beta.1`, picked by the Gradle plugin) |
| A Kotlin version not in the list | the build stops with an error | `akord.kotlinVersionCheck=false` turns it into a warning, and the compiler plugin uses its build for the nearest older supported version, at your own risk. A version older than 2.2.0 has no such build and is always an error |
| Language version | whatever the compiler accepts | Below 2.4, on JVM and Android, the Gradle plugin adds `-Xannotations-in-metadata` (see "Incremental builds") |
| Standard library | the one of the project | The runtime is built with Kotlin 2.2.0, so it never raises a project's standard library |

The compiler plugin is tested on every supported version in CI (diagnostics, generated code against the interpreter). Dumps of FIR,
IR and the full diagnostic text are compared on the newest version only.

## Targets

The runtime is published for JVM (Java 8 or later; Android uses the JVM artifact), JS, Wasm (`wasmJs`, `wasmWasi`), and Native
(`linuxX64`, `linuxArm64`, `mingwX64`, `macosArm64`, `iosArm64`, `iosSimulatorArm64`). Other targets are not published.

| Target | How it is tested |
|---|---|
| JVM | the compiler plugin's tests, the runtime's tests, and `sample/`, in CI |
| JS, Wasm, `linuxX64` | the runtime's tests and `sample/`, in CI |
| `macosArm64`, `iosSimulatorArm64` | the runtime's tests and `sample/` on macOS, by hand; the runtime is compiled in CI, on macOS |
| `linuxArm64`, `mingwX64`, `iosArm64` | the runtime is only compiled in CI (`iosArm64` on macOS); its tests are not run |
| Android | checked by hand: AGP 8.13.2, with and without R8, on an emulator |

In a Kotlin Multiplatform project, the shared source sets are checked with less information about library rules than the
targets are; each target's compilation checks the same sources again in full.

## Build tools

| | Supported | Notes |
|---|---|---|
| Gradle | 7.6.3 and later: any Gradle the project's Kotlin Gradle plugin supports | CI runs Gradle 7.6.3 on JDK 17 and the current Gradle on JDK 21. 8.14.8 checked by hand |
| JDK running the build | any JDK the project's Kotlin and Gradle support | The published jars target Java 8 |
| Other build tools (Maven, the command line) | not supported | Only the Gradle plugin adds the compiler plugin and its flags (`-Xannotations-in-metadata`, and `-Xcompiler-plugin-order` from Kotlin 2.3.0 so that aKord runs before the Compose compiler plugin). The compiler plugin jar can be passed by hand, but that is not tested |
| kapt, KSP | work | Checked by hand on Kotlin 2.2.0 with `-Xannotations-in-metadata`: kapt with Dagger, KSP with Moshi |
| IntelliJ IDEA | K2 mode, after a registry change | See [Troubleshooting](README.md#generated-functions-are-unresolved-in-intellij-idea). Checked by hand with `sample/` on IntelliJ IDEA 2026.3: the generated functions resolve and aKord's diagnostics appear. Diagnostics that follow rules into other files of the same module were not checked in the editor; when the editor and the build disagree, the build is right |

## Libraries that contain grammars

A compiled library carries, for each rule: the rule function, `@AkordRuleInfo` (the rule's properties), and a hidden matcher function
(`<rule>$match`). A grammar's `Match` interface is ordinary public API of the library.

| Situation | What happens |
|---|---|
| Library and application compiled with different Kotlin versions | Works within Kotlin's own rule: a compiler reads binaries at most one minor version newer than itself (a 2.2 compiler cannot use a library compiled with 2.4 at language version 2.4). Checked by hand between 2.2.0, 2.3.21 and 2.4.21, with and without `-Xannotations-in-metadata` on either side |
| Library compiled without aKord | `RULE_FROM_LIBRARY` |
| Library rule without a matcher function, or one with another signature | That rule is matched by the interpreter. Nesting the library grammar's `Match` is then an error (`NESTED_CAPTURE_FROM_LIBRARY`) |
| Library replaced, after the application was compiled, by one built with another aKord version | Can fail at run time if the matcher functions differ. Compile the application again |
| Library shrunk or obfuscated before it is published | Keep the public API, the Kotlin metadata and `-keepattributes *Annotation*` (see the [README](README.md#rules-from-other-modules)). Checked by hand with R8 8.13 and ProGuard 7.8 |

The runtime's public API, including the `@AkordInternalApi` declarations that generated code calls, is pinned by an ABI dump
(`runtime/api/`), and a change fails the build until the dump is updated on purpose.

## Incremental builds

Errors are the same as in a clean build, except in the cases listed in the
[README](README.md#diagnostics-differ-between-an-incremental-build-and-a-clean-build).

| Compilation | A change in a rule's properties reaches its callers in other files and modules |
|---|---|
| JVM and Android, language version 2.4 or later | yes |
| JVM and Android, language version below 2.4 | yes, through `-Xannotations-in-metadata`, which the Gradle plugin adds. Not with `akord.annotationsInMetadata=false`, and not when the language version is set only through `freeCompilerArgs` (the Gradle plugin does not see it) |
| JS, Wasm | yes |
| Native | yes (everything is compiled again) |
| A shared source set of a Kotlin Multiplatform project | yes (a change there compiles everything again) |

The flag matters on the side whose rule changes: for a rule of a library module, on the library's compilation.

## Shrinkers

An application shrunk as a whole needs no rules for aKord: nothing reads aKord's annotations at run time. Checked by hand with
R8 8.13 and ProGuard 7.8 on JVM, and with R8 through AGP 8.13.2 on Android. All three were run with `*Annotation*` kept;
shrinking without it was not tried. For libraries, see "Libraries that contain grammars".

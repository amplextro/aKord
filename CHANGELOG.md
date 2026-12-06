# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- The compiler plugin is one artifact for every Kotlin version, `akord-compiler-plugin:<aKord version>`, instead of one per
  Kotlin version (`<Kotlin version>-<aKord version>`). It holds a build for each generation of the compiler API and picks one by
  the compiler it runs in. Projects that apply the Gradle plugin need no change

## [0.9.0-beta.1] - 2026-12-04

The first release. A beta: the DSL, the diagnostics and binary compatibility can still change before 1.0.

### Added

- Grammars written as Kotlin functions in `@Grammar` / `@Ruleset` objects, with the DSL `lit`, `charIn`, `anyChar`, `eof`,
  `+`, `or`, `many`, `some`, `opt`, `*` (repetition counts), `ahead` and `notAhead`
- Compile-time diagnostics for grammar mistakes, such as left recursion, repetitions that can match empty,
  unreachable rules and alternatives, empty character ranges, and calls to a grammar's internal rules
- Generated matching code: `matches` on `@Grammar` objects, with a matcher function per rule
- Captures through `interface Match` and `matchEntire`, including nesting another grammar's `Match`, and nesting the grammar's own `Match` to read a tree
- Memoization with `@Memoize` and `memoize = true`
- Rules from other modules (compiled libraries), analyzed through hidden annotations and matched by calling the library's
  matcher functions directly
- Kotlin Multiplatform support: JVM, JS, Wasm (`wasmJs`, `wasmWasi`) and Native
  (`linuxX64`, `linuxArm64`, `mingwX64`, `macosArm64`, `iosArm64`, `iosSimulatorArm64`)
- Support for every Kotlin release from 2.2.0 to 2.4.21, with a compiler plugin built for each Kotlin version
- Gradle plugin `io.github.amplextro.akord`. It picks the compiler plugin for the project's Kotlin version, and stops the build if
  aKord does not support that version (`akord.kotlinVersionCheck=false` turns this into a warning and uses the nearest older version).
  For JVM and Android compilations with a language version below 2.4 it adds `-Xannotations-in-metadata`, so that incremental
  builds notice changes in the properties of rules (`akord.annotationsInMetadata=false` leaves the flag out). From Kotlin 2.3.0
  it passes `-Xcompiler-plugin-order`, so that aKord runs before the Compose compiler plugin

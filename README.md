# aKord

Write grammars. Kotlin keeps them in aKord.

[![Build](https://github.com/amplextro/aKord/actions/workflows/build.yml/badge.svg)](https://github.com/amplextro/aKord/actions/workflows/build.yml)
[![Kotlin](https://img.shields.io/badge/kotlin-2.2.0%2B-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
![badge-jvm](https://img.shields.io/badge/platform-jvm-DB413D.svg?style=flat)
![badge-js](https://img.shields.io/badge/platform-js-F8DB5D.svg?style=flat)
![badge-wasm](https://img.shields.io/badge/platform-wasm-624FE8.svg?style=flat)
![badge-linux](https://img.shields.io/badge/platform-linux-2D3F6C.svg?style=flat)
![badge-windows](https://img.shields.io/badge/platform-windows-4D76CD.svg?style=flat)
![badge-apple](https://img.shields.io/badge/platform-macos%20%7C%20ios-111111.svg?style=flat)
[![Version](https://img.shields.io/badge/version-0.9.0--beta.1-orange)](#status)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE.txt)

English | [日本語](README.ja.md)

---

A Kotlin compiler plugin for matching and extracting text with PEG-style
recursive grammars.

Write your grammar as plain Kotlin functions. Left recursion, infinite
loops, and unreachable rules are caught at compile time, and the grammar
is compiled into recursive-descent code. Captures are checked too: declare
what you want to extract, and the compiler verifies the types against the
grammar.

```kotlin
@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')
}

@Grammar
object Version {
    @Start
    fun version(): Rule = major() + lit('.') + minor() + opt(lit('-') + label())

    fun major(): Rule = number()
    fun minor(): Rule = number()
    fun label(): Rule = some(charIn('a'..'z') or Chars.digit())
    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())

    interface Match {
        val major: String
        val minor: String
        val label: String?
    }
}

Version.matches("1.20")                    // true
Version.matchEntire("1.20-rc1")?.label     // "rc1"
```

Mistakes in the grammar are reported by the compiler:

```kotlin
fun expr(): Rule = expr() + lit('+') + term() or term()
//                 ^^^^^^ Left recursion: expr -> expr. This call is reached without consuming any input.

fun list(): Rule = many(opt(item()))
//                      ^^^^^^^^^^^ This expression can match the empty string, so repeating it would never terminate.

interface Match {
    val number: String
    //          ^^^^^^ Rule 'number' matches more than once, so declare it as List<String>.
}
```

## Getting started

> [!NOTE]
> aKord is not published yet. The Gradle plugin below is what it will look like once it is.

> [!WARNING]
> aKord is in beta. Until 1.0, the DSL, the diagnostics and binary compatibility can change between releases: a library compiled
> with aKord may have to be compiled again after aKord is updated.

aKord supports **Kotlin 2.2.0 and later** (every release up to 2.4.21 for aKord 0.9.0). Compiler plugin APIs are not stable, so a
compiler plugin is built for each Kotlin version, and the Gradle plugin picks the one for your project. With a Kotlin version aKord
does not support yet, the Gradle plugin stops the build with an error. To try it anyway (such as a new patch release) at your own
risk, set `akord.kotlinVersionCheck=false` in `gradle.properties`; the compiler plugin for the nearest older version is used.

For JVM and Android compilations with a language version below 2.4, the Gradle plugin adds the compiler flag `-Xannotations-in-metadata`
(experimental there; the default from language version 2.4). It writes the annotations of the whole compilation into the Kotlin
metadata too, and incremental builds need that to notice when a rule changes in a way that matters to the rules calling it
(see [Troubleshooting](#diagnostics-differ-between-an-incremental-build-and-a-clean-build)).
To leave the flag out, set `akord.annotationsInMetadata=false` in `gradle.properties`.
From Kotlin 2.3.0 the Gradle plugin also passes `-Xcompiler-plugin-order`, so that aKord runs before the Compose compiler plugin
when a project applies both.

It works with Kotlin/JVM and Kotlin Multiplatform, on any Gradle and JDK your Kotlin version supports (Gradle 7.6.3 and later);
the JVM runtime needs Java 8 or later. The runtime is published for JVM, JS, Wasm (`wasmJs`, `wasmWasi`),
and Native (`linuxX64`, `linuxArm64`, `mingwX64`, `macosArm64`, `iosArm64`, `iosSimulatorArm64`).
The details, including mixing Kotlin versions and what was tested, are in [Compatibility](COMPATIBILITY.md).

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.4.21"
    id("io.github.amplextro.akord") version "0.9.0-beta.1"
}
```

The plugin adds the runtime library (annotations and the DSL) to your dependencies.
Everything lives in `io.github.amplextro.akord`:

```kotlin
import io.github.amplextro.akord.*
```

## Guide

### Rules

Every function that returns `Rule` inside a `@Grammar` or `@Ruleset` object is a rule.
There is no per-rule annotation. Functions that do not return `Rule` (`Rule?` included) are ordinary functions.
So are the members an object inherits or delegates: only functions written in the object itself are rules.

Rules call each other like any other functions, including recursively:

```kotlin
@Grammar
object Arithmetic {
    @Start
    fun expr(): Rule = term() + many((lit('+') or lit('-')) + term())

    fun term(): Rule = factor() + many((lit('*') or lit('/')) + factor())
    fun factor(): Rule = number() or lit('(') + expr() + lit(')')
    fun number(): Rule = some(charIn('0'..'9'))
}
```

### Grammars and rulesets

| | `@Grammar object` | `@Ruleset object` |
|---|---|---|
| Purpose | One format | Building blocks shared by several formats |
| Entry point | Exactly one `@Start` rule | None |
| Rules callable from outside | Only the `@Start` rule | As Kotlin visibility allows (public by default) |
| Rules unreachable from the entry point | Warning | Allowed |

There is no inheritance (both must be `object`s). Reuse is done in three ways:

| To | Write |
|---|---|
| Embed another format | Call its `@Start` rule: `Version.version() + ...` |
| Narrow an existing format | Add a condition with lookahead: `ahead(lit("https://")) + Uri.uri()` |
| Share building blocks | Put them in a `@Ruleset` and call them: `Chars.digit()` |

Narrowing with lookahead always gives a subset of the original format, because what follows the
lookahead is the original format itself.

### DSL

| Expression | Matches |
|---|---|
| `lit('a')` / `lit("abc")` | The character / string |
| `charIn('0'..'9')` / `anyChar()` | One character in the range / any one character. Both ends of the range must be character literals |
| `eof()` | The end of the input (consumes nothing) |
| `a + b` | `a` followed by `b` |
| `a or b` | Ordered choice: `b` is tried only if `a` fails |
| `many(a)` / `some(a)` / `opt(a)` | Zero or more / one or more / zero or one |
| `a * 3` / `a * (2..4)` | Exactly 3 times / 2 to 4 times. `a * (2..<5)` is the same as `a * (2..4)` |
| `ahead(a)` / `notAhead(a)` | Positive / negative lookahead (consumes nothing) |

Matching follows PEG semantics: a choice takes the first alternative that succeeds, and repetition is
greedy and never backtracks. For example, `many(lit('a')) + lit('a')` matches nothing.

### Matching

| Call | Does |
|---|---|
| `Version.matches(s)` | Generated on every `@Grammar` object. Whether all of `s` matches the `@Start` rule. Runs the code generated at compile time |
| `Chars.digit().matches(s)` | Whether all of `s` matches any `Rule` value. Runs an interpreter, which is handy for trying out a single rule of a `@Ruleset` |

Like `Regex.matches`, the whole input must match. Both give the same result.

### Captures

Put an interface named `Match` in a grammar to extract what its rules matched, by name:

```kotlin
@Grammar
object Version {
    // ...
    interface Match {
        val major: String          // matches exactly once
        val label: String?         // matches zero or one time
        val number: List<String>   // matches any number of times, in input order
    }
}

val match = Version.matchEntire("1.20-rc1") ?: return
match.major  // "1"
```

- Each property is named after a rule of the same grammar.
- The type states how many times the rule matches. The compiler checks it against the grammar:
  a type that is too narrow is an error, and one that is wider than needed is a warning.
- Rules matched inside a lookahead (`ahead` / `notAhead`) are not captured. The input is matched as a
  whole, so whatever a lookahead looks at is consumed later by another expression, where you can capture it.
- `matchEntire(s)` returns `null` if `s` does not match, like `Regex.matchEntire`.

You write the types yourself because the compiler declares `matchEntire` before it reads rule bodies.
What it can do, and does, is verify them once the bodies are available.

#### Nested captures

The internal rules of another grammar cannot be captured by name. Instead, add a rule that calls the other
grammar's `@Start` rule, and use that grammar's `Match` as the property type. Each grammar decides what it
exposes through its own `Match`.

```kotlin
@Grammar
object HttpsUrl {
    @Start
    fun url(): Rule = ahead(lit("https://")) + uri()
    fun uri(): Rule = Uri.uri()

    interface Match {
        val uri: Uri.Match   // Uri.Match? and List<Uri.Match> work too
    }
}

HttpsUrl.matchEntire(s)?.uri?.authority
```

The rule's body must be just the call to the other grammar's `@Start` rule. A nested `Match` only sees what
was matched inside that rule, so each element of a `List<Param.Match>` has its own values.

In turn, what matches inside a nested `Match` belongs to that `Match` alone: the enclosing `Match` does not
list it. So a grammar can nest its own `Match` and read a tree one level at a time:

```kotlin
@Grammar
object Tree {
    @Start
    fun node(): Rule = label() + opt(lit('(') + child() + many(lit(',') + child()) + lit(')'))
    fun label(): Rule = some(charIn('a'..'z'))
    fun child(): Rule = node()

    interface Match {
        val label: String             // this node's own label
        val child: List<Tree.Match>   // its direct children only
    }
}

Tree.matchEntire("a(b(c,d),e)")?.child?.map { it.label }  // [b, e]
```

The property types are counted within one level too: `label` matches exactly once in each node, so it is a
`String`. Only a rule captured as a `Match` hides what is inside it. A rule that recurses by a plain call, or one
captured as `String`, lists the matches of every level together (an enclosing match comes before the ones
inside it). If the nested grammar calls back into this grammar by a plain call, those matches are inside the
nested `Match` as well: to reach them, the other grammar has to nest this grammar's `Match` in the same way.

### Memoization

When an alternative uses a rule and then fails, the next alternative may try the same rule again at the same
position. Nested deeply, this takes exponential time. Mark the rule with `@Memoize` to remember its result at
each position within one match, the same idea as a packrat parser:

```kotlin
@Ruleset
object Inline {
    @Memoize                  // only this rule
    fun emphasis(): Rule = ...
}

@Grammar(memoize = true)      // every rule in the grammar
object Doc { ... }
```

Memoization costs memory and lookups, so simple grammars are faster without it. Use it where you need it.
It works with captures, and `@Ruleset(memoize = true)` works the same way. Whether a rule from a library is
memoized is up to the library; to memoize it on your side, wrap it in a rule of your own:
`@Memoize fun inline(): Rule = Markdown.inline()`.

A memoized rule keeps the captures of its result, for every position where it was tried, until `matchEntire` returns.
Results share what they contain: the result of a recursive rule refers to the result of the inner call instead of
copying it. A rule that is a long repetition has nothing to share. Tried from every position of a run
(`many(ahead(run()) + item())` with `fun run(): Rule = some(item())`), it keeps as many captures as the square of the
length of the run. Such a grammar takes that many steps to match whether `run` is memoized or not, so leave that rule
out: instead of `memoize = true`, put `@Memoize` on the rules that are tried again at the same position. Written as
recursion (`fun run(): Rule = item() + opt(run())`), `run` takes time and memory in proportion to the length, but a
level of the call stack for every item, so a very long run can overflow the stack.

### Rules from other modules

Rules of `@Ruleset` objects and `@Start` rules of grammars from compiled libraries can be used like rules of
your own module, as long as the library was compiled with aKord. Left recursion, infinite loops, and
alternatives shadowed by one that never fails are still detected across modules, and library grammars can be
nested in captures.

A library that is shrunk or obfuscated (R8, ProGuard) before it is published has to keep its public API and
its Kotlin metadata, like any Kotlin library, and also the annotations that are not visible at run time:
aKord's annotations are, and the compiler of the library's users reads them from the class files.

```
-keepattributes *Annotation*
```

With only `RuntimeVisibleAnnotations` kept, the library's grammars are no longer recognized and its users get
`NOT_A_RULE`. An application that is shrunk as a whole needs no rules for aKord: nothing is read
from annotations or looked up by name at run time.

## Diagnostics

| Diagnostic | Reported when |
|---|---|
| `LEFT_RECURSION` | A rule can reach itself without consuming input, directly or indirectly, including across objects |
| `NULLABLE_REPETITION` | `many` / `some` repeats an expression that can match the empty string |
| `UNREACHABLE_RULE` (warning) | A rule in a `@Grammar` cannot be reached from its `@Start` rule |
| `UNREACHABLE_ALTERNATIVE` (warning) | An alternative can never be chosen because an earlier one always succeeds first, as in `lit("a") or lit("ab")`, `opt(x) or y`, or `charIn('a'..'z') or lit('x')`. Only cases that are certain are reported |
| `INACCESSIBLE_RULE` | A rule of a `@Grammar` other than its `@Start` rule is called or referenced (`Grammar::rule`) from outside the grammar |
| `MISSING_START_RULE` / `MULTIPLE_START_RULES` / `START_IN_RULESET` | The number of entry points is wrong |
| `START_OUTSIDE_GRAMMAR` | `@Start` is on a function outside a `@Grammar` / `@Ruleset` object, such as in an object whose `@Grammar` is missing (in a `@Ruleset` it is `START_IN_RULESET`) |
| `NOT_AN_OBJECT` / `GRAMMAR_AND_RULESET` | The annotations are on the wrong kind of declaration |
| `UNSUPPORTED_GRAMMAR_EXPRESSION` | A rule body contains something other than the DSL and calls to rules |
| `NOT_A_RULE` | A rule body calls a function that returns `Rule` but is not a rule: an inherited or delegated member, or a function outside a `@Grammar` / `@Ruleset` object |
| `INVALID_RULE_DECLARATION` | A rule takes parameters, is a `suspend` function, its body is not a single expression, or a `@Start` function does not return `Rule` |
| `NON_LITERAL_ARGUMENT` / `INVALID_REPEAT_COUNT` | An argument of `lit`, `charIn`, or a repeat count is not a literal, or has an invalid value |
| `EMPTY_CHAR_RANGE` | A range like `charIn('9'..'0')` is reversed and matches nothing |
| `CAPTURE_TYPE_TOO_NARROW` / `CAPTURE_TYPE_TOO_WIDE` (warning) | The type of a `Match` property does not fit how many times the rule matches |
| `UNKNOWN_CAPTURE` / `INVALID_CAPTURE_TYPE` | A `Match` property is not named after a rule of the grammar, or its type is not `String`, `String?`, `List<String>`, or the same with another grammar's `Match` |
| `INVALID_NESTED_CAPTURE` | A rule captured as another grammar's `Match` is not just a call to that grammar's `@Start` rule |
| `INVALID_MATCH_DECLARATION` | `Match` is not an interface, is sealed, extends other types, or has members other than `val` properties |
| `MATCHES_IS_GENERATED` / `MATCH_ENTIRE_IS_GENERATED` | A grammar declares a function named `matches` / `matchEntire`. These names are reserved for the generated functions, including overloads |
| `MEMOIZE_ON_NON_RULE` / `REDUNDANT_MEMOIZE` (warning) | `@Memoize` is on something that is not a rule, or on a rule of a `memoize = true` object |
| `RULE_FROM_LIBRARY` | A rule comes from a library that was not compiled with aKord |
| `NESTED_CAPTURE_FROM_LIBRARY` | A nested `Match` comes from a library compiled with an older aKord that does not record captures |

## Troubleshooting

### Generated functions are unresolved in IntelliJ IDEA

In K2 mode, IntelliJ IDEA loads only the compiler plugins bundled with it, so `matches` and `matchEntire` are shown
as `Unresolved reference` and aKord's diagnostics do not appear in the editor, even though Gradle builds succeed.
To load aKord:

1. Open the registry (Search Everywhere for `Registry...`).
2. Turn off `kotlin.k2.only.bundled.compiler.plugins.enabled`.
3. Restart the IDE and reload the Gradle project.

### `@Start` rules are reported as unused

A `@Start` rule is called only by the generated `matches` and `matchEntire`, which the IDE's unused-declaration
inspection cannot see. Press Alt+Enter (Option+Enter on macOS) on the warning and choose to suppress it for functions annotated with
`io.github.amplextro.akord.Start`. This adds the annotation to the inspection's entry points.

### A rule with hundreds of alternatives does not compile

The matcher of a rule is one function, and each literal in it is compared character by character. A rule that lists a few
hundred literals (`lit("…") or lit("…") or …`, such as a table of keywords or entity names) grows past what a JVM method can
hold, and the compiler fails with `Method too large: …$match`; with more than about a thousand alternatives the compiler can
also run out of stack. Split the list into several rules and join those with `or`.

### Diagnostics differ between an incremental build and a clean build

An incremental build compiles only the files that changed. About the rules in the other files it knows only what was noted when
they were last compiled: whether a rule can match the empty string, whether it can fail, and which rules it calls first. That is
less than their source says, and it can be out of date. So an incremental build can differ from a clean build in two ways.

A diagnostic can be missing:

- **An error that a change causes in another file or module, if `-Xannotations-in-metadata` was turned off** (see
  [Getting started](#getting-started)). For example, when `B.b` is changed so that it can match the empty string,
  `fun a(): Rule = B.b() + C.c()` in another file now reaches `C.c()` without consuming input, which can make `a` left-recursive.
  The file of `a` is compiled again only when the build sees the properties of `B.b` change, which on JVM needs that flag or
  language version 2.4. Left recursion that goes unreported overflows the stack when matching (`StackOverflowError`).
- **`UNREACHABLE_ALTERNATIVE` across files.** When the earlier alternative is a rule in a file that is
  not compiled again, only the case where it never fails is reported, as for rules from other modules.
- **`CAPTURE_TYPE_TOO_NARROW` through other files.** When a rule in a file that is not compiled again
  calls the grammar's `@Start` rule, the matches that happen inside that call are not counted. Reading a capture that matched more
  often than its type allows then fails with `capture … matched N times`.

A diagnostic can be wrong:

- **For the same reason, `CAPTURE_TYPE_TOO_WIDE` can suggest a type that is too narrow.**
- **When two files change together, the first one may be checked against what was noted about the second before the change.**
  For example, `LEFT_RECURSION` is reported for a call that became safe in the same change. It stays until the other file is
  compiled again.

A clean build (`./gradlew clean build`, or a build on CI) is always right. If a diagnostic shows up in only one of
the two, or a grammar that compiled overflows the stack or fails to read a capture, run a clean build.

## Status

aKord is in beta (0.9.0-beta.1): it is not a stable release, and breaking changes can still come before 1.0. Things that are
known to be missing:

- The compiler plugin's own tests run on JVM only. Other targets are checked by building and testing `sample/`, a project that uses
  aKord through the Gradle plugin

## Contributing

Bug reports, ideas and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for how to build and test,
and [`docs/`](docs/) for how aKord works and why it is designed this way.
Please report security issues privately as described in [SECURITY.md](SECURITY.md).

## License

[Apache License 2.0](LICENSE.txt)

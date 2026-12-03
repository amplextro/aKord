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
[![Version](https://img.shields.io/badge/version-0.9.0--beta.1-orange)](#現状)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE.txt)

[English](README.md) | 日本語

---

PEG 流の再帰する文法で、文字列を判定したり、部分を取り出したりするための Kotlin コンパイラプラグイン。

文法は普通の Kotlin の関数として書く。左再帰、止まらない繰り返し、届かない規則はコンパイル時に見つかり、
文法は再帰下降のコードにコンパイルされる。キャプチャも検査される。取り出したいものを宣言すると、
その型が文法と合っているかをコンパイラが確かめる。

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

文法の間違いはコンパイラが報告する（メッセージは英語）:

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

## 使い方

> [!NOTE]
> aKord はまだ公開していない。下の Gradle プラグインは、公開したときの使い方。

> [!WARNING]
> aKord はベータ版。1.0 までは、DSL、診断、バイナリ互換性がリリースの間で変わることがある。aKord でコンパイルしたライブラリは、
> aKord を更新したらコンパイルし直す必要が出るかもしれない。

対象の Kotlin は **2.2.0 以降**（aKord 0.9.0 では 2.4.21 までの全リリース）。コンパイラプラグインの API は安定していないので、
コンパイラプラグインを Kotlin のバージョンごとにビルドしてあり、Gradle プラグインがプロジェクトに合うものを選ぶ。
aKord がまだ対応していないバージョンなら、Gradle プラグインがエラーでビルドを止める。自分の責任で試すとき（新しいパッチリリースなど）は、
`gradle.properties` に `akord.kotlinVersionCheck=false` を書く。いちばん近い古いバージョン向けのコンパイラプラグインを使う。

JVM と Android 向けのコンパイルで言語バージョンが 2.4 より前の場合、Gradle プラグインはコンパイラのフラグ
`-Xannotations-in-metadata` を追加する。これは、言語バージョン 2.4 から既定で有効になる機能を先に有効にするもので、
それより前のバージョンでは実験的な機能にあたる。有効にすると、そのコンパイルで扱うすべてのアノテーションが
Kotlin のメタデータにも書き込まれる。

このフラグがないと、ある規則を書き換えた影響でそれを呼ぶ別の規則がエラーになっても、インクリメンタルビルドは
呼び出し側をコンパイルし直さず、エラーが報告されない
（[トラブルシューティング](#インクリメンタルビルドとクリーンビルドで診断が違う)を参照）。
フラグを追加したくないときは、`gradle.properties` に `akord.annotationsInMetadata=false` と書く。

Kotlin 2.3.0 以降では、Gradle プラグインは `-Xcompiler-plugin-order` も追加する。Compose のコンパイラプラグインと
一緒に使うプロジェクトで、aKord が先に実行されるようにするためのフラグ。

Kotlin/JVM と Kotlin Multiplatform で使える。Gradle と JDK は、使う Kotlin が対応しているものならどれでもよい（Gradle 7.6.3 以降）。
JVM の runtime は Java 8 以降で動く。runtime は JVM、JS、Wasm（`wasmJs`、`wasmWasi`）、
Native（`linuxX64`、`linuxArm64`、`mingwX64`、`macosArm64`、`iosArm64`、`iosSimulatorArm64`）向けに公開する。
Kotlin のバージョンを混ぜる場合や、何をどう確かめたかなどの詳しいことは [互換性](COMPATIBILITY.ja.md)にある。

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.4.21"
    id("io.github.amplextro.akord") version "0.9.0-beta.1"
}
```

プラグインが runtime ライブラリ（アノテーションと DSL）を依存に足す。すべて `io.github.amplextro.akord` にある:

```kotlin
import io.github.amplextro.akord.*
```

## ガイド

### 規則

`@Grammar` / `@Ruleset` の object の中で `Rule` を返す関数は、すべて規則になる。規則ごとのアノテーションは要らない。
`Rule` を返さない関数（`Rule?` を返すものも含む）は普通の関数。
継承や委譲で object に入ってきたメンバーも普通の関数として扱う。規則になるのは、object に直接書いた関数だけ。

規則どうしは普通の関数と同じように呼び合える。再帰もできる:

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

### 文法と部品置き場

| | `@Grammar object` | `@Ruleset object` |
|---|---|---|
| 役割 | 1 つのフォーマット | 複数のフォーマットで共有する部品 |
| 入口 | `@Start` の規則をちょうど 1 つ | なし |
| 外から呼べる規則 | `@Start` の規則だけ | Kotlin の可視性のとおり（既定で public） |
| 入口から届かない規則 | 警告 | 許可 |

継承はない（どちらも `object` に限る）。再利用は次の 3 通りで書く:

| やりたいこと | 書き方 |
|---|---|
| 他のフォーマットを埋め込む | 相手の `@Start` の規則を呼ぶ: `Version.version() + ...` |
| 既存のフォーマットを絞り込む | 先読みで条件を足す: `ahead(lit("https://")) + Uri.uri()` |
| 部品を共有する | `@Ruleset` に置いて呼ぶ: `Chars.digit()` |

先読みで絞り込むと、先読みのあとは元のフォーマットそのものなので、必ず元のサブセットになる。

### DSL

| 式 | マッチするもの |
|---|---|
| `lit('a')` / `lit("abc")` | その文字 / 文字列 |
| `charIn('0'..'9')` / `anyChar()` | 範囲内の 1 文字 / 任意の 1 文字。範囲は両端とも文字リテラルで書く |
| `eof()` | 入力の終わり（何も消費しない） |
| `a + b` | `a` のあとに `b` |
| `a or b` | 順序付き選択。`a` が失敗したときだけ `b` を試す |
| `many(a)` / `some(a)` / `opt(a)` | 0 回以上 / 1 回以上 / 0 回か 1 回 |
| `a * 3` / `a * (2..4)` | ちょうど 3 回 / 2〜4 回。`a * (2..<5)` は `a * (2..4)` と同じ |
| `ahead(a)` / `notAhead(a)` | 肯定 / 否定の先読み（何も消費しない） |

判定は PEG の意味論どおり。選択は最初に成功したものを使い、繰り返しは貪欲で後戻りしない。
たとえば `many(lit('a')) + lit('a')` はどの入力にもマッチしない。

### 判定

| 呼び方 | すること |
|---|---|
| `Version.matches(s)` | どの `@Grammar` の object にも生成される。`s` の全体が `@Start` の規則にマッチするか。コンパイル時に生成したコードで動く |
| `Chars.digit().matches(s)` | `s` の全体が任意の `Rule` の値にマッチするか。インタプリタで動く。`@Ruleset` の規則を 1 つだけ試すのに便利 |

`Regex.matches` と同じく、入力の全体がマッチする必要がある。どちらも結果は同じ。

### キャプチャ

文法の中に `Match` という名前の interface を置くと、規則がマッチした部分を名前で取り出せる:

```kotlin
@Grammar
object Version {
    // ...
    interface Match {
        val major: String          // ちょうど 1 回マッチする
        val label: String?         // 0 回か 1 回マッチする
        val number: List<String>   // 何回でも。入力の中の位置の順
    }
}

val match = Version.matchEntire("1.20-rc1") ?: return
match.major  // "1"
```

- プロパティの名前は、同じ文法の規則の名前にする
- 型で、その規則が何回マッチするかを表す。コンパイラが文法と照らし合わせて、狭すぎればエラー、必要以上に広ければ警告にする
- 先読み（`ahead` / `notAhead`）の中でマッチした規則はキャプチャしない。入力は全体でマッチするので、先読みで覗いた部分は
  あとで別の式が必ず消費する。欲しければそちらで取れる
- `matchEntire(s)` は、`s` がマッチしなければ `null` を返す（`Regex.matchEntire` と同じ）

型を自分で書くのは、コンパイラが `matchEntire` を宣言する時点では、まだ規則の本体を読んでいないため。
本体が読めるようになったあとで、書かれた型を検証することはできるし、している。

#### 入れ子のキャプチャ

他の文法の内部の規則は、名前では取れない。代わりに、その文法の `@Start` の規則を呼ぶ規則を自分の文法に置き、
プロパティの型をその文法の `Match` にする。何を外に見せるかは、それぞれの文法が自分の `Match` で決める。

```kotlin
@Grammar
object HttpsUrl {
    @Start
    fun url(): Rule = ahead(lit("https://")) + uri()
    fun uri(): Rule = Uri.uri()

    interface Match {
        val uri: Uri.Match   // Uri.Match? や List<Uri.Match> も書ける
    }
}

HttpsUrl.matchEntire(s)?.uri?.authority
```

その規則の本体は、相手の文法の `@Start` の規則の呼び出しだけにする。入れ子の `Match` は、その規則の中でマッチしたものだけを
見るので、`List<Param.Match>` の要素はそれぞれ自分の値を持つ。

その代わり、入れ子にした `Match` の中でマッチした部分は、外側の `Match` には現れない。その部分を持つのは入れ子の
`Match` だけになる。この決まりがあるので、文法が自分自身の `Match` を入れ子にすれば、木構造を 1 階層ずつたどれる:

```kotlin
@Grammar
object Tree {
    @Start
    fun node(): Rule = label() + opt(lit('(') + child() + many(lit(',') + child()) + lit(')'))
    fun label(): Rule = some(charIn('a'..'z'))
    fun child(): Rule = node()

    interface Match {
        val label: String             // このノード自身のラベル
        val child: List<Tree.Match>   // 直接の子だけ。孫より下は含まない
    }
}

Tree.matchEntire("a(b(c,d),e)")?.child?.map { it.label }  // [b, e]
```

プロパティの型も、1 階層の中でのマッチの回数で決まる。`label` は、どのノードでもちょうど 1 回マッチするので `String` になる。
内側が外から見えなくなるのは、`Match` としてキャプチャした規則だけ。普通の呼び出しで再帰する規則や、`String` として
キャプチャした規則では、すべての階層のマッチが 1 つのリストに並ぶ（外側のマッチが、その内側のマッチより前に来る）。
入れ子にした文法が、普通の呼び出しで元の文法の規則を呼び返す場合、そこでマッチした部分も入れ子の `Match` の内側になる。
その部分を取り出すには、相手の文法の側でも、同じように元の文法の `Match` を入れ子にする。

### 結果を覚える（メモ化）

選択の前の選択肢がある規則を使ってから失敗すると、次の選択肢が同じ位置で同じ規則をやり直すことがある。
これが深く入れ子になると、指数時間かかる。規則に `@Memoize` を付けると、1 回の判定の中で、位置ごとにその規則の結果を
覚えておく。packrat パーサーと同じ考え方:

```kotlin
@Ruleset
object Inline {
    @Memoize                  // この規則だけ
    fun emphasis(): Rule = ...
}

@Grammar(memoize = true)      // 文法の中の規則全部
object Doc { ... }
```

覚えるぶんメモリと表を引く手間がかかるので、単純な文法では付けないほうが速い。必要なところに付ける。
キャプチャとも組み合わせられる。`@Ruleset(memoize = true)` も同じ。ライブラリの規則を覚えるかどうかはライブラリ次第。
自分の側で覚えたいときは、自分の規則で包む: `@Memoize fun inline(): Rule = Markdown.inline()`

覚えた規則は、試した位置ごとに、結果の中のキャプチャを `matchEntire` が返るまで持ち続ける。結果どうしは中身を共有する:
再帰する規則の結果は、内側の呼び出しの結果をコピーせずに参照する。本体が長い繰り返しの規則には、共有できるものがない。
そういう規則を並びのすべての位置から試すと（`many(ahead(run()) + item())` と `fun run(): Rule = some(item())`）、
並びの長さの 2 乗の数のキャプチャを持つことになる。この形の文法は、`run` を覚えても覚えなくても、判定にそれだけの手数がかかる。
だから `run` は覚えない: `memoize = true` の代わりに、同じ位置でやり直される規則に `@Memoize` を付ける。
再帰で書けば（`fun run(): Rule = item() + opt(run())`）、`run` の時間もメモリも並びの長さに比例する。ただし要素 1 つごとに
呼び出しのスタックを 1 段使うので、とても長い並びではスタックがあふれることがある。

### 別モジュールの規則

コンパイル済みライブラリの `@Ruleset` の規則や、文法の `@Start` の規則も、自分のモジュールの規則と同じように使える。
ただし、ライブラリも aKord でコンパイルされている必要がある。左再帰、止まらない繰り返し、失敗しない選択肢の後ろの
選択肢は、モジュールをまたいでも見つかる。ライブラリの文法の `Match` も入れ子にできる。

ライブラリを圧縮や難読化（R8、ProGuard）してから配るときは、ほかの Kotlin のライブラリと同じく公開 API と Kotlin の
メタデータを残し、さらに実行時に見えないアノテーションも残す。aKord のアノテーションは実行時に見えないもので、
ライブラリを使う側のコンパイラがクラスファイルから読む。

```
-keepattributes *Annotation*
```

`RuntimeVisibleAnnotations` だけを残すと、ライブラリの文法が文法として認識されなくなり、使う側で
`NOT_A_RULE` が出る。アプリ全体を圧縮する場合は、aKord のためのルールは要らない。実行時に
アノテーションを読んだり、名前で探したりするものはない。

## 診断

| 診断 | 出るとき |
|---|---|
| `LEFT_RECURSION` | 規則が入力を消費せずに自分自身に戻ってこられる。間接的なもの、object をまたぐものも含む |
| `NULLABLE_REPETITION` | `many` / `some` が、空文字列にマッチしうる式を繰り返している |
| `UNREACHABLE_RULE`（警告） | `@Grammar` の規則が、`@Start` の規則から届かない |
| `UNREACHABLE_ALTERNATIVE`（警告） | 前の選択肢が必ず先に成功するので、決して選ばれない選択肢。`lit("a") or lit("ab")`、`opt(x) or y`、`charIn('a'..'z') or lit('x')` など。確実なものだけを報告する |
| `INACCESSIBLE_RULE` | `@Grammar` の `@Start` 以外の規則を、文法の外から呼んでいる、または参照している（`Grammar::rule`） |
| `MISSING_START_RULE` / `MULTIPLE_START_RULES` / `START_IN_RULESET` | 入口の数がおかしい |
| `START_OUTSIDE_GRAMMAR` | `@Grammar` / `@Ruleset` の object の外にある関数に `@Start` を付けている（object に `@Grammar` を付け忘れた場合など。`@Ruleset` の中なら `START_IN_RULESET`） |
| `NOT_AN_OBJECT` / `GRAMMAR_AND_RULESET` | アノテーションを付けた宣言の種類がおかしい |
| `UNSUPPORTED_GRAMMAR_EXPRESSION` | 規則の本体に、DSL と規則の呼び出し以外のものがある |
| `NOT_A_RULE` | 規則の本体で、`Rule` を返すが規則ではない関数を呼んでいる（継承・委譲したメンバーや、`@Grammar` / `@Ruleset` の object の外にある関数） |
| `INVALID_RULE_DECLARATION` | 規則が引数を取る、`suspend` 関数である、本体が単一の式でない、`@Start` の関数が `Rule` を返さない |
| `NON_LITERAL_ARGUMENT` / `INVALID_REPEAT_COUNT` | `lit` / `charIn` / 回数の引数がリテラルでない、値がおかしい |
| `EMPTY_CHAR_RANGE` | `charIn('9'..'0')` のように範囲が逆向きで、何にもマッチしない |
| `CAPTURE_TYPE_TOO_NARROW` / `CAPTURE_TYPE_TOO_WIDE`（警告） | `Match` のプロパティの型が、規則のマッチする回数と合わない |
| `UNKNOWN_CAPTURE` / `INVALID_CAPTURE_TYPE` | `Match` のプロパティの名前が文法の規則の名前でない、型が `String`・`String?`・`List<String>`（`String` の代わりに他の文法の `Match` も可）でない |
| `INVALID_NESTED_CAPTURE` | 他の文法の `Match` としてキャプチャする規則が、その文法の `@Start` の規則の呼び出しだけになっていない |
| `INVALID_MATCH_DECLARATION` | `Match` が interface でない、sealed である、他の型を継承している、`val` のプロパティ以外のメンバーがある |
| `MATCHES_IS_GENERATED` / `MATCH_ENTIRE_IS_GENERATED` | 文法に `matches` / `matchEntire` という関数を書いている。生成する関数の名前として予約されている（オーバーロードも不可） |
| `MEMOIZE_ON_NON_RULE` / `REDUNDANT_MEMOIZE`（警告） | `@Memoize` を規則でないものに付けている、`memoize = true` の object の規則に重ねて付けている |
| `RULE_FROM_LIBRARY` | aKord でコンパイルされていないライブラリの規則を使っている |
| `NESTED_CAPTURE_FROM_LIBRARY` | 入れ子の `Match` が、キャプチャを記録しない古い aKord でコンパイルされたライブラリのもの |

## トラブルシューティング

### IntelliJ IDEA で生成された関数が解決されない

K2 モードの IntelliJ IDEA は、IDE に同梱されたコンパイラプラグインしか読み込まない。そのため Gradle のビルドは通っても、
エディタでは `matches` と `matchEntire` が `Unresolved reference` になり、aKord の診断も表示されない。aKord を読み込むには:

1. Registry を開く（Search Everywhere で `Registry...`）
2. `kotlin.k2.only.bundled.compiler.plugins.enabled` をオフにする
3. IDE を再起動し、Gradle のプロジェクトを読み込み直す

### `@Start` の規則が「使われていない」と警告される

`@Start` の規則を呼ぶのは生成された `matches` と `matchEntire` だけで、IDE の「使われない宣言」の検査からは見えない。
警告の上で Alt+Enter（macOS では Option+Enter）を押し、`io.github.amplextro.akord.Start` が付いた関数では警告しない設定を選ぶ。
このアノテーションが検査のエントリポイントに追加される。

### 選択肢が数百個ある規則がコンパイルできない

規則 1 つの判定は、1 つの関数として生成される。リテラルは、その関数の中で 1 文字ずつ比較する。そのため、リテラルを
数百個並べた規則（`lit("…") or lit("…") or …`。キーワードや実体参照の名前の一覧など）では、関数が JVM のメソッド 1 つの
大きさの上限を超え、コンパイルが `Method too large: …$match` で失敗する。選択肢が千個を超えるあたりからは、
コンパイラのスタックが足りなくなることもある。この場合は、一覧をいくつかの規則に分け、それらを `or` でつなぐ。

### インクリメンタルビルドとクリーンビルドで診断が違う

インクリメンタルビルドは、変更のあったファイルだけをコンパイルする。それ以外のファイルの規則については、前にコンパイルしたときに
書き残したことしか分からない。空文字列にマッチしうるか、失敗しうるか、最初にどの規則を呼ぶか、の 3 つである。
ソースに書いてあることより少なく、古くなっていることもある。そのため、インクリメンタルビルドの診断はクリーンビルドと 2 通りに食い違う。

出るはずの診断が出ないことがある。

- **`-Xannotations-in-metadata` を外しているときの、変更が別のファイルやモジュールに引き起こしたエラー**（[使い方](#使い方)を参照）。
  たとえば `B.b` を空文字列にマッチできる形に変えると、別のファイルの `fun a(): Rule = B.b() + C.c()` は入力を消費せずに
  `C.c()` まで届くようになり、`a` が左再帰になることがある。`a` のファイルがコンパイルし直されるのは、ビルドが `B.b` の性質の変化に
  気づいたときだけで、JVM ではこのフラグか言語バージョン 2.4 が要る。見逃された左再帰は判定のときにスタックがあふれる（`StackOverflowError`）
- **ファイルをまたぐ `UNREACHABLE_ALTERNATIVE`。** 前の選択肢がコンパイルし直されないファイルの規則のときは、
  別モジュールの規則と同じく「前の選択肢が失敗しない」場合だけを報告する
- **別のファイルを通る `CAPTURE_TYPE_TOO_NARROW`。** コンパイルし直されないファイルの規則が文法の `@Start` の規則を
  呼んでいるとき、その呼び出しの中でのマッチは回数に数えられない。型が許すより多くマッチしたキャプチャを読むと、
  `capture … matched N times` で失敗する

間違った診断が出ることがある。

- **同じ理由で、`CAPTURE_TYPE_TOO_WIDE` が狭すぎる型をすすめることがある。**
- **2 つのファイルを一緒に変えたとき、片方が、もう片方について変更の前に書き残したことをもとに検査されることがある。**
  たとえば、同じ変更で問題のなくなった呼び出しに `LEFT_RECURSION` が出る。もう片方のファイルがコンパイルし直されるまで、出続ける

クリーンビルド（`./gradlew clean build`、CI でのビルド）の診断は、いつも正しい。診断が片方のビルドでだけ出るときや、
コンパイルの通った文法でスタックがあふれたりキャプチャの読み取りに失敗したりするときは、クリーンビルドを試す。

## 現状

aKord はベータ版（0.9.0-beta.1）。正式リリースではなく、1.0 までに破壊的変更が入ることがある。足りないと分かっているもの:

- コンパイラプラグイン自体のテストは JVM だけで動かしている。ほかのターゲットは、Gradle プラグイン経由で aKord を使う `sample/` のビルドとテストで確かめている

## コントリビュート

バグ報告、要望、プルリクエストを歓迎する。ビルドとテストの方法は [CONTRIBUTING.md](CONTRIBUTING.md)（英語）、
仕組みと設計の理由は [`docs/`](docs/)（英語）にある。
セキュリティの問題は、[SECURITY.md](SECURITY.md) のとおり非公開で報告してほしい。

## ライセンス

[Apache License 2.0](LICENSE.txt)

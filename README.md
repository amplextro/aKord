# aKord

再帰のある文字列フォーマットを Kotlin の DSL で定義して、文法の間違いをコンパイル時に検出する
Kotlin コンパイラプラグイン（K2 / FIR）。[Kotlin/compiler-plugin-template](https://github.com/Kotlin/compiler-plugin-template) がベース。

```kotlin
@Grammar
object VersionCode {
    @Start
    fun code(): Rule = number() + (lit('.') + number()) * 2

    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())
}

VersionCode.matches("1.20.3") // true
```

対象の Kotlin バージョン: **2.4.20**（コンパイラプラグイン API は非安定なので、他のバージョンでは動かない可能性が高い）

## 仕様

### 規則

`@Grammar` / `@Ruleset` のついた object の中で `Rule` を返す関数は、すべて規則になる。規則ごとのアノテーションは要らない。
`Rule` を返さない関数は規則ではないので、普通の関数として自由に書ける。

### 2つの入れ物

| | `@Grammar object` | `@Ruleset object` |
|---|---|---|
| 役割 | 1つのフォーマット | 複数のフォーマットで共有する部品置き場 |
| 入口 | `@Start` をちょうど1つ | なし（`@Start` は置けない） |
| 外から呼べる規則 | `@Start` だけ | Kotlin の可視性のとおり（既定で public） |
| 入口から届かない規則 | 警告 | 許可 |

継承はない（どちらも `object` 限定）。再利用は次の3通りで書く。

| やりたいこと | 書き方 |
|---|---|
| 他のフォーマットを埋め込む | 相手の `@Start` を呼ぶ: `VersionCode.code() + ...` |
| 既存のフォーマットを絞り込む | 先読みで条件を足す: `ahead(lit("https://")) + Uri.uri()` |
| 部品を共有する | `@Ruleset` に置いて呼ぶ: `Chars.digit()` |

絞り込みを先読みで書くと、後半が元のフォーマットそのものなので、必ず元のサブセットになる。

### DSL

| 式 | 意味 |
|---|---|
| `lit('a')` / `lit("abc")` | その文字・文字列 |
| `charIn('0'..'9')` / `anyChar()` | 範囲内の1文字 / 任意の1文字。範囲は両端とも文字リテラルで書く |
| `eof()` | 入力の終わり（何も消費しない） |
| `a + b` | 連接 |
| `a or b` | 順序付き選択（a が成功したら b は試さない） |
| `many(a)` / `some(a)` / `opt(a)` | 0回以上 / 1回以上 / 0か1回 |
| `a * 3` / `a * (2..4)` | 回数指定の繰り返し |
| `ahead(a)` / `notAhead(a)` | 肯定 / 否定の先読み（何も消費しない） |

### 判定

| 書き方 | 意味 |
|---|---|
| `VersionCode.matches(s)` | `@Grammar` の object に生える。`@Start` の規則で `s` の全体を判定する。コンパイル時に生成したコードで動く |
| `Chars.digit().matches(s)` | 任意の `Rule` で `s` の全体を判定する。runtime のインタプリタで動く。`@Ruleset` の規則を単体で試すときにも使える |

`Regex.matches` と同じく全体一致。判定は PEG の意味論どおりで、選択は前から試して最初に成功したものを採用し、
繰り返しは貪欲で戻らない（`many(lit('a')) + lit('a')` はどの入力にもマッチしない）。

判定の仕組みは 2 つあるが、結果は同じになる。`@Grammar` の文法はコンパイル時に確定しているので、
コンパイラプラグインが規則ごとに再帰下降の判定コードを生成し、生えた `matches` はそれを呼ぶ。
`Rule` の値は実行時に組み立てたものかもしれないので、runtime のインタプリタが木を解釈する。
`VersionCode.code().matches(s)` と書けば、同じ文法をインタプリタで判定できる。

規則同士の再帰は、普通に関数を呼ぶだけで書ける。生成コードでは規則の呼び出しがそのまま関数の呼び出しになる。
インタプリタのほうは、規則の関数が呼ぶとすぐに `Rule` の木を組み立てるので、そのままだと再帰する文法は
組み立てるだけで止まらない。コンパイラプラグインが規則の本体の中の規則呼び出しを遅延参照（runtime の `ruleRef`）に
書き換えて、判定の途中で必要になるまで展開を遅らせている。
`ruleRef` は生成コードのための API なので、`@AkordInternalApi`（opt-in 必須）で直接は使えないようにしてある。

### 結果を覚える（メモ化）

PEG の判定は、選択の前の選択肢が途中まで同じ規則を使ってから失敗すると、後ろの選択肢が同じ位置でその規則をやり直す。
これが入れ子で重なると、入力長に対して指数時間になる。規則に `@Memoize` を付けると、1 回の判定の中で
同じ位置でのその規則の結果を覚えておき、二度目からは判定しない（packrat パーサーと同じ仕組み）。

```kotlin
@Ruleset
object Inline {
    @Memoize            // この規則だけ覚える
    fun emphasis(): Rule = ...
}

@Grammar(memoize = true) // 中の規則を全部覚える
object Doc { ... }
```

- 覚えるぶんメモリ（規則の数 × 入力長）と表を引く手間がかかるので、単純な文法では付けないほうが速い。必要な規則にだけ付ける
- `@Ruleset(memoize = true)` も同じ意味
- 覚えるのは規則の側。どこから呼ばれても、その規則の結果は覚えられる。別モジュールの規則を覚えるかどうかはライブラリの作者が決める。
  呼ぶ側で覚えたいときは、自分の規則で包む（`@Memoize fun inline() = lib.Markdown.inline()`）
- キャプチャとも組み合わせられる（覚えた結果を使うときは、そのとき記録したキャプチャも積み直す）
- `Rule` の値をインタプリタで判定するとき（`VersionCode.code().matches(s)`）は覚えない

### 別モジュールの規則

コンパイル済みライブラリの `@Ruleset` の規則や `@Grammar` の `@Start` も、同じモジュールの規則と同じように呼べる。
ライブラリも aKord のプラグインを通してコンパイルされている必要がある。

- 解析: ライブラリの規則は本体が読めないので、ライブラリのコンパイル時にプラグインが規則に残した性質
  （空にマッチしうるか、失敗しうるか）を使う。左再帰、空の繰り返し、失敗しない前の選択肢による死んだ選択肢は、
  ライブラリの規則をはさんでも検出できる。中身の文字までは渡らないので、文字列の接頭辞や範囲の包含による死んだ選択肢は検出しない
- 判定: ライブラリの規則も生成された判定コードで判定する。ライブラリのコンパイル時にプラグインが判定コードを
  利用側から呼べる形で残しておく（Kotlin のコードからは見えない）。見つからないとき（別のバージョンの aKord で
  コンパイルされたなど）は、その部分だけ `Rule` の値をインタプリタで判定する
- キャプチャ: 自分の規則なら、中でライブラリの規則を使っていても取れる。ライブラリの文法の `Match` も入れ子にできる

### キャプチャ

文法の中に `Match` という名前の interface を置くと、規則がマッチした部分を名前つきで取り出せる。

```kotlin
@Grammar
object VersionCode {
    @Start
    fun code() = major() + dot() + minor() + dot() + patch()
    fun dot() = lit('.')
    fun major() = number()
    fun minor() = number()
    fun patch() = number()
    fun number() = lit('0') or charIn('1'..'9') + many(Chars.digit())

    interface Match {
        val major: String
        val minor: String
        val patch: String
    }
}

val match = VersionCode.matchEntire("1.0.0") ?: return
println(match.major) // "1"
```

- プロパティ名は、その文法自身の規則名と一致させる。存在しない規則の名前はエラー
- 型で「その規則が何回マッチするか」を宣言する
  - `String` — 必ず1回
  - `String?` — 0回か1回
  - `List<String>` — 何回でも（入力の中の位置の順）
- 宣言した型が文法より狭ければエラー（例: 3回マッチする `number` を `String` で宣言）。
  広ければ警告（例: 必ず1回マッチする `major` を `String?` で宣言）
- 先読み（`ahead` / `notAhead`）の中でマッチした規則はキャプチャしない。全体一致なので、
  先読みで覗いた部分は必ずあとで別の式が消費していて、欲しければそちらで取れる
- API は `Regex` に合わせる: `matches(s): Boolean` は判定だけ、`matchEntire(s): Match?` は失敗したら `null`

`Match` の実装クラスと `matchEntire` はプラグインが生成する。`matchEntire` も `matches` と同じく予約名で、
自分で書くとエラーになる。

型をプラグインが自動で決めるのではなくユーザーに書かせるのは、プラグインが宣言を生成する段階では
まだ関数本体が解決されておらず、文法の中身から型を決められないため。checker の段階なら本体が見えるので、
「書かれた型が文法と合っているか」の検証はできる。

#### 入れ子: 別の文法の `Match` を使う

他の文法の内部の規則は名前では取れない（`@Start` 以外は文法の内部なので）。代わりに、その文法の `@Start` を
呼ぶ規則を自分の文法に置き、プロパティの型をその文法の `Match` にする。何を外に見せるかは、呼ばれる側が自分の
`Match` で決める。

- 入れ子にできるのは、本体がその文法の `@Start` を呼ぶだけの規則。それ以外はエラー
- 回数と型の関係は `String` と同じ（`Uri.Match` / `Uri.Match?` / `List<Uri.Match>`）
- 入れ子の `Match` は、その規則がマッチした範囲の中のマッチだけを見る。`List<Param.Match>` なら、要素ごとに自分の範囲の中身になる

```kotlin
@Grammar
object HttpsUrl {
    @Start
    fun url() = ahead(lit("https://")) + uri()
    fun uri() = Uri.uri()

    interface Match {
        val uri: Uri.Match   // Uri.Match? や List<Uri.Match> も書ける
    }
}

HttpsUrl.matchEntire(s)?.uri?.authority
```

## いまできること

- `matches` による判定（`@Grammar` は生成した再帰下降のコード、`Rule` の値は runtime のインタプリタ）
- 再帰する文法
- キャプチャ（`interface Match` と `matchEntire`。別の文法の `Match` の入れ子も）
- 別モジュール（コンパイル済みライブラリ）の規則の参照
- 結果のメモ化（`@Memoize`、`memoize = true`）
- FIR checker によるコンパイル時の診断:

| 診断 | 内容 |
|---|---|
| `LEFT_RECURSION` | 直接・間接の左再帰。nullable な式や先読みの後ろに隠れているもの、object をまたぐものも含む |
| `NULLABLE_REPETITION` | 空文字列にマッチしうる式の `many` / `some` |
| `UNREACHABLE_RULE`（警告） | `@Grammar` の中で `@Start` から届かない規則 |
| `UNREACHABLE_ALTERNATIVE`（警告） | 前の選択肢が必ず先に成功するので、決して選ばれない選択肢。`lit("a") or lit("ab")`、`opt(x) or y`、`charIn('a'..'z') or lit('x')` など。確実に言える形だけを拾う |
| `INACCESSIBLE_RULE` | `@Grammar` の `@Start` 以外の規則を文法の外から呼んでいる |
| `MISSING_START_RULE` / `MULTIPLE_START_RULES` / `START_IN_RULESET` | 入口の数がおかしい |
| `MATCHES_IS_GENERATED` | `@Grammar` の中に `matches` という関数を書いている。`matches` はプラグインが生やすので予約されている（オーバーロードも不可） |
| `NOT_AN_OBJECT` / `GRAMMAR_AND_RULESET` | アノテーションをつける対象がおかしい |
| `UNSUPPORTED_GRAMMAR_EXPRESSION` | 規則の本体に DSL 以外の式がある |
| `EMPTY_CHAR_RANGE` | `charIn('9'..'0')` のように向きが逆で、どの文字にもマッチしない範囲 |
| `NON_LITERAL_ARGUMENT` / `INVALID_REPEAT_COUNT` | `lit` / `charIn` / 回数の引数がリテラルでない、値がおかしい |
| `INVALID_RULE_DECLARATION` | 規則が引数を取る、本体が単一の式でない、`@Start` なのに `Rule` を返していない |
| `RULE_FROM_LIBRARY` | aKord のプラグインを通さずにコンパイルされたライブラリの規則を参照している |
| `NESTED_CAPTURE_FROM_LIBRARY` | ライブラリの文法の `Match` を入れ子にしているが、そのライブラリが古い aKord でコンパイルされていて記録を取れない |
| `CAPTURE_TYPE_TOO_NARROW` / `CAPTURE_TYPE_TOO_WIDE`（警告） | `Match` のプロパティの型が、規則のマッチする回数に対して狭い / 広い |
| `UNKNOWN_CAPTURE` / `INVALID_CAPTURE_TYPE` | `Match` のプロパティ名がその文法の規則名でない / 型が `String`・`String?`・`List<String>`（`String` の代わりに別の文法の `Match` も可）でない |
| `INVALID_NESTED_CAPTURE` | 別の文法の `Match` を型にした規則の本体が、その文法の `@Start` の呼び出しそのものでない |
| `INVALID_MATCH_DECLARATION` | `Match` が interface でない、他の型を継承している、`val` 以外のメンバーがある |
| `MEMOIZE_ON_NON_RULE` / `REDUNDANT_MEMOIZE`（警告） | `@Memoize` を規則でない関数に付けている / `memoize = true` の中の規則に重ねて付けている |
| `MATCH_ENTIRE_IS_GENERATED` | `@Grammar` の中に `matchEntire` という関数を書いている（`matches` と同じく予約名） |

## まだないもの

- IDE 上での動作確認
- JS / Native ターゲット（テンプレから一時的に外してある）

## モジュール

- `runtime` — アノテーション、DSL、`matches` のインタプリタ、判定 1 回分の状態（`MatchState`: キャプチャの記録とメモ。生成コード専用）
- `compiler-plugin` — プラグイン本体
  - `grammar/` — 文法モデルと解析（nullable、左再帰、到達可能性、死んだ選択肢、マッチの回数）。FIR に依存しない
  - `fir/` — FIR から文法モデルを取り出す部分と checker、診断の定義、`matches` / `matchEntire` の宣言の生成
  - `ir/` — 規則ごとの判定コードの生成、`matches` / `matchEntire` の本体と `Match` の実装クラスの生成、規則呼び出しの遅延参照への書き換え
- `gradle-plugin` — Gradle から適用するためのプラグイン（テンプレのまま）

## テスト

```
./gradlew build                                   # 全部
./gradlew :compiler-plugin:test                   # プラグインのテスト（診断、box、差分）
./gradlew :runtime:jvmTest                        # インタプリタのテスト
./gradlew :compiler-plugin:test -PupdateTestData  # 期待値を実際の出力で上書き
```

- `compiler-plugin/testData/diagnostics/` — 診断テスト。`<!LEFT_RECURSION!>...<!>` が診断の出る範囲で、
  メッセージの全文は隣の `*.diag.txt` に入っている
- `compiler-plugin/testData/box/` — プラグインを通してコンパイルし、実行して `box()` が `"OK"` を返すか見るテスト。
  隣の `*.fir.txt` / `*.ir.txt` は FIR と IR のダンプで、生成した宣言や書き換えの結果もここで固定している
- `compiler-plugin/testData/differential/` — 差分テスト。同じ文法を生成コード（`Grammar.matches`）とインタプリタ
  （`Grammar.start().matches`）で判定して、結果が一致するかを見る。入力は小さなアルファベットで作れる短い文字列を全部と、
  手で足した長めの文字列。比べる関数は `testData/helpers/differential.kt` にあり、各テストに追加のソースとして差し込まれる

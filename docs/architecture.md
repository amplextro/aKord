# アーキテクチャ

aKord の中身の説明。使い方は [README](../README.ja.md)、設計の背景は [設計判断](design.md) を参照。

## モジュール

| モジュール | 中身 |
|---|---|
| `runtime` | アノテーション（`@Grammar` `@Ruleset` `@Start` `@Memoize`）、DSL（`Rule` と `lit` などの関数）、`Rule` の値を解釈するインタプリタ、生成コード専用の API |
| `compiler-plugin` | コンパイラプラグイン本体（K2 / FIR と IR） |
| `gradle-plugin` | Gradle からプラグインを適用し、runtime を依存に足す |

### ファイル

```
runtime/src/commonMain/kotlin/io/github/amplextro/akord/
  Annotations.kt               @Grammar @Ruleset @Start @Memoize
  Rule.kt                      Rule（式の木）と DSL。RuleRef は遅延参照
  Matching.kt                  Rule.matches とインタプリタ
  AkordInternalApi.kt          生成コード専用の API（ruleRef、@AkordRuleInfo）
  MatchState.kt                判定 1 回分の状態（キャプチャの記録とメモ）。生成コード専用
compiler-plugin/
  src/io/github/amplextro/akord/compiler/
    grammar/                   文法モデルと解析。FIR にも IR にも依存しない普通の Kotlin
      GrammarModel.kt            RuleExpr（式の木）、RuleDef、GrammarModel
      GrammarAnalysis.kt         nullable（最小不動点）、左再帰（グラフの閉路）、到達可能性、死んだ選択肢、マッチの回数
      MatchCount.kt              マッチの回数 [min, max]（2 以上は MANY にまとめる）とキャプチャの型
    fir/                       FIR とのつなぎ
      GrammarExtractor.kt        規則の本体の呼び出し木 → RuleExpr。他の object の規則もたどる
      GrammarChecker.kt          @Grammar / @Ruleset のクラスを検査して診断を出す
      CaptureChecker.kt          interface Match の形と、プロパティの型と回数の照合
      RuleAccessChecker.kt       @Grammar の @Start 以外を外から呼んだらエラー
      MemoizeChecker.kt          @Memoize の付け方
      MatchesGenerator.kt        @Grammar の object に matches / matchEntire の宣言を生やす
      AkordErrors.kt             診断の定義とメッセージ
      AkordNames.kt              runtime 側の宣言の ClassId / CallableId
      AkordCheckersExtension.kt  checker の登録
    ir/                        IR の生成と書き換え。AkordIrGenerationExtension が順番を決めている
      RuleInfoAnnotator.kt       規則に @AkordRuleInfo を付ける。IR の本体を grammar/ のモデルに読み直して解析する
      RuleMatcherGenerator.kt    規則ごとの判定関数 規則名$match を足す。規則の本体の呼び出し木を直接読む
      StateSymbols.kt            MatchState まわりのシンボルと、キャプチャの一覧（記録のキー = 規則の完全修飾名）
      MatchesBodyGenerator.kt    生やした matches の本体
      MatchEntireGenerator.kt    matchEntire の本体と Match$Impl（IR にしかない実装クラス）。別の文法の Match$Impl も
                                 作るので、先に全部のクラスを用意してから getter を入れる（2 パス）
      LazyRuleCallTransformer.kt 規則の本体の中の規則呼び出し → ruleRef { ... }
  testData/                    テストのデータ（後述）
  test-fixtures/               テスト基盤
gradle-plugin/                 Gradle から適用するためのプラグイン
```

### ソースの置き場所

ふつうの Gradle の構成と違うところがある。

- `runtime` は Kotlin Multiplatform（JVM、JS、Wasm、Native）。コードはすべて `runtime/src/commonMain/kotlin/` に置く。
  `explicitApi()` が有効なので、公開する宣言には `public` を明示する
- `compiler-plugin` は `src/`（main）、`test-fixtures/`、`testData/`（テストのリソース）を直接ソースにしている。`src/main/kotlin` はない
- テストクラスは `generateTests` タスク（`GenerateTests.kt` が `testData/` を走査）が `compileTestKotlin` の前に
  `build/test-gen` に生成する。テスト基盤のクラスを足したら `GenerateTests.kt` の `testGroup` に登録する

`grammar/` は FIR に依存させていない。同じ解析を、FIR の checker（同じモジュールの文法の検査）と、IR（ライブラリとして
使われるときのために規則の性質を残す）の両方から使うため。

## 全体の流れ

1. **FIR: 宣言の生成**（`fir/MatchesGenerator.kt`）
   `@Grammar` の object に `matches(input)` と、`interface Match` があれば `matchEntire(input): Match?` を生やす。
   宣言の生成は関数本体の解決より前に呼ばれうるので、アノテーションと名前だけを見る。
2. **FIR: 検査**（`fir/GrammarChecker.kt` ほか）
   規則の本体の呼び出し木を `grammar/` のモデル（`RuleExpr`）に変換し、解析して診断を出す。
   他の object の規則も本体をたどって同じモデルに入れる（左再帰は object をまたいで起きうるため）。
3. **IR: 生成と書き換え**（`ir/AkordIrGenerationExtension.kt` が順番を決めている）
   1. `RuleInfoAnnotator`: 規則に `@AkordRuleInfo(nullable, alwaysSucceeds)` を付ける（別モジュールから使われるとき用）
   2. `RuleMatcherGenerator`: 規則ごとに判定関数 `規則名$match` を足す
   3. `MatchesBodyGenerator`: `matches` の本体を入れる
   4. `MatchEntireGenerator`: `matchEntire` の本体と、`Match` の実装クラスを足す
   5. `LazyRuleCallTransformer`: 規則の本体の中の規則呼び出しを遅延参照に書き換える（インタプリタ用）

   1 と 2 は規則の本体を読むので、本体を書き換える 5 より前にやる。

## 生成するコード

### 判定関数

規則ごとに、同じ object に次の関数を足す。IR で足すので FIR からは見えず、Kotlin のコードからは呼べない。

```kotlin
fun 規則名$match(input: CharSequence, pos: Int, state: MatchState): Int
```

成功なら次の位置、失敗なら -1 を返す。本体は規則の本体の呼び出し木を読んで、文字の比較と `while` ループに展開する。
別の規則の呼び出しは、その規則の `$match` の呼び出しになる。

`matches(input)` の本体は `start$match(input, 0, MatchState(recording = false)) == input.length`。

### 判定 1 回分の状態（`MatchState`）

判定関数はすべて `MatchState` を受け取り、呼ぶ規則にそのまま渡す。中身は 2 つ。

- **キャプチャの記録**: キャプチャする規則がマッチするたびに「キー、開始、終了」を積む。
  選択の前の選択肢が失敗したとき、繰り返しの最後の 1 回が失敗したとき、先読みのあと（成否によらず）に巻き戻す
- **メモ**: `@Memoize` の規則の「この位置から試した結果」。入口で引き、当たれば判定せずに返す。
  覚えるときに、その間に積んだ記録も一緒に覚え、当たったら積み直す

キーはどちらも規則の完全修飾名（`lib.Uri.authority`）。クラスパスの中で一意なので、別モジュールの規則が混ざってもぶつからない。

### キャプチャ

`matchEntire(input)` は、記録する設定の `MatchState` で判定し、成功したら `Match$Impl` を返す。
`Match$Impl` は記録のうち `from`〜`to` の範囲を見るビューで、各プロパティの getter が呼ばれたときに記録を読む。
入れ子の `Match`（`val uri: Uri.Match`）の getter は、その規則がマッチした範囲ごとに `Uri` の `Match` の実装を作る。

`Match` の実装クラスは IR で生成する。ライブラリの文法の `Match` を入れ子にしたときも、実装は利用側で作る
（`Match` は public な interface で、プロパティ名 = 規則名なので、利用側でも記録のキーが分かる）。

### インタプリタと遅延参照

`Rule` の値の `matches` は、runtime のインタプリタ（`Matching.kt`）が `Rule` の木を解釈する。
規則の関数は呼ぶとすぐに `Rule` の木を組み立てるので、そのままだと再帰する文法は組み立てるだけで止まらない。
IR で規則の本体の中の規則呼び出しを `ruleRef("Owner.name") { 呼び出し }` に書き換え、判定の途中で必要になるまで展開を遅らせる。
インタプリタはメモ化しない。素朴なままにしておき、生成コードの答え合わせに使う（差分テスト）。

## 別モジュール（コンパイル済みライブラリ）

ライブラリの規則は関数本体が読めない。そこで、ライブラリのコンパイル時に次のものを残す。

- `@AkordRuleInfo(nullable, alwaysSucceeds)`: 利用側の FIR が解析に使う。モジュールの依存は循環しないので、
  ライブラリの規則が利用側の規則を呼ぶことはなく、この 2 つで足りる
- 判定関数 `$match` をメタデータに載せる（`registerFunctionAsMetadataVisible`）。`@Deprecated(HIDDEN)` と
  `@AkordInternalApi` で利用者からは隠す。利用側の生成コードはこれを直接呼ぶ

IR で足したアノテーションは、`IrPluginContext.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement` で
登録しないと、Kotlin のメタデータの「アノテーションあり」のフラグが立たず、利用側の FIR が読まない。

`$match` が見つからない（別のバージョンの aKord でコンパイルされた）ときは、その規則だけ `Lib.rule().matchAt(input, pos)` で
インタプリタに任せる。

## テスト

```sh
./gradlew build                                         # 全部ビルドしてテスト
./gradlew :akord-compiler-plugin:test                   # プラグインのテスト（診断、box、差分）
./gradlew :akord-compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :akord-runtime:jvmTest                        # runtime のテスト（JVM）
./gradlew :akord-runtime:allTests                       # runtime のテスト（このマシンで動く全ターゲット）
./gradlew :akord-runtime:updateKotlinAbi                # runtime の公開 API の記録（runtime/api/）を更新
./gradlew :akord-compiler-plugin:test -PupdateTestData  # 期待値を実際の出力で上書き
```

プラグインのテストは Kotlin のコンパイラのテスト基盤を使っている。テストクラスは `testData/` を走査して自動生成される
（`GenerateTests.kt`）ので、`testData/` の下にファイルを足すだけでテストが増える。

| 種類 | 場所 | 見るもの |
|---|---|---|
| 診断 | `testData/diagnostics/` | `<!LEFT_RECURSION!>...<!>` が診断の出る範囲。メッセージの全文は隣の `*.diag.txt` |
| box | `testData/box/` | プラグインを通してコンパイル・実行し、`box()` が `"OK"` を返すか。隣の `*.fir.txt` / `*.ir.txt` は FIR と IR のダンプで、生成した宣言や書き換えの結果を固定している |
| 差分 | `testData/differential/` | 同じ文法を生成コード（`Grammar.matches`）とインタプリタ（`Grammar.start().matches`）で判定し、結果が一致するか。入力は小さなアルファベットで作れる短い文字列を全部と、手で足した長めの文字列 |

テストデータの書き方:

- 診断テストは `// RUN_PIPELINE_TILL: FRONTEND` で始める。メッセージの文面も `*.diag.txt` で固定している
- box テストは `fun box(): String` が `"OK"` を返せば成功。失敗したら、どの入力で外れたかを返すように書く
- 差分テストは `differential(名前, アルファベット, 最大長, Grammar::matches, { Grammar.start().matches(it) })` を並べて
  `allOk(...)` を返す。アルファベットには文法に出てくる文字と、どこにも出てこない文字を混ぜる。
  全部受理か全部拒否だと比べた意味がないので失敗にしている。そうなるなら `extra` に受理される長めの入力を足す
- 差分テストの比べる関数は `testData/helpers/differential.kt` にあり、各テストに追加のソースとして差し込まれる
  （複数モジュールのテストでは `main` にだけ）
- テストのコードからは runtime を `import io.github.amplextro.akord.*` で使える
- `// MODULE: lib` / `// MODULE: main(lib)` で複数モジュールのテストが書ける。依存先はプラグインを通してコンパイル済みの扱いになる
- README の例は `testData/box/readme.kt` と `testData/diagnostics/readme.kt` で固定している。README を直したら合わせる
- `-PupdateTestData` で書き換わった期待値（マーカー、`.diag.txt`、ダンプ）は、意図どおりか必ず目で確かめる。
  書き換えた回は失敗として報告されるので、もう一度普通に実行して通ることも確かめる
- プラグインのテストには時間制限（既定 2 分、`-PtestTimeout=10s` で上書き）がある。生成コードのバグで終わらなくなっても
  失敗として返るよう、JUnit の設定で別スレッドで動かしている
- KMP の共有ソースセット（`compileCommonMainKotlinMetadata`）は、プラグインのテスト基盤では再現できない。ここに関わる変更は、
  KMP のプロジェクトをビルドして確かめる

CI（`.github/workflows/build.yml`）は Linux（ubuntu-latest）+ JDK 21 で `./gradlew build --continue` を回す。
runtime のテストは Linux で動くターゲット（jvm、js、wasmJs、wasmWasi、linuxX64）で回る。mingwX64 と Apple 向けはコンパイルだけ。
runtime は共通のコードしかないので、Apple 向けのテストのために macOS のジョブは置いていない。

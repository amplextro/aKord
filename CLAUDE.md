# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# aKord

再帰のある文字列フォーマットを Kotlin の DSL で定義して、文法の間違いをコンパイル時に検出する
Kotlin コンパイラプラグイン（K2 / FIR）。コンパイラプラグインの学習も兼ねている。

**仕様の正は `README.md`。** DSL の一覧、`@Grammar` / `@Ruleset` の違い、診断の一覧、未実装の将来仕様（キャプチャ）はそっちにある。
仕様を変えたら README も必ず更新する。

名前は `aKord`。表記は場所の慣習に合わせる: パッケージやプロジェクト名は `akord`（パッケージは `io.github.amplextro.akord`）、クラス名は `Akord〜`。

## 現在地

できていること:

- FIR checker による診断（左再帰、空の繰り返し、到達不能、アクセス制御、入口の数、DSL 以外の式など）
- 診断テスト（`testData/diagnostics/` のケースはすべて通る）

まだないもの:

- **パーサーとして動かない。** runtime の DSL 関数は AST を組み立てるだけで、規則同士が再帰していると
  呼んだ瞬間にスタックオーバーフローする
- runtime のインタプリタ、`matches()`
- IR 側（`AkordCompilerPluginRegistrar` に `IrGenerationExtension` を足すところから）
- Gradle プラグイン経由で実プロジェクトに適用する確認、IDE 上での確認
- JS / Native ターゲット（テンプレから外してある）

## 次にやること

この順番で進める。

1. **runtime のインタプリタ** — `Rule` の AST を解釈して判定する。規則の参照を遅延させる仕組みが要る
2. **`matches()`** — `SemVer.matches("1.2.3")` と書けるようにする
3. **IR 最小構成** — 規則の本体の中にある規則呼び出しを遅延参照に書き換えて、インタプリタで動かす。
   box テストを復活させる（`AbstractJvmBoxTest` は残してある。`GenerateTests.kt` に登録し直す）
4. **IR 本気構成** — 再帰下降のコードを直接生成する
5. **差分テスト** — 同じ入力でインタプリタと生成コードの結果が一致するか。IR 生成のバグはここで捕まえる
6. 余力があれば: キャプチャ（README の将来仕様）、PEG の選択で後ろが死んでいる警告
   （`lit("a") or lit("ab")`）、別モジュールの規則の参照、packrat 化

### まだ決めていないこと（勝手に決めずに聞く）

- `matches()` の生やし方。`FirDeclarationGenerationExtension` で `@Grammar` object にメンバーを生成するか、
  runtime 側の仕組みで済ませるか
- `@Ruleset` の規則を単体で判定に使えるようにするか
- `ahead` / `notAhead` の名前（仮）
- 回数指定を `*` 演算子にしたこと（`digit() * (2..4)`）。実装済みだが、ユーザーの最終確認はまだ

## コマンド

```sh
./gradlew build                                    # 全部ビルドしてテスト
./gradlew :compiler-plugin:test                    # 診断テストだけ
./gradlew :compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :compiler-plugin:test -PupdateTestData   # 期待値を実際の出力で上書き
```

`-PupdateTestData` は、期待値を書き換えた回は失敗として報告される。もう一度普通に実行して通ることを確認する。
書き換わった `<!...!>` マーカーと `.diag.txt` は必ず目で見て、意図どおりか確かめる。

CI（`.github/workflows/build.yml`）は macOS + JDK 21 で `./gradlew build --continue` を回すだけ。

## 構成

```
runtime/                     アノテーション（@Grammar @Ruleset @Start）と DSL。JVM のみ
compiler-plugin/
  src/io/github/amplextro/akord/compiler/
    grammar/                 文法モデルと解析。FIR に依存しない普通の Kotlin
      GrammarModel.kt          RuleExpr（式の木）、RuleDef、GrammarModel
      GrammarAnalysis.kt       nullable（最小不動点）、左再帰（グラフの閉路）、到達可能性
    fir/                     FIR とのつなぎ
      GrammarExtractor.kt      規則の本体の呼び出し木 → RuleExpr。他の object の規則もたどる
      GrammarChecker.kt        @Grammar / @Ruleset のクラスを検査して診断を出す
      RuleAccessChecker.kt     @Grammar の @Start 以外を外から呼んだらエラー
      AkordErrors.kt           診断の定義とメッセージ
      AkordNames.kt            runtime 側の宣言の ClassId / CallableId
      AkordCheckersExtension.kt checker の登録
  testData/diagnostics/      診断テスト。*.kt と *.diag.txt
  test-fixtures/             テスト基盤（テンプレ由来）
gradle-plugin/               Gradle から適用するためのプラグイン（テンプレのまま、未検証）
```

`grammar/` は FIR 非依存を保つ。

ソースの置き場所がふつうの Gradle と違うので注意:

- `runtime` は Kotlin Multiplatform で、いまは `jvm()` だけ。コードは `runtime/src/commonMain/kotlin/` に置く。
  `explicitApi()` が有効なので、公開する宣言には `public` を明示する
- `compiler-plugin` は `src/`（main）、`test-fixtures/`、`testData/`（テストのリソース）を直接ソースにしている。`src/main/kotlin` はない
- テストクラスは `generateTests` タスク（`GenerateTests.kt` が `testData/` を走査）が `compileTestKotlin` の前に生成する。
  テスト基盤のクラスを足したら `GenerateTests.kt` の `testGroup` に登録する

## 決定済みの設計判断

議論して決めたこと。理由があって却下した案なので、蒸し返さない。

- **KSP ではなくコンパイラプラグイン。** KSP からは関数本体が見えず、DSL を解析できない
- **規則ごとのアノテーション（`@Rule`）はなし。** `@Grammar` / `@Ruleset` の中で `Rule` を返す関数がすべて規則。
  細かい規則が並ぶときの書き味を優先した
- **`@Grammar`（フォーマット）と `@Ruleset`（部品置き場）の2層。** 1つの `@Export` で両方を表す案は、
  「判定の入口」と「共有部品」を同じ層に置くことになって意味がぼやけるので却下
- **継承なし（どちらも `object` 限定）。** PEG に準じた Ordered Choice で曖昧さを排除しているため、部品を狭めても全体が狭まるとは限らない。
  is-a を保証できない継承は入れない。Kotlin の `by` 委譲も、委譲先の内部呼び出しに override が効かないので使えない
- **絞り込みは先読みで書く。** `ahead(条件) + 相手の @Start`。後半が元のフォーマットそのものなので、
  書き方だけでサブセットになることが保証される
- **引数つきの規則（マクロ）はなし。** `Rule` を返す関数が引数を取っていたらエラー
- **「閉じた規則」は checker で強制する。** `FirStatusTransformerExtension` で本当に private にする手もあるが未検証
- **キャプチャの型はユーザーが書き、プラグインは検証する。** 宣言の生成は関数本体の解決より前の段階で
  呼ばれうるので、文法の中身から型を決めることができない
- **別モジュールの規則の参照は、いまはエラー（`RULE_FROM_LIBRARY`）。** 本体が読めないため。
  ただしモジュールの依存は循環しないので、左再帰の閉路が別モジュールをまたぐことはない。
  参照先が「空にマッチしうるか」さえ分かれば解析できる見込み

## 実装上の注意

### コンパイラ API は記憶で書かない

コンパイラプラグイン API は非安定で、バージョンごとに形が変わる。対象は **Kotlin 2.4.20**。
使う前に実物を確かめる。

- シグネチャ: `javap -cp ~/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compiler/2.4.20/*/kotlin-compiler-2.4.20.jar <クラス名>`
- 実例: JetBrains/kotlin リポジトリの `v2.4.20` タグ。`plugins/plugin-sandbox/` に checker や宣言生成の実例、
  `docs/fir/fir-plugins.md` に各拡張点の制約がある

### これまでに踏んだところ

- checker は context parameters を使う:
  `context(context: CheckerContext, reporter: DiagnosticReporter) override fun check(declaration: ...)`。
  報告は `reporter.reportOn(source, AkordErrors.XXX, 引数...)`
- 診断は `KtDiagnosticsContainer` に定義して、`AkordFirExtensionRegistrar` で `registerDiagnosticContainers` する
- 診断メッセージのシングルクォート: 引数のあるメッセージは MessageFormat を通るので `''`、引数のないメッセージは `'`
- `FirRegularClass.declarations` は `@OptIn(DirectDeclarationsAccess::class)`、`symbol.fir` は `@OptIn(SymbolInternals::class)` が必要。
  IDE では他の関数の本体が解決済みという保証がないらしい（KT-75498）。CLI では問題ないが、IDE 対応のときに要確認
- FIR の形: `fun f() = e` も `fun f() { return e }` も「`return e` だけのブロック」。括弧のノードはない。
  整数リテラルの `value` は `Long` で来るので `Number` として読む
- 未解決の参照（`FirResolvedNamedReference` でない、または `FirResolvedErrorReference`）は黙って諦める。
  コンパイラ本体がすでにエラーを出している
- 規則の同一性は `CallableId`（クラス + 名前）
- 診断を出すのは検査中の object 自身の規則（`isOwn`）だけ。他の object の規則を読み込むときは `SilentReporter` で診断を捨てる。
  そっちの間違いは、その object の検査で報告される
- `FirDeclarationGenerationExtension` の `generateFunctions` / `generateProperties` は STATUS 段階で呼ばれうる。
  関数本体は読めない前提で設計する

### テスト

- テストデータは `// RUN_PIPELINE_TILL: FRONTEND` で始める。診断の範囲は `<!NAME!>...<!>`
- メッセージの全文は `*.diag.txt` に出る（`RENDER_DIAGNOSTICS_FULL_TEXT`）。文面もテストで固定している
- テストクラスは `build/test-gen` に自動生成される。`testData/diagnostics/` にファイルを足すだけでいい
- テスト対象のコードは runtime を `import io.github.amplextro.akord.*` で使える

## 規約

- コメント、README、テストデータ内のコメントは日本語。識別子と診断メッセージは英語
- コメントには「なぜそうしているか」を書く。リポジトリを読む人への説明も兼ねている
- 診断を足すとき: `AkordErrors.kt` に定義とメッセージ → `testData/diagnostics/` にケース → README の診断の表
- 仕様や API に関わることを決めるときは、実装する前にユーザーに確認する


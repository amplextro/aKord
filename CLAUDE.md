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

- FIR checker による診断（左再帰、空の繰り返し、到達不能な規則と選択肢、空の範囲、アクセス制御、入口の数、DSL 以外の式など）
- runtime のインタプリタと `Rule.matches(input)`
- IR で規則ごとに再帰下降の判定関数 `規則名$match(input, pos): Int` を生成する
- FIR で `@Grammar` の object に `matches(input)` を生やし、IR で本体を `start$match(input, 0) == input.length` にする
- IR で規則の本体の中の規則呼び出しを `ruleRef("Owner.name") { 呼び出し }` に書き換えて、`Rule` の値（インタプリタ）でも
  再帰する文法を動かす
- 別モジュールの規則: `@AkordRuleInfo` で性質を渡して解析し、判定はライブラリの `$match` を直接呼ぶ
- キャプチャ: `interface Match` があれば FIR で `matchEntire(input): Match?` を生やし、checker で型と回数を照合、
  IR で判定関数に記録（`MatchState`）を通して `Match$Impl` を生成する。別の文法の `Match` の入れ子
  （`val uri: Uri.Match`）は、記録をその規則の範囲で絞ったビュー。ライブラリの文法の `Match` も入れ子にできる
- テスト: 診断（`testData/diagnostics/`）、box（`testData/box/`）、差分（`testData/differential/`）、
  runtime のインタプリタ（`runtime/src/commonTest/`）

まだないもの:

- Gradle プラグイン経由で実プロジェクトに適用する確認、IDE 上での確認
- JS / Native ターゲット（テンプレから外してある）

## 次にやること

決めた順番のものは全部終わった。次はユーザーと決める。

### まだ決めていないこと（勝手に決めずに聞く）

- `ahead` / `notAhead` の名前（仮）
- 回数指定を `*` 演算子にしたこと（`digit() * (2..4)`）。実装済みだが、ユーザーの最終確認はまだ

## コマンド

```sh
./gradlew build                                    # 全部ビルドしてテスト
./gradlew :compiler-plugin:test                    # プラグインのテスト（診断と box）
./gradlew :compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :compiler-plugin:test --tests "*JvmBoxTestGenerated.testArithmetic"
./gradlew :compiler-plugin:test --tests "*JvmDifferentialTestGenerated*"
./gradlew :runtime:jvmTest                          # インタプリタのテスト
./gradlew :compiler-plugin:test -PupdateTestData   # 期待値を実際の出力で上書き
```

プラグインのテストには時間制限（既定 2 分）がある。生成コードのバグで終わらなくなっても失敗として返る。
JUnit の設定で別スレッドで動かしているので、割り込みを確かめない CPU のループでも止まる。`-PtestTimeout=10s` で上書きできる。

`-PupdateTestData` は、期待値を書き換えた回は失敗として報告される。もう一度普通に実行して通ることを確認する。
書き換わった `<!...!>` マーカーと `.diag.txt`、box テストの `.fir.txt` / `.ir.txt` は必ず目で見て、意図どおりか確かめる。

CI（`.github/workflows/build.yml`）は macOS + JDK 21 で `./gradlew build --continue` を回すだけ。

## 構成

```
runtime/                     アノテーション（@Grammar @Ruleset @Start）、DSL、インタプリタ。JVM のみ
  Rule.kt                      Rule（式の木）と DSL。RuleRef は遅延参照
  Matching.kt                  Rule.matches とインタプリタ
  AkordInternalApi.kt          生成コード専用の API（ruleRef）
  MatchState.kt                判定 1 回分の状態（キャプチャの記録とメモ）。生成コード専用
compiler-plugin/
  src/io/github/amplextro/akord/compiler/
    grammar/                 文法モデルと解析。FIR に依存しない普通の Kotlin
      GrammarModel.kt          RuleExpr（式の木）、RuleDef、GrammarModel
      GrammarAnalysis.kt       nullable（最小不動点）、左再帰（グラフの閉路）、到達可能性、死んだ選択肢、マッチの回数
      MatchCount.kt            マッチの回数 [min, max]（2 以上は MANY にまとめる）とキャプチャの型
    fir/                     FIR とのつなぎ
      GrammarExtractor.kt      規則の本体の呼び出し木 → RuleExpr。他の object の規則もたどる
      GrammarChecker.kt        @Grammar / @Ruleset のクラスを検査して診断を出す
      RuleAccessChecker.kt     @Grammar の @Start 以外を外から呼んだらエラー
      AkordErrors.kt           診断の定義とメッセージ
      AkordNames.kt            runtime 側の宣言の ClassId / CallableId
      AkordCheckersExtension.kt checker の登録
      MatchesGenerator.kt      @Grammar の object に matches / matchEntire の宣言を生やす
      MemoizeChecker.kt        @Memoize の付け方
      CaptureChecker.kt        interface Match の形と、プロパティの型と回数の照合
    ir/                      IR の生成と書き換え。AkordIrGenerationExtension が順番を決めている
      RuleInfoAnnotator.kt        規則に @AkordRuleInfo を付ける。IR の本体を grammar/ のモデルに読み直して解析する
      RuleMatcherGenerator.kt     規則ごとの判定関数 規則名$match を足す。規則の本体の呼び出し木を直接読む
      StateSymbols.kt             MatchState まわりのシンボルと、キャプチャの一覧（記録のキー = 規則の完全修飾名）
      MatchEntireGenerator.kt     matchEntire の本体と Match$Impl（IR にしかない実装クラス）。別の文法の Match$Impl も
                                  作るので、先に全部のクラスを用意してから getter を入れる（2 パス）
      LazyRuleCallTransformer.kt  規則の本体の中の規則呼び出し → ruleRef { ... }
      MatchesBodyGenerator.kt     生やした matches の本体
  testData/diagnostics/      診断テスト。*.kt と *.diag.txt
  testData/box/              実行するテスト。box() が "OK" を返すか。*.fir.txt / *.ir.txt はダンプ
  testData/differential/     差分テスト。生成コードとインタプリタの結果を比べる。ダンプは取らない
  testData/helpers/          差分テストに差し込む共通のソース（differential.kt）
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
- **`matches` は runtime と生成の両方。** runtime の `Rule.matches(input)` を土台にして、`@Grammar` の object には
  `matches(input)` を FIR で生やす。宣言の生成はアノテーションを見るだけで済むので、本体が読めない段階の制約に引っかからない。
  `@Ruleset` の規則は `Chars.digit().matches(s)` で単体でも判定できる
- **遅延参照の `ruleRef` は内部 API。** 生成コードから呼ぶので public だが、`@AkordInternalApi`（RequiresOptIn, ERROR）で
  ユーザーが直接書けないようにする。再帰は普通に関数を呼ぶだけで書ける、という書き味を崩さない
- **キャプチャ: 先読みの中は取らない。** 全体一致なので先読みで覗いた部分は必ず別の式が消費していて、そちらで取れる
- **キャプチャ: プロパティは自分の規則だけ。** 他の文法の中身は、その文法の `Match` を入れ子にして取る。
  名前で直接取れると `@Grammar` の内部の規則が公開 API になってしまう
- **キャプチャの型: 狭ければエラー、広ければ警告。** 型は `String` / `String?` / `List<String>` だけ
- **別モジュールの規則: 性質は隠しアノテーションで渡す。** ライブラリのコンパイル時に IR で `@AkordRuleInfo(nullable, alwaysSucceeds)`
  を付け、利用側の FIR が読む。モジュールの依存は循環しないので、左再帰の閉路が別モジュールをまたぐことはなく、これで足りる。
  付いていなければ `RULE_FROM_LIBRARY`
- **別モジュールの規則: ライブラリの `$match` を直接呼ぶ。** ライブラリ側で `registerFunctionAsMetadataVisible` でメタデータに載せ、
  `@Deprecated(HIDDEN)` と `@AkordInternalApi` の両方で利用者から隠す。記録もそのまま渡す。`$match` が見つからない・シグネチャが違うときは `Lib.rule().matchAt(input, pos)` でインタプリタに落とす。
  （最初は ABI になるのを嫌ってインタプリタだけにしたが、ユーザーの判断で直接呼ぶほうに切り替えた。予備としてインタプリタを残している）
- **メモは規則に付く（`@Memoize`、`@Grammar(memoize = true)` / `@Ruleset(memoize = true)`）。** ユーザー指定にしたのは、単純な文法では
  気にしなくてよく、欲しいときに付けられるのがちょうどいいから。規則単位にしたのは、`@Ruleset` の一部の規則だけ覚えたいケースがあるから。
  「呼ぶ側の文法が、呼び出しを全部覚える」案もあったが、粒度が文法全体に限られるので却下。ライブラリの規則を覚えるかはライブラリの作者が決め、
  呼ぶ側は自分の規則で包めば覚えられる。名前は PEG を知らない人にも通じる `memoize`。
  「規則ごとのアノテーションはなし」は「どの関数が規則か」の話で、`@Memoize` は規則に付ける任意の飾りなので別物
- **インタプリタは覚えない。** 素朴なままのほうが、差分テストの答え合わせ役として信用できる
- **キャプチャの記録のキーは規則の完全修飾名（`lib.Uri.authority`）。** クラスパスの中で一意なので、別モジュールの記録が混ざってもぶつからない
- **ライブラリの文法の `Match` の入れ子: 実装は利用側で作る。** `Match` は public な interface で、プロパティ名 = 規則名なので、
  キーが分かる。ライブラリの `Match$Impl` を借りない（ABI を増やさない）。中身はライブラリの `$match` が記録する。
  ライブラリに `$match` がなければ（古い aKord）`NESTED_CAPTURE_FROM_LIBRARY`。インタプリタは記録を取らないので代わりにならない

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
- 生やした宣言とユーザーの宣言が同じシグネチャでも、FIR は重複のエラーを出さない（JVM の `CONFLICTING_JVM_DECLARATIONS` が
  object 全体に付くだけ）。生成側はユーザーの宣言の名前だけ見て譲り（型は未解決かもしれない）、checker で専用の診断を出す
- 宣言の生成は `LookupPredicate` を `registerPredicates` で登録して、`session.predicateBasedProvider.matches` で対象を判定する。
  IR では生成した関数の `origin` が `GeneratedByPlugin(key)` になるので、key で見分けて本体を入れる
- IR から runtime の関数を引くのは `pluginContext.finderForBuiltins().findFunctions(CallableId)`。
  `referenceFunctions` は非推奨（IC 非対応）
- IR で足した関数（`$match`）は FIR から見えないので、ユーザーのコードからは呼べない。生成コードからだけ呼ぶ
- `createDispatchReceiverParameter()` は非推奨。`createDispatchReceiverParameterWithClassParent()` は作るだけなので
  `parameters += ...` で自分で足す
- IR の比較や足し算は `irBuiltIns.lessFunByOperandType[intClass]`、`intPlusSymbol` など。`&&` は FIR からも if 式として来るので、
  生成コードも `irIfThenElse(boolean, a, b, false)` で組む
- IR だけでクラスを作る手順（`Match$Impl`）: `buildClass` → `parent` と `declarations.add` → `superTypes` →
  `createThisReceiverParameter()` → `addField` / `addConstructor`（本体は `irDelegatingConstructorCall(Any の constructor)` と
  `IrInstanceInitializerCallImpl`）→ プロパティは `addProperty` / `addGetter` に `overriddenSymbols` を設定 →
  最後に `addFakeOverrides(IrTypeSystemContextImpl(irBuiltIns))`
- ジェネリックな関数（`nestedSingle<T>`）を IR で呼ぶときは、`typeArguments` だけでなく呼び出し式の型も具体的な型にする
  （`irCall(symbol, 型)`）。`T` のまま残ると IR の検証エラー（`references a type parameter`）になる
- 判定関数には判定 1 回分の状態（`MatchState`）を必ず渡す。`matches` も作って渡す（記録しない設定で）。
  `@Memoize` の規則は記録を取らない判定でもメモの表を使うので、null にはできない
- FIR で読むアノテーションの引数は、省略されてデフォルト値になったものは引数の表に載らない
  （`getBooleanArgument` が null）。`memoize` は null を false として扱う
- IR で足したアノテーションは、`declaration.annotations += ...` だけだとクラスファイルには出るが、Kotlin のメタデータの
  「アノテーションあり」のフラグが立たず、別モジュールの FIR が読まない。
  `pluginContext.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(...)` で登録する。
  同じ registrar の `registerFunctionAsMetadataVisible` で、IR で足した関数（`$match`）をメタデータに載せている。
  載せた関数は利用側では `IR_EXTERNAL_DECLARATION_STUB` のクラスのメンバーとして `functions` から引ける
- ライブラリから読んだ型と組み込みの型は同じインスタンスとは限らない。シグネチャはクラス名と null 許容で比べる
- 2.4.20 の IR のアノテーションは `IrAnnotation`。`irAnnotation(constructorSymbol)` で作る（`irCallConstructor` ではない）
- IR の呼び出しの引数は `arguments[i]` で、dispatch / extension receiver も 0 番目から数える（`matches(<this>, input)`）
- 2.4.20 にはラムダを作るヘルパーがない。`buildFun`（origin `LOCAL_FUNCTION_FOR_LAMBDA`、名前 `SpecialNames.ANONYMOUS`、
  可視性 `LOCAL`、親は囲む関数）と `IrFunctionExpressionImpl`（origin `LAMBDA`、型 `functionN(0).typeWith(戻り値)`）で手で組む

### テスト

- 診断テストのデータは `// RUN_PIPELINE_TILL: FRONTEND` で始める。診断の範囲は `<!NAME!>...<!>`
- メッセージの全文は `*.diag.txt` に出る（`RENDER_DIAGNOSTICS_FULL_TEXT`）。文面もテストで固定している
- box テストは `fun box(): String` が `"OK"` を返せば成功。失敗時はどの入力で外れたかを返すように書く
- 差分テストは `differential(名前, アルファベット, 最大長, Grammar::matches, { Grammar.start().matches(it) })` を並べて
  `allOk(...)` を返す。アルファベットには文法に出てくる文字と、どこにも出てこない文字を混ぜる。
  全部受理か全部拒否だと失敗にしているので、そうなるなら `extra` に受理される長めの入力を足す
- わざとバグを入れて確かめるときは、先にファイルを scratchpad にコピーしておき、そこから戻す。
  `git checkout` で戻すと、まだコミットしていない変更まで消える
- 生成コードを変えたら、わざとバグを入れて差分テストが落ちることも確かめると安心（charIn の端、先読みの位置、
  空の本体の繰り返しで確認済み）
- `// MODULE: lib` / `// MODULE: main(lib)` で複数モジュールのテストが書ける。診断テストでも box テストでも、依存先はプラグインを
  通してコンパイル済みの扱いになる（本体が読めない）。差分テストの共通関数は `main` にだけ足している
- テストクラスは `build/test-gen` に自動生成される。`testData/diagnostics/` などにファイルを足すだけでいい
- テスト対象のコードは runtime を `import io.github.amplextro.akord.*` で使える

## 規約

- コメント、README、テストデータ内のコメントは日本語。識別子と診断メッセージは英語
- コメントには「なぜそうしているか」を書く。リポジトリを読む人への説明も兼ねている
- 診断を足すとき: `AkordErrors.kt` に定義とメッセージ → `testData/diagnostics/` にケース → README の診断の表
- 仕様や API に関わることを決めるときは、実装する前にユーザーに確認する


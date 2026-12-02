# コンパイラ API のメモ

aKord の実装で使っている Kotlin コンパイラプラグイン API の、分かりにくいところや踏んだところ。対象は **Kotlin 2.4.20**。

## API は実物で確かめる

コンパイラプラグインの API は安定しておらず、バージョンごとに形が変わる。記憶やほかのバージョンの例で書かず、使う前に実物を確かめる。

- シグネチャ: `javap -cp ~/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compiler/2.4.20/*/kotlin-compiler-2.4.20.jar <クラス名>`
- 実例: JetBrains/kotlin リポジトリの `v2.4.20` タグ。`plugins/plugin-sandbox/` に checker や宣言生成の実例、
  `docs/fir/fir-plugins.md` に各拡張点の制約がある

## FIR

### checker と診断

- checker は context parameters を使う:
  `context(context: CheckerContext, reporter: DiagnosticReporter) override fun check(declaration: ...)`。
  報告は `reporter.reportOn(source, AkordErrors.XXX, 引数...)`
- 診断は `KtDiagnosticsContainer` に定義して、`AkordFirExtensionRegistrar` で `registerDiagnosticContainers` する
- 診断メッセージのシングルクォート: 引数のあるメッセージは MessageFormat を通るので `''`、引数のないメッセージは `'`
- 関数ごとの checker は `DeclarationCheckers.namedFunctionCheckers`（`FirDeclarationChecker<FirNamedFunction>`）

### 宣言と式の読み方

- `FirRegularClass.declarations` は `@OptIn(DirectDeclarationsAccess::class)`、`symbol.fir` は `@OptIn(SymbolInternals::class)` が必要。
  IDE では他の関数の本体が解決済みという保証がないらしい（KT-75498）。CLI では問題ないが、IDE 対応のときに要確認
- `fun f() = e` も `fun f() { return e }` も「`return e` だけのブロック」になる。括弧のノードはない
- 整数リテラルの `value` は `Long` で来るので `Number` として読む
- 未解決の参照（`FirResolvedNamedReference` でない、または `FirResolvedErrorReference`）は黙って諦める。
  コンパイラ本体がすでにエラーを出している
- アノテーションの引数は、省略されてデフォルト値になったものは引数の表に載らない（`getBooleanArgument` が null）。
  `getBooleanArgument` は引数が名前だけの版を使う
- コンパイル済みライブラリの宣言は `symbol.fir.body` が null。`symbol.origin.fromSource` で見分けられる

### 宣言の生成

- `FirDeclarationGenerationExtension` の `generateFunctions` / `generateProperties` は STATUS 段階で呼ばれうる。
  関数本体は読めない前提で設計する。型もまだ解決されていないかもしれないが、宣言の名前は読める
- 対象の判定は `LookupPredicate` を `registerPredicates` で登録して、`session.predicateBasedProvider.matches` でする
- 生成した宣言とユーザーの宣言が同じシグネチャでも、FIR は重複のエラーを出さない（JVM の `CONFLICTING_JVM_DECLARATIONS` が
  object 全体に付くだけ）。aKord は、生成側がユーザーの宣言の名前だけ見て譲り、checker で専用の診断を出している

### aKord の中の約束

- 規則の同一性は `CallableId`（クラス + 名前）
- 診断を出すのは検査中の object 自身の規則（`isOwn`）だけ。他の object の規則を読み込むときは `SilentReporter` で診断を捨てる。
  そっちの間違いは、その object の検査で報告される

## IR

### 関数と呼び出し

- 生成した関数は `origin` が `GeneratedByPlugin(key)` になる。key で見分けて本体を入れる
- runtime の関数やクラスは `pluginContext.finderForBuiltins().findFunctions(CallableId)` / `findClass(ClassId)` で引く。
  `referenceFunctions` は非推奨（IC 非対応）
- 呼び出しの引数は `arguments[i]` で、dispatch / extension receiver も 0 番目から数える（`matches(<this>, input)`）
- 比較や足し算は `irBuiltIns.lessFunByOperandType[intClass]`、`intPlusSymbol` など。`&&` や `!` の専用ノードはなく、
  FIR からも if 式（`WHEN`）として来るので、生成するコードも `irIfThenElse(boolean, a, b, false)` で組む
- ジェネリックな関数（`nestedSingle<T>`）を呼ぶときは、`typeArguments` だけでなく呼び出し式の型も具体的な型にする
  （`irCall(symbol, 型)`）。`T` のまま残ると IR の検証エラー（`references a type parameter`）になる
- IR で足した関数は FIR からは見えないので、Kotlin のコードからは呼べない

### 宣言を作る

- `createDispatchReceiverParameter()` は非推奨。`createDispatchReceiverParameterWithClassParent()` は作るだけなので
  `parameters += ...` で自分で足す
- ラムダを作るヘルパーはない。`buildFun`（origin `LOCAL_FUNCTION_FOR_LAMBDA`、名前 `SpecialNames.ANONYMOUS`、可視性 `LOCAL`、
  親は囲む関数）と `IrFunctionExpressionImpl`（origin `LAMBDA`、型 `functionN(n).typeWith(引数..., 戻り値)`）で手で組む。
  外側の関数の値をそのまま参照してよい（クロージャの変換は後段がやる）
- IR だけでクラスを作る手順（`Match$Impl`）: `buildClass` → `parent` と `declarations.add` → `superTypes` →
  `createThisReceiverParameter()` → `addField` / `addConstructor`（本体は `irDelegatingConstructorCall(Any の constructor)` と
  `IrInstanceInitializerCallImpl`）→ プロパティは `addProperty` / `addGetter` に `overriddenSymbols` を設定 →
  最後に `addFakeOverrides(IrTypeSystemContextImpl(irBuiltIns))`
- アノテーションは `IrAnnotation`。`irAnnotation(constructorSymbol)` で作る（`irCallConstructor` ではない）

### 別モジュールに見せる

- IR で足したアノテーションは、`declaration.annotations += ...` だけだとクラスファイルには出るが、Kotlin のメタデータの
  「アノテーションあり」のフラグが立たず、別モジュールの FIR が読まない。
  `pluginContext.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(...)` で登録する
- 同じ registrar の `registerFunctionAsMetadataVisible` で、IR で足した関数をメタデータに載せられる。
  載せた関数は、利用側では外部クラスのスタブ（`IR_EXTERNAL_DECLARATION_STUB`）のメンバーとして `functions` から引ける。
  `@Deprecated(HIDDEN)` を付けても IR からは引ける
- ライブラリから読んだ型と組み込みの型は、同じインスタンスとは限らない。シグネチャを比べるときはクラス名と null 許容で比べる
- KMP の共有ソースセット（`commonMain` など）のメタデータ用 klib は FIR だけで作られ、IR が動かない。IR で足したアノテーションも関数も載らない。
  FIR の段階で載せる口も塞がっている: `FirAdditionalMetadataProvider` はメタデータ用 klib の書き出し（`MetadataKlibInMemorySerializerPhase`）で
  `null` が渡される。`FirMetadataSerializerPlugin` で proto に独自の extension は書けるが、読む側（`ClassDeserialization`）は
  kotlinx.serialization の extension しか読まず、`FirDeserializationExtension` にも proto を受け取るフックがない。
  共有ソースセットかどうかは `session.moduleData.platform.isMultiPlatform()`（ターゲットが複数）で分かる

## テスト基盤

- `// MODULE: lib` / `// MODULE: main(lib)` で複数モジュールのテストが書ける。診断テストでも box テストでも、依存先は
  プラグインを通してコンパイル済みの扱いになる（本体が読めない）
- テストに共通のソースを足すには `AdditionalSourceProvider` を `useAdditionalSourceProviders` で登録する
- JUnit の既定の時間制限は Gradle の `systemProperty` で付けられる。CPU のループは割り込みに反応しないので、
  `junit.jupiter.execution.timeout.thread.mode.default=SEPARATE_THREAD` が要る

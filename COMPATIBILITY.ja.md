# 互換性

[English](COMPATIBILITY.md) | 日本語

aKord がどの環境で動くかと、何と何のバージョンをそろえる必要があるかをまとめる。こう決めた理由は
[Design decisions](docs/design.md)、Kotlin のバージョンごとのビルドとテストの仕組みは
[Architecture](docs/architecture.md#kotlin-versions) にある（どちらも英語）。

## aKord のバージョン

プロジェクトでどの aKord を選べばよいかの一覧。対応範囲が変わるリリースのたびに行を足す。間のリリースの対応範囲は、
すぐ上の行と同じ。この文書の残りの部分は、一番新しい行について書いている。古い行からは、その時点のこの文書の写し
（`docs/compatibility/` に置く）にリンクする。

| aKord | Kotlin | Gradle | Java（runtime） | 詳細 |
|---|---|---|---|---|
| 0.9.0-beta.1 | 2.2.0 – 2.4.21 | 7.6.3 以降 | 8 以降 | この文書 |

「手動で確認」と書いたものは、対応したときに一度試しただけで、CI では実行していない。

## Kotlin

| | 対応 | 補足 |
|---|---|---|
| Kotlin コンパイラ | 2.2.0 以降のすべてのリリース。aKord 0.9.0 では 2.4.21 まで（`gradle.properties` の `akord.kotlinVersions`） | K2 のみ。コンパイラプラグインの artifact は 1 つで、すべてのバージョンに使う。コンパイラの API の世代ごとのビルドが中に入っていて、動いているコンパイラに合うものが使われる。テストはリリースごとに実行している。（0.9.0-beta.1 だけは、Kotlin のバージョンごとの artifact `<Kotlin のバージョン>-0.9.0-beta.1` を Gradle プラグインが選ぶ形だった） |
| 一覧にない Kotlin のバージョン | ビルドがエラーで止まる | `akord.kotlinVersionCheck=false` を指定すると警告になり、コンパイラプラグインは、対応しているバージョンのうち一番近い古いバージョン向けのビルドを使う。動作は保証しない。2.2.0 より古いバージョンには使えるビルドがないので、常にエラーになる |
| 言語バージョン | コンパイラが受け付けるものならどれでも | JVM と Android で 2.4 より前の場合、Gradle プラグインが `-Xannotations-in-metadata` を追加する（「インクリメンタルビルド」を参照） |
| 標準ライブラリ | プロジェクトのものをそのまま使う | runtime は Kotlin 2.2.0 でビルドしているので、プロジェクトの標準ライブラリのバージョンを引き上げない |

コンパイラプラグインは、対応するすべてのバージョンについて CI でテストしている（診断と、生成コードとインタプリタの結果の比較）。
FIR と IR のダンプ、診断の全文を比べるのは、一番新しいバージョンだけ。

## ターゲット

runtime は JVM（Java 8 以降。Android も JVM の artifact を使う）、JS、Wasm（`wasmJs`、`wasmWasi`）、
Native（`linuxX64`、`linuxArm64`、`mingwX64`、`macosArm64`、`iosArm64`、`iosSimulatorArm64`）向けに公開する。
これ以外のターゲットには公開していない。

| ターゲット | テストの方法 |
|---|---|
| JVM | コンパイラプラグインのテスト、runtime のテスト、`sample/` を CI で実行 |
| JS、Wasm、`linuxX64` | runtime のテストと `sample/` を CI で実行 |
| `macosArm64`、`iosSimulatorArm64` | runtime のテストと `sample/` を macOS 上で手動で確認。runtime のコンパイルは CI（macOS）で実行 |
| `linuxArm64`、`mingwX64`、`iosArm64` | runtime のコンパイルだけを CI で実行（`iosArm64` は macOS）。テストは実行していない |
| Android | 手動で確認。AGP 8.13.2 で、R8 を使う場合と使わない場合をエミュレーターで実行した |

Kotlin Multiplatform のプロジェクトでは、共有ソースセットのコンパイルで分かるライブラリの規則の情報が、
ターゲットごとのコンパイルより少ない。同じソースは、各ターゲットのコンパイルでもう一度、すべての情報を使って検査される。

## ビルドツール

| | 対応 | 補足 |
|---|---|---|
| Gradle | 7.6.3 以降で、プロジェクトの Kotlin Gradle プラグインが対応しているもの | CI では、Gradle 7.6.3 を JDK 17 で、現行の Gradle を JDK 21 で実行している。8.14.8 は手動で確認 |
| ビルドを実行する JDK | プロジェクトの Kotlin と Gradle が対応しているもの | 公開する jar は Java 8 向け |
| Gradle 以外（Maven、コマンドライン） | 対応していない | コンパイラプラグインとフラグを追加するのは Gradle プラグインだけ（フラグは `-Xannotations-in-metadata` と、Kotlin 2.3.0 以降で aKord を Compose のコンパイラプラグインより先に実行させる `-Xcompiler-plugin-order`）。コンパイラプラグインの jar を自分で渡すことはできるが、動作は確認していない |
| kapt、KSP | 使える | Kotlin 2.2.0 に `-Xannotations-in-metadata` を付けた状態で手動で確認（kapt は Dagger、KSP は Moshi） |
| IntelliJ IDEA | K2 モード。Registry の設定を変える必要がある | [トラブルシューティング](README.ja.md#intellij-idea-で生成された関数が解決されない)を参照。IntelliJ IDEA 2026.3 で `sample/` を開いて手動で確認した（生成された関数が解決され、aKord の診断が表示される）。同じモジュールの別のファイルにある規則をたどる診断は、エディタ上では確認していない。エディタの表示とビルドの結果が違うときは、ビルドの結果が正しい |

## 文法を含むライブラリ

コンパイル済みのライブラリには、規則ごとに、規則の関数、`@AkordRuleInfo`（規則の性質）、隠しの判定関数
（`<規則名>$match`）が入っている。文法の `Match` インターフェースは、ライブラリの通常の公開 API になる。

| 状況 | どうなるか |
|---|---|
| ライブラリとアプリを別のバージョンの Kotlin でコンパイルした | Kotlin 自体の決まりの範囲で動く。コンパイラが読めるのは、自分より 1 つ新しいマイナーバージョンのバイナリまで（言語バージョン 2.4 でコンパイルしたライブラリを、2.2 のコンパイラは使えない）。2.2.0、2.3.21、2.4.21 の組み合わせを、どちらか一方に `-Xannotations-in-metadata` を付けた場合も含めて手動で確認 |
| ライブラリが aKord なしでコンパイルされている | `RULE_FROM_LIBRARY` |
| ライブラリの規則に判定関数がない、またはシグネチャが違う | その規則はインタプリタで判定する。このとき、そのライブラリの文法の `Match` を入れ子にするとエラーになる（`NESTED_CAPTURE_FROM_LIBRARY`） |
| アプリをコンパイルしたあとで、ライブラリだけを別のバージョンの aKord でビルドしたものに差し替えた | 判定関数が変わっていると、実行時に失敗することがある。アプリをコンパイルし直す |
| ライブラリを圧縮・難読化してから配る | 公開 API と Kotlin のメタデータを残し、`-keepattributes *Annotation*` を指定する（[README](README.ja.md#別モジュールの規則) を参照）。R8 8.13 と ProGuard 7.8 で手動で確認 |

runtime の公開 API は、生成コードが呼ぶ `@AkordInternalApi` の宣言も含めて、ABI のダンプ（`runtime/api/`）で固定している。
API が変わると、ダンプを意図して更新するまでビルドが失敗する。

## インクリメンタルビルド

出るエラーはクリーンビルドと同じ。例外は
[README](README.ja.md#インクリメンタルビルドとクリーンビルドで診断が違う) に挙げた場合だけ。

| コンパイル | 規則の性質が変わったとき、別のファイルやモジュールにある呼び出し側が検査し直されるか |
|---|---|
| JVM と Android、言語バージョン 2.4 以降 | される |
| JVM と Android、言語バージョン 2.4 より前 | される。Gradle プラグインが追加する `-Xannotations-in-metadata` による。`akord.annotationsInMetadata=false` を指定した場合と、言語バージョンを `freeCompilerArgs` だけで指定した場合（Gradle プラグインからは見えない）は、されない |
| JS、Wasm | される |
| Native | される（毎回すべてをコンパイルし直す） |
| Kotlin Multiplatform の共有ソースセット | される（共有ソースセットを変更すると、すべてをコンパイルし直す） |

フラグが必要なのは、規則が変わる側のコンパイル。ライブラリのモジュールの規則なら、ライブラリのコンパイルに付いている必要がある。

## 圧縮・難読化

アプリ全体を圧縮する場合は、aKord のためのルールは要らない。実行時に aKord のアノテーションを読む処理がないため。
JVM では R8 8.13 と ProGuard 7.8、Android では AGP 8.13.2 の R8 で手動で確認した。確認はどれも `*Annotation*` を残す設定で
行っていて、残さない設定は試していない。ライブラリの場合は「文法を含むライブラリ」を参照。

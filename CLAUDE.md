# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# aKord

PEG 流の再帰する文法を Kotlin の関数で書き、文法の間違いをコンパイル時に検出して、判定コードを生成する
Kotlin コンパイラプラグイン（K2 / FIR と IR）。対象は **Kotlin 2.4.20** だけ。

名前は `aKord`。表記は場所の慣習に合わせる: パッケージやプロジェクト名は `akord`（パッケージは `io.github.amplextro.akord`）、クラス名は `Akord〜`。

## ドキュメントの地図

| ファイル | 中身 |
|---|---|
| `README.md`（英語） | **仕様の正。** 使う人向け: DSL、`@Grammar` / `@Ruleset`、判定、キャプチャ、メモ化、別モジュール、診断の一覧 |
| `README.ja.md` | README の日本語版 |
| `docs/architecture.md` | 仕組み: モジュールとファイル、FIR と IR の流れ、生成するコード、ソースの置き場所、テストの種類と書き方 |
| `docs/design.md` | 設計判断と、却下した案（下で読み込んでいる） |
| `docs/compiler-notes.md` | Kotlin 2.4.20 のコンパイラプラグイン API の注意点と、これまでに踏んだところ |

- 仕様を変えたら `README.md` と `README.ja.md` の両方を必ず更新する。README は使う人向けにとどめ、仕組みは `docs/architecture.md` に書く
- README の例は `testData/box/readme.kt` と `testData/diagnostics/readme.kt` で固定している。README の例を変えたら合わせる
- docs はいまは日本語。あとでコードのコメントと一緒に英訳する予定

## コマンド

```sh
./gradlew build                                          # 全部ビルドしてテスト
./gradlew :akord-compiler-plugin:test                    # プラグインのテスト（診断、box、差分）
./gradlew :akord-compiler-plugin:test --tests "*JvmDiagnosticTestGenerated.testLeftRecursion"
./gradlew :akord-compiler-plugin:test --tests "*JvmBoxTestGenerated.testArithmetic"
./gradlew :akord-compiler-plugin:test --tests "*JvmDifferentialTestGenerated*"
./gradlew :akord-runtime:jvmTest                         # runtime のテスト（JVM）
./gradlew :akord-runtime:allTests                        # runtime のテスト（このマシンで動く全ターゲット）
./gradlew :akord-runtime:updateKotlinAbi                 # runtime の公開 API の記録（runtime/api/）を更新
./gradlew :akord-compiler-plugin:test -PupdateTestData   # 期待値を実際の出力で上書き
./gradlew :akord-compiler-plugin:test -PtestTimeout=10s  # 時間制限（既定 2 分）を上書き
```

- `-PupdateTestData` は、期待値を書き換えた回は失敗として報告される。もう一度普通に実行して通ることを確認する
- 書き換わった `<!...!>` マーカーと `.diag.txt`、box テストの `.fir.txt` / `.ir.txt` は必ず目で見て、意図どおりか確かめる
- テストデータの書き方とテストの仕組みは `docs/architecture.md` の「テスト」

## 作業のルール

- **コンパイラの API は記憶で書かない。** API は非安定でバージョンごとに形が変わる。コンパイラの API を使うコードを書く前に
  `docs/compiler-notes.md` を読み、使う API は `javap` などで実物を確かめる（やり方も同じファイルにある）。
  新しく踏んだところは `docs/compiler-notes.md` に書き足す
- **仕様や API に関わることは、実装する前にユーザーに確認する。** 決めたことは `docs/design.md` に書き足す
- `grammar/` は FIR にも IR にも依存させない（FIR の checker と IR の両方から同じ解析を使っている）
- runtime の公開 API（`@AkordInternalApi` も含む）が変わると `checkKotlinAbi`（`build` に含まれる）が落ちる。
  意図した変更なら `updateKotlinAbi` で `runtime/api/` を更新し、差分を目で確かめる
- 診断を足すとき: `AkordErrors.kt` に定義とメッセージ → `testData/diagnostics/` にケース → README（英語と日本語）の診断の表

## 規約

- コメント、docs、テストデータ内のコメントは日本語。識別子、診断メッセージ、README（既定）は英語
- コメントには「なぜそうしているか」を書く。リポジトリを読む人への説明も兼ねている

## 決定済みの設計判断

議論して決めたこと。理由があって却下した案なので、蒸し返さない。

@docs/design.md

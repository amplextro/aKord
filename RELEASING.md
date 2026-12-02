# Releasing aKord

Pushing a tag `v<version>` starts [the release workflow](.github/workflows/release.yml). It publishes:

| What | Where | How many |
|---|---|---|
| `akord-runtime` (every KMP target) | Maven Central | once, built on macOS so the Apple targets are included |
| `akord-compiler-plugin` | Maven Central | once per Kotlin version in `akord.kotlinVersions`, as `<Kotlin version>-<aKord version>` |
| `akord-gradle-plugin` (`io.github.amplextro.akord`) | Gradle Plugin Portal | once |

The publishing jobs use the `release` environment, so they wait for approval twice: first Maven Central, then the Plugin Portal.
Maven Central deployments are released automatically once approved, and a release there cannot be taken back.

Publishing needs the repository owner's accounts (Maven Central, a signing key, the Gradle Plugin Portal) and the `release`
environment with their secrets, which the owner has set up.

## Each release

1. On `master`, prepare the release in one commit:
   - `CHANGELOG.md`: rename `[Unreleased]` to `[<version>] - <date>` and add an empty `[Unreleased]` above it. The release notes are
     taken from this section
   - `gradle.properties`: set `akord.version`
   - `README.md` and `README.ja.md`: the version badge, the note that aKord is not published yet (first release only), and the
     version in the setup example
2. Push it and wait for CI to pass.
3. Tag and push the tag:

   ```sh
   git tag -a v<version> -m "aKord <version>"
   git push origin v<version>
   ```

   The workflow fails early if the tag does not match `akord.version` or `CHANGELOG.md` has no section for it.
4. Approve the Maven Central jobs. When they finish, the deployments appear as published on <https://central.sonatype.com>
   (Deployments). They can take a while to show up on Maven Central itself.
5. Approve the Plugin Portal job. Then the workflow creates the GitHub release.

If a Maven Central job fails, re-run only the failed jobs: each Kotlin version is a separate deployment, and versions already
released cannot be published again.

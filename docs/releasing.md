# Releasing aKord

Pushing a tag `v<version>` starts [the release workflow](../.github/workflows/release.yml). It publishes:

| What | Where | How many |
|---|---|---|
| `akord-runtime` (every KMP target) | Maven Central | once, built on macOS so the Apple targets are included |
| `akord-compiler-plugin` | Maven Central | once: one artifact for every Kotlin version in `akord.kotlinVersions` |
| `akord-gradle-plugin` (`io.github.amplextro.akord`) | Gradle Plugin Portal | once |

The publishing jobs use the `release` environment, so they wait for approval: first Maven Central, then the Plugin Portal.
Maven Central deployments are released automatically once approved, and a release there cannot be taken back.

Maven Central limits what an organization publishes in a calendar month (the current numbers and the usage are in the
[Usage Center](https://central.sonatype.com/publishing/usage)). A release is two deployments, the runtime and the compiler plugin,
and about 260 files, so there is room for a few releases a month, not for one a day.

Publishing needs the repository owner's accounts (Maven Central, a signing key, the Gradle Plugin Portal) and the `release`
environment with their secrets, which the owner has set up.

## Each release

1. On `master`, prepare the release in one commit:
   - `CHANGELOG.md`: rename `[Unreleased]` to `[<version>] - <date>` and add an empty `[Unreleased]` above it. The release notes are
     taken from this section
   - `gradle.properties`: set `akord.version`. A pre-release is `<version>-beta.<n>` (the GitHub release is then
     marked as a pre-release)
   - `README.md` and `README.ja.md`: the version badge, the version in the setup example, and the Status section. First
     release only: the note that aKord is not published yet stays for now (see below)
   - `COMPATIBILITY.md` and `COMPATIBILITY.ja.md`, when the release changes what is supported: first copy both files as they
     are to `docs/compatibility/<version of the newest row>.md` and `.ja.md` (fix the relative links in the copies) and link
     that row to them; then add a row to "aKord versions" and update the rest
   - `SECURITY.md`: "Supported versions" (first release only: it says that aKord has not been released yet)
2. Push it and wait for CI to pass.
3. Tag and push the tag:

   ```sh
   git tag -a v<version> -m "aKord <version>"
   git push origin v<version>
   ```

   The workflow fails early if the tag does not match `akord.version` or `CHANGELOG.md` has no section for it.
4. Approve the Maven Central jobs (the runtime and the compiler plugin). Each job ends when its deployment is published, and the
   deployments are listed on <https://central.sonatype.com> (Deployments).
5. When every Maven Central job has succeeded, approve the Plugin Portal job. The workflow creates the GitHub release once the
   plugin is visible on the Plugin Portal.

The first version of a new plugin is reviewed by the Plugin Portal before it becomes visible, which can take days. The GitHub
release job waits 15 minutes and then fails: re-run that job once the plugin is visible on <https://plugins.gradle.org>.
Until then nobody can apply the plugin, so in the first release the note in `README.md` and `README.ja.md` that aKord is not
published yet is removed in a commit of its own, after the plugin has become visible.

If a Maven Central job fails, re-run only the failed job: the runtime and the compiler plugin are separate deployments, and what
is already released cannot be published again.

A Maven Central job waits up to an hour for its deployment to be published. If it times out, the deployment itself goes on: check it
on <https://central.sonatype.com> (Deployments). Once it is published, re-running the job would fail (the version is taken), so
publish what is left by hand from the tag, with the commands and the environment variables of the workflow: what is missing on
Maven Central with the `publishAndReleaseToMavenCentral` task of its job (the runtime on macOS), the Gradle plugin with
`./gradlew :akord-gradle-plugin:publishPlugins`, and the GitHub release with `gh release create`.

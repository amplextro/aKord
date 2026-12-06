import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.buildconfig)
    alias(libs.plugins.gradle.java.test.fixtures)
    alias(libs.plugins.gradle.idea)
    alias(libs.plugins.maven.publish)
}

val testDataDir = layout.projectDirectory.dir("testData")
val testGenDirectory = layout.buildDirectory.dir("test-gen")

// The compiler plugin is one jar for every supported Kotlin version (akord.kotlinVersions in gradle.properties). The compiler API
// differs between them, so the plugin is compiled once per API generation (a directory in compat/), each in a source set of its
// own, and the jar holds all of them; a small loader (loader/, the main source set) picks one by the compiler it runs in.
//
// The tests run on one Kotlin version at a time: -Pakord.kotlinVersion=2.2.0 selects it; the default is the primary version (the
// Kotlin this build uses). They use the classes of that version's generation.
// This build's own Kotlin compiles everything: the plugin jar is loaded by the target compiler, which does not read its metadata
val primaryKotlin: String = libs.versions.kotlin.get()
val supportedKotlin: List<String> = providers.gradleProperty("akord.kotlinVersions").get().split(",").map { it.trim() }
val targetKotlin: String = providers.gradleProperty("akord.kotlinVersion").getOrElse(primaryKotlin)
check(targetKotlin in supportedKotlin) { "Kotlin $targetKotlin is not in akord.kotlinVersions: $supportedKotlin" }
check(supportedKotlin.last() == primaryKotlin) { "The last of akord.kotlinVersions must be the primary version $primaryKotlin" }

// The compiler API changes between Kotlin releases (in x.y.0 and x.y.20, not in bugfix releases). compat/k2_3_20 holds the code
// for 2.3.20 up to (not including) the next directory's version, and so on: a generation. compat-test-fixtures/ does the same for
// the tests
fun versionParts(version: String): List<Int> = version.split(".").map { it.toInt() }
val versionOrder = compareBy<List<Int>>({ it[0] }, { it[1] }, { it[2] })
// Other code relies on the order too (the oldest version is the first; the Gradle plugin falls back to the nearest older one)
check(supportedKotlin.zipWithNext().all { (a, b) -> versionOrder.compare(versionParts(a), versionParts(b)) < 0 }) {
    "akord.kotlinVersions must be in ascending order: $supportedKotlin"
}
val compatVersions: Map<String, List<Int>> = file("compat").listFiles()!!
    .filter { it.isDirectory && it.name.matches(Regex("""k\d+_\d+_\d+""")) }
    .associate { it.name to versionParts(it.name.removePrefix("k").replace('_', '.')) }
// The generations in ascending order, each with the Kotlin version it is compiled against: the first one it serves. The tests of
// the later versions of a generation then check that the same classes work there too
val generations: Map<String, String> = compatVersions.entries.sortedWith(compareBy(versionOrder) { it.value })
    .associate { it.key to it.value.joinToString(".") }
check(generations.values.all { it in supportedKotlin }) { "Every compat directory must be named after a version in akord.kotlinVersions" }
val oldestKotlin: String = supportedKotlin.first()
val compat: String = compatVersions.filterValues { versionOrder.compare(it, versionParts(targetKotlin)) <= 0 }
    .entries.maxWithOrNull(compareBy(versionOrder) { it.value })?.key
    ?: error("No compat directory for Kotlin $targetKotlin in compiler-plugin/compat")

// Expected FIR / IR dumps and the full diagnostic text (*.diag.txt) are pinned for the primary version only: their format changes
// between Kotlin versions. Other versions run on a copy of testData without those files, so they check behavior (box and
// differential tests) and the diagnostic markers. A copy, because the test infrastructure deletes expected files it was not
// asked to compare
val isPrimaryKotlin = targetKotlin == primaryKotlin
val testDataCopy = tasks.register<Sync>("copyTestDataWithoutDumps") {
    from(testDataDir) {
        exclude("**/*.fir.txt", "**/*.ir.txt", "**/*.diag.txt")
    }
    into(layout.buildDirectory.dir("testData-$targetKotlin"))
}
val testDataForRun: Provider<Directory> =
    if (isPrimaryKotlin) provider { testDataDir } else testDataCopy.flatMap { layout.buildDirectory.dir("testData-$targetKotlin") }

// Lists the generations for the loader (see Generations.kt)
val generationsIndex = tasks.register("generationsIndex") {
    val lines = generations.map { (name, firstVersion) -> "$name=$firstVersion" }
    val directory = layout.buildDirectory.dir("generated/generations")
    inputs.property("generations", lines)
    outputs.dir(directory)
    doLast {
        directory.get().file("META-INF/akord/generations").asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = "\n"))
        }
    }
}

// An IDE cannot have one directory (src/) in several source sets, so when it imports the build, only the generation of the
// version being worked on exists
val builtGenerations: Map<String, String> =
    if (System.getProperty("idea.sync.active") == "true") generations.filterKeys { it == compat } else generations

sourceSets {
    main {
        java.setSrcDirs(listOf("loader"))
        resources.setSrcDirs(listOf("resources"))
        resources.srcDir(generationsIndex)
    }
    for (generation in builtGenerations.keys) {
        create(generation) {
            java.setSrcDirs(listOf("src", "compat/$generation"))
            resources.setSrcDirs(emptyList<String>())
        }
    }
    testFixtures {
        java.setSrcDirs(listOf("test-fixtures", "compat-test-fixtures/$compat"))
    }
    test {
        java.setSrcDirs(listOf("test", testGenDirectory))
        resources.setSrcDirs(listOf(testDataDir))
    }
}

idea {
    // Until IDEA-339729 is fixed, the IDE has to be told about the generated test sources
    module.generatedSourceDirs.add(testGenDirectory.get().asFile)
}

val testArtifacts: Configuration = configurations.create("testArtifact")

val annotationsRuntimeClasspath = configurations.dependencyScope("annotationsRuntimeClasspath") {
    isTransitive = false
}
val annotationsJvmRuntimeClasspath = configurations.resolvable("annotationsJvmRuntimeClasspath") {
    extendsFrom(annotationsRuntimeClasspath)
}

dependencies {
    // The loader uses only what every supported compiler has
    compileOnly("org.jetbrains.kotlin:kotlin-compiler:$oldestKotlin")
    for ((generation, firstVersion) in builtGenerations) {
        "${generation}CompileOnly"("org.jetbrains.kotlin:kotlin-compiler:$firstVersion")
        "${generation}CompileOnly"("org.jetbrains.kotlin:kotlin-stdlib:$firstVersion")
    }

    // The tests register the plugin of the target version's generation directly, without the loader
    testFixturesApi(sourceSets[compat].output)
    testImplementation(sourceSets[compat].output)

    testFixturesApi("org.jetbrains.kotlin:kotlin-test-junit5:$targetKotlin")
    testFixturesApi("org.jetbrains.kotlin:kotlin-compiler-internal-test-framework:$targetKotlin")
    testFixturesApi("org.jetbrains.kotlin:kotlin-compiler:$targetKotlin")
    testFixturesRuntimeOnly(libs.junit)

    annotationsRuntimeClasspath("${rootProject.group}:akord-runtime:${rootProject.version}")

    // Dependencies needed to run the Kotlin compiler's test infrastructure
    // The compiler under test reads these, so they match its version (a compiler reads metadata at most one version newer than itself)
    for (name in listOf("kotlin-stdlib", "kotlin-stdlib-jdk8", "kotlin-reflect", "kotlin-test", "kotlin-script-runtime", "kotlin-annotations-jvm")) {
        testArtifacts("org.jetbrains.kotlin:$name:$targetKotlin")
    }
}

buildConfig {
    useKotlinOutput {
        internalVisibility = true
    }

    packageName("io.github.amplextro.akord.compiler")
    buildConfigField("String", "KOTLIN_PLUGIN_ID", "\"${rootProject.group}\"")
}

// The generations cannot see the loader's BuildConfig, so they have the id written out (see PluginId.kt)
check(file("src/io/github/amplextro/akord/compiler/PluginId.kt").readText().contains("KOTLIN_PLUGIN_ID = \"${rootProject.group}\"")) {
    "KOTLIN_PLUGIN_ID in PluginId.kt must be ${rootProject.group}"
}

tasks.test {
    dependsOn(testArtifacts)
    dependsOn(annotationsJvmRuntimeClasspath)

    useJUnitPlatform()
    workingDir = rootDir

    systemProperty("annotationsRuntime.jvm.classpath", annotationsJvmRuntimeClasspath.get().asPath)

    // Properties needed to run the Kotlin compiler's test infrastructure
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-stdlib", "kotlin-stdlib")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-stdlib-jdk8", "kotlin-stdlib-jdk8")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-reflect", "kotlin-reflect")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-test", "kotlin-test")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-script-runtime", "kotlin-script-runtime")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-annotations-jvm", "kotlin-annotations-jvm")

    // ./gradlew :akord-compiler-plugin:test -PupdateTestData overwrites the expected values (<!DIAGNOSTIC!> markers and .diag.txt)
    // with the actual output
    if (providers.gradleProperty("updateTestData").isPresent) {
        systemProperty("kotlin.test.update.test.data", "true")
    }

    // See testDataForRun
    systemProperty("akord.test.primary", isPrimaryKotlin)

    // PluginJarTest loads the plugin from the jar, as the compiler does
    dependsOn(tasks.jar)
    systemProperty("akord.test.pluginJar", tasks.jar.get().archiveFile.get().asFile.absolutePath)
    systemProperty("akord.test.buildDirectory", layout.buildDirectory.get().asFile.absolutePath)
    systemProperty("akord.test.generation", compat)

    systemProperty("idea.ignore.disabled.plugins", "true")
    systemProperty("idea.home.path", rootDir)

    // Keeps tests from never finishing because of bugs in generated code (memos not working, loops that never stop, and so on).
    // To also stop CPU loops that never check for interruption, run the tests on a separate thread and fail them on timeout.
    // Can be overridden, as in -PtestTimeout=10s
    systemProperty("junit.jupiter.execution.timeout.default", providers.gradleProperty("testTimeout").getOrElse("2m"))
    systemProperty("junit.jupiter.execution.timeout.thread.mode.default", "SEPARATE_THREAD")
}

// Java 8, like the Kotlin compiler itself: the plugin runs in the Kotlin daemon, on whatever JDK the user's build uses
java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

kotlin {
    // The plugin runs inside the compiler, with that compiler's stdlib, so the published dependency is the oldest one
    coreLibrariesVersion = oldestKotlin
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_1_8)
        optIn.add("org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
        optIn.add("org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI")
    }

    // Each compilation may use only the stdlib API of the oldest compiler it runs in
    fun apiVersionOf(kotlinVersion: String) = KotlinVersion.fromVersion(kotlinVersion.substringBeforeLast('.'))
    val compilations = target.compilations
    val apiVersions = mapOf("main" to oldestKotlin, "testFixtures" to targetKotlin, "test" to targetKotlin) + builtGenerations
    for ((name, kotlinVersion) in apiVersions) {
        compilations.getByName(name).compileTaskProvider.configure { compilerOptions.apiVersion.set(apiVersionOf(kotlinVersion)) }
    }
    // Tests and their infrastructure use internal declarations of the plugin
    compilations.getByName("testFixtures").associateWith(compilations.getByName(compat))
    compilations.getByName("test").associateWith(compilations.getByName(compat))
}

// The plugin of every generation goes into the jar, off the class path (see AkordPluginLoader)
tasks.jar {
    includeEmptyDirs = false
    for (generation in builtGenerations.keys) {
        from(sourceSets.named(generation).map { it.output }) {
            into("META-INF/akord/$generation")
            exclude("META-INF/**")
        }
    }
}

val generateTests = tasks.register<JavaExec>("generateTests") {
    if (!isPrimaryKotlin) dependsOn(testDataCopy)
    inputs.dir(testDataForRun)
        .withPropertyName("testData")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(testGenDirectory)
        .withPropertyName("generatedTests")

    classpath = sourceSets.testFixtures.get().runtimeClasspath
    mainClass.set("io.github.amplextro.akord.compiler.GenerateTestsKt")
    workingDir = rootDir
    args(
        listOf(
            testGenDirectory.get().asFile.absolutePath,
            testDataForRun.get().asFile.absolutePath,
        )
    )
}

tasks.compileTestKotlin {
    dependsOn(generateTests)
}

fun Test.setLibraryProperty(propName: String, jarName: String) {
    val path = testArtifacts.files
        .find { """$jarName-\d.*""".toRegex().matches(it.name) }
        ?.absolutePath
        ?: return
    systemProperty(propName, path)
}

// The sources of the plugin itself are in the generations' source sets, which the sources jar does not know about
// (the publishing plugin registers the task later, so it is configured when it appears)
tasks.withType<Jar>().matching { it.name == "sourcesJar" }.configureEach {
    from("src")
    for (generation in generations.keys) {
        from("compat/$generation") { into("compat/$generation") }
    }
}

// Published to Maven Central by the release workflow (.github/workflows/release.yml)
mavenPublishing {
    configure(KotlinJvm(javadocJar = JavadocJar.Empty(), sourcesJar = true))
    publishToMavenCentral()
    // Maven Central requires signatures. The key comes only in the release workflow, so local publishing (build/test-repo) is unsigned
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    pom {
        name.set("aKord compiler plugin")
        description.set("The aKord Kotlin compiler plugin, for Kotlin ${supportedKotlin.first()} to ${supportedKotlin.last()}. Applied by the Gradle plugin io.github.amplextro.akord.")
        akordPom()
    }
}

publishing {
    repositories {
        // A local repository for sample/, which uses the published artifacts the way users do
        maven(rootProject.layout.buildDirectory.dir("test-repo")) {
            name = "test"
        }
    }
}

// The test fixtures are not part of the published plugin
(components["java"] as AdhocComponentWithVariants).apply {
    withVariantsFromConfiguration(configurations["testFixturesApiElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesRuntimeElements"]) { skip() }
    configurations.findByName("testFixturesSourcesElements")?.let { withVariantsFromConfiguration(it) { skip() } }
}

/** The POM fields shared by all published artifacts. runtime/build.gradle.kts has the same (it is a separate build). */
fun MavenPom.akordPom() {
    url.set("https://github.com/amplextro/aKord")
    inceptionYear.set("2026")
    licenses {
        license {
            name.set("The Apache License, Version 2.0")
            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            distribution.set("repo")
        }
    }
    developers {
        developer {
            id.set("amplextro")
            name.set("amplextro")
            url.set("https://github.com/amplextro")
        }
    }
    scm {
        url.set("https://github.com/amplextro/aKord")
        connection.set("scm:git:https://github.com/amplextro/aKord.git")
        developerConnection.set("scm:git:ssh://git@github.com/amplextro/aKord.git")
    }
}

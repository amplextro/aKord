pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
    
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "akord"

// 公開するときの名前（artifactId）はプロジェクトの名前から決まるので、akord- を付ける。
// jar のファイル名だけで何のものか分かるように。ディレクトリの名前は短いままにする
for (name in listOf("compiler-plugin", "gradle-plugin", "runtime")) {
    include("akord-$name")
    project(":akord-$name").projectDir = file(name)
}

package sample.app

import sample.grammars.SemVer

fun main() {
    for (s in listOf("1.2.3", "1.2.3-rc.1+build.5", "01.2.3")) {
        val m = SemVer.matchEntire(s)
        println("$s -> ${m?.let { "major=${it.major} pre=${it.preRelease} build=${it.build}" } ?: "no match"}")
    }

    for (s in listOf("https://user@example.com:8443/a/b?q=1#top", "http://example.com/")) {
        val m = HttpsUrl.matchEntire(s)
        println("$s -> ${m?.uri?.let { "host=${it.host} port=${it.port} path=${it.path} query=${it.query}" } ?: "no match"}")
    }

    val dep = Dependency.matchEntire("io.github.amplextro:akord-runtime:0.9.0-beta.1")
    println("dependency -> group=${dep?.group} name=${dep?.name} minor=${dep?.version?.minor} pre=${dep?.version?.preRelease}")

    val deep = "(".repeat(30) + "a" + ")".repeat(30)
    println("deep expr -> ${Expr.matches(deep)} names=${Expr.matchEntire("x=(a+b)+1")?.name}")
}

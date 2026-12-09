plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.detekt)
}

/**
 * `./gradlew detekt` reads the Kotlin sources of every module. The config in
 * `config/detekt/detekt.yml` is deliberately small: only rule sets the code passes today are on,
 * so this gate catches regressions without failing on old debt (see CLAUDE.md §3).
 */
val detektSources = fileTree(projectDir) {
    include("app/src/**/*.kt", "core/*/src/**/*.kt", "feature/*/src/**/*.kt")
}

detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(files("config/detekt/detekt.yml"))
    source.setFrom(files(detektSources.files))
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    setSource(files(detektSources.files))
    jvmTarget = "21"
}

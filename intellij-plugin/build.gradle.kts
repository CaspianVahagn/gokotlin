import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "io.github.caspianvahagn"
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
    intellijPlatform { defaultRepositories() }
}

val platformPath = providers.gradleProperty("platformPath").orNull.orEmpty()
val localIde = if (platformPath == "none") null else platformPath.takeIf { it.isNotBlank() }
    ?: file(System.getProperty("user.home") + "/.local/share/JetBrains/Toolbox/apps/intellij-idea").takeIf { it.resolve("product-info.json").isFile }?.path

dependencies {
    intellijPlatform {
        if (localIde != null) local(localIde) else intellijIdeaUltimate(providers.gradleProperty("platformVersion").get())
        bundledPlugin("org.jetbrains.kotlin")
        testBundledPlugin("com.intellij.gradle") // a real Gradle sync around a directory without Gradle (P-683)
        testFramework(TestFrameworkType.Platform)
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
}

kotlin { jvmToolchain(25) }

intellijPlatform {
    pluginConfiguration {
        name = "gokotlin"
        version = providers.gradleProperty("pluginVersion")
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = providers.gradleProperty("pluginUntilBuild")
        }
    }
    buildSearchableOptions = false
}

tasks.test {
    // the scripted Delve test needs the repository root (tests/e2e) and the installed gokt (./gradlew :cli:installDist)
    systemProperty("gokt.repoRoot", rootDir.parentFile.absolutePath)
    gradle.gradleHomeDir?.let { systemProperty("gokt.gradleHome", it.absolutePath) }
}

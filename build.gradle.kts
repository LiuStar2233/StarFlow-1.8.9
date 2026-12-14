
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.file.DuplicatesStrategy
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.JavaExec

plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
}

group = "io.starflow.client"
version = "v1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val buildDate = providers.gradleProperty("buildDate").orElse(
    providers.provider {
        LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
    }
)

val lwjglNatives = providers.gradleProperty("lwjglNatives").orElse(
    when {
        System.getProperty("os.name").lowercase().contains("win") ->
            "natives-windows"

        System.getProperty("os.name").lowercase().contains("mac") &&
                System.getProperty("os.arch") == "aarch64" ->
            "natives-macos-arm64"

        System.getProperty("os.name").lowercase().contains("mac") ->
            "natives-macos"

        else ->
            "natives-linux"
    }
)

val lwjglVersion = "3.4.3"
val mixinVersion = "0.8.7"

repositories {
    mavenCentral()
    maven { url = uri("${projectDir}/libs/mavens") }
    maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
    maven { url = uri("https://jitpack.io") }
    maven { url = uri("https://repo.spongepowered.org/repository/maven-public/") }
    maven { url = uri("https://oss.sonatype.org/service/local/repositories/releases/content/") }
    maven { url = uri("https://maven.aliyun.com/repository/public/") }
    maven { url = uri("https://libraries.minecraft.net/") }
    maven { url = uri("https://repo.marcloud.net/") }
}

dependencies {
    // 本地依赖
    implementation(fileTree("libs") {
        include("*.jar")
    })

    // LWJGL 3
    val lwjglModules = listOf(
        "lwjgl",
        "lwjgl-glfw",
        "lwjgl-openal",
        "lwjgl-opengl",
        "lwjgl-nfd",
        "lwjgl-stb"
    )

    lwjglModules.forEach { module ->
        implementation("org.lwjgl:$module:$lwjglVersion")
        runtimeOnly("org.lwjgl:$module:$lwjglVersion:${lwjglNatives.get()}")
    }

    // Mixin remains available for future client modules; this client does not load its config yet.
    implementation("org.spongepowered:mixin:$mixinVersion") { isTransitive = false }

    // 系统信息与底层访问
    implementation("com.github.oshi:oshi-core:7.7.3")
    implementation("net.java.dev.jna:jna:5.18.1")
    implementation("net.java.dev.jna:jna-platform:5.18.1")
    runtimeOnly("org.slf4j:slf4j-nop:2.0.20")

    // 工具库
    implementation("com.google.guava:guava:33.8.0-jre")
    implementation("org.apache.commons:commons-lang3:3.22.0")
    implementation("commons-io:commons-io:2.22.0")
    implementation("org.joml:joml:1.10.9")

    // 网络处理
    // Minecraft 1.8.9's PacketBuffer implements the Netty 4.0 ByteBuf API.
    implementation("io.netty:netty-all:4.0.23.Final")

    // JSON
    implementation("com.google.code.gson:gson:2.15.0")

    // 日志
    implementation(platform("org.apache.logging.log4j:log4j-bom:2.26.1"))
    implementation("org.apache.logging.log4j:log4j-api")
    implementation("org.apache.logging.log4j:log4j-core")

    // HTTP 客户端（authlib 运行时需要）
    implementation("org.apache.httpcomponents:httpclient:4.5.14")
    implementation("org.apache.httpcomponents:httpcore:4.4.16")

    // Minecraft 原版依赖
    implementation("com.mojang:icu4j-core-mojang:51.2")
    implementation("net.sf.jopt-simple:jopt-simple:5.0.4")
    implementation("com.mojang:authlib:1.5.21")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
    options.encoding = "UTF-8"
}

// Shadow 打包
tasks.named<ShadowJar>("shadowJar") {
    archiveFileName.set(
        "StarFlow-${project.version}-${buildDate.get()}.jar"
    )

    configurations.set(setOf(project.configurations.runtimeClasspath.get()))

    exclude(
        "META-INF/*.SF",
        "META-INF/*.DSA",
        "META-INF/*.RSA",
        "**/module-info.class"
    )

    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()
    isZip64 = true

    manifest {
        attributes(
            "Main-Class" to "Start",
            "Implementation-Version" to project.version.toString(),
            "Multi-Release" to "true"
        )
    }
}

// 游戏运行
tasks.register<JavaExec>("RunClient") {
    group = "application"
    description = "Run StarFlow client"

    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("Start")

    workingDir = layout.projectDirectory.dir("run").asFile

    args(
        "--username",
        "Developer"
    )

    javaLauncher.set(
        javaToolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(25)
        }
    )

    jvmArgs(
        "--enable-native-access=ALL-UNNAMED",
        "--sun-misc-unsafe-memory-access=deny",
        "-XX:+UseZGC"
    )

    doFirst {
        workingDir.mkdirs()
    }
}

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "1.9.21"
    id("org.jetbrains.intellij") version "1.16.1"
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.21"
}

group = "com.achaclaude"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")
    implementation("org.commonmark:commonmark:0.21.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.21.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test")
}

intellij {
    version.set("2023.3")
    type.set("IC") // IntelliJ Community

    plugins.set(listOf(
        "Git4Idea",           // Git integration
        "terminal"            // Terminal support
    ))
}

tasks {
    withType<JavaCompile> {
        sourceCompatibility = "17"
        targetCompatibility = "17"
    }

    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        kotlinOptions.jvmTarget = "17"
    }

    patchPluginXml {
        sinceBuild.set("233")
        untilBuild.set("253.*")

        pluginDescription.set("""
            <h2>AchaClaude - AI Coding Assistant</h2>
            <p>AI-powered coding assistant with native IDE integration powered by Claude.</p>
            <ul>
                <li>Natural language coding assistance</li>
                <li>Intelligent code suggestions with inline diffs</li>
                <li>Plan review and execution</li>
                <li>File and symbol @-mentions</li>
                <li>Extended thinking mode</li>
                <li>Conversation history</li>
            </ul>
        """.trimIndent())

        changeNotes.set("""
            <h3>1.0.0</h3>
            <ul>
                <li>Initial release</li>
            </ul>
        """.trimIndent())
    }

    signPlugin {
        certificateChain.set(System.getenv("CERTIFICATE_CHAIN"))
        privateKey.set(System.getenv("PRIVATE_KEY"))
        password.set(System.getenv("PRIVATE_KEY_PASSWORD"))
    }

    publishPlugin {
        token.set(System.getenv("PUBLISH_TOKEN"))
    }
}

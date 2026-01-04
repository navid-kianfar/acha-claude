plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "1.9.21"
    id("org.jetbrains.intellij") version "1.16.1"
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.21"
}

group = "com.achaclaude"
version = "1.7.0"

repositories {
    mavenCentral()
}

dependencies {
    // Coroutines - provided by IntelliJ, don't bundle to avoid classloader conflicts
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")

    // Serialization - also provided by IntelliJ
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")

    // OkHttp - need to bundle these
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")

    // Markdown - need to bundle these
    implementation("org.commonmark:commonmark:0.21.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.21.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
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

    buildSearchableOptions {
        enabled = false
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
            <h3>1.7.0</h3>
            <ul>
                <li>Implemented "Agentic" Timeline: Structured view for terminal commands and file edits</li>
                <li>Added rich text File Chips: @mentions show as stylish, atomic badges with full-path persistence</li>
                <li>Streamlined Message Bubbles: Removed headers (name/time) for a cleaner, unified look</li>
                <li>Optimized Typography: Improved font size and reduced padding for better message density</li>
                <li>Updated Branding: New official Claude logo with premium purple theme</li>
            </ul>
            <h3>1.6.9</h3>
            <ul>
                <li>Implemented multi-tab chat support: Open conversations from history in new tabs</li>
                <li>Fixed duplicate error messages ("invalid api key") by resolving listener leaks</li>
                <li>Aligned all message headers (User and Claude) to the left side</li>
                <li>Restored conversation deletion in the history dropdown</li>
            </ul>
            <h3>1.6.8</h3>
            <ul>
                <li>Implemented "intelligent" neutral color palette inspired by Google Antigravity</li>
                <li>Fixed horizontal scrolling issues by enforcing strict width constraints</li>
                <li>Disabled horizontal scrollbars in the message list for a cleaner look</li>
            </ul>
            <h3>1.6.7</h3>
            <ul>
                <li>Switched to stacked left-aligned message layout</li>
                <li>Updated user messages with premium Antigravity colors</li>
                <li>Fixed `@` mention selection crash and improved picker padding</li>
            </ul>
            <h3>1.6.6</h3>
            <ul>
                <li>Fixed selection issues in "@" mention plate and added item padding</li>
                <li>Improved error reporting for rate limits and context window exhaustion</li>
            </ul>
            <h3>1.6.5</h3>
            <ul>
                <li>Integrated model picker directly into the chat input area</li>
                <li>Optimized message bubble width for better readability on large screens</li>
                <li>Overhauled user message styling with modern rounded aesthetics and refined colors</li>
            </ul>
            <h3>1.6.4</h3>
            <ul>
                <li>Added dedicated searchable "@" mention plate with filter input</li>
                <li>Improved file/folder selection experience with smooth drill-down</li>
            </ul>
            <h3>1.6.3</h3>
            <ul>
                <li>Added beautiful circular context usage indicator in input area</li>
                <li>Added Intelligent @-mention search with folder drill-down and filtering</li>
                <li>Added "Auto-accept edits" toggle in Chat UI</li>
                <li>Improved visual feedback for "Thinking" and Context toggles</li>
                <li>Unified icon sizes and styles in message bubbles with improved hover effects</li>
            </ul>
            <h3>1.6.2</h3>
            <ul>
                <li>Fixed @ search to support path segments and ensure project-wide results</li>
                <li>Fixed CLI "unknown option --cwd" error when sending messages</li>
            </ul>
            <h3>1.6.1</h3>
            <ul>
                <li>Integrated global "Task Progress" view for AI steps</li>
                <li>Refined Antigravity UI aesthetics with sleek input area and hairline borders</li>
                <li>Minimal, right-aligned user message bubbles</li>
                <li>Live filtering for @ and / popups with improved project-wide search</li>
                <li>Stabilized build process and improved performance</li>
            </ul>
            <h3>1.6.0</h3>
            <ul>
                <li>Fixed CLI permission scope - restricts to project directory only</li>
                <li>User messages now same style as AI with different colors (blue for user)</li>
                <li>Added Claude purple indicator in loading state</li>
                <li>Loading indicator now shows activity phrases (Analyzing request, Reading context, etc.)</li>
                <li>Fixed settings refresh button - now properly updates status</li>
                <li>Fixed @-mention popup not showing - moved to keyTyped handler</li>
                <li>Added slash commands: /explain, /fix, /refactor, /test, /doc, /optimize, /review, /clear</li>
                <li>Improved chat filter search with proper padding</li>
                <li>Consistent icon sizes in message actions (22x22)</li>
            </ul>
            <h3>1.5.2</h3>
            <ul>
                <li>Cleaner message bubbles - user right-aligned (blue), assistant left-aligned (gray)</li>
                <li>Removed avatars for minimal design</li>
                <li>Improved typing indicator with animated spinner</li>
                <li>Added inline diff panel component with accept/reject buttons</li>
                <li>Added diff syntax highlighting CSS styles</li>
            </ul>
            <h3>1.5.1</h3>
            <ul>
                <li>Fixed @-mention file picker to show all project files (not just open ones)</li>
                <li>@-mentions now use relative paths instead of just file names</li>
                <li>Fixed duplicate @ when selecting from file picker</li>
                <li>Filtered out build/ and .gradle/ directories from file search</li>
            </ul>
            <h3>1.5.0</h3>
            <ul>
                <li>Redesigned UI - removed sidebar, full-width chat</li>
                <li>Chat history moved to header dropdown with search/filtering</li>
                <li>Modern timeline-style message bubbles with avatars</li>
                <li>Improved visual hierarchy and spacing</li>
                <li>Better timestamp formatting (relative times)</li>
                <li>Rounded corners and cleaner borders</li>
            </ul>
            <h3>1.4.0</h3>
            <ul>
                <li>Added message action buttons (thumbs up/down, retry, copy)</li>
                <li>Added per-code-block copy buttons for easy code extraction</li>
                <li>Fixed Shift+Enter for new lines in chat input</li>
                <li>Improved message bubble design with action bar</li>
                <li>Added feedback notifications</li>
            </ul>
            <h3>1.3.9</h3>
            <ul>
                <li>Added streaming response indicator - shows response as it arrives</li>
                <li>Fixed copy button - now copies full message content with visual feedback</li>
                <li>Fixed @ file picker - now properly loads files in background</li>
            </ul>
            <h3>1.3.8</h3>
            <ul>
                <li>Added --permission-mode bypassPermissions to skip CLI permission prompts</li>
            </ul>
            <h3>1.3.7</h3>
            <ul>
                <li>Fixed CLI hanging - close stdin immediately after starting process</li>
            </ul>
            <h3>1.3.6</h3>
            <ul>
                <li>Fixed CLI execution - added timeout, better logging, thread-safe stderr reading</li>
                <li>CLI responses now properly stream to the UI</li>
            </ul>
            <h3>1.3.5</h3>
            <ul>
                <li>Fixed coroutines classloader conflict - no longer bundles kotlinx-coroutines</li>
                <li>Uses IntelliJ's built-in coroutines to avoid ServiceConfigurationError</li>
            </ul>
            <h3>1.3.4</h3>
            <ul>
                <li>Fixed CLI detection hanging - added timeouts to all process calls</li>
                <li>Fixed stop button not resetting after errors</li>
                <li>Improved error handling throughout</li>
            </ul>
            <h3>1.3.3</h3>
            <ul>
                <li>Fixed CSS parsing crash in message renderer</li>
                <li>Use Swing-compatible CSS for HTML content</li>
                <li>Added fallback to plain text if HTML rendering fails</li>
            </ul>
            <h3>1.3.2</h3>
            <ul>
                <li>Fixed crash on project open - startup check now delayed and timeout-protected</li>
                <li>Fixed completion contributor triggering during normal typing</li>
                <li>Completion only activates on explicit invocation (Ctrl+Space)</li>
                <li>Added comprehensive error handling throughout</li>
            </ul>
            <h3>1.3.1</h3>
            <ul>
                <li>Fixed crash on project open (CLI check now async)</li>
                <li>Fixed settings page freezing during CLI detection</li>
                <li>Improved startup performance</li>
            </ul>
            <h3>1.3.0</h3>
            <ul>
                <li>Modern chat input: Enter to send, Shift+Enter for new lines</li>
                <li>Improved CLI detection (checks common installation paths)</li>
                <li>CLI mode is now the default</li>
                <li>Added CLI login status check in settings</li>
                <li>Added API key validation</li>
                <li>Token/context usage display in header</li>
                <li>Better mode indicator with status icons</li>
                <li>Refresh button for CLI detection</li>
            </ul>
            <h3>1.2.0</h3>
            <ul>
                <li>Fixed @-mention files dropdown</li>
                <li>Moved controls (Think/Context/Auto) to chat input area</li>
                <li>Fixed empty chat creation on open</li>
                <li>Added delete button for chat history</li>
                <li>Added CLI mode toggle in settings</li>
                <li>Using custom icon</li>
                <li>Removed redundant UI elements</li>
            </ul>
            <h3>1.1.0</h3>
            <ul>
                <li>VS Code-style chat input design</li>
                <li>Conversation history sidebar with resume capability</li>
                <li>Dual-mode support: API key and CLI</li>
                <li>Claude-powered code completion</li>
                <li>Improved model picker UI</li>
            </ul>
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

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "1.9.21"
    id("org.jetbrains.intellij") version "1.16.1"
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.21"
}

group = "com.achaclaude"
version = "1.12.0"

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
            <b>Version 1.12.0</b><br>
            <ul>
                <li>New: Two-column side-by-side diff viewer with syntax highlighting</li>
                <li>New: Click compact diff preview to open full-screen dialog with line-by-line alignment</li>
                <li>New: Synchronized scrolling between left/right diff panels</li>
                <li>New: Line number gutters on both sides of diff dialog</li>
                <li>New: Copy Left/Copy Right buttons in diff dialog</li>
            </ul>
            <b>Version 1.11.0</b><br>
            <ul>
                <li>New: File picker shows filename first, then parent path (Google style)</li>
                <li>New: File chips have remove (x) button and fit content width</li>
                <li>New: Inline copy button on code blocks with syntax highlighting</li>
                <li>Fixed: Duplicate AI response messages during streaming</li>
                <li>Changed: Default model is now Opus</li>
                <li>Removed: Non-functional Steps panel</li>
            </ul>
            <b>Version 1.10.0</b><br>
            <ul>
                <li>New: VS Code-style diff view with separate "Before" and "After" panels</li>
                <li>New: Full-line terminal coloring for errors (red), success (green), warnings (yellow)</li>
                <li>New: Command prompt highlighting with distinct prompt and command colors</li>
                <li>New: Inline terminal highlighting for paths, URLs, strings, and numbers</li>
                <li>Improved: Diff panels show syntax highlighting for detected language</li>
                <li>Improved: Diff panels have colored left border (red for before, green for after)</li>
            </ul>
            <b>Version 1.9.9</b><br>
            <ul>
                <li>New: Syntax highlighting for 15+ languages (Kotlin, Java, Python, JS/TS, Rust, Go, etc.)</li>
                <li>New: GitHub-style task lists with checkboxes (- [ ] and - [x])</li>
                <li>New: Diff code blocks with +/- line highlighting</li>
                <li>New: Terminal blocks with macOS-style header and ANSI color support</li>
                <li>New: Theme-aware syntax colors (adapts to light/dark mode)</li>
                <li>Improved: Code blocks now show language label header</li>
            </ul>
            <b>Version 1.9.8</b><br>
            <ul>
                <li>Fixed: Duplicate message bubbles during streaming - no more extra bubbles before/after response</li>
                <li>Fixed: Streaming bubble now created lazily when first content arrives</li>
                <li>Fixed: Proper cleanup of streaming state after response completes or errors</li>
            </ul>
            <b>Version 1.9.7</b><br>
            <ul>
                <li>Fixed: Voice transcription now uses Whisper directly (macOS SFSpeechRecognizer requires app signing)</li>
                <li>Fixed: Conversation history persistence - only saves non-empty conversations</li>
                <li>Fixed: Project-specific conversation restoration - opens last used conversation per project</li>
                <li>Improved: Better logging for conversation save/load debugging</li>
            </ul>
            <b>Version 1.9.6</b><br>
            <ul>
                <li>Fixed: Streaming now works properly with --include-partial-messages flag</li>
                <li>Fixed: Response chunks now appear in real-time as they arrive from Claude</li>
                <li>Improved: Waiting indicator with animated cycling text ("Analyzing your request", "Thinking about this", etc.)</li>
                <li>Improved: UI updates use invokeAndWait for immediate rendering during streaming</li>
            </ul>
            <b>Version 1.9.5</b><br>
            <ul>
                <li>Fixed: Voice recording now checks microphone permission before starting on macOS</li>
                <li>Fixed: Native macOS speech recognition using SFSpeechRecognizer (no Python dependencies)</li>
                <li>Fixed: Voice errors now display in chat with copyable install commands</li>
                <li>Improved: Better error messages for speech recognition authorization issues</li>
            </ul>
            <b>Version 1.9.4</b><br>
            <ul>
                <li>Fixed: Streaming now works in real-time - responses appear character-by-character</li>
                <li>Fixed: Removed extra header row - tabs use built-in close buttons</li>
                <li>Improved: UI updates immediately during streaming with paintImmediately()</li>
            </ul>
            <b>Version 1.9.3</b><br>
            <ul>
                <li>Fixed: CLI stream-json now works correctly with --verbose flag</li>
            </ul>
            <b>Version 1.9.2</b><br>
            <ul>
                <li>Fixed: CLI streaming now uses JSON stream format for real-time response display</li>
                <li>Fixed: Auto-scroll to bottom when new messages or streamed content arrives</li>
                <li>Fixed: Voice recording transcription now works properly on stop button press</li>
                <li>New: Header bar with chat title dropdown and close (X) button</li>
                <li>Improved: Voice recording process handling with proper cleanup</li>
            </ul>
            <b>Version 1.9.1</b><br>
            <ul>
                <li>Fixed: CLI response now streams in real-time instead of arriving all at once</li>
                <li>Fixed: Duplicate message bug - responses no longer appear twice in chat</li>
                <li>Fixed: Toolbar action group deprecated API usage</li>
                <li>New: Close button on conversation tabs to close without deleting</li>
                <li>New: Voice recording errors now display in chat with copyable install command</li>
            </ul>
            <b>Version 1.9.0</b><br>
            <ul>
                <li>New: Added transcription mode setting - choose between OS Native (free) or Whisper</li>
                <li>New: macOS native speech recognition using SpeechRecognition + PocketSphinx</li>
                <li>New: Windows native speech recognition using Windows Speech API (SAPI)</li>
                <li>New: Windows voice recording support with ffmpeg/DirectShow</li>
                <li>New: Linux voice recording support with ffmpeg/PulseAudio</li>
                <li>Improved: Voice Input section in Settings with transcription engine selection</li>
            </ul>
            <b>Version 1.8.9</b><br>
            <ul>
                <li>Fixed: CLI authentication - removed HOME override that was breaking credentials lookup</li>
                <li>Fixed: Conversation deletion now also closes the tab</li>
                <li>Fixed: Conversation history popup now shows in center of panel</li>
                <li>Fixed: Mic icon now uses gray color visible on both light/dark themes</li>
                <li>New: Voice recording uses sox/ffmpeg for audio capture</li>
                <li>New: Whisper integration for voice-to-text transcription</li>
            </ul>
            <b>Version 1.8.8</b><br>
            <ul>
                <li>Fixed: CLI response parsing - now correctly returns response even with non-zero exit code</li>
                <li>Fixed: Added comprehensive logging for CLI execution debugging</li>
                <li>Improved: Better error handling for CLI responses</li>
            </ul>
            <b>Version 1.8.7</b><br>
            <ul>
                <li>Fixed: Plugin icon now uses official Claude AI sunburst logo (orange/coral color)</li>
                <li>Fixed: Microphone icon now properly loads custom mic.svg</li>
                <li>New: Voice recording button now triggers macOS dictation (requires accessibility permissions)</li>
                <li>New: Recording indicator shows when voice input is active</li>
            </ul>
            <b>Version 1.8.6</b><br>
            <ul>
                <li>Fixed: Critical crash on startup - replaced custom mic icon with standard IDE icon to fix IconUtil.colorize() exception</li>
            </ul>
            <b>Version 1.8.5</b><br>
            <ul>
                <li>Fixed: Empty tool window UI - added minimum/preferred sizes and improved error handling</li>
                <li>Fixed: CLI mode now properly respected - added extensive logging to debug mode selection</li>
                <li>Improved: Better error panel with detailed information when initialization fails</li>
                <li>Improved: Added debug logging for CLI/API mode selection to help troubleshoot issues</li>
            </ul>
            <b>Version 1.8.4</b><br>
            <ul>
                <li>Fixed: Added error handling to tool window factory to prevent plugin from failing silently</li>
                <li>Fixed: Improved initialization error reporting</li>
            </ul>
            <b>Version 1.8.3</b><br>
            <ul>
                <li>Fixed: Panel rendering issue - removed double scroll pane wrapping that caused empty panel</li>
            </ul>
            <b>Version 1.8.2</b><br>
            <ul>
                <li>Fixed: Claude icon now uses correct circular design (official logo)</li>
                <li>Fixed: Icons in dark mode now use white color (matching IDE icons like + button)</li>
                <li>Fixed: CLI mode now properly prevents API fallback - when CLI mode is enabled, API is never used</li>
                <li>Fixed: Completion provider now respects CLI mode setting</li>
            </ul>
            <b>Version 1.8.1</b><br>
            <ul>
                <li>Fixed: Voice icon now uses correct IDE icon color in dark mode</li>
                <li>Fixed: Plugin icon refactored with Claude official design, transparent background, theme-aware coloring</li>
                <li>Fixed: CLI mode logic - no longer falls back to API when CLI mode is enabled</li>
                <li>Improved: Settings page reorganized for better UX</li>
            </ul>
            <b>Version 1.8.0</b><br>
            <ul>
                <li>Fixed: Default mode now correctly uses CLI instead of API</li>
                <li>Fixed: Restored Settings button in tool window toolbar</li>
                <li>New: OAuth authentication support for Claude.ai accounts</li>
                <li>New: Plan review and editing UI with step enable/disable</li>
                <li>New: Editor gutter integration showing pending changes</li>
                <li>Enhanced: Sophisticated diff application with per-hunk accept/reject</li>
                <li>Enhanced: Real diagnostics sharing with DaemonCodeAnalyzer integration</li>
            </ul>
            <b>Version 1.7.4</b><br>
            <ul>
                <li>Professional Layout: Moved header actions to the native ToolWindow toolbar to fix redundant tab titles</li>
                <li>Custom Iconography: Integrated a new minimalist Microphone SVG with theme-aware coloring (Purple/Gray)</li>
                <li>Consistent Naming: Tab titles and history entries strictly follow the 50-character prompt rule</li>
                <li>UI Density: Further refined the history dialog and input panel for a sleek, Antigravity experience</li>
            </ul>
            <b>Version 1.7.3</b><br>
            <ul>
                <li>Model Switcher: Replaced dropdown with a stylish button that matches the input area theme</li>
                <li>Close Chat: Added deletion support and improved history titles</li>
            </ul>
            <b>Version 1.7.2</b><br>
            <ul>
                <li>100% Width Layout: Optimized message bubbles and typing indicators for full-width display</li>
                <li>User Actions: Added Copy and Undo (CLI rollback) buttons to user messages</li>
                <li>Refactored Header: Minimalist "Antigravity" header with improved title display</li>
            </ul>
            <b>Version 1.7.0</b><br>
            <ul>
                <li>Agentic Timeline: Visual vertical path for terminal commands and file edits</li>
                <li>File Mention Chips: Stylish @-mentions with atomic badges and relative path persistence</li>
                <li>Branding: New official Claude logo with premium purple theme</li>
            </ul>
            <b>Version 1.6.5</b><br>
            <ul>
                <li>Integrated model picker directly into the chat input area</li>
                <li>Optimized message bubble width for better readability on large screens</li>
                <li>Overhauled user message styling with modern rounded aesthetics and refined colors</li>
            </ul>
            <b>Version 1.6.4</b><br>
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

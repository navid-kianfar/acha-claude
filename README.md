# AchaClaude

AI-powered coding assistant for JetBrains IDEs, powered by Claude.

[![JetBrains Plugin](https://img.shields.io/badge/JetBrains-Plugin-orange)](https://plugins.jetbrains.com/plugin/achaclaude)
[![Version](https://img.shields.io/badge/version-1.12.0-blue)](https://github.com/achasoft/achaclaude/releases)
[![License](https://img.shields.io/badge/license-MIT-green)](LICENSE)

## Features

### Chat Interface
- **Natural Language Coding** - Ask Claude anything about your code in plain English
- **Real-time Streaming** - Responses stream in real-time as Claude thinks
- **Multiple Conversations** - Work with multiple chat tabs simultaneously
- **Conversation History** - Full history persistence with search and filtering
- **Markdown Rendering** - Beautiful rendering with syntax highlighting for 15+ languages

### Code Integration
- **@-Mention Files** - Reference any file in your project with `@filename`
- **File Context Sharing** - Automatically share relevant file contents with Claude
- **Code Completion** - AI-powered code completion triggered with `Ctrl+Alt+Space` / `Cmd+Alt+Space`
- **Send Selection** - Right-click any code selection to ask Claude about it

### Diff Viewer
- **Side-by-Side Diff** - Two-column diff viewer showing removed (left) and added (right) lines
- **Syntax Highlighting** - Full syntax highlighting in diff views
- **Line-by-Line Alignment** - Intelligent line alignment for easy comparison
- **Synchronized Scrolling** - Both panels scroll together
- **Line Number Gutters** - Line numbers on both sides
- **One-Click Copy** - Copy original or modified content with a single click

### Code Blocks
- **Syntax Highlighting** - Support for Kotlin, Java, Python, JavaScript, TypeScript, Rust, Go, C++, and more
- **Copy Button** - One-click copy button on every code block
- **Language Detection** - Automatic language detection from code fence labels
- **Terminal Blocks** - macOS-style terminal rendering with ANSI color support

### Additional Features
- **Extended Thinking Mode** - Enable Claude's extended thinking for complex problems
- **Model Selection** - Choose between Claude models (Opus, Sonnet, Haiku)
- **Voice Input** - Voice-to-text using Whisper or native OS speech recognition
- **Slash Commands** - Quick commands like `/explain`, `/fix`, `/refactor`, `/test`
- **Editor Gutter Integration** - Visual indicators for pending changes
- **Dual Mode Support** - Works with both Claude CLI and API

## Installation

### From JetBrains Marketplace
1. Open your JetBrains IDE (IntelliJ IDEA, PyCharm, WebStorm, etc.)
2. Go to **Settings/Preferences** > **Plugins** > **Marketplace**
3. Search for "AchaClaude"
4. Click **Install**

### Manual Installation
1. Download the latest release from [Releases](https://github.com/achasoft/achaclaude/releases)
2. Go to **Settings/Preferences** > **Plugins** > **Gear Icon** > **Install Plugin from Disk**
3. Select the downloaded `.zip` file

## Configuration

### Claude CLI (Recommended)
1. Install the Claude CLI: `npm install -g @anthropic-ai/claude-cli`
2. Authenticate: `claude auth login`
3. Open AchaClaude settings and ensure "Use CLI Mode" is enabled

### API Key
1. Get an API key from [Anthropic Console](https://console.anthropic.com/)
2. Open **Settings/Preferences** > **Tools** > **AchaClaude**
3. Enter your API key
4. Disable "Use CLI Mode"

## Keyboard Shortcuts

| Action | Windows/Linux | macOS |
|--------|--------------|-------|
| Open AchaClaude | `Ctrl+Escape` | `Cmd+Escape` |
| Ask About Selection | `Ctrl+Alt+K` | `Cmd+Alt+K` |
| New Conversation | `Ctrl+Shift+L` | `Cmd+Shift+L` |
| AI Code Completion | `Ctrl+Alt+Space` | `Cmd+Alt+Space` |

## Usage

### Basic Chat
1. Open AchaClaude from the right sidebar or use `Ctrl/Cmd+Escape`
2. Type your question or request
3. Press `Enter` to send (use `Shift+Enter` for new lines)

### File Context
- Type `@` to open the file picker and reference project files
- Selected files are shared as context with your message
- Click the `x` on file chips to remove them

### Code Actions
- Select code in the editor
- Right-click and choose "Ask AchaClaude About This"
- Or use `Ctrl+Alt+K` / `Cmd+Alt+K`

### Diff Review
- When Claude suggests code changes, a compact diff preview appears
- Click the preview to open the full side-by-side diff dialog
- Use "Copy Left" or "Copy Right" to copy the content

## Slash Commands

| Command | Description |
|---------|-------------|
| `/explain` | Explain the selected code |
| `/fix` | Fix bugs in the selected code |
| `/refactor` | Refactor the selected code |
| `/test` | Generate tests for the selected code |
| `/doc` | Generate documentation |
| `/optimize` | Optimize the selected code |
| `/review` | Review the selected code |
| `/clear` | Clear the conversation |

## Supported Languages

Syntax highlighting is available for:
- Kotlin, Java, Scala
- JavaScript, TypeScript, JSX, TSX
- Python, Ruby, PHP
- Rust, Go, C, C++
- Swift, Objective-C
- HTML, CSS, SCSS
- JSON, YAML, XML
- SQL, Shell/Bash
- And more...

## Requirements

- JetBrains IDE version 2023.3 or later
- Java 17 or later
- Claude CLI or Anthropic API key

## Building from Source

```bash
# Clone the repository
git clone https://github.com/achasoft/achaclaude.git
cd achaclaude

# Build the plugin
./gradlew buildPlugin

# The plugin zip will be in build/distributions/
```

## Contributing

We welcome contributions from the community! Here's how you can help:

### Reporting Issues
- Use [GitHub Issues](https://github.com/achasoft/achaclaude/issues) to report bugs
- Include your IDE version, plugin version, and steps to reproduce

### Submitting Pull Requests
1. Fork the repository
2. Create a feature branch: `git checkout -b feature/your-feature`
3. Make your changes
4. Run tests: `./gradlew test`
5. Build and test locally: `./gradlew buildPlugin`
6. Commit with clear messages
7. Push and open a Pull Request

### Development Setup
1. Clone the repo
2. Open in IntelliJ IDEA
3. Import as Gradle project
4. Run/Debug using the `runIde` Gradle task

### Code Style
- Follow Kotlin coding conventions
- Use meaningful variable and function names
- Add comments for complex logic
- Keep functions small and focused

### Areas for Contribution
- Bug fixes and improvements
- New language support for syntax highlighting
- UI/UX enhancements
- Documentation improvements
- Test coverage
- Performance optimizations

## Architecture

```
src/main/kotlin/com/achaclaude/
├── actions/          # IDE actions (keyboard shortcuts, menu items)
├── completion/       # Code completion provider
├── editor/           # Editor integrations (gutter, markers)
├── models/           # Data models (Message, Conversation, etc.)
├── plugin/           # Plugin lifecycle (startup activity)
├── services/         # Core services (API, CLI, settings)
├── ui/
│   ├── components/   # UI components (chat, diff, markdown)
│   ├── icons/        # Custom icons
│   └── toolwindow/   # Tool window factory
└── util/             # Utilities (diff parser, token counter)
```

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## Acknowledgments

- [Anthropic](https://www.anthropic.com/) for Claude AI
- [JetBrains](https://www.jetbrains.com/) for the IntelliJ Platform SDK
- [CommonMark](https://commonmark.org/) for Markdown parsing
- All our contributors and users

## Support

- **Issues**: [GitHub Issues](https://github.com/achasoft/achaclaude/issues)
- **Discussions**: [GitHub Discussions](https://github.com/achasoft/achaclaude/discussions)
- **Email**: support@achaclaude.com

---

Made with care by [AchaSoft](https://achaclaude.com)

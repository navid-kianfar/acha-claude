package com.achaclaude.ui.components

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.FileContextService
import com.achaclaude.services.TranscriptionMode
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.ui.JBColor
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.*
import java.awt.*
import java.awt.event.*
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Modern chat input panel with VS Code-inspired design
 * - Enter to send, Shift+Enter for new lines
 * - Rounded corners with subtle shadow effect
 * - @ mentions for files
 */
class ChatInputPanel(
    private val project: Project,
    private val onModelChange: (String) -> Unit = {},
    private val onVoiceError: ((String, String?) -> Unit)? = null,  // (message, command) -> callback for voice errors with optional install command
    private val onSend: (String) -> Unit
) : JPanel(BorderLayout()) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val textPane = JTextPane().apply {
        border = JBUI.Borders.empty(10, 12, 10, 12)
        font = Font("JetBrains Mono", Font.PLAIN, 13).takeIf {
            GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.contains("JetBrains Mono")
        } ?: Font(Font.MONOSPACED, Font.PLAIN, 13)
        background = Color(0, 0, 0, 0)
        foreground = JBColor.foreground()
        caretColor = JBColor.foreground()
        margin = Insets(0, 0, 0, 0)
        
        // Disable rich text pasting by default to keep it simple
        (document as? javax.swing.text.AbstractDocument)?.putProperty("filterNewlines", false)
    }

    private val placeholderText = "Message Claude... (@ to mention files)"
    private var showingPlaceholder = true

    private val settings = AchaClaudeSettings.getInstance()
    private val sendButton = createSendButton()
    private val attachButton = createAttachButton()
    private val stopButton = createStopButton()
    private val micButton = createMicButton()

    // Integrated feature toggles
    private val thinkingToggle = createCompactToggle(AllIcons.Actions.Lightning, "Thinking mode", settings.extendedThinkingDefault) {
        settings.extendedThinkingDefault = it
    }
    private val contextToggle = createCompactToggle(AllIcons.General.ContextHelp, "Share file context", settings.shareFileContext) {
        settings.shareFileContext = it
    }
    private val autoAcceptToggle = createCompactToggle(AllIcons.Actions.Checked, "Auto-accept edits", settings.autoAcceptDefault) {
        settings.autoAcceptDefault = it
    }

    private val contextIndicator = ContextUsageCircle()
    
    private val modelButton = JButton("Sonnet").apply {
        isBorderPainted = false
        isContentAreaFilled = false
        isFocusPainted = false
        font = JBUI.Fonts.label(10f)
        foreground = JBColor.GRAY
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        icon = AllIcons.General.ChevronDown
        iconTextGap = 2
        horizontalTextPosition = SwingConstants.LEADING
        addActionListener { showModelPopup() }
    }

    private val errorLabel = JLabel().apply {
        foreground = JBColor.RED
        font = JBUI.Fonts.label(10f)
        isVisible = false
    }

    private val fileContextService = FileContextService.getInstance(project)
    private var isShowingPopup = false
    private var isProcessing = false

    var onStop: (() -> Unit)? = null

    init {
        isOpaque = false
        border = JBUI.Borders.empty(6, 12, 12, 12)

        setupTextArea()
        layoutComponents()
        showPlaceholder()
    }

    private fun createSendButton(): JButton {
        return JButton().apply {
            icon = AllIcons.Actions.Execute
            toolTipText = "Send message (Enter)"
            preferredSize = JBUI.size(32, 32)
            minimumSize = JBUI.size(32, 32)
            maximumSize = JBUI.size(32, 32)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            isEnabled = false
        }
    }

    private fun createStopButton(): JButton {
        return JButton().apply {
            icon = AllIcons.Actions.Suspend
            toolTipText = "Stop generation (Esc)"
            preferredSize = JBUI.size(32, 32)
            minimumSize = JBUI.size(32, 32)
            maximumSize = JBUI.size(32, 32)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            isVisible = false
        }
    }

    private var isRecording = false
    private var audioRecordProcess: Process? = null

    private fun createMicButton(): JButton {
        return JButton().apply {
            // Load mic icon safely
            icon = try {
                com.intellij.openapi.util.IconLoader.getIcon("/icons/mic.svg", ChatInputPanel::class.java)
            } catch (e: Exception) {
                AllIcons.Actions.Play_forward
            }
            toolTipText = "Voice Input (Click to start recording)"
            preferredSize = JBUI.size(32, 28)
            minimumSize = JBUI.size(32, 28)
            maximumSize = JBUI.size(32, 28)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            margin = JBUI.emptyInsets()
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)

            addActionListener { toggleVoiceRecording(this) }
        }
    }

    private fun toggleVoiceRecording(button: JButton) {
        if (isRecording) {
            stopRecording(button)
        } else {
            startRecording(button)
        }
    }

    private var recordingTempFile: java.io.File? = null

    private fun startRecording(button: JButton) {
        val os = System.getProperty("os.name").lowercase()

        // On macOS, check microphone permission first
        if (os.contains("mac")) {
            scope.launch(Dispatchers.IO) {
                val hasPermission = checkMacMicrophonePermission()
                withContext(Dispatchers.Main) {
                    if (hasPermission) {
                        doStartRecording(button)
                    } else {
                        // Permission dialog may have been shown - inform user
                        val errorMsg = "Microphone access required. Please grant permission in System Preferences > Privacy > Microphone"
                        errorLabel.text = errorMsg
                        errorLabel.foreground = JBColor.ORANGE
                        errorLabel.isVisible = true
                        onVoiceError?.invoke(errorMsg, null)
                    }
                }
            }
        } else {
            doStartRecording(button)
        }
    }

    /**
     * Check if microphone permission is granted on macOS
     * Returns true if permission is granted, false otherwise
     */
    private fun checkMacMicrophonePermission(): Boolean {
        return try {
            // Use a quick test recording to check permission
            // This will trigger the permission dialog if not yet granted
            val testProcess = ProcessBuilder(
                "osascript", "-e",
                """tell application "System Events" to get the name of every process whose background only is false"""
            ).start()
            testProcess.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)

            // Try to check microphone permission status via tccutil or by attempting a brief recording
            val permCheckProcess = ProcessBuilder(
                "/bin/bash", "-c",
                "sqlite3 ~/Library/Application\\ Support/com.apple.TCC/TCC.db \"SELECT allowed FROM access WHERE service='kTCCServiceMicrophone' AND client LIKE '%java%' OR client LIKE '%IntelliJ%' OR client LIKE '%idea%';\" 2>/dev/null || echo 'check_failed'"
            ).start()
            val output = permCheckProcess.inputStream.bufferedReader().readText().trim()
            permCheckProcess.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)

            // If we can't check directly, try a quick sox/ffmpeg test
            if (output == "check_failed" || output.isEmpty()) {
                // Do a quick 0.1 second test recording
                val recCommand = findRecordingCommand() ?: findCommand("ffmpeg")
                if (recCommand != null) {
                    val testFile = java.io.File.createTempFile("mic_test_", ".wav")
                    val testCmd = if (recCommand.contains("ffmpeg")) {
                        arrayOf(recCommand, "-f", "avfoundation", "-i", ":0", "-t", "0.1", "-y", testFile.absolutePath)
                    } else {
                        arrayOf(recCommand, "-q", testFile.absolutePath, "trim", "0", "0.1")
                    }
                    val testRec = Runtime.getRuntime().exec(testCmd)
                    testRec.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
                    testRec.destroyForcibly()
                    val hasPermission = testFile.exists() && testFile.length() > 0
                    testFile.delete()
                    return hasPermission
                }
            }

            output.contains("1") // "1" means allowed in TCC database
        } catch (e: Exception) {
            // If check fails, assume permission is granted and let recording try
            true
        }
    }

    private fun doStartRecording(button: JButton) {
        isRecording = true
        button.icon = AllIcons.Actions.Suspend
        button.toolTipText = "Click to stop recording and transcribe"

        scope.launch(Dispatchers.IO) {
            try {
                val os = System.getProperty("os.name").lowercase()

                // Create temp file for audio
                recordingTempFile = java.io.File.createTempFile("achaclaude_voice_", ".wav")

                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = "🎤 Recording... Click mic button to stop and transcribe"
                    errorLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
                    errorLabel.isVisible = true
                }

                when {
                    os.contains("mac") -> {
                        // macOS: Use sox/rec or ffmpeg
                        val recCommand = findRecordingCommand()
                        if (recCommand != null) {
                            val cmd = arrayOf(recCommand, "-q", recordingTempFile!!.absolutePath, "rate", "16000", "channels", "1")
                            audioRecordProcess = Runtime.getRuntime().exec(cmd)
                        } else {
                            // Fallback: Use ffmpeg if available
                            val ffmpegPath = findCommand("ffmpeg")
                            if (ffmpegPath != null) {
                                val cmd = arrayOf(ffmpegPath, "-f", "avfoundation", "-i", ":0", "-ar", "16000", "-ac", "1", "-y", recordingTempFile!!.absolutePath)
                                audioRecordProcess = Runtime.getRuntime().exec(cmd)
                            } else {
                                val errorMsg = "Voice recording requires 'sox' or 'ffmpeg'"
                                val installCmd = "brew install sox"
                                ApplicationManager.getApplication().invokeLater {
                                    errorLabel.text = "$errorMsg. Install with: $installCmd"
                                    errorLabel.foreground = JBColor.ORANGE
                                    resetMicButton(button)
                                    // Also notify via callback for message list display
                                    onVoiceError?.invoke(errorMsg, installCmd)
                                }
                            }
                        }
                    }
                    os.contains("win") -> {
                        // Windows: Use ffmpeg with DirectShow or PowerShell recording
                        val ffmpegPath = findCommand("ffmpeg")
                        if (ffmpegPath != null) {
                            // Use ffmpeg with DirectShow audio capture
                            val cmd = arrayOf(
                                ffmpegPath, "-f", "dshow",
                                "-i", "audio=Microphone", // Default microphone
                                "-ar", "16000", "-ac", "1", "-y",
                                recordingTempFile!!.absolutePath
                            )
                            audioRecordProcess = Runtime.getRuntime().exec(cmd)
                        } else {
                            // Fallback: Use PowerShell with NAudio or System.Media
                            startWindowsRecording()
                        }
                    }
                    else -> {
                        // Linux: Try ffmpeg with ALSA/PulseAudio
                        val ffmpegPath = findCommand("ffmpeg")
                        if (ffmpegPath != null) {
                            val cmd = arrayOf(
                                ffmpegPath, "-f", "pulse", "-i", "default",
                                "-ar", "16000", "-ac", "1", "-y",
                                recordingTempFile!!.absolutePath
                            )
                            audioRecordProcess = Runtime.getRuntime().exec(cmd)
                        } else {
                            val errorMsg = "Voice recording requires 'ffmpeg'"
                            val installCmd = "apt install ffmpeg"
                            ApplicationManager.getApplication().invokeLater {
                                errorLabel.text = "$errorMsg. Install with: $installCmd"
                                errorLabel.foreground = JBColor.ORANGE
                                resetMicButton(button)
                                onVoiceError?.invoke(errorMsg, installCmd)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = "Recording failed: ${e.message}"
                    errorLabel.foreground = JBColor.RED
                    errorLabel.isVisible = true
                    resetMicButton(button)
                }
            }
        }
    }

    /**
     * Start recording on Windows using PowerShell NAudio approach
     */
    private fun startWindowsRecording() {
        try {
            val outputPath = recordingTempFile!!.absolutePath.replace("\\", "\\\\")
            // Use a simple PowerShell script to record audio
            val powershellScript = """
Add-Type -AssemblyName System.Windows.Forms
${"$"}outputPath = "$outputPath"

# Use Sound Recorder via shell
Start-Process "SoundRecorder.exe" -ArgumentList "/FILE ${"$"}outputPath" -NoNewWindow
""".trimIndent()

            val tempScript = java.io.File.createTempFile("record_", ".ps1")
            tempScript.writeText(powershellScript)
            tempScript.deleteOnExit()

            audioRecordProcess = ProcessBuilder(
                "powershell", "-ExecutionPolicy", "Bypass", "-File", tempScript.absolutePath
            ).start()
        } catch (e: Exception) {
            ApplicationManager.getApplication().invokeLater {
                errorLabel.text = "Windows recording requires ffmpeg. Download from ffmpeg.org"
                errorLabel.foreground = JBColor.ORANGE
                errorLabel.isVisible = true
            }
        }
    }

    private fun findRecordingCommand(): String? {
        // Try to find sox/rec command
        val commands = listOf("rec", "/opt/homebrew/bin/rec", "/usr/local/bin/rec")
        for (cmd in commands) {
            if (java.io.File(cmd).exists() || findCommand(cmd.split("/").last()) != null) {
                return cmd
            }
        }
        return null
    }

    private fun findCommand(name: String): String? {
        return try {
            val process = ProcessBuilder("which", name).start()
            val result = process.inputStream.bufferedReader().readLine()
            process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
            if (process.exitValue() == 0 && !result.isNullOrBlank()) result.trim() else null
        } catch (e: Exception) {
            null
        }
    }

    private fun stopRecording(button: JButton) {
        val wasRecording = isRecording
        isRecording = false
        resetMicButton(button)

        // Capture the file reference before any async operations
        val audioFile = recordingTempFile
        val process = audioRecordProcess
        audioRecordProcess = null

        // Show processing indicator
        ApplicationManager.getApplication().invokeLater {
            errorLabel.text = "🔄 Processing recording..."
            errorLabel.foreground = JBColor.BLUE
            errorLabel.isVisible = true
        }

        // Do the rest in background to avoid blocking EDT
        scope.launch(Dispatchers.IO) {
            try {
                // Stop the recording process
                if (process != null) {
                    val proc = process
                    // Send SIGINT first for graceful shutdown (especially important for sox/ffmpeg)
                    try {
                        // On Unix systems, send SIGTERM first
                        proc.destroy()
                        // Wait for process to finish writing
                        proc.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)
                        if (proc.isAlive) {
                            proc.destroyForcibly()
                            proc.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)
                        }
                    } catch (e: Exception) {
                        proc.destroyForcibly()
                    }
                }

                // Wait a bit for file to be fully written
                delay(300)

                // Check if we have a valid recording
                withContext(Dispatchers.Main) {
                    if (wasRecording && audioFile != null && audioFile.exists() && audioFile.length() > 100) {
                        // File looks valid, transcribe it
                        transcribeAudio(audioFile)
                    } else {
                        // No valid recording
                        val fileInfo = if (audioFile == null) "no file" else if (!audioFile.exists()) "file doesn't exist" else "file size: ${audioFile.length()}"
                        errorLabel.text = "Recording failed: $fileInfo. Try recording again."
                        errorLabel.foreground = JBColor.ORANGE
                        errorLabel.isVisible = true
                        // Cleanup
                        audioFile?.delete()
                        recordingTempFile = null
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    errorLabel.text = "Recording error: ${e.message}"
                    errorLabel.foreground = JBColor.RED
                    errorLabel.isVisible = true
                }
            }
        }
    }

    private fun resetMicButton(button: JButton) {
        isRecording = false
        button.icon = try {
            com.intellij.openapi.util.IconLoader.getIcon("/icons/mic.svg", ChatInputPanel::class.java)
        } catch (e: Exception) {
            AllIcons.Actions.Play_forward
        }
        button.toolTipText = "Voice Input (Click to start recording)"
    }

    private fun transcribeAudio(audioFile: java.io.File) {
        ApplicationManager.getApplication().invokeLater {
            errorLabel.text = "🔄 Transcribing..."
            errorLabel.foreground = JBColor.BLUE
            errorLabel.isVisible = true
        }

        scope.launch(Dispatchers.IO) {
            try {
                val transcriptionMode = settings.transcriptionMode
                val os = System.getProperty("os.name").lowercase()

                when (transcriptionMode) {
                    TranscriptionMode.OS_NATIVE -> {
                        if (os.contains("mac")) {
                            transcribeWithMacOS(audioFile)
                        } else if (os.contains("win")) {
                            transcribeWithWindows(audioFile)
                        } else {
                            // Linux - fall back to whisper
                            transcribeWithWhisper(audioFile)
                        }
                    }
                    TranscriptionMode.WHISPER -> {
                        transcribeWithWhisper(audioFile)
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = "Transcription failed: ${e.message}"
                    errorLabel.foreground = JBColor.RED
                }
            } finally {
                // Cleanup
                audioFile.delete()
                recordingTempFile = null
            }
        }
    }

    /**
     * macOS native speech recognition using SFSpeechRecognizer via Swift script
     * This is truly native macOS speech recognition - no Python dependencies required
     */
    private fun transcribeWithMacOS(audioFile: java.io.File) {
        try {
            // First, try using macOS's native SFSpeechRecognizer via a Swift script
            val swiftScript = """
import Foundation
import Speech

let semaphore = DispatchSemaphore(value: 0)
var resultText = ""

// Request authorization
SFSpeechRecognizer.requestAuthorization { status in
    guard status == .authorized else {
        print("ERROR:Speech recognition not authorized", to: &standardError)
        semaphore.signal()
        return
    }

    guard let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US")),
          recognizer.isAvailable else {
        print("ERROR:Speech recognizer not available", to: &standardError)
        semaphore.signal()
        return
    }

    let audioURL = URL(fileURLWithPath: CommandLine.arguments[1])
    let request = SFSpeechURLRecognitionRequest(url: audioURL)
    request.shouldReportPartialResults = false

    recognizer.recognitionTask(with: request) { result, error in
        if let error = error {
            print("ERROR:\(error.localizedDescription)", to: &standardError)
        }
        if let result = result, result.isFinal {
            resultText = result.bestTranscription.formattedString
        }
        if result?.isFinal == true || error != nil {
            semaphore.signal()
        }
    }
}

var standardError = FileHandle.standardError
extension FileHandle: TextOutputStream {
    public func write(_ string: String) {
        let data = Data(string.utf8)
        self.write(data)
    }
}

_ = semaphore.wait(timeout: .now() + 30)
print(resultText)
""".trimIndent()

            val tempScript = java.io.File.createTempFile("transcribe_", ".swift")
            tempScript.writeText(swiftScript)
            tempScript.deleteOnExit()

            // Compile and run the Swift script
            val process = ProcessBuilder(
                "swift", tempScript.absolutePath, audioFile.absolutePath
            ).redirectErrorStream(false).start()

            val transcription = process.inputStream.bufferedReader().readText().trim()
            val errorOutput = process.errorStream.bufferedReader().readText().trim()
            val completed = process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)

            tempScript.delete()

            if (completed && transcription.isNotEmpty() && !transcription.startsWith("ERROR:")) {
                ApplicationManager.getApplication().invokeLater {
                    if (showingPlaceholder) hidePlaceholder()
                    textPane.text = textPane.text + transcription
                    errorLabel.isVisible = false
                }
                return
            }

            // Check for specific errors
            val errorMsg = when {
                errorOutput.contains("not authorized") || errorOutput.contains("authorization") ->
                    "Speech recognition not authorized. Please enable in System Preferences > Privacy > Speech Recognition"
                errorOutput.contains("not available") ->
                    "Speech recognizer not available. Ensure Siri & Dictation is enabled in System Preferences"
                else -> null
            }

            if (errorMsg != null) {
                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = errorMsg
                    errorLabel.foreground = JBColor.ORANGE
                    errorLabel.isVisible = true
                    onVoiceError?.invoke(errorMsg, null)
                }
                return
            }

            // Fallback: Try Whisper if available
            val whisperPath = findCommand("whisper")
            if (whisperPath != null) {
                transcribeWithWhisper(audioFile)
            } else {
                // Final fallback message
                val fallbackMsg = "Speech recognition failed. Install Whisper for offline transcription"
                val installCmd = "pip3 install openai-whisper"
                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = "$fallbackMsg: $installCmd"
                    errorLabel.foreground = JBColor.ORANGE
                    errorLabel.isVisible = true
                    onVoiceError?.invoke(fallbackMsg, installCmd)
                }
            }

        } catch (e: Exception) {
            // Swift might not be available or script failed to compile
            // Try alternative approach using Python speech_recognition if available
            tryPythonSpeechRecognition(audioFile)
        }
    }

    /**
     * Fallback to Python speech_recognition library if Swift approach fails
     */
    private fun tryPythonSpeechRecognition(audioFile: java.io.File) {
        try {
            val pythonScript = """
import speech_recognition as sr
import sys

recognizer = sr.Recognizer()
audio_file = sys.argv[1]

with sr.AudioFile(audio_file) as source:
    audio = recognizer.record(source)

try:
    text = recognizer.recognize_sphinx(audio)
    print(text)
except sr.UnknownValueError:
    print("")
except sr.RequestError as e:
    print(f"Error: {e}", file=sys.stderr)
    sys.exit(1)
""".trimIndent()

            // Check if speech_recognition is available
            val checkProcess = ProcessBuilder("python3", "-c", "import speech_recognition").start()
            val checkCompleted = checkProcess.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)

            if (checkCompleted && checkProcess.exitValue() == 0) {
                val tempScript = java.io.File.createTempFile("transcribe_", ".py")
                tempScript.writeText(pythonScript)
                tempScript.deleteOnExit()

                val process = ProcessBuilder("python3", tempScript.absolutePath, audioFile.absolutePath)
                    .redirectErrorStream(false)
                    .start()

                val transcription = process.inputStream.bufferedReader().readText().trim()
                val completed = process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)

                tempScript.delete()

                if (completed && transcription.isNotEmpty()) {
                    ApplicationManager.getApplication().invokeLater {
                        if (showingPlaceholder) hidePlaceholder()
                        textPane.text = textPane.text + transcription
                        errorLabel.isVisible = false
                    }
                    return
                }
            }

            // No recognition worked
            val errorMsg = "Speech recognition unavailable"
            val installCmd = "pip3 install openai-whisper"
            ApplicationManager.getApplication().invokeLater {
                errorLabel.text = "$errorMsg. Install Whisper: $installCmd"
                errorLabel.foreground = JBColor.ORANGE
                errorLabel.isVisible = true
                onVoiceError?.invoke(errorMsg, installCmd)
            }
        } catch (e: Exception) {
            ApplicationManager.getApplication().invokeLater {
                val errorMsg = "macOS speech recognition failed: ${e.message}"
                errorLabel.text = errorMsg
                errorLabel.foreground = JBColor.RED
                errorLabel.isVisible = true
                onVoiceError?.invoke(errorMsg, null)
            }
        }
    }

    /**
     * Windows native speech recognition using Windows Speech API (SAPI)
     */
    private fun transcribeWithWindows(audioFile: java.io.File) {
        try {
            val audioPath = audioFile.absolutePath.replace("\\", "\\\\")
            // Use PowerShell to invoke Windows Speech Recognition
            val powershellScript = """
Add-Type -AssemblyName System.Speech
${"$"}recognizer = New-Object System.Speech.Recognition.SpeechRecognitionEngine
${"$"}recognizer.SetInputToWaveFile("$audioPath")

# Load grammar for dictation
${"$"}grammar = New-Object System.Speech.Recognition.DictationGrammar
${"$"}recognizer.LoadGrammar(${"$"}grammar)

try {
    ${"$"}result = ${"$"}recognizer.Recognize()
    if (${"$"}result) {
        Write-Output ${"$"}result.Text
    }
} finally {
    ${"$"}recognizer.Dispose()
}
""".trimIndent()

            val tempScript = java.io.File.createTempFile("transcribe_", ".ps1")
            tempScript.writeText(powershellScript)
            tempScript.deleteOnExit()

            val process = ProcessBuilder(
                "powershell", "-ExecutionPolicy", "Bypass", "-File", tempScript.absolutePath
            ).redirectErrorStream(false).start()

            val transcription = process.inputStream.bufferedReader().readText().trim()
            val completed = process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)

            tempScript.delete()

            if (completed && transcription.isNotEmpty()) {
                ApplicationManager.getApplication().invokeLater {
                    if (showingPlaceholder) hidePlaceholder()
                    textPane.text = textPane.text + transcription
                    errorLabel.isVisible = false
                }
            } else {
                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = "Windows speech recognition returned empty result"
                    errorLabel.foreground = JBColor.ORANGE
                    errorLabel.isVisible = true
                }
            }
        } catch (e: Exception) {
            ApplicationManager.getApplication().invokeLater {
                errorLabel.text = "Windows speech recognition failed: ${e.message}"
                errorLabel.foreground = JBColor.RED
                errorLabel.isVisible = true
            }
        }
    }

    /**
     * Whisper-based transcription (requires whisper CLI)
     */
    private fun transcribeWithWhisper(audioFile: java.io.File) {
        val whisperPath = findCommand("whisper")
        if (whisperPath != null) {
            val process = ProcessBuilder(
                whisperPath,
                audioFile.absolutePath,
                "--model", "base",
                "--output_format", "txt",
                "--output_dir", audioFile.parent
            ).redirectErrorStream(true).start()

            val completed = process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)
            if (completed && process.exitValue() == 0) {
                // Read the transcription
                val txtFile = java.io.File(audioFile.absolutePath.replace(".wav", ".txt"))
                if (txtFile.exists()) {
                    val transcription = txtFile.readText().trim()
                    ApplicationManager.getApplication().invokeLater {
                        if (showingPlaceholder) hidePlaceholder()
                        textPane.text = textPane.text + transcription
                        errorLabel.isVisible = false
                    }
                    txtFile.delete()
                }
            } else {
                showTranscriptionFallback()
            }
        } else {
            showTranscriptionFallback()
        }
    }

    private fun showTranscriptionFallback() {
        ApplicationManager.getApplication().invokeLater {
            errorLabel.text = "Whisper not found. Install with: pip install openai-whisper"
            errorLabel.foreground = JBColor.ORANGE
            errorLabel.isVisible = true
        }
    }

    private fun showModelPopup() {
        val models = listOf("Sonnet", "Opus", "Haiku")
        JBPopupFactory.getInstance()
            .createListPopup(object : BaseListPopupStep<String>("Select Model", models) {
                override fun onChosen(selectedValue: String, finalChoice: Boolean): PopupStep<*>? {
                    modelButton.text = selectedValue
                    onModelChange(selectedValue)
                    return FINAL_CHOICE
                }
            })
            .showUnderneathOf(modelButton)
    }

    private fun createAttachButton(): JButton {
        return JButton().apply {
            icon = AllIcons.General.Add
            toolTipText = "Attach files (@)"
            preferredSize = JBUI.size(24, 24)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        }
    }

    private fun createCompactToggle(icon: Icon, tooltip: String, initialValue: Boolean, onToggle: (Boolean) -> Unit): JToggleButton {
        return object : JToggleButton(icon) {
            override fun paintComponent(g: Graphics) {
                val g2 = g.create() as Graphics2D
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                
                if (isSelected) {
                    val purpleAlpha = if (JBColor.isBright()) 30 else 50
                    g2.color = Color(155, 109, 255, purpleAlpha)
                    g2.fillRoundRect(2, 2, width - 4, height - 4, 6, 6)
                    
                    // Small indicator dot
                    g2.color = Color(155, 109, 255)
                    g2.fillOval(width / 2 - 2, height - 4, 4, 4)
                }
                
                super.paintComponent(g2)
                g2.dispose()
            }
        }.apply {
            toolTipText = tooltip
            isSelected = initialValue
            preferredSize = JBUI.size(28, 28)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { 
                onToggle(isSelected)
                repaint()
            }
        }
    }

    private fun setupTextArea() {
        textPane.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent?) {
                if (showingPlaceholder) {
                    hidePlaceholder()
                }
            }

            override fun focusLost(e: FocusEvent?) {
                if (textPane.text.isEmpty()) {
                    showPlaceholder()
                }
            }
        })

        textPane.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when {
                    // Shift+Enter = new line
                    e.keyCode == KeyEvent.VK_ENTER && e.isShiftDown -> {
                        // JTextPane handles Enter as newline by default, 
                        // but we need to ensure we don't trigger send()
                    }
                    // Enter without Shift = send
                    e.keyCode == KeyEvent.VK_ENTER && !e.isShiftDown && !e.isControlDown && !e.isMetaDown -> {
                        e.consume()
                        send()
                    }
                    e.keyCode == KeyEvent.VK_ESCAPE -> {
                        if (isProcessing) {
                            onStop?.invoke()
                        } else {
                            textPane.text = ""
                            showPlaceholder()
                        }
                    }
                }
            }

            override fun keyTyped(e: KeyEvent) {
                if (showingPlaceholder && e.keyChar != KeyEvent.CHAR_UNDEFINED && !e.keyChar.isISOControl()) {
                    hidePlaceholder()
                }

                // Handle @ for file mentions
                if (e.keyChar == '@') {
                    val text = textPane.text
                    val caretPos = textPane.caretPosition
                    if (caretPos == 0 || (caretPos > 0 && text.getOrNull(caretPos - 1)?.isWhitespace() == true)) {
                        SwingUtilities.invokeLater {
                            showFileMentionPicker()
                        }
                    }
                }

                // Handle / for slash commands
                if (e.keyChar == '/') {
                    val text = textPane.text
                    val caretPos = textPane.caretPosition
                    if (caretPos == 0 || (caretPos > 0 && text.getOrNull(caretPos - 1) == '\n')) {
                        SwingUtilities.invokeLater {
                            showSlashCommandsPopup()
                        }
                    }
                }
            }
        })

        textPane.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) {
                updateSendButton()
                handlePopupFilter(e)
            }

            override fun removeUpdate(e: DocumentEvent) {
                updateSendButton()
                handlePopupFilter(e)
            }

            override fun changedUpdate(e: DocumentEvent) {}
        })

        sendButton.addActionListener { send() }
        stopButton.addActionListener { onStop?.invoke() }
        attachButton.addActionListener { showAttachMenu() }
    }

    private var activePopup: com.intellij.openapi.ui.popup.JBPopup? = null

    private fun handlePopupFilter(e: DocumentEvent) {
        if (!isShowingPopup) return
        
        val text = textPane.text
        val caretPos = textPane.caretPosition
        
        // Find the trigger character before caret
        var triggerPos = -1
        for (i in (caretPos - 1 downTo 0)) {
            if (i >= text.length) continue // Safety check
            val c = try { text[i] } catch (e: Exception) { break }
            if (c == '@' || c == '/') {
                triggerPos = i
                break
            }
            if (c.isWhitespace()) break
        }
        
        if (triggerPos != -1 && triggerPos < text.length) {
            val query = text.substring(triggerPos + 1, caretPos.coerceAtMost(text.length))
            if (text[triggerPos] == '@') {
                // We no longer trigger re-creation of @ popup from here
                // as the searchable picker handles its own filtering.
            } else {
                updateSlashCommandPopup(query)
            }
        } else {
            // If trigger character is no longer present, close the popup
            activePopup?.cancel()
            isShowingPopup = false
        }
    }

    private fun showPlaceholder() {
        showingPlaceholder = true
        textPane.text = placeholderText
        textPane.foreground = JBColor.GRAY
    }

    private fun hidePlaceholder() {
        if (showingPlaceholder) {
            showingPlaceholder = false
            textPane.text = ""
            textPane.foreground = JBColor.foreground()
        }
    }

    private fun updateSendButton() {
        val hasText = !showingPlaceholder && textPane.text.isNotBlank()
        sendButton.isEnabled = hasText && !isProcessing
    }

    private fun layoutComponents() {
        // Main container with modern rounded design
        val inputContainer = ModernInputContainer().apply {
            layout = BorderLayout()
        }

        // Text area in scroll pane with dynamic height
        val scrollPane = JBScrollPane(textPane).apply {
            border = JBUI.Borders.empty()
            isOpaque = false
            viewport.isOpaque = false
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
            preferredSize = Dimension(0, 70) // Min height
            maximumSize = Dimension(Int.MAX_VALUE, 150) // Max height
        }

        // Action bar with buttons
        val actionBar = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 8, 6, 8)

            // Left side - feature toggles and attach
            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                isOpaque = false
                add(attachButton)
                add(Box.createHorizontalStrut(6))
                add(thinkingToggle)
                add(contextToggle)
                add(autoAcceptToggle)
                add(Box.createHorizontalStrut(8))
                add(contextIndicator)
            }

            // Right side - send/stop/mic button
            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 0)).apply {
                isOpaque = false
                add(modelButton)
                add(Box.createHorizontalStrut(8))
                add(micButton)
                add(stopButton)
                add(sendButton)
            }

            add(leftPanel, BorderLayout.WEST)
            add(rightPanel, BorderLayout.EAST)
        }

        inputContainer.add(scrollPane, BorderLayout.CENTER)
        inputContainer.add(actionBar, BorderLayout.SOUTH)

        // Keyboard hint
        val hintPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyTop(4)

            add(JLabel("Enter").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.GRAY
            })
            add(JLabel("send").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.namedColor("Label.disabledForeground", JBColor(0x999999, 0x666666))
            })
            add(JLabel("Shift+Enter").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.GRAY
                border = JBUI.Borders.emptyLeft(8)
            })
            add(JLabel("new line").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.namedColor("Label.disabledForeground", JBColor(0x999999, 0x666666))
            })
        }

        val wrapper = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(inputContainer, BorderLayout.CENTER)
            
            val bottomPanel = JPanel(BorderLayout()).apply {
                isOpaque = false
                add(errorLabel, BorderLayout.NORTH)
                add(hintPanel, BorderLayout.SOUTH)
            }
            add(bottomPanel, BorderLayout.SOUTH)
        }

        add(wrapper, BorderLayout.CENTER)
    }

    /**
     * Set the selected model display
     */
    fun setSelectedModel(modelId: String) {
        val displayName = when {
            modelId.contains("sonnet") -> "Sonnet"
            modelId.contains("opus") -> "Opus"
            modelId.contains("haiku") -> "Haiku"
            else -> "Sonnet"
        }
        modelButton.text = displayName
    }

    /**
     * Update the context usage indicator
     */
    fun updateContextUsage(usedTokens: Int, maxTokens: Int) {
        val percentage = (usedTokens.toDouble() / maxTokens.toDouble()).coerceIn(0.0, 1.0)
        contextIndicator.usage = percentage
        contextIndicator.toolTipText = "Context usage: $usedTokens / $maxTokens tokens (${(percentage * 100).toInt()}%)"
        contextIndicator.repaint()
        
        if (percentage >= 1.0) {
            showContextLimitError("Context limit reached ($maxTokens tokens). Consider clearing the chat.")
        } else if (percentage >= 0.9) {
            showContextLimitError("Approaching context limit...")
        } else {
            errorLabel.isVisible = false
        }
    }

    fun showContextLimitError(message: String) {
        errorLabel.text = message
        errorLabel.isVisible = true
        revalidate()
        repaint()
    }

    /**
     * Beautiful circular progress indicator for context usage
     */
    private class ContextUsageCircle : JComponent() {
        var usage: Double = 0.0 // 0.0 to 1.0
        
        init {
            preferredSize = Dimension(18, 18)
        }
        
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            
            val size = 14
            val x = (width - size) / 2
            val y = (height - size) / 2
            
            // Background track
            g2.color = JBColor(Color(0, 0, 0, 15), Color(255, 255, 255, 15))
            g2.setStroke(BasicStroke(2.5f))
            g2.drawOval(x, y, size, size)
            
            // Usage arc
            val color = when {
                usage >= 1.0 -> JBColor.RED
                usage >= 0.8 -> JBColor.ORANGE
                else -> Color(155, 109, 255) // Claude Purple
            }
            
            g2.color = color
            val angle = -(usage * 360).toInt()
            g2.drawArc(x, y, size, size, 90, angle)
            
            g2.dispose()
        }
    }

    private fun showFileMentionPicker(initialQuery: String = "") {
        if (isShowingPopup && activePopup?.isDisposed == false) {
            activePopup?.cancel()
        }
        isShowingPopup = true

        val picker = FileMentionPicker(project, initialQuery) { relativePath, isDir ->
            insertFileMention(relativePath, isDir)
            if (!isDir) {
                activePopup?.cancel()
            }
        }

        val popup = JBPopupFactory.getInstance().createComponentPopupBuilder(picker, picker.searchField)
            .setFocusable(true)
            .setRequestFocus(true)
            .setResizable(true)
            .setMovable(true)
            .setCancelOnClickOutside(true)
            .addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
                override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                    isShowingPopup = false
                    activePopup = null
                }
            })
            .createPopup()

        activePopup = popup

        try {
            val caretRect = textPane.modelToView2D(textPane.caretPosition)?.bounds
            if (caretRect != null) {
                val point = Point(caretRect.x, caretRect.y + caretRect.height)
                SwingUtilities.convertPointToScreen(point, textPane)
                popup.showInScreenCoordinates(textPane, point)
            } else {
                popup.showUnderneathOf(textPane)
            }
        } catch (e: Exception) {
            popup.showUnderneathOf(textPane)
        }
    }

    /**
     * Searchable file picker component
     */
    private inner class FileMentionPicker(
        val project: Project,
        initialQuery: String,
        val onSelect: (String, Boolean) -> Unit
    ) : JPanel(BorderLayout()) {
        val searchField = com.intellij.ui.SearchTextField(false)
        val fileList = com.intellij.ui.components.JBList<String>()
        val listModel = DefaultListModel<String>()
        var searchJob: Job? = null

        init {
            preferredSize = Dimension(350, 400)
            background = JBColor.background()
            
            searchField.text = initialQuery
            searchField.addDocumentListener(object : DocumentListener {
                override fun insertUpdate(e: DocumentEvent) { updateResults() }
                override fun removeUpdate(e: DocumentEvent) { updateResults() }
                override fun changedUpdate(e: DocumentEvent) {}
            })

            fileList.model = listModel
            fileList.selectionMode = ListSelectionModel.SINGLE_SELECTION
            fileList.cellRenderer = object : DefaultListCellRenderer() {
                override fun getListCellRendererComponent(list: JList<*>?, value: Any?, index: Int, isSelected: Boolean, cellHasFocus: Boolean): Component {
                    val c = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                    if (c is JLabel) {
                        c.border = JBUI.Borders.empty(6, 12)
                        val text = value as? String ?: ""
                        if (text.endsWith("/")) {
                            c.icon = AllIcons.Nodes.Folder
                            c.foreground = JBColor.namedColor("Label.infoForeground", JBColor(0x9B6DFF, 0xB794F6)) // Claude Purple
                        } else {
                            c.icon = AllIcons.FileTypes.Text
                            c.foreground = JBColor.foreground()
                        }
                    }
                    return c
                }
            }
            
            fileList.addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        val index = fileList.locationToIndex(e.point)
                        if (index != -1) {
                            val selected = listModel.getElementAt(index)
                            val isDir = selected.endsWith("/")
                            onSelect(selected, isDir)
                            if (isDir) {
                                searchField.text = selected.removeSuffix("/")
                                updateResults()
                            }
                        }
                    }
                }
            })

            // Support Enter key for selection
            fileList.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    if (e.keyCode == KeyEvent.VK_ENTER) {
                        val selected = fileList.selectedValue
                        if (selected != null) {
                            val isDir = selected.endsWith("/")
                            onSelect(selected, isDir)
                            if (isDir) {
                                searchField.text = selected.removeSuffix("/")
                                updateResults()
                            }
                        }
                    }
                }
            })

            val header = JPanel(BorderLayout()).apply {
                isOpaque = false
                border = JBUI.Borders.empty(8)
                add(JLabel("Mention File or Folder (@)").apply {
                    font = font.deriveFont(Font.BOLD, 12f)
                    border = JBUI.Borders.emptyBottom(6)
                }, BorderLayout.NORTH)
                add(searchField, BorderLayout.CENTER)
            }

            // Keyboard navigation for search field to list
            searchField.textEditor.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    when (e.keyCode) {
                        KeyEvent.VK_DOWN -> {
                            if (fileList.model.size > 0) {
                                fileList.selectedIndex = (fileList.selectedIndex + 1) % fileList.model.size
                                fileList.ensureIndexIsVisible(fileList.selectedIndex)
                            }
                        }
                        KeyEvent.VK_UP -> {
                            if (fileList.model.size > 0) {
                                fileList.selectedIndex = (fileList.selectedIndex - 1 + fileList.model.size) % fileList.model.size
                                fileList.ensureIndexIsVisible(fileList.selectedIndex)
                            }
                        }
                        KeyEvent.VK_ENTER -> {
                            val selected = fileList.selectedValue
                            if (selected != null) {
                                val isDir = selected.endsWith("/")
                                onSelect(selected, isDir)
                                if (isDir) {
                                    searchField.text = selected.removeSuffix("/")
                                    updateResults()
                                }
                                e.consume()
                            }
                        }
                    }
                }
            })

            val scrollPane = JBScrollPane(fileList).apply {
                border = JBUI.Borders.customLine(JBColor.border(), 1, 0, 0, 0)
            }

            add(header, BorderLayout.NORTH)
            add(scrollPane, BorderLayout.CENTER)

            updateResults()
        }

        private fun updateResults() {
            val query = searchField.text
            searchJob?.cancel()
            searchJob = scope.launch {
                delay(150) // Debounce
                val files = try {
                    fileContextService.searchFiles(query, 30)
                } catch (e: Exception) {
                    emptyList()
                }

                withContext(Dispatchers.Main) {
                    listModel.clear()
                    files.forEach { listModel.addElement(it.name) }
                    if (!listModel.isEmpty) {
                        fileList.selectedIndex = 0
                    }
                }
            }
        }
    }

    private fun updateFileMentionPopup(query: String) {
        // Redundant with new picker
    }

    private fun showFileMentionPopup(query: String = "") {
        // Redundant with new picker
    }

    private class FileChip(val fullPath: String, displayName: String) : JPanel(BorderLayout()) {
        init {
            isOpaque = false
            val label = JLabel(displayName).apply {
                font = JBUI.Fonts.label(13f)
                foreground = Color(155, 109, 255) // Claude Purple
                border = JBUI.Borders.empty(1, 4)
            }
            
            val content = object : JPanel(BorderLayout()) {
                override fun paintComponent(g: Graphics) {
                    val g2 = g.create() as Graphics2D
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.color = Color(155, 109, 255, 30)
                    g2.fillRoundRect(0, 0, width, height, 8, 8)
                    g2.dispose()
                }
            }.apply {
                isOpaque = false
                border = JBUI.Borders.empty(1, 4)
                add(label, BorderLayout.CENTER)
            }
            
            add(content, BorderLayout.CENTER)
            border = JBUI.Borders.empty(0, 2)
            setAlignmentY(0.85f) // Adjust vertical alignment in text flow
        }
        
        override fun getPreferredSize(): Dimension {
            val d = super.getPreferredSize()
            return Dimension(d.width, 18)
        }
    }

    private fun insertFileMention(relativePath: String, isDir: Boolean = false) {
        if (showingPlaceholder) hidePlaceholder()
        
        val doc = textPane.styledDocument
        val caretPos = textPane.caretPosition
        
        // Find and remove the trigger character and search query
        var startPos = caretPos - 1
        while (startPos >= 0) {
            val char = doc.getText(startPos, 1)[0]
            if (char == '@') break
            if (char.isWhitespace()) break
            startPos--
        }
        
        if (startPos >= 0 && doc.getText(startPos, 1)[0] == '@') {
            doc.remove(startPos, caretPos - startPos)
            
            // Insert the chip
            textPane.caretPosition = startPos
            val chip = FileChip(relativePath, relativePath.substringAfterLast("/"))
            textPane.insertComponent(chip)
            
            // Add a space after if it's a file
            if (!isDir) {
                doc.insertString(textPane.caretPosition, " ", null)
            }
        }
    }

    private fun getFullText(): String {
        if (showingPlaceholder) return ""
        
        val doc = textPane.styledDocument
        val sb = StringBuilder()
        
        for (i in 0 until doc.length) {
            val element = doc.getCharacterElement(i)
            val attr = element.attributes
            val component = javax.swing.text.StyleConstants.getComponent(attr)
            
            if (component is FileChip) {
                sb.append("@${component.fullPath}")
            } else {
                sb.append(doc.getText(i, 1))
            }
        }
        return sb.toString()
    }

    private fun send() {
        if (showingPlaceholder) return
        val text = getFullText().trim()
        if (text.isNotEmpty()) {
            onSend(text)
            textPane.text = ""
            showPlaceholder()
        }
    }

    private fun showAttachMenu() {
        val basePath = project.basePath ?: ""

        val popup = JBPopupFactory.getInstance().createListPopup(
            object : BaseListPopupStep<String>(
                "Attach",
                listOf("Current File", "Selection", "Open Files")
            ) {
                override fun onChosen(selectedValue: String?, finalChoice: Boolean): PopupStep<*>? {
                    if (selectedValue != null && finalChoice) {
                        when (selectedValue) {
                            "Current File" -> {
                                fileContextService.getCurrentFile()?.let { file ->
                                    val relativePath = getRelativePath(file.path, basePath)
                                    insertFileMention(relativePath)
                                }
                            }
                            "Selection" -> {
                                fileContextService.getSelectedText()?.let { selection ->
                                    if (showingPlaceholder) hidePlaceholder()
                                    val doc = textPane.styledDocument
                                    doc.insertString(doc.length, "\n```\n$selection\n```\n", null)
                                }
                            }
                            "Open Files" -> {
                                val files = fileContextService.getOpenFiles()
                                files.forEach { file ->
                                    val relativePath = getRelativePath(file.path, basePath)
                                    insertFileMention(relativePath)
                                }
                            }
                        }
                    }
                    return FINAL_CHOICE
                }
            }
        )
        popup.showUnderneathOf(attachButton)
    }

    private fun getRelativePath(absolutePath: String, basePath: String): String {
        return if (basePath.isNotEmpty() && absolutePath.startsWith(basePath)) {
            absolutePath.removePrefix(basePath).removePrefix("/")
        } else {
            absolutePath.substringAfterLast("/")
        }
    }

    /**
     * Slash commands for quick actions
     */
    private data class SlashCommand(
        val name: String,
        val description: String,
        val action: () -> String  // Returns text to insert
    )

    private val slashCommands = listOf(
        SlashCommand("/explain", "Explain the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Explain this code:\n```\n$selection\n```" else "/explain "
        },
        SlashCommand("/fix", "Fix bugs in the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Fix any bugs in this code:\n```\n$selection\n```" else "/fix "
        },
        SlashCommand("/refactor", "Refactor the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Refactor this code to be cleaner and more maintainable:\n```\n$selection\n```" else "/refactor "
        },
        SlashCommand("/test", "Generate tests for the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Generate unit tests for this code:\n```\n$selection\n```" else "/test "
        },
        SlashCommand("/doc", "Generate documentation") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Generate documentation for this code:\n```\n$selection\n```" else "/doc "
        },
        SlashCommand("/optimize", "Optimize the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Optimize this code for performance:\n```\n$selection\n```" else "/optimize "
        },
        SlashCommand("/review", "Code review the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Review this code and suggest improvements:\n```\n$selection\n```" else "/review "
        },
        SlashCommand("/clear", "Clear the conversation") {
            "/clear"  // Special - will be handled in ClaudeMainPanel
        }
    )

    private fun updateSlashCommandPopup(query: String) {
        ApplicationManager.getApplication().invokeLater {
            if (!isShowingPopup) return@invokeLater
            activePopup?.cancel()
            showSlashCommandsPopup(query)
        }
    }

    private fun showSlashCommandsPopup(query: String = "") {
        if (isShowingPopup && activePopup?.isDisposed == false) {
            if (activePopup != null) activePopup?.cancel()
        }
        isShowingPopup = true

        val filteredCommands = if (query.isEmpty()) {
            slashCommands
        } else {
            slashCommands.filter { it.name.startsWith("/$query", ignoreCase = true) || it.name.startsWith(query, ignoreCase = true) }
        }

        if (filteredCommands.isEmpty()) {
            isShowingPopup = false
            return
        }

        val commandNames = filteredCommands.map { "${it.name} - ${it.description}" }

        val popup = JBPopupFactory.getInstance().createListPopup(
            object : BaseListPopupStep<String>("Commands", commandNames) {
                override fun onChosen(selectedValue: String?, finalChoice: Boolean): PopupStep<*>? {
                    if (selectedValue != null && finalChoice) {
                        val commandName = selectedValue.substringBefore(" - ")
                        val command = slashCommands.find { it.name == commandName }
                        if (command != null) {
                            SwingUtilities.invokeLater {
                                insertSlashCommand(command)
                            }
                        }
                    }
                    return FINAL_CHOICE
                }

                override fun canceled() {
                    isShowingPopup = false
                }
            }
        )

        activePopup = popup

        try {
            val caretRect = textPane.modelToView2D(textPane.caretPosition)?.bounds
            if (caretRect != null) {
                val point = Point(caretRect.x.toInt(), (caretRect.y + caretRect.height).toInt())
                SwingUtilities.convertPointToScreen(point, textPane)
                popup.showInScreenCoordinates(textPane, point)
            } else {
                popup.showUnderneathOf(textPane)
            }
        } catch (e: Exception) {
            popup.showUnderneathOf(textPane)
        }

        popup.addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
            override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                isShowingPopup = false
            }
        })
    }

    private fun insertSlashCommand(command: SlashCommand) {
        if (showingPlaceholder) hidePlaceholder()
        
        val textToAdd = command.action()
        
        // Replace the /command with the action text
        val doc = textPane.styledDocument
        val caretPos = textPane.caretPosition
        var startPos = caretPos - 1
        while (startPos >= 0) {
            if (doc.getText(startPos, 1) == "/") break
            startPos--
        }
        
        if (startPos >= 0) {
            doc.remove(startPos, caretPos - startPos)
            doc.insertString(startPos, textToAdd, null)
        }
        
        activePopup?.cancel()
    }

    fun setProcessing(processing: Boolean) {
        isProcessing = processing
        sendButton.isVisible = !processing
        stopButton.isVisible = processing
        textPane.isEnabled = !processing
        updateSendButton()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        textPane.isEnabled = enabled
        sendButton.isEnabled = enabled && !showingPlaceholder && textPane.text.isNotBlank()
        attachButton.isEnabled = enabled
    }

    fun focus() {
        textPane.requestFocusInWindow()
        if (showingPlaceholder) {
            hidePlaceholder()
        }
    }

    fun setText(text: String) {
        hidePlaceholder()
        textPane.text = text
        updateSendButton()
    }


    fun getText(): String = if (showingPlaceholder) "" else getFullText()
}

/**
 * Modern input container with rounded corners and subtle shadow
 */
class ModernInputContainer : JPanel() {
    private val cornerRadius = 16
    private val shadowSize = 2

    init {
        isOpaque = false
        border = JBUI.Borders.empty(shadowSize)
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        // Draw very subtle shadow
        val shadowColor = JBColor(Color(0, 0, 0, 8), Color(0, 0, 0, 35))
        g2.color = shadowColor
        g2.filterDetailShadow(this)

        // Draw background
        val bgColor = JBColor.namedColor("Editor.background", JBColor(0xFFFFFF, 0x2B2D30))
        g2.color = bgColor
        g2.fillRoundRect(shadowSize, shadowSize, width - shadowSize * 2 - 1, height - shadowSize * 2 - 1, cornerRadius, cornerRadius)

        // Draw hairline border
        val borderColor = if (hasFocus()) 
            JBColor(Color(0x9B6DFF), Color(0xB794F6)) 
        else 
            JBColor(Color(0xE0E0E0), Color(0x323232))
        
        g2.color = borderColor
        g2.setStroke(BasicStroke(if (hasFocus()) 1.2f else 1.0f))
        g2.drawRoundRect(shadowSize, shadowSize, width - shadowSize * 2 - 1, height - shadowSize * 2 - 1, cornerRadius, cornerRadius)

        g2.dispose()
    }

    private fun Graphics2D.filterDetailShadow(c: Component) {
        val shadowColor = JBColor(Color(0, 0, 0, 5), Color(0, 0, 0, 25))
        for (i in 0 until shadowSize) {
            color = shadowColor
            drawRoundRect(i, i, c.width - i * 2 - 1, c.height - i * 2 - 1, cornerRadius + i, cornerRadius + i)
        }
    }

    override fun getBackground(): Color {
        return JBColor.namedColor("TextField.background", JBColor(0xFFFFFF, 0x2B2D30))
    }
}


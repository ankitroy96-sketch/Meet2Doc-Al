package com.meet2doc.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : Activity() {
    private lateinit var titleInput: EditText
    private lateinit var notesInput: EditText
    private lateinit var statusText: TextView
    private lateinit var recordingsText: TextView
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var recording = false
    private val permissionRequest = 410
    private val exportRequest = 411
    private val prefs by lazy { getSharedPreferences("meet2doc", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        titleInput.setText(prefs.getString("title", "Team Meeting"))
        notesInput.setText(prefs.getString("notes", ""))
        refreshRecordings()
        statusText.text = "Ready • Your notes are stored on this device"
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 24)
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)

        val heading = TextView(this).apply {
            text = "Meet2Doc-AI"
            textSize = 28f
            setTextColor(0xFF123047.toInt())
            gravity = Gravity.CENTER_VERTICAL
        }
        content.addView(heading)
        content.addView(TextView(this).apply {
            text = "Offline-first meeting notes and minutes"
            textSize = 14f
            setTextColor(0xFF536575.toInt())
            setPadding(0, 4, 0, 18)
        })

        titleInput = EditText(this).apply {
            hint = "Meeting title"
            textSize = 16f
            singleLine = true
            setTextColor(0xFF172B3A.toInt())
            setHintTextColor(0xFF718096.toInt())
        }
        content.addView(titleInput, matchWidth())
        content.addView(section("MEETING AUDIO"))
        content.addView(actionButton("Start audio recording") { startAudioRecording() })
        content.addView(actionButton("Stop audio recording") { stopAudioRecording() })
        recordingsText = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF536575.toInt())
            setPadding(0, 8, 0, 12)
        }
        content.addView(recordingsText)

        content.addView(section("LIVE TRANSCRIPTION"))
        content.addView(TextView(this).apply {
            text = "Transcription uses your Android speech-recognition service. Offline operation depends on whether an offline language pack is installed and supported."
            textSize = 13f
            setTextColor(0xFF536575.toInt())
            setPadding(0, 0, 0, 8)
        })
        content.addView(actionButton("Start live transcription") { startTranscription() })
        content.addView(actionButton("Stop transcription") {
            speechRecognizer?.stopListening()
            statusText.text = "Transcription stopped"
        })

        content.addView(section("MEETING MINUTES"))
        notesInput = EditText(this).apply {
            hint = "Transcript, discussion points, decisions and action items..."
            textSize = 15f
            gravity = Gravity.TOP
            minLines = 9
            setPadding(12, 12, 12, 12)
            setTextColor(0xFF172B3A.toInt())
            setHintTextColor(0xFF718096.toInt())
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        content.addView(notesInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
        ))
        content.addView(actionButton("Save notes on this phone") {
            saveNotes()
            toast("Notes saved on this phone")
        })
        content.addView(actionButton("Export meeting minutes to Word (.docx)") {
            saveNotes()
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                putExtra(Intent.EXTRA_TITLE, safeFileName(titleInput.text.toString()) + ".docx")
            }
            startActivityForResult(intent, exportRequest)
        })

        statusText = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF176B55.toInt())
            setPadding(0, 18, 0, 8)
        }
        content.addView(statusText)
        content.addView(TextView(this).apply {
            text = "Privacy: recordings and notes remain in this app's local storage unless you export or share them."
            textSize = 12f
            setTextColor(0xFF718096.toInt())
            setPadding(0, 10, 0, 18)
        })

        page.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(page)
    }

    private fun section(label: String) = TextView(this).apply {
        text = label
        textSize = 12f
        setTextColor(0xFF087E8B.toInt())
        setPadding(0, 20, 0, 8)
        letterSpacing = 0.08f
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply {
            bottomMargin = dp(7)
        }
    }

    private fun matchWidth() = LinearLayout.LayoutParams(-1, dp(56))
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun hasMicPermission(): Boolean =
        Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestMicPermission() {
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), permissionRequest)
    }

    private fun startAudioRecording() {
        if (!hasMicPermission()) {
            requestMicPermission()
            statusText.text = "Allow microphone permission, then tap Start audio recording again."
            return
        }
        if (recording) return
        try {
            val dir = File(filesDir, "recordings").apply { mkdirs() }
            recordingFile = File(dir, "meeting_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
            recorder = r
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128000)
            r.setOutputFile(recordingFile!!.absolutePath)
            r.prepare()
            r.start()
            recording = true
            statusText.text = "Recording audio… Tap Stop audio recording when finished."
        } catch (e: Exception) {
            recorder?.release()
            recorder = null
            recording = false
            statusText.text = "Could not start recording: ${e.localizedMessage}"
        }
    }

    private fun stopAudioRecording() {
        if (!recording) {
            statusText.text = "No audio recording is running."
            return
        }
        try {
            recorder?.stop()
            statusText.text = "Audio saved locally: ${recordingFile?.name}"
        } catch (_: Exception) {
            statusText.text = "Recording was too short and could not be saved."
            recordingFile?.delete()
        } finally {
            recorder?.release()
            recorder = null
            recording = false
            refreshRecordings()
        }
    }

    private fun startTranscription() {
        if (!hasMicPermission()) {
            requestMicPermission()
            statusText.text = "Allow microphone permission, then start transcription again."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusText.text = "No speech-recognition service is available on this phone."
            return
        }
        try {
            speechRecognizer?.destroy()
            speechRecognizer = if (Build.VERSION.SDK_INT >= 31 &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { statusText.text = "Listening… Speak clearly." }
                override fun onBeginningOfSpeech() { statusText.text = "Speech detected…" }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { statusText.text = "Processing speech…" }
                override fun onError(error: Int) {
                    statusText.text = "Speech recognition stopped (code $error). Tap Start to try again."
                }
                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!words.isNullOrBlank()) {
                        val old = notesInput.text.toString()
                        notesInput.append((if (old.isBlank()) "" else "\n") + words)
                        saveNotes()
                    }
                    statusText.text = "Transcription received. Tap Start to continue."
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!partial.isNullOrBlank()) statusText.text = "Hearing: $partial"
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            statusText.text = "Could not start transcription: ${e.localizedMessage}"
        }
    }

    private fun refreshRecordings() {
        val dir = File(filesDir, "recordings")
        val names = dir.listFiles()?.sortedByDescending { it.lastModified() }?.map { it.name }.orEmpty()
        recordingsText.text = if (names.isEmpty()) "No recordings saved yet." else
            "Saved recordings (${names.size}):\n" + names.take(8).joinToString("\n")
    }

    private fun saveNotes() {
        prefs.edit()
            .putString("title", titleInput.text.toString())
            .putString("notes", notesInput.text.toString())
            .apply()
    }

    override fun onPause() {
        saveNotes()
        super.onPause()
    }

    @Deprecated("Deprecated Android callback retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == exportRequest && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(buildDocx()) }
                toast("Word document exported successfully")
            } catch (e: Exception) {
                toast("Export failed: ${e.localizedMessage}")
            }
        }
    }

    private fun buildDocx(): ByteArray {
        val title = titleInput.text.toString().ifBlank { "Meeting Minutes" }
        val body = notesInput.text.toString()
        val paragraphs = buildString {
            append("<w:p><w:pPr><w:pStyle w:val=\"Title\"/></w:pPr><w:r><w:t xml:space=\"preserve\">${xml(title)}</w:t></w:r></w:p>")
            append("<w:p><w:r><w:t>Generated by Meet2Doc-AI</w:t></w:r></w:p>")
            append("<w:p><w:r><w:t>${xml(java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(java.util.Date()))}</w:t></w:r></w:p>")
            body.split("\n").forEach { line ->
                append("<w:p><w:r><w:t xml:space=\"preserve\">${xml(line)}</w:t></w:r></w:p>")
            }
        }
        val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs<w:sectPr><w:pgSz w:w="12240" w:h="15840"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/></w:sectPr></w:body></w:document>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
            entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
            entry("word/document.xml", document)
        }
        return out.toByteArray()
    }

    private fun xml(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun safeFileName(value: String) =
        value.trim().ifBlank { "Meeting-Minutes" }.replace(Regex("[^A-Za-z0-9._-]+"), "_")

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        if (recording) {
            try { recorder?.stop() } catch (_: Exception) {}
            recorder?.release()
        }
        speechRecognizer?.destroy()
        super.onDestroy()
    }
}

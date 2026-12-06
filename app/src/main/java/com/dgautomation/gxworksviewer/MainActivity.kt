package com.dgautomation.gxworksviewer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.net.Uri

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var workspace: TextView
    private lateinit var contentArea: FrameLayout
    private var ladderView: LadderDiagramView? = null
    private var parsed: List<PlcInstruction> = emptyList()
    private var currentFile = "No file"
    private val bg = Color.rgb(15, 23, 42)
    private val panel = Color.rgb(30, 41, 59)
    private val cyan = Color.rgb(34, 211, 238)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        render()
        receiveFile(intent)
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(16, 12, 16, 10)
        }
        root.addView(TextView(this).apply {
            text = "DG AUTOMATION  /  GX WORKS VIEWER"
            setTextColor(Color.WHITE)
            textSize = 19f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 12)
        })
        status = TextView(this).apply {
            text = "READY • OPEN A PLC EXPORT"
            setTextColor(cyan)
            textSize = 12f
            setPadding(4, 6, 4, 10)
        }
        root.addView(status)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(makeButton("OPEN FILE") { openFile() }, LinearLayout.LayoutParams(0, 50, 1f).apply { marginEnd = 5 })
        actions.addView(makeButton("INSTRUCTIONS") { showInstructionList() }, LinearLayout.LayoutParams(0, 50, 1f).apply { marginStart = 5; marginEnd = 5 })
        actions.addView(makeButton("LADDER") { showLadder() }, LinearLayout.LayoutParams(0, 50, 1f).apply { marginStart = 5 })
        root.addView(actions)
        root.addView(TextView(this).apply {
            text = "PROGRAM WORKSPACE"
            setTextColor(cyan)
            textSize = 12f
            setPadding(4, 14, 4, 8)
        })
        contentArea = FrameLayout(this).apply { setBackgroundColor(panel) }
        workspace = TextView(this).apply {
            text = "No PLC program opened.\n\n1. Export the PLC program from Mitsubishi GX Works as CSV, TXT, LST or IL.\n2. Tap OPEN FILE and select the exported file.\n3. View the instruction list or Ladder diagram.\n\nNative .GXW/.GX3 project decoding is not implemented yet."
            setTextColor(Color.LTGRAY)
            textSize = 14f
            setLineSpacing(5f, 1f)
            setPadding(14, 14, 14, 18)
            setBackgroundColor(panel)
        }
        val scroll = ScrollView(this).apply { addView(workspace) }
        contentArea.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        root.addView(contentArea, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 9f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(8, 145, 178))
        setOnClickListener { action() }
    }

    private fun openFile() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(pick, 100)
    }

    private fun showText(value: String) {
        contentArea.removeAllViews()
        workspace = TextView(this).apply {
            text = value
            setTextColor(Color.LTGRAY)
            textSize = 13f
            setLineSpacing(4f, 1f)
            setPadding(14, 14, 14, 18)
            setBackgroundColor(panel)
        }
        contentArea.addView(ScrollView(this).apply { addView(workspace) }, FrameLayout.LayoutParams(-1, -1))
    }

    private fun loadUri(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) { }
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Cannot read selected file")
            if (bytes.size > 10 * 1024 * 1024) throw IllegalArgumentException("File exceeds 10 MB limit")
            parsed = PlcInstructionParser.parse(PlcInstructionParser.decode(bytes))
            currentFile = uri.lastPathSegment ?: "PLC export"
            status.text = "LOADED • ${parsed.size} INSTRUCTIONS"
            showInstructionList()
        } catch (e: Exception) {
            status.text = "IMPORT ERROR"
            showText("Could not read this file.\n${e.message ?: "Unknown error"}")
        }
    }

    private fun showInstructionList() {
        if (parsed.isEmpty()) {
            showText("No instructions found.\n\nSupported inputs: Mitsubishi GX Works CSV/TXT/LST/IL text exports. Check that the selected file contains instruction-list data.")
            return
        }
        val out = StringBuilder()
        out.append("FILE: ").append(currentFile).append("\n")
            .append("INSTRUCTIONS: ").append(parsed.size).append("\n\n")
            .append(String.format("%-5s %-10s %-18s %s\n", "STEP", "INSTR", "DEVICE", "COMMENT"))
            .append("────────────────────────────────────\n")
        parsed.take(5000).forEach {
            out.append(String.format("%-5s %-10s %-18s %s\n",
                it.step.take(5), it.mnemonic.take(10), it.operands.take(18), it.comment))
        }
        showText(out.toString())
    }

    private fun showLadder() {
        if (parsed.isEmpty()) {
            showText("Open a CSV/TXT/LST/IL export first to create a Ladder diagram.")
            return
        }
        contentArea.removeAllViews()
        ladderView = LadderDiagramView(this).apply { setInstructions(parsed) }
        contentArea.addView(ladderView, FrameLayout.LayoutParams(-1, -1))
        status.text = "LADDER PREVIEW • PINCH TO ZOOM • DRAG TO PAN"
    }

    private fun receiveFile(intent: Intent?) {
        if (intent == null) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33)
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        uri?.let { loadUri(it) }
    }

    @Deprecated("Legacy result callback used for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK) data?.data?.let { loadUri(it) }
    }
}

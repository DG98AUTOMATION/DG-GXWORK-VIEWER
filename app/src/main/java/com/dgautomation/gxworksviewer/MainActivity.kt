package com.dgautomation.gxworksviewer

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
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
    private var gxwProject: GxwProject? = null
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
            text = "Open a native .GXW project or a CSV/TXT/LST/IL instruction export.\n\nGXW project container and program tree inspection are supported in this build. Native POU instruction decoding and verified Ladder rendering are being developed."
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
            if (bytes.size > 30 * 1024 * 1024) throw IllegalArgumentException("File exceeds 30 MB limit")
            currentFile = uri.lastPathSegment ?: "PLC project"
            if (bytes.size >= 8 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
                bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()) {
                gxwProject = GxwProjectParser.parse(bytes)
                parsed = emptyList()
                status.text = "GXW PROJECT • " + (gxwProject?.programs?.size ?: 0) + " PROGRAMS"
                showGxwProject()
                return
            }
            gxwProject = null
            parsed = PlcInstructionParser.parse(PlcInstructionParser.decode(bytes))
            currentFile = uri.lastPathSegment ?: "PLC export"
            status.text = "LOADED • ${parsed.size} INSTRUCTIONS"
            showInstructionList()
        } catch (e: Exception) {
            status.text = "IMPORT ERROR"
            showText("Could not read this file.\n${e.message ?: "Unknown error"}")
        }
    }

    private fun showGxwProject() {\n        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val project = gxwProject ?: return
        val out = StringBuilder()
        out.append("GX WORKS PROJECT\n")
            .append("PROJECT: ").append(project.name).append("\n")
            .append("CPU: ").append(project.cpu).append("\n")
            .append("CONTAINER DATA: ").append(project.rawProjectData / 1024).append(" KB\n")
            .append("PROJECT OBJECTS: ").append(project.files.size).append("\n")
            .append("PROGRAMS: ").append(project.programs.size).append("\n\n")
            .append("PROGRAM TREE\n")
        project.programs.forEachIndexed { index, item ->
            out.append(String.format("%02d", index + 1)).append("  ")
                .append(item.name.removeSuffix(".Program.pou"))
                .append("  • ").append(item.size).append(" bytes\n")
        }
        out.append("\nPROJECT FILES\n")
        project.files.forEach { item ->
            out.append(item.name).append("  (").append(item.size).append(" bytes)\n")
        }
        showText(out.toString())
    }

    private fun showInstructionList() {\n        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        gxwProject?.let { project ->
            val out = StringBuilder("PROJECT: " + project.name + "\nCPU: " + project.cpu + "\n\nPROGRAMS\n")
            project.programs.forEach { out.append("• ").append(it.name.removeSuffix(".Program.pou")).append("  (").append(it.size).append(" bytes)\n") }
            showText(out.toString())
            return
        }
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

    private fun showLadder() {\n        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (gxwProject != null && parsed.isEmpty()) {
            showText("GXW project structure is recognized.\n\nThe native POU/Ladder instruction decoder is the next implementation stage. The project contains program objects, but the binary instruction records are not yet translated into a verified Ladder diagram.")
            return
        }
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

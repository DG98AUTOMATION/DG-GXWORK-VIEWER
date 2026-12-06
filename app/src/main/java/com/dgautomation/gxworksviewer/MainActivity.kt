package com.dgautomation.gxworksviewer

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.net.Uri

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var workspace: TextView
    private lateinit var contentArea: FrameLayout
    private lateinit var projectPane: LinearLayout
    private var ladderView: LadderDiagramView? = null
    private var parsed: List<PlcInstruction> = emptyList()
    private var currentFile = "No file"
    private var gxwProject: GxwProject? = null
    private val bg = Color.rgb(15, 23, 42)
    private val panel = Color.rgb(30, 41, 59)
    private val cyan = Color.rgb(34, 211, 238)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hide Android status bar while keeping the bottom navigation bar visible.
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        render()
        receiveFile(intent)
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 2, 12, 2)
            setBackgroundColor(Color.rgb(23, 37, 62))
            addView(TextView(this@MainActivity).apply {
                text = "DG  GX WORKS VIEWER"
                setTextColor(Color.WHITE); textSize = 17f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(0, 42, 1f))
            addView(TextView(this@MainActivity).apply {
                text = "MITSUBISHI PLC  •  MOBILE"
                setTextColor(cyan); textSize = 10f
                gravity = Gravity.CENTER_VERTICAL
            })
        })
        val menuStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(5, 0, 5, 0)
            setBackgroundColor(Color.rgb(226, 232, 240))
        }
        listOf("File", "Edit", "View", "Project", "PLC", "Debug", "Tools", "Window", "Help").forEach { label ->
            menuStrip.addView(TextView(this).apply {
                text = label; setTextColor(Color.rgb(30, 41, 59))
                textSize = 11f; gravity = Gravity.CENTER
                setPadding(10, 0, 10, 0)
            }, LinearLayout.LayoutParams(-2, 32))
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(menuStrip)
        })
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(6, 5, 6, 5)
            setBackgroundColor(Color.rgb(203, 213, 225))
        }
        toolbar.addView(makeButton("OPEN FILE") { openFile() },
            LinearLayout.LayoutParams(104, 42).apply { marginEnd = 6 })
        toolbar.addView(makeButton("INSTRUCTION LIST") { showInstructionList() },
            LinearLayout.LayoutParams(142, 42).apply { marginEnd = 6 })
        toolbar.addView(makeButton("LADDER VIEW") { showLadder() },
            LinearLayout.LayoutParams(116, 42).apply { marginEnd = 6 })
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(toolbar)
        })
        status = TextView(this).apply {
            text = "READY  •  OPEN A GX WORKS PROJECT OR INSTRUCTION EXPORT"
            setTextColor(cyan); textSize = 10f
            setPadding(10, 5, 10, 5)
            setBackgroundColor(Color.rgb(30, 41, 59))
        }
        val workArea = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(bg)
        }
        projectPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 8, 8, 8)
            setBackgroundColor(Color.rgb(30, 41, 59))
            addView(TextView(this@MainActivity).apply {
                text = "PROJECT"; setTextColor(cyan); textSize = 11f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(4, 4, 4, 8)
            })
            addView(TextView(this@MainActivity).apply {
                text = "No project loaded"; setTextColor(Color.LTGRAY)
                textSize = 11f; setPadding(4, 4, 4, 4)
            })
        }
        workArea.addView(ScrollView(this).apply {
            isFillViewport = true; addView(projectPane)
        }, LinearLayout.LayoutParams(154, -1))
        workArea.addView(View(this).apply {
            setBackgroundColor(Color.rgb(71, 85, 105))
        }, LinearLayout.LayoutParams(1, -1))
        contentArea = FrameLayout(this).apply { setBackgroundColor(panel) }
        workspace = TextView(this).apply {
            text = "Open a native .GXW project or a CSV/TXT/LST/IL instruction export.\n\nThe project tree appears on the left. Select a program, then open its Ladder or instruction list."
            setTextColor(Color.LTGRAY); textSize = 13f
            setLineSpacing(4f, 1f); setPadding(12, 12, 12, 16)
            setBackgroundColor(panel)
        }
        contentArea.addView(ScrollView(this).apply { addView(workspace) },
            FrameLayout.LayoutParams(-1, -1))
        workArea.addView(contentArea, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(workArea, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(status)
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 11f; isAllCaps = false
        minHeight = 42; minimumHeight = 42
        setPadding(8, 0, 8, 0)
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(8, 116, 150))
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

    private fun showGxwProject() {
        val project = gxwProject ?: return
        projectPane.removeAllViews()
        projectPane.addView(TextView(this).apply {
            text = "PROJECT TREE"; setTextColor(cyan); textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(4, 4, 4, 10)
        })
        projectPane.addView(TextView(this).apply {
            text = project.name; setTextColor(Color.WHITE); textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(4, 4, 4, 8)
        })
        project.programs.forEach { item ->
            val programName = item.name.removeSuffix(".Program.pou")
            projectPane.addView(makeButton(programName) {
                try {
                    parsed = GxwNativeLadderDecoder.decode(item.data)
                    currentFile = item.name
                    status.text = "GXW LADDER  •  $programName  •  ${parsed.size} RECORDS"
                    showLadder()
                } catch (e: Exception) {
                    status.text = "GXW LADDER DECODE ERROR"
                    showText("Could not decode native Ladder for $programName.\\n\\n${e.message ?: "Unknown format error"}")
                }
            }, LinearLayout.LayoutParams(-1, 42).apply { bottomMargin = 4 })
        }
        contentArea.removeAllViews()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 18)
            setBackgroundColor(panel)
        }
        list.addView(TextView(this).apply {
            text = "GX WORKS PROJECT\nPROJECT: ${project.name}\nCPU: ${project.cpu}\nPROGRAMS: ${project.programs.size}"
            setTextColor(Color.WHITE)
            textSize = 15f
            setLineSpacing(5f, 1f)
            setPadding(2, 2, 2, 16)
        })
        list.addView(TextView(this).apply {
            text = "SELECT A PROGRAM TO OPEN ITS NATIVE LADDER"
            setTextColor(cyan)
            textSize = 12f
            setPadding(2, 8, 2, 10)
        })
        project.programs.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 4, 0, 8)
            }
            row.addView(TextView(this).apply {
                text = "${index + 1}. ${item.name.removeSuffix(".Program.pou")}  •  ${item.size} bytes"
                setTextColor(Color.LTGRAY)
                textSize = 13f
                setPadding(2, 4, 2, 5)
            })
            row.addView(makeButton("OPEN LADDER  •  ${item.name.removeSuffix(".Program.pou")}") {
                try {
                    parsed = GxwNativeLadderDecoder.decode(item.data)
                    currentFile = item.name
                    status.text = "GXW LADDER • ${item.name.removeSuffix(".Program.pou")} • ${parsed.size} RECORDS"
                    showLadder()
                } catch (e: Exception) {
                    status.text = "GXW LADDER DECODE ERROR"
                    showText("Could not decode native Ladder for ${item.name}.\n\n${e.message ?: "Unknown format error"}")
                }
            }, LinearLayout.LayoutParams(-1, 48))
            row.addView(makeButton("VIEW DECODED INSTRUCTIONS") {
                try {
                    parsed = GxwNativeLadderDecoder.decode(item.data)
                    currentFile = item.name
                    status.text = "GXW PROGRAM • ${parsed.size} RECORDS"
                    showInstructionList()
                } catch (e: Exception) {
                    showText("Could not decode native program: ${e.message ?: "Unknown format error"}")
                }
            }, LinearLayout.LayoutParams(-1, 44))
            list.addView(row)
        }
        list.addView(TextView(this).apply {
            text = "PROJECT OBJECTS: ${project.files.size}  •  CONTAINER DATA: ${project.rawProjectData / 1024} KB"
            setTextColor(Color.GRAY)
            textSize = 11f
            setPadding(2, 14, 2, 6)
        })
        contentArea.addView(ScrollView(this).apply { addView(list) }, FrameLayout.LayoutParams(-1, -1))
    }

    private fun showInstructionList() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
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

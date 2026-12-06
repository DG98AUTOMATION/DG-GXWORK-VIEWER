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
            setBackgroundColor(Color.rgb(214, 219, 225))
        }
        // Compact GX Works2-style title bar. Keep only project open; remove desktop menu/tool strips.
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 0, 8, 0)
            setBackgroundColor(Color.rgb(44, 72, 105))
            addView(TextView(this@MainActivity).apply {
                text = "DG GX Works Viewer"
                setTextColor(Color.WHITE); textSize = 16f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(0, 42, 1f))
            addView(makeButton("OPEN") { openFile() }, LinearLayout.LayoutParams(66, 34))
            addView(makeButton("FIT") { ladderView?.fitToView() }, LinearLayout.LayoutParams(54, 34).apply { leftMargin = 4 })
            addView(makeButton("−") { ladderView?.zoomOut() }, LinearLayout.LayoutParams(42, 34).apply { leftMargin = 4 })
            addView(makeButton("+") { ladderView?.zoomIn() }, LinearLayout.LayoutParams(42, 34).apply { leftMargin = 4 })
        })
        // GX Works2 desktop-style menu bar.
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(5, 0, 5, 0)
            setBackgroundColor(Color.rgb(238, 241, 245))
            listOf("Project", "Edit", "Find/Replace", "Compile", "View", "Online", "Debug", "Diagnostics", "Tool", "Window", "Help").forEach { name ->
                addView(TextView(this@MainActivity).apply {
                    text = name
                    textSize = 10f
                    setTextColor(Color.rgb(35, 45, 58))
                    setPadding(7, 7, 7, 7)
                })
            }
        })
        // Compact command strip following the GX Works2 toolbar hierarchy.
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.rgb(226, 231, 237))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(4, 3, 4, 3)
                listOf("New", "Open", "Save", "Cut", "Copy", "Paste", "Undo", "Redo", "Read", "Write", "Monitor", "Zoom +", "Zoom −", "Fit").forEach { name ->
                    addView(TextView(this@MainActivity).apply {
                        text = name
                        textSize = 10f
                        setTextColor(Color.rgb(35, 55, 75))
                        gravity = Gravity.CENTER
                        setPadding(9, 7, 9, 7)
                        setBackgroundColor(Color.rgb(245, 247, 249))
                    }, LinearLayout.LayoutParams(-2, 32).apply { rightMargin = 3 })
                }
            })
        })
        status = TextView(this).apply {
            text = "READY  •  OPEN GX WORKS PROJECT"
            setTextColor(Color.rgb(35, 55, 75)); textSize = 10f
            setPadding(9, 4, 9, 4)
            setBackgroundColor(Color.rgb(230, 234, 239))
        }
        val workArea = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(190, 197, 205))
        }
        projectPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(5, 5, 5, 5)
            setBackgroundColor(Color.rgb(235, 238, 242))
            addView(TextView(this@MainActivity).apply {
                text = "PROJECT"
                setTextColor(Color.rgb(35, 55, 75)); textSize = 11f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(5, 5, 4, 9)
                setBackgroundColor(Color.rgb(215, 222, 230))
            })
            addView(TextView(this@MainActivity).apply {
                text = "No project loaded"; setTextColor(Color.DKGRAY)
                textSize = 11f; setPadding(7, 8, 4, 4)
            })
        }
        workArea.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(projectPane)
        }, LinearLayout.LayoutParams(148, -1))
        workArea.addView(View(this).apply {
            setBackgroundColor(Color.rgb(150, 158, 168))
        }, LinearLayout.LayoutParams(1, -1))
        contentArea = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        workspace = TextView(this).apply {
            text = "Mở project GX Works2 ở nút OPEN.\n\nChọn chương trình trong cây PROJECT để xem Ladder."
            setTextColor(Color.rgb(45, 55, 65)); textSize = 13f
            setLineSpacing(4f, 1f); setPadding(14, 14, 14, 16)
            setBackgroundColor(Color.WHITE)
        }
        contentArea.addView(ScrollView(this).apply { addView(workspace) },
            FrameLayout.LayoutParams(-1, -1))
        workArea.addView(contentArea, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(workArea, LinearLayout.LayoutParams(-1, 0, 1f))
        // GX Works2-style docked lower pane.
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(239, 242, 246))
            addView(View(this@MainActivity).apply { setBackgroundColor(Color.rgb(155, 164, 174)) },
                LinearLayout.LayoutParams(-1, 1))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                listOf("Cross Reference", "Find", "Output", "Compile Result").forEach { tab ->
                    addView(TextView(this@MainActivity).apply {
                        text = tab
                        textSize = 9.5f
                        setTextColor(Color.rgb(45, 60, 78))
                        setPadding(10, 5, 10, 5)
                    })
                }
            })
        }, LinearLayout.LayoutParams(-1, 27))
        root.addView(status)
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 10f; isAllCaps = false
        minHeight = 32; minimumHeight = 32
        setPadding(6, 0, 6, 0)
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(67, 95, 125))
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
            setBackgroundColor(Color.WHITE)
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

    private data class ProjectTreeGroup(val title: String, val files: List<GxwProjectFile>)

    private fun projectGroups(project: GxwProject): List<ProjectTreeGroup> {
        val remaining = project.files.toMutableList()
        val groups = mutableListOf<ProjectTreeGroup>()
        fun take(title: String, predicate: (GxwProjectFile) -> Boolean) {
            val matched = remaining.filter(predicate)
            if (matched.isNotEmpty()) {
                groups.add(ProjectTreeGroup(title, matched))
                remaining.removeAll(matched.toSet())
            }
        }
        // Build the tree from objects actually present in the GXW index. Never
        // synthesize missing folders or pretend every project has every object type.
        take("PROGRAMS", { it.name.endsWith(".Program.pou", true) })
        take("PARAMETERS", { it.name.contains("parameter", true) || it.name.contains("param", true) })
        take("LABELS", { it.name.contains("label", true) })
        take("DEVICE / MEMORY", { it.name.contains("device", true) || it.name.contains("memory", true) })
        take("COMMENTS", { it.name.contains("comment", true) })
        take("NETWORK / MODULE", {
            it.name.contains("network", true) || it.name.contains("module", true) ||
                it.name.contains("ethernet", true) || it.name.contains("cc-link", true)
        })
        if (remaining.isNotEmpty()) groups.add(ProjectTreeGroup("OTHER PROJECT OBJECTS", remaining))
        return groups
    }

    private fun showGxwProject() {
        val project = gxwProject ?: return
        projectPane.removeAllViews()
        projectPane.orientation = LinearLayout.VERTICAL
        projectPane.addView(TextView(this).apply {
            text = "PROJECT TREE"
            setTextColor(Color.rgb(35, 55, 75)); textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(5, 7, 4, 9)
            setBackgroundColor(Color.rgb(215, 222, 230))
        })
        val rootNode = TextView(this).apply {
            text = "▾  ${project.name}"
            setTextColor(Color.rgb(25, 45, 65)); textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(5, 10, 3, 8)
        }
        projectPane.addView(rootNode)
        val groups = projectGroups(project)
        groups.forEach { group ->
            val groupHeader = TextView(this).apply {
                text = "▾  ${group.title}  (${group.files.size})"
                setTextColor(Color.rgb(45, 65, 85)); textSize = 10f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(12, 9, 3, 7)
                setBackgroundColor(Color.rgb(225, 230, 236))
            }
            val children = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            group.files.forEach { item ->
                val isProgram = item.name.endsWith(".Program.pou", true)
                val displayName = item.name.removeSuffix(".Program.pou")
                val node = TextView(this).apply {
                    text = (if (isProgram) "▣  " else "▤  ") + displayName
                    setTextColor(if (isProgram) Color.rgb(20, 70, 130) else Color.rgb(55, 65, 75))
                    textSize = 10.5f
                    setPadding(22, 8, 4, 8)
                    isClickable = true
                    setOnClickListener {
                        if (isProgram) openProjectObject(item)
                        else showProjectObject(item)
                    }
                }
                children.addView(node)
            }
            groupHeader.setOnClickListener {
                children.visibility = if (children.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                groupHeader.text = (if (children.visibility == View.VISIBLE) "▾  " else "▸  ") +
                    "${group.title}  (${group.files.size})"
            }
            projectPane.addView(groupHeader)
            projectPane.addView(children)
        }

        contentArea.removeAllViews()
        val summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 16, 18, 16)
            setBackgroundColor(Color.WHITE)
        }
        summary.addView(TextView(this).apply {
            text = project.name
            setTextColor(Color.rgb(35, 55, 75)); textSize = 19f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        summary.addView(TextView(this).apply {
            text = "CPU: ${project.cpu}\nPROJECT OBJECTS: ${project.files.size}\nPROGRAMS: ${project.programs.size}\n\nChọn từng nhánh trong cây PROJECT để mở chương trình hoặc xem thông tin đối tượng."
            setTextColor(Color.rgb(55, 65, 75)); textSize = 13f
            setLineSpacing(5f, 1f); setPadding(0, 12, 0, 0)
        })
        contentArea.addView(summary, FrameLayout.LayoutParams(-1, -1))
    }

    private fun openProjectObject(item: GxwProjectFile) {
        val programName = item.name.removeSuffix(".Program.pou")
        try {
            parsed = GxwNativeLadderDecoder.decode(item.data)
            currentFile = item.name
            status.text = "GXW LADDER • $programName • ${parsed.size} RECORDS"
            showLadder()
        } catch (e: Exception) {
            status.text = "GXW LADDER DECODE ERROR"
            showText("Could not decode native Ladder for $programName.\n\n${e.message ?: "Unknown format error"}")
        }
    }

    private fun showProjectObject(item: GxwProjectFile) {
        val bytes = item.data
        val printable = if (bytes.isNotEmpty()) {
            bytes.toString(Charsets.UTF_8).filter { it == '\n' || it == '\r' || it == '\t' || it >= ' ' }
                .take(5000).trim()
        } else ""
        val details = buildString {
            append("PROJECT OBJECT\n\n")
            append("Name: ${item.name}\n")
            append("Object ID: ${item.id}\n")
            append("Type: ${item.extension}\n")
            append("Size: ${item.size} bytes\n\n")
            append("This object is present in the GXW project index.")
            if (printable.isNotBlank()) append("\n\nTEXT PREVIEW\n").append(printable)
            else append("\n\nNo readable text preview is available for this binary object.")
        }
        status.text = "PROJECT OBJECT • ${item.name}"
        showText(details)
    }

    private fun showInstructionList() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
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

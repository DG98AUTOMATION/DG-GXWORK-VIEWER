package com.dgautomation.gxworksviewer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var workspace: TextView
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
            setPadding(18, 18, 18, 12)
        }
        root.addView(TextView(this).apply {
            text = "DG AUTOMATION\nGX WORKS VIEWER"
            setTextColor(Color.WHITE)
            textSize = 23f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 18)
        })
        status = TextView(this).apply {
            text = "READY • OPEN A PLC FILE"
            setTextColor(cyan)
            textSize = 12f
            setPadding(4, 8, 4, 14)
        }
        root.addView(status)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(makeButton("OPEN PROJECT") { openFile() }, LinearLayout.LayoutParams(0, 54, 1f).apply { marginEnd = 6 })
        row.addView(makeButton("LADDER VIEW") { status.text = "Import a CSV/TXT/LST instruction export first." }, LinearLayout.LayoutParams(0, 54, 1f).apply { marginStart = 6 })
        root.addView(row)
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 14, 0, 12) }
        listOf("HOME", "PROJECT", "DEVICE", "SETTINGS").forEach { label ->
            nav.addView(makeButton(label) { status.text = "$label • MODULE UNDER DEVELOPMENT" },
                LinearLayout.LayoutParams(0, 46, 1f).apply { marginEnd = 3 })
        }
        root.addView(nav)
        root.addView(TextView(this).apply {
            text = "WORKSPACE"
            setTextColor(cyan)
            textSize = 13f
            setPadding(4, 14, 4, 8)
        })
        workspace = TextView(this).apply {
            text = "No PLC program opened.\n\nSupported import formats are planned: CSV, TXT, LST and IL exports from Mitsubishi GX Works.\n\nNative GXW/GX3 decoding is under investigation and is not yet claimed."
            setTextColor(Color.LTGRAY)
            textSize = 14f
            setPadding(16, 16, 16, 16)
            setBackgroundColor(panel)
        }
        root.addView(workspace, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 10f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(8, 145, 178))
        setOnClickListener { action() }
    }

    private fun openFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, 100)
    }

    private fun receiveFile(intent: Intent?) {
        if (intent == null) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33)
                intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        uri?.let {
            status.text = "FILE RECEIVED"
            workspace.text = "Selected file URI:\n$it\n\nFile decoding will be handled by the import/parser module."
        }
    }

    @Deprecated("Legacy result callback used for broad compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                status.text = "FILE OPENED"
                workspace.text = "Selected file URI:\n$uri\n\nImport pipeline is the next implementation stage."
            }
        }
    }
}

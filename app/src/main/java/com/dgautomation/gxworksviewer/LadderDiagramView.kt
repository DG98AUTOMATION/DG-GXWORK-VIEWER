package com.dgautomation.gxworksviewer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min

class LadderDiagramView(context: Context) : View(context) {
    private val wire = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(148, 163, 184); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val active = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 211, 238); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 24f; style = Paint.Style.FILL }
    private val muted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(148, 163, 184); textSize = 17f }
    private var instructions: List<PlcInstruction> = emptyList()
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            scale = (scale * detector.scaleFactor).coerceIn(0.45f, 3.5f)
            invalidate()
            return true
        }
    })

    fun setInstructions(value: List<PlcInstruction>) {
        instructions = value
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(15, 23, 42))
        if (instructions.isEmpty()) {
            canvas.drawText("No ladder instructions", 32f, 54f, label)
            return
        }
        val logic = instructions.filter { it.mnemonic in PlcInstructionParser.LADDER_MNEMONICS }
        val groups = mutableListOf<MutableList<PlcInstruction>>()
        var rung = mutableListOf<PlcInstruction>()
        logic.forEach { ins ->
            if (ins.mnemonic == "LD" || ins.mnemonic == "LDI" || ins.mnemonic == "LDP" || ins.mnemonic == "LDF") {
                if (rung.isNotEmpty()) groups.add(rung)
                rung = mutableListOf()
            }
            rung.add(ins)
            if (ins.mnemonic == "OUT" || ins.mnemonic == "OUTI" || ins.mnemonic == "SET" || ins.mnemonic == "RST") {
                groups.add(rung)
                rung = mutableListOf()
            }
        }
        if (rung.isNotEmpty()) groups.add(rung)
        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)
        val left = 54f
        val right = max(width.toFloat() - 54f, 700f)
        val rowHeight = 132f
        groups.forEachIndexed { index, row ->
            val y = 62f + index * rowHeight
            canvas.drawText(String.format("%03d", index + 1), 8f, y + 7f, muted)
            canvas.drawLine(left, y, left + 35f, y, wire)
            canvas.drawLine(right - 35f, y, right, y, wire)
            canvas.drawLine(left, y - 22f, left, y + 22f, wire)
            canvas.drawLine(right, y - 22f, right, y + 22f, wire)
            val logicParts = row.filter { it.mnemonic !in setOf("OUT", "OUTI", "SET", "RST") }
            val output = row.lastOrNull { it.mnemonic in setOf("OUT", "OUTI", "SET", "RST") }
            val count = max(logicParts.size, 1)
            val step = (right - left - 210f) / (count + 1)
            logicParts.forEachIndexed { i, ins ->
                val x = left + 70f + i * step
                canvas.drawLine(x - 35f, y, x - 9f, y, wire)
                canvas.drawLine(x - 9f, y - 19f, x - 9f, y + 19f, active)
                canvas.drawLine(x + 9f, y - 19f, x + 9f, y + 19f, active)
                canvas.drawLine(x + 9f, y, x + 35f, y, wire)
                if (ins.mnemonic in setOf("LDI", "ANI", "ORI", "ANDI")) {
                    canvas.drawLine(x - 14f, y + 20f, x + 14f, y - 20f, active)
                }
                canvas.drawText(ins.operands.take(18), x - 34f, y - 29f, muted)
                canvas.drawText(ins.mnemonic, x - 24f, y + 43f, muted)
            }
            val outX = right - 95f
            canvas.drawLine(if (logicParts.isEmpty()) left + 35f else right - 175f, y, outX - 22f, y, wire)
            if (output != null) {
                canvas.drawCircle(outX, y, 22f, active)
                canvas.drawText(output.operands.take(15), outX - 34f, y - 31f, muted)
                canvas.drawText(output.mnemonic, outX - 25f, y + 48f, muted)
            } else {
                canvas.drawText("—", outX, y + 8f, label)
            }
            canvas.drawText("Step " + row.firstOrNull()?.step.orEmpty(), left, y + 70f, muted)
        }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        detector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = true
            }
            MotionEvent.ACTION_MOVE -> if (dragging && !detector.isInProgress) {
                offsetX += event.x - lastX
                offsetY += event.y - lastY
                invalidate()
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

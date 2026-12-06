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

/**
 * Instruction-list to Ladder renderer.
 * OR/ORI/ORP/ORF start a parallel leg; LD starts a new rung.
 * Unsupported non-contact instructions are intentionally not drawn as contacts.
 */
class LadderDiagramView(context: Context) : View(context) {
    private data class Rung(
        val branches: MutableList<MutableList<PlcInstruction>> = mutableListOf(mutableListOf()),
        var output: PlcInstruction? = null,
        val step: String = ""
    )

    private val rail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(148, 163, 184); strokeWidth = 3f; style = Paint.Style.STROKE
    }
    private val contact = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(34, 211, 238); strokeWidth = 3.5f; style = Paint.Style.STROKE
    }
    private val coil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(74, 222, 128); strokeWidth = 3.5f; style = Paint.Style.STROKE
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 23f; style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(203, 213, 225); textSize = 17f; style = Paint.Style.FILL
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(148, 163, 184); textSize = 14f; style = Paint.Style.FILL
    }

    private var instructions: List<PlcInstruction> = emptyList()
    private var rungs: List<Rung> = emptyList()
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val old = scale
            scale = (scale * detector.scaleFactor).coerceIn(0.4f, 3.5f)
            val ratio = scale / old
            offsetX = detector.focusX - (detector.focusX - offsetX) * ratio
            offsetY = detector.focusY - (detector.focusY - offsetY) * ratio
            invalidate()
            return true
        }
    })

    fun setInstructions(value: List<PlcInstruction>) {
        instructions = value
        rungs = buildRungs(value)
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        invalidate()
    }

    private fun buildRungs(source: List<PlcInstruction>): List<Rung> {
        val result = mutableListOf<Rung>()
        var current: Rung? = null
        val loadOps = setOf("LD", "LDI", "LDP", "LDF")
        val branchOps = setOf("OR", "ORI", "ORP", "ORF")
        val outputOps = setOf("OUT", "OUTI", "SET", "RST")
        val contactOps = setOf("LD", "LDI", "LDP", "LDF", "AND", "ANI", "ANDP", "ANDF", "OR", "ORI", "ORP", "ORF")

        source.forEach { ins ->
            val op = ins.mnemonic.uppercase()
            if (op in loadOps) {
                if (current != null && (current!!.branches.any { it.isNotEmpty() } || current!!.output != null)) {
                    result.add(current!!)
                }
                current = Rung(step = ins.step)
                current!!.branches[0].add(ins)
            } else if (op in branchOps) {
                if (current == null) current = Rung(step = ins.step)
                current!!.branches.add(mutableListOf(ins))
            } else if (op in outputOps) {
                if (current == null) current = Rung(step = ins.step)
                current!!.output = ins
                result.add(current!!)
                current = null
            } else if (op in contactOps) {
                if (current == null) current = Rung(step = ins.step)
                current!!.branches.last().add(ins)
            }
        }
        if (current != null && (current!!.branches.any { it.isNotEmpty() } || current!!.output != null)) result.add(current!!)
        return result
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(15, 23, 42))
        if (instructions.isEmpty() || rungs.isEmpty()) {
            canvas.drawText("No supported Ladder instructions", 24f, 48f, titlePaint)
            canvas.drawText("Load a GX Works IL / CSV / TXT export containing LD, AND, OR and OUT instructions.", 24f, 78f, textPaint)
            return
        }

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)

        val left = 52f
        val right = max(width.toFloat() - 52f, 820f)
        val rungGap = 184f
        val branchGap = 48f
        canvas.drawText("LADDER DIAGRAM", left, 28f, titlePaint)
        canvas.drawText("${rungs.size} rungs  •  ${instructions.size} source instructions", left, 52f, smallPaint)

        rungs.forEachIndexed { index, rung ->
            val top = 92f + index * rungGap
            val branchCount = max(1, rung.branches.size)
            val blockHeight = (branchCount - 1) * branchGap
            val centerY = top + blockHeight / 2f

            canvas.drawText(String.format("%03d", index + 1), 5f, centerY + 5f, smallPaint)
            canvas.drawLine(left, top - 18f, left, top + blockHeight + 18f, rail)
            canvas.drawLine(right, top - 18f, right, top + blockHeight + 18f, rail)

            rung.branches.forEachIndexed { branchIndex, branch ->
                val y = top + branchIndex * branchGap
                val outX = right - 92f
                canvas.drawLine(left, y, left + 34f, y, rail)
                val available = max(110f, outX - (left + 70f))
                val step = available / (branch.size + 1)
                branch.forEachIndexed { contactIndex, ins ->
                    val x = left + 34f + step * (contactIndex + 1)
                    canvas.drawLine(if (contactIndex == 0) left + 34f else x - step / 2f, y, x - 13f, y, rail)
                    drawContact(canvas, x, y, ins)
                    canvas.drawLine(x + 13f, y, if (contactIndex == branch.lastIndex) outX - 26f else x + step / 2f, y, rail)
                }
                if (branch.isEmpty()) canvas.drawLine(left + 34f, y, outX - 26f, y, rail)
                else canvas.drawLine(left + 34f + step * branch.size, y, outX - 26f, y, rail)
                canvas.drawLine(outX - 26f, y, outX - 26f, centerY, rail)
            }

            canvas.drawLine(right - 92f, centerY, right, centerY, rail)
            rung.output?.let { drawCoil(canvas, right - 46f, centerY, it) }
                ?: canvas.drawText("—", right - 42f, centerY + 7f, titlePaint)

            canvas.drawText("Step ${rung.step}", left, top + blockHeight + 43f, smallPaint)
        }
        canvas.restore()
    }

    private fun drawContact(canvas: Canvas, x: Float, y: Float, ins: PlcInstruction) {
        val op = ins.mnemonic.uppercase()
        val isNormallyClosed = op in setOf("LDI", "ANI", "ORI")
        val isEdge = op in setOf("LDP", "LDF", "ANDP", "ANDF", "ORP", "ORF")
        canvas.drawLine(x - 12f, y - 18f, x - 12f, y + 18f, contact)
        canvas.drawLine(x + 12f, y - 18f, x + 12f, y + 18f, contact)
        if (isNormallyClosed) canvas.drawLine(x - 17f, y + 19f, x + 17f, y - 19f, contact)
        if (isEdge) {
            val mark = if (op.endsWith("P")) "P" else "F"
            canvas.drawText(mark, x - 5f, y - 24f, smallPaint)
        }
        val device = ins.operands.ifBlank { "?" }.take(16)
        canvas.drawText(device, x - 30f, y - 29f, textPaint)
        canvas.drawText(op, x - 20f, y + 39f, smallPaint)
    }

    private fun drawCoil(canvas: Canvas, x: Float, y: Float, ins: PlcInstruction) {
        val op = ins.mnemonic.uppercase()
        val radius = 19f
        val path = Path()
        path.moveTo(x - radius, y - radius)
        path.cubicTo(x - radius - 12f, y - 5f, x - radius - 12f, y + 5f, x - radius, y + radius)
        path.moveTo(x + radius, y - radius)
        path.cubicTo(x + radius + 12f, y - 5f, x + radius + 12f, y + 5f, x + radius, y + radius)
        canvas.drawPath(path, coil)
        if (op == "SET" || op == "RST") canvas.drawText(if (op == "SET") "S" else "R", x - 6f, y + 6f, textPaint)
        canvas.drawText(ins.operands.ifBlank { "?" }.take(15), x - 38f, y - 31f, textPaint)
        canvas.drawText(op, x - 20f, y + 42f, smallPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = true
            }
            MotionEvent.ACTION_MOVE -> if (dragging && !scaleDetector.isInProgress) {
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

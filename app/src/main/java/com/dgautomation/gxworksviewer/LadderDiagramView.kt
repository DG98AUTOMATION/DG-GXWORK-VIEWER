package com.dgautomation.gxworksviewer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** GX Works2-inspired bright Ladder canvas with rung/device comments. */
class LadderDiagramView(context: Context) : View(context) {
    private data class Rung(
        val branches: MutableList<MutableList<PlcInstruction>> = mutableListOf(mutableListOf()),
        var output: PlcInstruction? = null,
        val step: String = ""
    )

    private val wire = Paint(3).apply { color = Color.rgb(35, 75, 115); strokeWidth = 2.5f; style = Paint.Style.STROKE }
    private val contact = Paint(3).apply { color = Color.rgb(20, 65, 120); strokeWidth = 2.7f; style = Paint.Style.STROKE }
    private val coil = Paint(3).apply { color = Color.rgb(20, 65, 120); strokeWidth = 2.7f; style = Paint.Style.STROKE }
    private val block = Paint(3).apply { color = Color.rgb(90, 105, 120); strokeWidth = 1.8f; style = Paint.Style.STROKE }
    private val title = Paint(3).apply { color = Color.rgb(25, 45, 65); textSize = 22f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private val deviceText = Paint(3).apply { color = Color.rgb(20, 35, 55); textSize = 18f }
    private val labelText = Paint(3).apply { color = Color.rgb(65, 75, 85); textSize = 14f }
    private val commentText = Paint(3).apply { color = Color.rgb(0, 95, 175); textSize = 15f }
    private val functionText = Paint(3).apply { color = Color.rgb(35, 45, 55); textSize = 16f }
    private var instructions = emptyList<PlcInstruction>()
    private var rungs = emptyList<Rung>()
    private var extras = emptyList<PlcInstruction>()
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var contentWidth = 1300f
    private val leftRail = 92f
    private val branchPitch = 46f
    private fun rungHeightFor(rung: Rung): Float = max(132f, 72f + max(1, rung.branches.size) * branchPitch)

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val old = scale
            scale = (scale * d.scaleFactor).coerceIn(0.35f, 3.2f)
            val ratio = scale / old
            offsetX = d.focusX - (d.focusX - offsetX) * ratio
            offsetY = d.focusY - (d.focusY - offsetY) * ratio
            invalidate()
            return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            fitToView(); return true
        }
    })

    fun zoomIn() { scale = (scale * 1.2f).coerceAtMost(3.2f); invalidate() }
    fun zoomOut() { scale = (scale / 1.2f).coerceAtLeast(0.35f); invalidate() }
    fun resetZoom() { scale = 1f; offsetX = 0f; offsetY = 0f; invalidate() }

    /** Fit the complete Ladder drawing into the available viewport without clipping. */
    fun fitToView() {
        if (width <= 0 || height <= 0) return
        val ladderHeight = rungs.sumOf { rungHeightFor(it).toDouble() }.toFloat()
        val contentHeight = 112f + ladderHeight +
            if (extras.isEmpty()) 30f else 150f + ((extras.size + 3) / 4) * 78f
        val sx = (width - 24f) / contentWidth
        val sy = (height - 24f) / contentHeight
        scale = minOf(sx, sy, 1f).coerceIn(0.22f, 3.2f)
        offsetX = (width - contentWidth * scale) / 2f
        offsetY = 12f
        invalidate()
    }

    fun setInstructions(value: List<PlcInstruction>) {
        instructions = value
        val contacts = setOf("LD","LDI","LDP","LDF","LDPI","LDFI","AND","ANI","ANDP","ANDF","ANDPI","ANDFI","OR","ORI","ORP","ORF","ORPI","ORFI")
        val outputs = setOf("OUT","OUTI","SET","RST")
        val structural = setOf("ANB","ORB","MPS","MRD","MPP","INV")
        val built = mutableListOf<Rung>()
        val other = mutableListOf<PlcInstruction>()
        var current: Rung? = null
        var previousNetwork = emptyList<List<PlcInstruction>>()
        value.forEach { ins ->
            val op = ins.mnemonic.uppercase()
            when {
                op in setOf("LD","LDI","LDP","LDF","LDPI","LDFI") -> {
                    if (current != null) built.add(current!!)
                    current = Rung(step = ins.step)
                    current!!.branches[0].add(ins)
                }
                op in setOf("OR","ORI","ORP","ORF","ORPI","ORFI") -> {
                    if (current == null) current = Rung(step = ins.step)
                    current!!.branches.add(mutableListOf(ins))
                }
                op in setOf("AND","ANI","ANDP","ANDF","ANDPI","ANDFI") -> {
                    if (current == null) current = Rung(step = ins.step)
                    current!!.branches.last().add(ins)
                }
                op in outputs -> {
                    if (current == null) {
                        current = Rung(step = ins.step)
                        if (previousNetwork.isNotEmpty()) {
                            current!!.branches.clear()
                            current!!.branches.addAll(previousNetwork.map { it.toMutableList() })
                        }
                    }
                    current!!.output = ins
                    built.add(current!!)
                    previousNetwork = current!!.branches.map { it.toList() }
                    current = null
                }
                op in structural -> other.add(ins)
                op in contacts -> {
                    if (current == null) current = Rung(step = ins.step)
                    current!!.branches.last().add(ins)
                }
                else -> other.add(ins)
            }
        }
        if (current != null) built.add(current!!)
        rungs = built
        extras = other
        val maxContacts = rungs.maxOfOrNull { r -> r.branches.maxOfOrNull { it.size } ?: 0 } ?: 0
        contentWidth = max(1120f, leftRail + 150f + maxContacts * 138f + 260f)
        scale = 1f; offsetX = 0f; offsetY = 0f
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.WHITE)
        // GX Works2 editor ruler: numbered ladder columns above the programming grid.
        val rulerPaint = Paint(3).apply { color = Color.rgb(125, 139, 153); textSize = 15f }
        val rulerLine = Paint(3).apply { color = Color.rgb(190, 199, 208); strokeWidth = 1f }
        c.drawRect(0f, 0f, width.toFloat(), 70f, Paint().apply { color = Color.rgb(246, 248, 250) })
        val gridLeft = leftRail
        val gridRight = max(width.toFloat(), contentWidth)
        val cell = 92f
        var gridX = gridLeft
        var column = 1
        while (gridX < gridRight) {
            c.drawLine(gridX, 24f, gridX, height.toFloat(), rulerLine)
            c.drawText(column.toString(), gridX + 8f, 18f, rulerPaint)
            gridX += cell
            column++
        }
        c.drawLine(gridLeft, 26f, gridRight, 26f, rulerLine)
        if (instructions.isEmpty()) {
            c.drawText("No Ladder instructions loaded", 24f, 48f, title)
            return
        }
        c.save()
        c.translate(offsetX, offsetY)
        c.scale(scale, scale)
        c.drawText("LADDER", 22f, 30f, title)
        c.drawText("${rungs.size} networks    ${instructions.size} instructions", 22f, 53f, labelText)
        if (rungs.isEmpty()) c.drawText("No LD / AND / OR / OUT network found.", 24f, 100f, deviceText)

        var rungTop = 92f
        rungs.forEachIndexed { index, rung ->
            val branchCount = max(1, rung.branches.size)
            val rowHeight = rungHeightFor(rung)
            val rowTop = rungTop
            val branchYs = (0 until branchCount).map { rowTop + 38f + it * branchPitch }
            val center = (branchYs.first() + branchYs.last()) / 2f
            val right = contentWidth - 34f
            val coilX = right - 62f
            val startX = leftRail + 38f
            val endX = coilX - 48f
            val maxColumns = max(1, rung.branches.maxOfOrNull { it.size } ?: 0)
            val columnGap = (endX - startX) / (maxColumns + 1).toFloat()
            val comment = (rung.branches.flatten() + listOfNotNull(rung.output))
                .firstOrNull { it.comment.isNotBlank() }?.comment.orEmpty()
            c.drawLine(18f, rowTop + rowHeight - 5f, right, rowTop + rowHeight - 5f, block)
            c.drawText(rung.step.ifBlank { index.toString() }, 22f, center + 5f, labelText)
            if (comment.isNotBlank()) c.drawText(fit(comment, leftRail, coilX - 90f), leftRail, rowTop + 17f, commentText)
            c.drawLine(leftRail, branchYs.first() - 22f, leftRail, branchYs.last() + 22f, wire)
            c.drawLine(right, branchYs.first() - 22f, right, branchYs.last() + 22f, wire)
            rung.branches.forEachIndexed { branchIndex, branch ->
                val y = branchYs[branchIndex]
                c.drawLine(leftRail, y, startX, y, wire)
                branch.forEachIndexed { contactIndex, ins ->
                    val x = startX + columnGap * (contactIndex + 1)
                    val leftEdge = x - 17f
                    val rightEdge = x + 17f
                    val previousEdge = if (contactIndex == 0) startX else startX + columnGap * contactIndex + 17f
                    c.drawLine(previousEdge, y, leftEdge, y, wire)
                    drawContact(c, x, y, ins)
                    c.drawLine(rightEdge, y, if (contactIndex == branch.lastIndex) endX else startX + columnGap * (contactIndex + 2) - 17f, y, wire)
                }
                val lastX = if (branch.isEmpty()) startX else startX + columnGap * branch.size + 17f
                c.drawLine(lastX, y, endX, y, wire)
                c.drawLine(startX, y, startX, center, wire)
                c.drawLine(endX, y, endX, center, wire)
            }
            c.drawLine(endX, center, coilX - 23f, center, wire)
            rung.output?.let { drawCoil(c, coilX, center, it) } ?: run {
                c.drawRect(coilX - 18f, center - 19f, coilX + 18f, center + 19f, block)
                c.drawText("?", coilX - 5f, center + 5f, labelText)
            }
            c.drawLine(coilX + 23f, center, right, center, wire)
            c.drawText("Step ${rung.step}", leftRail, rowTop + rowHeight - 13f, labelText)
            rungTop += rowHeight
        }

        if (extras.isNotEmpty()) {
            val y0 = 110f + rungs.sumOf { rungHeightFor(it).toDouble() }.toFloat()
            c.drawText("INSTRUCTION / FUNCTION BLOCKS", 22f, y0, title)
            extras.forEachIndexed { i, ins ->
                val x = 22f + (i % 4) * 285f
                val y = y0 + 16f + (i / 4) * 78f
                c.drawRoundRect(x, y, x + 265f, y + 61f, 3f, 3f, block)
                c.drawText("${ins.step}  ${ins.mnemonic}  ${ins.operands}".take(35), x + 9f, y + 24f, functionText)
                if (ins.comment.isNotBlank()) c.drawText(fit(ins.comment, x + 9f, x + 250f), x + 9f, y + 46f, commentText)
            }
        }
        c.restore()
    }

    private fun fit(value: String, left: Float, right: Float): String {
        var out = value.replace('\n', ' ')
        while (out.isNotEmpty() && commentText.measureText(out) > right - left) out = out.dropLast(1)
        return if (out.length < value.length) out.trimEnd() + "…" else out
    }

    private fun drawContact(c: Canvas, x: Float, y: Float, ins: PlcInstruction) {
        val op = ins.mnemonic.uppercase()
        c.drawLine(x - 12f, y - 17f, x - 12f, y + 17f, contact)
        c.drawLine(x + 12f, y - 17f, x + 12f, y + 17f, contact)
        if (op in setOf("LDI","ANI","ORI","LDFI","ANDFI","ORFI")) c.drawLine(x - 18f, y + 20f, x + 18f, y - 20f, contact)
        val device = ins.operands.ifBlank { "?" }.take(18)
        c.drawText(device, x - deviceText.measureText(device) / 2f, y - 25f, deviceText)
        c.drawText(op, x - 19f, y + 38f, labelText)
        if (ins.comment.isNotBlank()) {
            val comment = fit(ins.comment, x - 70f, x + 70f)
            c.drawText(comment, x - commentText.measureText(comment) / 2f, y + 56f, commentText)
        }
    }

    private fun drawCoil(c: Canvas, x: Float, y: Float, ins: PlcInstruction) {
        val radius = 19f
        val path = Path().apply {
            moveTo(x - radius, y - radius)
            cubicTo(x - radius - 13f, y - 5f, x - radius - 13f, y + 5f, x - radius, y + radius)
            moveTo(x + radius, y - radius)
            cubicTo(x + radius + 13f, y - 5f, x + radius + 13f, y + 5f, x + radius, y + radius)
        }
        c.drawPath(path, coil)
        if (ins.mnemonic == "SET" || ins.mnemonic == "RST") c.drawText(if (ins.mnemonic == "SET") "S" else "R", x - 6f, y + 6f, deviceText)
        val device = ins.operands.ifBlank { "?" }.take(18)
        c.drawText(device, x - deviceText.measureText(device) / 2f, y - 27f, deviceText)
        c.drawText(ins.mnemonic, x - 20f, y + 39f, labelText)
        if (ins.comment.isNotBlank()) {
            val comment = fit(ins.comment, x - 95f, x + 95f)
            c.drawText(comment, x - commentText.measureText(comment) / 2f, y + 57f, commentText)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        gestures.onTouchEvent(e)
        scaleDetector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y; dragging = true }
            MotionEvent.ACTION_MOVE -> if (dragging && !scaleDetector.isInProgress) {
                offsetX += e.x - lastX
                offsetY += e.y - lastY
                lastX = e.x; lastY = e.y
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

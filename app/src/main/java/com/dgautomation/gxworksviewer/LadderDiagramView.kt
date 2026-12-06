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

/**
 * Ladder renderer based on Mitsubishi IL block semantics.
 * OR/AND build series-parallel expressions; ORB/ANB join complete blocks;
 * MPS/MRD/MPP implement the logic-result stack used for multiple outputs.
 */
class LadderDiagramView(context: Context) : View(context) {
    private sealed class Expr {
        data class Contact(val instruction: PlcInstruction) : Expr()
        data class Series(val parts: List<Expr>) : Expr()
        data class Parallel(val branches: List<Expr>) : Expr()
    }
    private data class Size(val width: Float, val height: Float)
    private data class Rung(val expression: Expr?, val output: PlcInstruction, val step: String)

    private val wire = Paint(3).apply { color = Color.rgb(30, 65, 100); strokeWidth = 2.4f; style = Paint.Style.STROKE }
    private val symbol = Paint(3).apply { color = Color.rgb(20, 55, 100); strokeWidth = 2.5f; style = Paint.Style.STROKE }
    private val coilPaint = Paint(3).apply { color = Color.rgb(20, 55, 100); strokeWidth = 2.5f; style = Paint.Style.STROKE }
    private val thin = Paint(3).apply { color = Color.rgb(175, 185, 195); strokeWidth = 1f }
    private val title = Paint(3).apply { color = Color.rgb(25, 45, 65); textSize = 20f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private val deviceText = Paint(3).apply { color = Color.rgb(20, 35, 55); textSize = 17f; textAlign = Paint.Align.CENTER }
    private val labelText = Paint(3).apply { color = Color.rgb(85, 95, 105); textSize = 12f }
    private val commentText = Paint(3).apply { color = Color.rgb(0, 90, 165); textSize = 14f }
    private val functionText = Paint(3).apply { color = Color.rgb(35, 45, 55); textSize = 15f }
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
    private val leftRail = 88f
    private val contactWidth = 116f
    private val contactHeight = 58f
    private val branchGap = 24f
    private val rungGap = 28f
    private val outputWidth = 120f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val old = scale
            scale = (scale * d.scaleFactor).coerceIn(0.25f, 3.5f)
            val ratio = scale / old
            offsetX = d.focusX - (d.focusX - offsetX) * ratio
            offsetY = d.focusY - (d.focusY - offsetY) * ratio
            invalidate()
            return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean { fitToView(); return true }
    })

    fun zoomIn() { scale = (scale * 1.2f).coerceAtMost(3.5f); invalidate() }
    fun zoomOut() { scale = (scale / 1.2f).coerceAtLeast(0.25f); invalidate() }
    fun resetZoom() { scale = 1f; offsetX = 0f; offsetY = 0f; invalidate() }

    private fun expressionSize(expr: Expr): Size = when (expr) {
        is Expr.Contact -> Size(contactWidth, contactHeight)
        is Expr.Series -> {
            val sizes = expr.parts.map { expressionSize(it) }
            Size(sizes.sumOf { it.width.toDouble() }.toFloat(),
                max(contactHeight, sizes.maxOfOrNull { it.height } ?: contactHeight))
        }
        is Expr.Parallel -> {
            val sizes = expr.branches.map { expressionSize(it) }
            Size((sizes.maxOfOrNull { it.width } ?: contactWidth) + 16f,
                sizes.sumOf { it.height.toDouble() }.toFloat() + branchGap * max(0, sizes.size - 1))
        }
    }

    private fun rungHeight(rung: Rung): Float =
        max(100f, (rung.expression?.let { expressionSize(it).height } ?: contactHeight) + 42f)

    fun fitToView() {
        if (width <= 0 || height <= 0) return
        val h = 90f + rungs.sumOf { (rungHeight(it) + rungGap).toDouble() }.toFloat() +
            if (extras.isEmpty()) 20f else 90f + ((extras.size + 3) / 4) * 68f
        scale = minOf((width - 24f) / contentWidth, (height - 24f) / h, 1f).coerceIn(0.2f, 3.5f)
        offsetX = (width - contentWidth * scale) / 2f
        offsetY = 8f
        invalidate()
    }

    fun setInstructions(value: List<PlcInstruction>) {
        instructions = value
        val ld = setOf("LD","LDI","LDP","LDF","LDPI","LDFI")
        val or = setOf("OR","ORI","ORP","ORF","ORPI","ORFI")
        val and = setOf("AND","ANI","ANDP","ANDF","ANDPI","ANDFI")
        val outputs = setOf("OUT","OUTI","OUTH","SET","RST","PLS","PLF")
        val built = mutableListOf<Rung>()
        val other = mutableListOf<PlcInstruction>()
        val pendingBlocks = ArrayList<Expr>()
        val logicStack = ArrayList<Expr>()
        var active: Expr? = null
        var networkStep = "1"

        fun combine(a: Expr?, b: Expr?, parallel: Boolean): Expr? {
            if (a == null) return b
            if (b == null) return a
            return if (parallel) Expr.Parallel(listOf(a, b)) else Expr.Series(listOf(a, b))
        }
        fun flattenSeries(a: Expr, b: Expr): Expr {
            val list = mutableListOf<Expr>()
            if (a is Expr.Series) list.addAll(a.parts) else list.add(a)
            if (b is Expr.Series) list.addAll(b.parts) else list.add(b)
            return Expr.Series(list)
        }
        fun appendContact(ins: PlcInstruction, parallel: Boolean) {
            val next = Expr.Contact(ins)
            val old = active
            active = if (old == null) next else if (parallel) {
                val branches = if (old is Expr.Parallel) old.branches.toMutableList() else mutableListOf(old)
                branches.add(next); Expr.Parallel(branches)
            } else flattenSeries(old, next)
        }

        value.forEach { ins ->
            val op = ins.mnemonic.uppercase()
            when {
                op in ld -> {
                    if (active != null) pendingBlocks.add(active!!)
                    active = Expr.Contact(ins)
                    if (networkStep.isBlank()) networkStep = ins.step
                    if (pendingBlocks.isEmpty()) networkStep = ins.step
                }
                op in or -> appendContact(ins, true)
                op in and -> appendContact(ins, false)
                op == "ORB" -> {
                    if (pendingBlocks.isNotEmpty()) active = combine(pendingBlocks.removeAt(pendingBlocks.lastIndex), active, true)
                }
                op == "ANB" -> {
                    if (pendingBlocks.isNotEmpty()) active = combine(pendingBlocks.removeAt(pendingBlocks.lastIndex), active, false)
                }
                op == "MPS" -> active?.let { logicStack.add(it) }
                op == "MRD" -> if (logicStack.isNotEmpty()) active = logicStack.last()
                op == "MPP" -> if (logicStack.isNotEmpty()) active = logicStack.removeAt(logicStack.lastIndex)
                op in outputs -> {
                    built.add(Rung(active, ins, networkStep.ifBlank { ins.step }))
                    active = null
                    pendingBlocks.clear()
                    networkStep = ins.step
                }
                op in setOf("INV") -> {
                    // INV is a logic inversion instruction, rendered as a visible inversion marker.
                    other.add(ins)
                }
                else -> other.add(ins)
            }
        }
        if (active != null) {
            // Preserve an unterminated logic network rather than silently discarding it.
            built.add(Rung(active, PlcInstruction(networkStep, "?", "", ""), networkStep))
        }
        rungs = built
        extras = other
        val maxExprWidth = rungs.maxOfOrNull { it.expression?.let { e -> expressionSize(e).width } ?: contactWidth } ?: contactWidth
        contentWidth = max(1050f, leftRail + 55f + maxExprWidth + outputWidth + 100f)
        scale = 1f; offsetX = 0f; offsetY = 0f
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.WHITE)
        c.save()
        c.translate(offsetX, offsetY)
        c.scale(scale, scale)

        val rulerPaint = Paint(3).apply { color = Color.rgb(115, 130, 145); textSize = 14f }
        c.drawRect(0f, 0f, contentWidth, 30f, Paint().apply { color = Color.rgb(245, 247, 249) })
        var x = leftRail
        var col = 1
        while (x < contentWidth) {
            c.drawLine(x, 0f, x, 28f, thin)
            c.drawText(col.toString(), x + 5f, 18f, rulerPaint)
            x += 92f; col++
        }
        c.drawText("Program", 16f, 53f, title)
        c.drawText("${rungs.size} networks    ${instructions.size} instructions", 16f, 73f, labelText)

        var top = 92f
        rungs.forEachIndexed { index, rung ->
            val exprSize = rung.expression?.let { expressionSize(it) } ?: Size(70f, contactHeight)
            val h = rungHeight(rung)
            val centerY = top + h / 2f
            val startX = leftRail + 28f
            val exprX = startX + 12f
            val outputX = max(exprX + exprSize.width + 54f, contentWidth - outputWidth - 40f)
            c.drawText(rung.step, 18f, centerY + 4f, labelText)
            c.drawLine(leftRail, top + 12f, leftRail, top + h - 12f, wire)
            c.drawLine(contentWidth - 32f, top + 12f, contentWidth - 32f, top + h - 12f, wire)
            c.drawLine(leftRail, centerY, exprX, centerY, wire)
            if (rung.expression != null) drawExpression(c, rung.expression, exprX, centerY)
            else c.drawText("?", exprX, centerY, labelText)
            c.drawLine(exprX + exprSize.width, centerY, outputX - 28f, centerY, wire)
            if (rung.output.mnemonic == "?") {
                c.drawRect(outputX - 20f, centerY - 18f, outputX + 20f, centerY + 18f, symbol)
                c.drawText("?", outputX, centerY + 5f, deviceText)
            } else drawOutput(c, outputX, centerY, rung.output)
            c.drawLine(outputX + 28f, centerY, contentWidth - 32f, centerY, wire)
            val comment = rung.output.comment
            if (comment.isNotBlank()) c.drawText(comment.take(100), exprX, top + 15f, commentText)
            c.drawLine(18f, top + h, contentWidth - 18f, top + h, thin)
            top += h + rungGap
        }

        if (extras.isNotEmpty()) {
            val y0 = top + 8f
            c.drawText("OTHER INSTRUCTIONS / FUNCTION BLOCKS", 18f, y0, title)
            extras.forEachIndexed { i, ins ->
                val bx = 18f + (i % 4) * 260f
                val by = y0 + 18f + (i / 4) * 68f
                c.drawRect(bx, by, bx + 245f, by + 54f, wire)
                c.drawText("${ins.step}  ${ins.mnemonic}  ${ins.operands}".take(36), bx + 8f, by + 23f, functionText)
                if (ins.comment.isNotBlank()) c.drawText(ins.comment.take(30), bx + 8f, by + 43f, commentText)
            }
        }
        c.restore()
    }

    private fun drawExpression(c: Canvas, expr: Expr, left: Float, centerY: Float) {
        when (expr) {
            is Expr.Contact -> drawContact(c, left + contactWidth / 2f, centerY, expr.instruction)
            is Expr.Series -> {
                val sizes = expr.parts.map { expressionSize(it) }
                var x = left
                expr.parts.forEachIndexed { i, child ->
                    val size = sizes[i]
                    c.drawLine(x, centerY, x + 8f, centerY, wire)
                    drawExpression(c, child, x + 8f, centerY)
                    x += size.width
                }
            }
            is Expr.Parallel -> {
                val sizes = expr.branches.map { expressionSize(it) }
                val totalHeight = expressionSize(expr).height
                var y = centerY - totalHeight / 2f
                val junctionLeft = left + 8f
                val junctionRight = left + expressionSize(expr).width - 8f
                c.drawLine(junctionLeft, y + sizes.first().height / 2f, junctionLeft, y + totalHeight - sizes.last().height / 2f, wire)
                c.drawLine(junctionRight, y + sizes.first().height / 2f, junctionRight, y + totalHeight - sizes.last().height / 2f, wire)
                expr.branches.forEachIndexed { i, child ->
                    val size = sizes[i]
                    val branchY = y + size.height / 2f
                    c.drawLine(left, branchY, junctionLeft, branchY, wire)
                    drawExpression(c, child, junctionLeft, branchY)
                    c.drawLine(junctionLeft + size.width, branchY, junctionRight, branchY, wire)
                    y += size.height + branchGap
                }
            }
        }
    }

    private fun drawContact(c: Canvas, x: Float, y: Float, ins: PlcInstruction) {
        val op = ins.mnemonic.uppercase()
        c.drawLine(left, y, x - 12f, y, wire)
        c.drawLine(x - 12f, y - 17f, x - 12f, y + 17f, symbol)
        c.drawLine(x + 12f, y - 17f, x + 12f, y + 17f, symbol)
        c.drawLine(x + 12f, y, left + contactWidth, y, wire)
        if (op in setOf("LDI","ANI","ORI","LDFI","ANDFI","ORFI")) c.drawLine(x - 19f, y + 20f, x + 19f, y - 20f, symbol)
        c.drawText(ins.operands.ifBlank { "?" }.take(20), x, y - 25f, deviceText)
        c.drawText(op, x - 17f, y + 36f, labelText)
    }

    private fun drawOutput(c: Canvas, x: Float, y: Float, ins: PlcInstruction) {
        val op = ins.mnemonic.uppercase()
        if (op == "OUT" || op == "OUTI" || op == "SET" || op == "RST" || op == "PLS" || op == "PLF") {
            val path = Path().apply {
                moveTo(x - 18f, y - 20f)
                cubicTo(x - 31f, y - 7f, x - 31f, y + 7f, x - 18f, y + 20f)
                moveTo(x + 18f, y - 20f)
                cubicTo(x + 31f, y - 7f, x + 31f, y + 7f, x + 18f, y + 20f)
            }
            c.drawPath(path, coilPaint)
        } else c.drawRect(x - 27f, y - 20f, x + 27f, y + 20f, symbol)
        c.drawText(ins.operands.ifBlank { "?" }.take(20), x, y - 27f, deviceText)
        c.drawText(op, x - 18f, y + 37f, labelText)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        gestures.onTouchEvent(e)
        scaleDetector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y; dragging = true }
            MotionEvent.ACTION_MOVE -> if (dragging && !scaleDetector.isInProgress) {
                offsetX += e.x - lastX; offsetY += e.y - lastY
                lastX = e.x; lastY = e.y
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

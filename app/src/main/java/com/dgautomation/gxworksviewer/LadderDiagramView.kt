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

/** Landscape-friendly renderer. Unsupported instructions remain visible as function blocks. */
class LadderDiagramView(context: Context) : View(context) {
    private data class Rung(val branches: MutableList<MutableList<PlcInstruction>> = mutableListOf(mutableListOf()), var output: PlcInstruction? = null, val step: String = "")
    private val rail = Paint(3).apply { color = Color.rgb(100,116,139); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val contact = Paint(3).apply { color = Color.rgb(34,211,238); strokeWidth = 3.5f; style = Paint.Style.STROKE }
    private val coil = Paint(3).apply { color = Color.rgb(74,222,128); strokeWidth = 3.5f; style = Paint.Style.STROKE }
    private val functionPaint = Paint(3).apply { color = Color.rgb(251,191,36); strokeWidth = 2f; style = Paint.Style.STROKE }
    private val title = Paint(3).apply { color = Color.WHITE; textSize = 24f }
    private val text = Paint(3).apply { color = Color.rgb(226,232,240); textSize = 18f }
    private val small = Paint(3).apply { color = Color.rgb(148,163,184); textSize = 15f }
    private var instructions = emptyList<PlcInstruction>()
    private var rungs = emptyList<Rung>()
    private var extras = emptyList<PlcInstruction>()
    private var previousNetwork = emptyList<List<PlcInstruction>>()
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var contentWidth = 1100f
    private val rungHeight = 154f
    private val leftRail = 74f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val old = scale
            scale = (scale * d.scaleFactor).coerceIn(0.35f, 2.8f)
            val ratio = scale / old
            offsetX = d.focusX - (d.focusX - offsetX) * ratio
            offsetY = d.focusY - (d.focusY - offsetY) * ratio
            invalidate()
            return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            scale = 1f; offsetX = 0f; offsetY = 0f; invalidate(); return true
        }
    })

    fun setInstructions(value: List<PlcInstruction>) {
        instructions = value
        val contacts = setOf("LD","LDI","LDP","LDF","LDPI","LDFI","AND","ANI","ANDP","ANDF","ANDPI","ANDFI","OR","ORI","ORP","ORF","ORPI","ORFI")
        val outputs = setOf("OUT","OUTI","SET","RST")
        val structural = setOf("ANB","ORB","MPS","MRD","MPP","INV")
        val built = mutableListOf<Rung>()
        val other = mutableListOf<PlcInstruction>()
        var current: Rung? = null
        previousNetwork = emptyList()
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
        contentWidth = max(1100f, leftRail + 100f + maxContacts * 142f + 300f)
        scale = 1f; offsetX = 0f; offsetY = 0f
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.rgb(15,23,42))
        if (instructions.isEmpty()) { c.drawText("No instructions loaded",24f,48f,title); return }
        c.save()
        c.translate(offsetX,offsetY); c.scale(scale,scale)
        c.drawText("LADDER DIAGRAM",24f,34f,title)
        c.drawText("${rungs.size} rungs • ${instructions.size} instructions • double-tap to reset zoom",24f,61f,small)
        if (rungs.isEmpty()) c.drawText("No LD/AND/OR/OUT network found in this export.",24f,112f,text)

        rungs.forEachIndexed { index, rung ->
            val top = 108f + index * rungHeight
            val count = max(1,rung.branches.size)
            val center = top + (count-1)*44f/2f
            val right = contentWidth-40f
            val coilX = right-58f
            c.drawText(String.format("%03d",index+1),20f,center+5f,small)
            c.drawLine(leftRail,top-23f,leftRail,top+(count-1)*44f+23f,rail)
            c.drawLine(right,top-23f,right,top+(count-1)*44f+23f,rail)
            rung.branches.forEachIndexed { bi, branch ->
                val y=top+bi*44f
                val start=leftRail+35f
                val end=coilX-42f
                c.drawLine(leftRail,y,start,y,rail)
                if (branch.isEmpty()) c.drawLine(start,y,end,y,rail)
                else {
                    val gap=max(90f,(end-start)/(branch.size+1))
                    branch.forEachIndexed { ci,ins ->
                        val x=start+gap*(ci+1)
                        c.drawLine(if(ci==0) start else x-gap/2f,y,x-15f,y,rail)
                        drawContact(c,x,y,ins)
                        c.drawLine(x+15f,y,if(ci==branch.lastIndex) end else x+gap/2f,y,rail)
                    }
                    c.drawLine(start+gap*branch.size,y,end,y,rail)
                }
                c.drawLine(end,y,end,center,rail)
            }
            c.drawLine(coilX-42f,center,coilX-22f,center,rail)
            rung.output?.let { drawCoil(c,coilX,center,it) } ?: run {
                c.drawRect(coilX-18f,center-20f,coilX+18f,center+20f,functionPaint)
                c.drawText("NO OUT",coilX-31f,center+5f,small)
            }
            c.drawLine(coilX+22f,center,right,center,rail)
            c.drawText("Step ${rung.step}",leftRail,top+(count-1)*44f+42f,small)
        }
        if (extras.isNotEmpty()) {
            val y0=130f+rungs.size*rungHeight
            c.drawText("FUNCTION / CONTROL INSTRUCTIONS (not contacts)",24f,y0,title)
            extras.forEachIndexed { i,ins ->
                val x=24f+(i%4)*270f
                val y=y0+28f+(i/4)*72f
                c.drawRoundRect(x,y,x+248f,y+54f,8f,8f,functionPaint)
                c.drawText("${ins.step} ${ins.mnemonic} ${ins.operands}".take(34),x+10f,y+22f,text)
                if(ins.comment.isNotBlank()) c.drawText(ins.comment.take(30),x+10f,y+43f,small)
            }
        }
        c.restore()
    }

    private fun drawContact(c:Canvas,x:Float,y:Float,ins:PlcInstruction) {
        val op=ins.mnemonic.uppercase()
        c.drawLine(x-13f,y-18f,x-13f,y+18f,contact)
        c.drawLine(x+13f,y-18f,x+13f,y+18f,contact)
        if(op in setOf("LDI","ANI","ORI","LDFI","ANDFI","ORFI")) c.drawLine(x-19f,y+22f,x+19f,y-22f,contact)
        val device=ins.operands.ifBlank{"?"}.take(18)
        c.drawText(device,x-text.measureText(device)/2f,y-30f,text)
        c.drawText(if(op in setOf("LDP","LDF","ANDP","ANDF","ORP","ORF")) "${op}*" else op,x-24f,y+42f,small)
    }
    private fun drawCoil(c:Canvas,x:Float,y:Float,ins:PlcInstruction) {
        val r=20f
        val p=Path().apply {
            moveTo(x-r,y-r); cubicTo(x-r-14f,y-5f,x-r-14f,y+5f,x-r,y+r)
            moveTo(x+r,y-r); cubicTo(x+r+14f,y-5f,x+r+14f,y+5f,x+r,y+r)
        }
        c.drawPath(p,coil)
        if(ins.mnemonic=="SET"||ins.mnemonic=="RST") c.drawText(if(ins.mnemonic=="SET")"S" else "R",x-6f,y+6f,text)
        val device=ins.operands.ifBlank{"?"}.take(18)
        c.drawText(device,x-text.measureText(device)/2f,y-31f,text)
        c.drawText(ins.mnemonic,x-23f,y+43f,small)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        gestures.onTouchEvent(e); scaleDetector.onTouchEvent(e)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX=e.x; lastY=e.y; dragging=true }
            MotionEvent.ACTION_MOVE -> if(dragging&&!scaleDetector.isInProgress) {
                offsetX+=e.x-lastX; offsetY+=e.y-lastY; lastX=e.x; lastY=e.y; invalidate()
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> dragging=false
        }
        return true
    }
}

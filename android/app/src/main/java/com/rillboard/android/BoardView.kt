package com.rillboard.android

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class BoardView(context: Context, private val vm: Workspace) : View(context) {
    private val density = resources.displayMetrics.density
    private val renderer = Renderer()
    private val documents = PageCache(this)
    override fun onDetachedFromWindow() {
        documents.close()
        super.onDetachedFromWindow()
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff244bc4.toInt() }
    private val points = mutableListOf<Point>()
    private val pressures = mutableListOf<Float>()
    private var draft: Mark? = null
    private var preview: List<Mark>? = null
    private var active: Tool? = null
    private var stylus = false
    private var pointer = 0
    private var down = Point(0f,0f)
    private var previous = down
    private var span = 0f
    private fun marquee() = Bounds(min(down.x,previous.x),min(down.y,previous.y),
        max(down.x,previous.x),max(down.y,previous.y))
    private var resize: Bounds? = null
    private val radius get() = if (vm.eraser==Eraser.Brush) vm.brushSize/2 else 11f
    private val camera get() = vm.board.camera

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val previousSize = vm.size
        vm.size = Point(w/density,h/density)
        val pdf = vm.board.pdf
        if (pdf != null && abs(previousSize.x - vm.size.x)>1f) {
            val page = vm.board.currentPage()
            val fraction = (camera.origin.y - pdf.pages[page].top).coerceAtLeast(0f)
            val next = pdf.camera(page,vm.size)
            vm.setCamera(next.copy(origin=next.origin + Point(0f,fraction)))
        }
    }

    private fun selection(marks: List<Mark>) =
        marks.filter { it.id in vm.selected }.map { it.bounds }.reduceOrNull(Bounds::union)

    override fun onDraw(canvas: Canvas) {
        canvas.clipRect(0,0,width,height)
        val board = preview?.let { vm.board.copy(marks=it) } ?: vm.board
        val origin = camera.origin
        val end = camera.world(vm.size)
        canvas.scale(density*camera.zoom,density*camera.zoom)
        canvas.translate(-origin.x,-origin.y)
        val view = Bounds(origin.x,origin.y,end.x,end.y)
        renderer.render(canvas, board, view, camera.zoom,vm.welcome) {
            documents.draw(canvas,board,view,density*camera.zoom)
        }
        draft?.let { renderer.draw(canvas,it) }
        val unit = 1f/camera.zoom
        outline.style = Paint.Style.STROKE
        outline.strokeWidth = 1.5f*unit
        outline.pathEffect = DashPathEffect(floatArrayOf(5f*unit,3f*unit),0f)
        if (active == Tool.Laser) {
            val dot=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xffe03131.toInt() }
            canvas.drawCircle(previous.x,previous.y,6f*unit,dot)
            dot.alpha=50
            canvas.drawCircle(previous.x,previous.y,14f*unit,dot)
        }
        if (active == Tool.Select && vm.selected.isEmpty()) canvas.drawRect(marquee().rect(),outline)
        if (active == Tool.Lasso && points.isNotEmpty()) {
            val path = Path()
            path.moveTo(down.x,down.y)
            points.forEach { path.lineTo(it.x,it.y) }
            path.close()
            canvas.drawPath(path,outline)
        }
        if (vm.selected.isNotEmpty()) selection(board.marks)?.grow(5f*unit)?.let {
            canvas.drawRect(it.rect(),outline)
            outline.pathEffect = null
            outline.style = Paint.Style.FILL
            canvas.drawCircle(it.right,it.bottom,7f*unit,outline)
        }
        if (active == Tool.Eraser && vm.eraser==Eraser.Area) canvas.drawRect(marquee().rect(),outline)
        else if (active == Tool.Eraser) {
            outline.pathEffect = null
            canvas.drawCircle(previous.x,previous.y,radius*unit,outline)
        }
    }

    private fun cancelStroke() {
        active = null
        points.clear()
        pressures.clear()
        draft = null
        preview = null
        resize = null
        invalidate()
    }

    private fun begin(e: MotionEvent, index: Int) {
        cancelStroke()
        vm.welcome = false
        pointer = e.getPointerId(index)
        val type = e.getToolType(index)
        stylus = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER
        active = when {
            vm.presenting -> if(vm.laser) Tool.Laser else Tool.Hand
            type == MotionEvent.TOOL_TYPE_ERASER -> Tool.Eraser
            !stylus && vm.stylusOnly -> Tool.Hand
            else -> vm.tool
        }
        val screen = Point(e.getX(index)/density,e.getY(index)/density)
        down = camera.world(screen)
        previous = if (active == Tool.Hand) screen else down
        if (active == Tool.Select) {
            val group = selection(vm.board.marks)?.grow(5f/camera.zoom)
            if (group != null && (Point(group.right,group.bottom)-down).length()*camera.zoom < 18f) {
                resize = group
            } else if (group == null || !group.contains(down)) {
                val picked = vm.board.marks.lastOrNull { it.hit(down,8f/camera.zoom) }
                vm.selected = picked?.let { setOf(it.id) }.orEmpty()
            }
        }
        sample(screen,e.getPressure(index))
    }

    private fun sample(screen: Point, pressure: Float) {
        val p = camera.world(screen)
        val delta = p-down
        val zoom = camera.zoom
        val marks = vm.board.marks
        when (active) {
            Tool.Hand -> {
                vm.setCamera(camera.transform(previous,screen,1f))
                previous = screen
                return
            }
            Tool.Pen -> {
                if (points.isNotEmpty() && (previous-p).length()*zoom < .45f) return
                points.add(delta)
                if (stylus && vm.nib == Nib.Pencil) pressures.add(pressure.coerceIn(.05f,1f))
                draft = Mark("pencil",down,vm.color,vm.thickness,delta,points,
                    nib=vm.nib, opacity=if(vm.nib==Nib.Highlighter) 32 else vm.opacity, pressures=pressures, id=draft?.id ?: newId())
            }
            Tool.Grid -> draft=Mark("graphpaper",down,vm.ink,1f,delta)
                .withStyle("gridSize" to vm.gridSize,"showAxes" to vm.axes)
            Tool.Shapes -> {
                val fixed = vm.shape==Shape.Circle || vm.shape==Shape.Square
                val side = max(abs(delta.x),abs(delta.y))
                val extent = if (!fixed) delta else Point(if(delta.x<0) -side else side,if(delta.y<0) -side else side)
                val type = when (vm.shape) {
                    Shape.Circle -> "ellipse"
                    Shape.Square -> "rectangle"
                    else -> vm.shape.key
                }
                draft = Mark(type,down,vm.ink,if(vm.nib==Nib.Highlighter) 2.5f else vm.thickness,extent,
                    fill=if (vm.filled) vm.ink else "transparent",opacity=vm.opacity)
                    .withStyle("rough" to if(vm.rough) 1 else 0,"dash" to vm.dash,"fillStyle" to if(vm.hatch) "hachure" else "solid")
            }
            Tool.Eraser -> if (vm.eraser != Eraser.Area) {
                val from = previous
                val count = ceil((p-from).length()*zoom/radius).toInt().coerceIn(1,2048)
                val path = List(count) { from+(p-from)*((it+1f)/count) }
                val remaining = preview ?: marks
                val r = radius/zoom
                preview = if (vm.eraser==Eraser.Brush) {
                    path.fold(remaining) { list, at -> list.flatMap { it.cut(at,r) } }
                } else remaining.filterNot { m -> m.type != "image" && path.any { m.hit(it,r) } }
            }
            Tool.Lasso -> if (points.isEmpty() || (p-previous).length()*zoom >= 2f) points.add(p) else return
            Tool.Select -> if (vm.selected.isNotEmpty() && delta.length()*zoom <= 2) {
                preview = null
            } else if (vm.selected.isNotEmpty()) {
                val box = resize
                preview = marks.map { m ->
                    if (m.id !in vm.selected) m
                    else if (box == null) m.copy(start=m.start+delta)
                    else {
                        val anchor = Point(box.left,box.top)
                        val scale = ((p-anchor).length()/(down-anchor).length().coerceAtLeast(.01f)).coerceIn(.1f,10f)
                        m.copy(start=anchor+(m.start-anchor)*scale, delta=m.delta*scale,
                            points=m.points.map { it*scale }, fontSize=(m.fontSize*scale).coerceIn(8f,200f))
                    }
                }
            }
            else -> Unit
        }
        previous = p
    }

    private fun finish() {
        val marks = vm.board.marks
        when (active) {
            Tool.Laser -> Unit
            Tool.Grid -> draft?.let {
                if (min(abs(it.delta.x),abs(it.delta.y))*camera.zoom>10) {
                    vm.edit(marks+it)
                    vm.choose(Tool.Pen)
                }
            }
            Tool.Hand -> vm.save()
            Tool.Pen,Tool.Shapes -> draft?.let { m ->
                if (active == Tool.Pen || m.delta.length()*camera.zoom > 3)
                    vm.edit(marks + m.copy(points=points.toList(),pressures=pressures.toList()))
                if (active==Tool.Shapes && !vm.keepTool && m.delta.length()*camera.zoom>3) {
                    vm.choose(Tool.Select)
                    vm.selected=setOf(m.id)
                }
            }
            Tool.Text -> {
                val original = marks.lastOrNull { it.type=="text" && it.hit(down,5f/camera.zoom) }
                vm.requestText(original?.start ?: down,original)
            }
            Tool.Lasso -> {
                val chosen = marks.filter { m ->
                    if (points.size < 3) m.hit(down,8f/camera.zoom)
                    else inside(m.box.center,points) || points.any { m.hit(it,2f/camera.zoom) }
                }
                vm.choose(Tool.Select)
                vm.selected = chosen.map { it.id }.toSet()
            }
            Tool.Select,Tool.Eraser -> if (active == Tool.Eraser && vm.eraser==Eraser.Area) {
                val area = marquee()
                vm.edit(marks.filterNot { it.type!="image" && area.encloses(it.bounds) })
            } else if (active == Tool.Select && vm.selected.isEmpty()) {
                val area = marquee()
                vm.selected = marks.filter { area.encloses(it.bounds) }.map { it.id }.toSet()
            } else preview?.let {
                val chosen = vm.selected
                vm.edit(it)
                vm.selected = it.map { m -> m.id }.filter { id -> id in chosen }.toSet()
            }
            null -> Unit
        }
        cancelStroke()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_CANCEL) {
            cancelStroke()
            stylus = false
            return true
        }
        if (action == MotionEvent.ACTION_DOWN) {
            parent.requestDisallowInterceptTouchEvent(true)
            begin(e,0)
        } else if (action == MotionEvent.ACTION_POINTER_DOWN &&
            e.getToolType(e.actionIndex) == MotionEvent.TOOL_TYPE_STYLUS) {
            begin(e,e.actionIndex)
        } else if (!stylus && e.pointerCount >= 2) {
            val a = Point(e.getX(0)/density,e.getY(0)/density)
            val b = Point(e.getX(1)/density,e.getY(1)/density)
            val center = (a+b)*.5f
            val distance = (a-b).length().coerceAtLeast(1f)
            if (action == MotionEvent.ACTION_POINTER_DOWN) cancelStroke()
            if (action == MotionEvent.ACTION_MOVE && span > 0f)
                vm.setCamera(camera.transform(previous,center,distance/span))
            previous = center
            span = distance
            if (action == MotionEvent.ACTION_POINTER_UP) {
                span = 0f
                vm.save()
            }
        } else if (active != null) {
            val index = e.findPointerIndex(pointer)
            if (index < 0) return true
            if (action == MotionEvent.ACTION_MOVE) {
                for (i in 0 until e.historySize) sample(Point(e.getHistoricalX(index,i)/density,
                    e.getHistoricalY(index,i)/density),e.getHistoricalPressure(index,i))
                sample(Point(e.getX(index)/density,e.getY(index)/density),e.getPressure(index))
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                && index == e.actionIndex) {
                sample(Point(e.getX(index)/density,e.getY(index)/density),e.getPressure(index))
                finish()
                stylus = false
            }
        }
        invalidate()
        return true
    }

}

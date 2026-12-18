package com.rillboard.android

import android.graphics.*
import android.util.Base64
import android.util.LruCache
import org.json.JSONObject
import kotlin.math.*

fun Bounds.rect() = RectF(left, top, right, bottom)

private fun textTypeface(style: JSONObject?): Typeface {
    val face = when (style?.optString("fontFace")) {
        "serif","book" -> Typeface.SERIF
        "mono" -> Typeface.MONOSPACE
        "hand" -> Typeface.create("cursive",Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }
    return Typeface.create(face,(if (style?.optBoolean("bold")==true) 1 else 0) +
        (if (style?.optBoolean("italic")==true) 2 else 0))
}

fun textMark(text: String, at: Point, size: Float, color: String, original: Mark? = null): Mark {
    val lines = text.lines()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = textTypeface(original?.style())
    }
    val mark = original ?: Mark("text", at, color, 1f)
    return mark.copy(text = text, fontSize = size,
        delta = Point(lines.maxOf { paint.measureText(it) }, size * 1.4f * lines.size))
}

fun bitmap(bytes: ByteArray): Bitmap {
    val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)
    require(opt.outWidth > 0 && opt.outHeight > 0) { "Invalid image." }
    while (max(opt.outWidth, opt.outHeight) / opt.inSampleSize > 2000) opt.inSampleSize *= 2
    opt.inJustDecodeBounds = false
    return requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt))
}

class Renderer {
    private val images = object : LruCache<String,Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val line = Path()

    fun render(canvas: Canvas, board: Board, view: Bounds, zoom: Float, dots: Boolean = false, pages: (() -> Unit)? = null) {
        canvas.drawColor(Color.parseColor(board.background))
        val paper = if (dots) Paper.Dots else board.paper
        if (paper != Paper.Plain) {
            var gap = if (paper == Paper.Ruled) 32f else 22f
            while (gap * zoom < 12f) gap *= 2
            paint.style = Paint.Style.FILL
            paint.color = if (paper == Paper.Dots) 0x30516387 else 0x29456398
            paint.strokeWidth = .8f / zoom
            val x0 = floor(view.left/gap)*gap
            val y0 = floor(view.top/gap)*gap
            val cols = (view.width/gap).toInt().coerceIn(0,500)+2
            val rows = (view.height/gap).toInt().coerceIn(0,500)+2
            repeat(rows) { i ->
                val y = y0+i*gap
                if (paper == Paper.Dots) repeat(cols) { j -> canvas.drawCircle(x0+j*gap,y,1f/zoom,paint) }
                else canvas.drawLine(view.left,y,view.right,y,paint)
            }
            if (paper == Paper.Grid) repeat(cols) { j ->
                canvas.drawLine(x0+j*gap,view.top,x0+j*gap,view.bottom,paint)
            }
        }
        pages?.invoke()
        drawMarks(canvas, board.marks, view)
    }

    fun drawMarks(canvas: Canvas, marks: List<Mark>, view: Bounds) {
        for (m in marks) {
            val b = m.bounds
            if (b.right >= view.left && b.left <= view.right && b.bottom >= view.top && b.top <= view.bottom)
                draw(canvas, m)
        }
    }

    fun draw(c: Canvas, m: Mark): Unit = with(m) {
        val b = box
        val center = b.center
        c.save()
        if (angle != 0f) c.rotate(Math.toDegrees(angle.toDouble()).toFloat(), center.x, center.y)
        val style = extra?.let(::JSONObject)
        line.rewind()
        paint.style = Paint.Style.STROKE
        paint.color = Color.parseColor(stroke)
        paint.alpha = opacity * 255 / 100
        paint.strokeWidth = width
        paint.pathEffect = when (style?.optString("dash")) {
            "dashed" -> DashPathEffect(floatArrayOf(10f,7f),0f)
            "dotted" -> DashPathEffect(floatArrayOf(1f,5f),0f)
            else -> null
        }
        when (type) {
            "plot" -> {
                val graph = requireNotNull(plot)
                c.translate(start.x,start.y)
                val scale = delta.x/graph.size.x
                c.scale(scale,scale)
                graph.parts.forEach { draw(c,it) }
            }
            "text" -> {
                paint.style = Paint.Style.FILL
                paint.textSize = fontSize
                paint.typeface = textTypeface(style)
                paint.isUnderlineText = style?.optBoolean("underline")==true
                text.lines().forEachIndexed { i,s -> c.drawText(s,start.x,start.y + fontSize*(1.12f+1.4f*i),paint) }
            }
            "image" -> {
                val src = requireNotNull(image)
                val decoded = images.get(src) ?: runCatching {
                    bitmap(Base64.decode(src.substringAfter(','),Base64.DEFAULT)).also { images.put(src,it) }
                }.getOrNull()
                if (decoded != null) c.drawBitmap(decoded, null, b.rect(), paint)
                else c.drawRect(b.rect(),paint)
            }
            "pencil" -> {
                c.translate(start.x,start.y)
                ink(c, points, pressures, nib, width, style?.optBoolean("plotCurve")==true)
            }
            "graphpaper" -> {
                val gap = (style?.optInt("gridSize",20) ?: 20).coerceIn(5,100)
                paint.strokeWidth = .7f
                val alpha = paint.alpha
                for (i in -min(1000,(b.width/2/gap).toInt())..min(1000,(b.width/2/gap).toInt())) {
                    paint.alpha = if (i==0 && style?.optBoolean("showAxes",true)!=false) alpha else alpha/4
                    c.drawLine(center.x+i*gap,b.top,center.x+i*gap,b.bottom,paint)
                }
                for (i in -min(1000,(b.height/2/gap).toInt())..min(1000,(b.height/2/gap).toInt())) {
                    paint.alpha = if (i==0 && style?.optBoolean("showAxes",true)!=false) alpha else alpha/4
                    c.drawLine(b.left,center.y+i*gap,b.right,center.y+i*gap,paint)
                }
            }
            else -> {
                fun trace(path: List<Point>) {
                    path.forEachIndexed { i, p ->
                        val v = vertex(p)
                        if (i==0) line.moveTo(v.x,v.y) else line.lineTo(v.x,v.y)
                    }
                }
                geometry?.let { trace(it.outline); line.close() }
                when (type) {
                    "rectangle" -> line.addRoundRect(b.rect(),3f,3f,Path.Direction.CW)
                    "ellipse" -> line.addOval(b.rect(),Path.Direction.CW)
                    "diamond" -> {
                        line.moveTo(center.x,b.top); line.lineTo(b.right,center.y)
                        line.lineTo(center.x,b.bottom); line.lineTo(b.left,center.y); line.close()
                    }
                    "line","arrow" -> {
                        val end = start+delta
                        line.moveTo(start.x,start.y); line.lineTo(end.x,end.y)
                        if (type == "arrow") {
                            val len = (delta.length()*.2f).coerceIn(8f,20f)
                            for (a in listOf(-.45f,.45f)) {
                                val tip = end - Point(len,0f).turn(atan2(delta.y,delta.x)+a)
                                line.moveTo(end.x,end.y); line.lineTo(tip.x,tip.y)
                            }
                        }
                    }
                }
                if (fill != "transparent" && type !in listOf("line","arrow")) {
                    paint.style = Paint.Style.FILL
                    paint.color = Color.parseColor(fill)
                    paint.alpha = opacity*255/100
                    if (style?.optString("fillStyle")=="hachure") {
                        c.save()
                        c.clipPath(line)
                        paint.style=Paint.Style.STROKE
                        val effect=paint.pathEffect
                        paint.pathEffect=null
                        paint.strokeWidth=1.5f
                        val step=max(7f,(b.width+b.height)/1000)
                        for (i in 0..((b.width+b.height)/step).toInt().coerceIn(0,1000)) {
                            val x=b.left+i*step
                            c.drawLine(x,b.top,x-b.height,b.bottom,paint)
                        }
                        paint.strokeWidth=width
                        paint.pathEffect=effect
                        c.restore()
                    } else c.drawPath(line,paint)
                    paint.style = Paint.Style.STROKE
                    paint.color = Color.parseColor(stroke)
                    paint.alpha = opacity*255/100
                }
                if ((style?.optInt("rough") ?: 0)>0) {
                    val sketch=DiscretePathEffect(10f,1.25f)
                    paint.pathEffect=paint.pathEffect?.let { ComposePathEffect(it,sketch) } ?: sketch
                }
                geometry?.edges?.forEach(::trace)
                c.drawPath(line,paint)
                if (geometry != null && geometry.hidden.isNotEmpty()) {
                    line.rewind()
                    geometry.hidden.forEach(::trace)
                    paint.pathEffect = DashPathEffect(floatArrayOf(5f,4f),0f)
                    c.drawPath(line,paint)
                }
            }
        }
        paint.pathEffect = null
        c.restore()
    }

    private fun ink(c: Canvas, pts: List<Point>, pressures: List<Float>, nib: Nib, width: Float, plot: Boolean) {
        val first = pts.first()
        if (pts.size == 1) {
            paint.style = Paint.Style.FILL
            c.drawCircle(first.x,first.y,width/2,paint)
            return
        }
        if (nib == Nib.Pencil && pressures.size == pts.size) {
            for (i in 1 until pts.size) {
                paint.strokeWidth = width * (.35f + 1.1f*pressures[i])
                c.drawLine(pts[i-1].x,pts[i-1].y,pts[i].x,pts[i].y,paint)
            }
            return
        }
        line.moveTo(first.x,first.y)
        for (i in 1 until pts.lastIndex) {
            val p = pts[i]
            val q = pts[i+1]
            if (plot) line.lineTo(p.x,p.y)
            else line.quadTo(p.x,p.y,(p.x+q.x)/2,(p.y+q.y)/2)
        }
        line.lineTo(pts.last().x,pts.last().y)
        c.drawPath(line,paint)
    }
}

package com.rillboard.android

import java.util.UUID
import kotlin.math.*

enum class Tool { Grid, Laser, Hand, Select, Lasso, Shapes, Pen, Text, Eraser }
enum class Nib(val thickness: Float) { Pen(2.5f), Pencil(2f), Marker(6f), Highlighter(16f) }
enum class Paper { Plain, Dots, Grid, Ruled }

data class Point(val x: Float, val y: Float) {
    operator fun plus(p: Point) = Point(x + p.x, y + p.y)
    operator fun minus(p: Point) = Point(x - p.x, y - p.y)
    operator fun times(s: Float) = Point(x * s, y * s)
    fun length() = hypot(x, y)
    fun turn(a: Float) = Point(x * cos(a) - y * sin(a), y * cos(a) + x * sin(a))
}

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val center get() = Point((left + right) / 2, (top + bottom) / 2)
    fun grow(d: Float) = Bounds(left - d, top - d, right + d, bottom + d)
    fun contains(p: Point) = p.x in left..right && p.y in top..bottom
    fun encloses(b: Bounds) = left <= b.left && top <= b.top && right >= b.right && bottom >= b.bottom
    fun union(other: Bounds) = Bounds(min(left, other.left), min(top, other.top),
        max(right, other.right), max(bottom, other.bottom))
}

data class Camera(val origin: Point = Point(0f, 0f), val zoom: Float = 1f) {
    fun world(screen: Point) = origin + screen * (1f / zoom)
    fun transform(from: Point, to: Point, ratio: Float): Camera {
        val scale = (zoom * ratio).coerceIn(.02f, 10f)
        return Camera(world(from) - to * (1f / scale), scale)
    }
}

private fun distance(p: Point, a: Point, b: Point): Float {
    val d = b - a
    val l2 = d.x * d.x + d.y * d.y
    if (l2 == 0f) return (p - a).length()
    val t = ((p.x - a.x) * d.x + (p.y - a.y) * d.y) / l2
    return (p - (a + d * t.coerceIn(0f, 1f))).length()
}

fun newId() = UUID.randomUUID().toString()

// Points are offsets from the start, matching the desktop drawing format.
data class Mark(
    val type: String, val start: Point, val stroke: String, val width: Float,
    val delta: Point = Point(0f, 0f), val points: List<Point> = emptyList(),
    val text: String = "", val fontSize: Float = 22f, val nib: Nib = Nib.Pen,
    val opacity: Int = if (nib == Nib.Highlighter) 32 else 100, val fill: String = "transparent",
    val pressures: List<Float> = emptyList(), val image: String? = null,
    val angle: Float = 0f, val id: String = newId(), val extra: String? = null,
    val plot: Plot? = null
) {
    val geometry = shapesByKey[type]
    fun vertex(p: Point) = Point(box.left+p.x*box.width,box.top+p.y*box.height)

    val box by lazy {
        val end = start + delta
        if (points.isEmpty()) Bounds(min(start.x, end.x), min(start.y, end.y),
            max(start.x, end.x), max(start.y, end.y))
        else Bounds(start.x + points.minOf { it.x }, start.y + points.minOf { it.y },
            start.x + points.maxOf { it.x }, start.y + points.maxOf { it.y })
    }
    val bounds by lazy {
        val c = box.center
        val w = (abs(cos(angle)) * box.width + abs(sin(angle)) * box.height) / 2
        val h = (abs(cos(angle)) * box.height + abs(sin(angle)) * box.width) / 2
        Bounds(c.x - w, c.y - h, c.x + w, c.y + h).grow(width / 2 + if (type == "arrow") 12 else 1)
    }

    fun hit(world: Point, radius: Float): Boolean {
        if (!bounds.grow(radius).contains(world)) return false
        val r = radius + width / 2
        val p = box.center + (world - box.center).turn(-angle)
        val local = p - start
        val edge = p - box.center
        val x = abs(edge.x)
        val y = abs(edge.y)
        val w = box.width / 2
        val h = box.height / 2
        return when (type) {
            "pencil" -> (local - points.first()).length() <= r ||
                (1 until points.size).any { distance(local, points[it-1], points[it]) <= r }
            "line", "arrow" -> distance(p, start, start + delta) <= r
            "rectangle" -> box.grow(r).contains(p) && (fill != "transparent" || x >= w-r || y >= h-r)
            "ellipse" -> hypot(x/(w+r), y/(h+r)) <= 1 && (fill != "transparent" ||
                w <= r || h <= r || hypot(x/(w-r), y/(h-r)) >= 1)
            "diamond" -> distance(Point(x,y), Point(0f,h), Point(w,0f)) <= r ||
                (fill != "transparent" && x/w + y/h <= 1)
            else -> geometry?.let { shape ->
                val polygon = shape.outline.map(::vertex)
                polygon.indices.any { distance(p,polygon[it],polygon[(it+1)%polygon.size])<=r } ||
                    (shape.edges+shape.hidden).any { distance(p,vertex(it.first()),vertex(it.last()))<=r } ||
                    (fill!="transparent" && inside(p,polygon))
            } ?: box.grow(r).contains(p)
        }
    }
}

data class Board(
    val id: String = newId(), val title: String = "Untitled", val folder: String = "",
    val marks: List<Mark> = emptyList(), val paper: Paper = Paper.Plain,
    val background: String = "#ffffff", val camera: Camera = Camera(), val pdf: Pages? = null,
    val timeline: String? = null
) {
    fun bounds() = marks.map { it.bounds }.reduceOrNull(Bounds::union)
    fun fit(size: Point): Camera {
        pdf?.let { return it.camera(currentPage(),size) }
        val b = bounds()?.grow(24f) ?: return Camera()
        val zoom = min(size.x/b.width, size.y/b.height).coerceIn(.02f, 2f)
        return Camera(b.center - size * (.5f/zoom), zoom)
    }
}

// Keep only the changed range. Appending a pen stroke stores one reference,
// even on a notebook with thousands of existing marks.
class History {
    private data class Change(val start: Int, val before: List<Mark>, val after: List<Mark>) {
        fun apply(marks: List<Mark>, undo: Boolean): List<Mark> {
            val removed = if (undo) after else before
            val inserted = if (undo) before else after
            return buildList {
                addAll(marks.subList(0,start))
                addAll(inserted)
                addAll(marks.subList(start+removed.size,marks.size))
            }
        }
    }
    private val past = ArrayDeque<Change>()
    private val future = ArrayDeque<Change>()
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    fun record(old: List<Mark>, next: List<Mark>) {
        val shared = min(old.size,next.size)
        var left=0
        var right=0
        while (left < shared && old[left] === next[left]) left++
        while (right < shared-left && old[old.lastIndex-right] === next[next.lastIndex-right]) right++
        past.addLast(Change(left,old.subList(left,old.size-right).toList(),next.subList(left,next.size-right).toList()))
        future.clear()
    }
    fun undo(current: List<Mark>): List<Mark> {
        if (!canUndo) return current
        val change=past.removeLast()
        future.addLast(change)
        return change.apply(current,true)
    }
    fun redo(current: List<Mark>): List<Mark> {
        if (!canRedo) return current
        val change=future.removeLast()
        past.addLast(change)
        return change.apply(current,false)
    }
}

val shapesByKey = Shape.entries.filter { it.outline.isNotEmpty() }.associateBy { it.key }

fun inside(p: Point, polygon: List<Point>): Boolean {
    var last = polygon.last()
    var odd = false
    for (q in polygon) {
        if ((q.y > p.y) != (last.y > p.y) &&
            p.x < (last.x-q.x)*(p.y-q.y)/(last.y-q.y)+q.x) odd = !odd
        last = q
    }
    return odd
}

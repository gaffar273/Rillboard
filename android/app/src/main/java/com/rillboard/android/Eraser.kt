package com.rillboard.android

import kotlin.math.*

enum class Eraser { Object, Brush, Area }

// Clip each segment against the brush circle, including sparsely sampled strokes.
// Bake rotation into world coordinates because each fragment has a new center.
fun Mark.cut(at: Point, radius: Float): List<Mark> {
    if ((type != "pencil" && type != "line") || !hit(at,radius)) return listOf(this)
    val source = if (type=="line") listOf(Point(0f,0f),delta) else points
    if (source.size == 1) return emptyList()
    val result = mutableListOf<Mark>()
    val run = mutableListOf<Point>()
    val pressure = mutableListOf<Float>()
    fun flush() {
        if (run.size >= 2) {
            val origin = run.first()
            result.add(copy(id=if (result.isEmpty()) id else newId(), start=origin, angle=0f,
                delta=run.last()-origin, pressures=pressure.toList(),
                points=if (type=="line") emptyList() else run.map { it-origin }))
        }
        run.clear()
        pressure.clear()
    }
    fun world(p: Point) = box.center + (start+p-box.center).turn(angle)
    val r = radius + width/2
    for (i in 1 until source.size) {
        val a = world(source[i-1])
        val d = world(source[i])-a
        val size = d.length()
        if (size == 0f) continue
        fun append(t: Float) {
            run.add(a+d*t)
            if (pressures.size==source.size)
                pressure.add(pressures[i-1]*(1-t)+pressures[i]*t)
        }
        val v = at-a
        val center = (v.x*d.x+v.y*d.y)/(size*size)
        val offset = (v-d*center).length()
        val half = sqrt(max(0f,r*r-offset*offset))/size
        val left = max(0f,center-half)
        val right = min(1f,center+half)
        if (run.isEmpty()) append(0f)
        if (left < right) {
            if (left>0f) append(left)
            flush()
            if (right>=1f) continue
            append(right)
        }
        append(1f)
    }
    flush()
    return result
}

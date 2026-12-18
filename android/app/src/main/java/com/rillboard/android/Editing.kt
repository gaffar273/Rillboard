package com.rillboard.android

import org.json.JSONObject

fun Mark.style() = extra?.let(::JSONObject) ?: JSONObject()

fun Mark.withStyle(vararg pairs: Pair<String,Any>): Mark {
    val obj = style()
    for ((key,value) in pairs) obj.put(key,value)
    return copy(extra=obj.toString())
}

fun Mark.rotated(center: Point, radians: Float): Mark {
    val offset = box.center-center
    return copy(start=start+(offset.turn(radians)-offset),angle=angle+radians)
}

// Move each selected run past a single neighbour without reversing stacked objects.
fun List<Mark>.layer(ids: Set<String>, forward: Boolean): List<Mark> {
    val next=toMutableList()
    val indices = if (forward) lastIndex-1 downTo 0 else 1..lastIndex
    for (i in indices) {
        val j=i+if (forward) 1 else -1
        if (next[i].id in ids && next[j].id !in ids) java.util.Collections.swap(next,i,j)
    }
    return next
}

fun Workspace.changeSelection(marks: List<Mark>) {
    val keep=selected
    edit(marks)
    selected=keep
}

fun Workspace.rotate(degrees: Float) {
    val center=board.marks.filter { it.id in selected }.map { it.box }.reduceOrNull(Bounds::union)?.center ?: return
    changeSelection(board.marks.map {
        if (it.id in selected) it.rotated(center,Math.toRadians(degrees.toDouble()).toFloat()) else it
    })
}

fun Workspace.insertDesign(design: Board) {
    val area=Point(size.x*.85f,(size.y-130f).coerceAtLeast(100f))
    val camera=design.fit(area)
    val scale=camera.zoom/board.camera.zoom
    val at=board.camera.world(Point(size.x*.075f,10f))
    val marks=design.marks.map { it.copy(id=newId(),width=(it.width*scale).coerceIn(.5f,20f),points=it.points.map { p -> p*scale },start=at+(it.start-camera.origin)*scale,
        delta=it.delta*scale,fontSize=it.fontSize*scale) }
    addDesign(marks)
}

// Keep a new diagram visible without covering earlier work. A PDF annotation
// belongs on the current page, so never auto-scroll it off the document.
fun Board.placeNew(items: List<Mark>, size: Point): Pair<List<Mark>,Camera> {
    val box=items.map {it.bounds}.reduce(Bounds::union)
    val pad=20f/camera.zoom
    val below=marks.asSequence().map {it.bounds}.filter {
        it.right>box.left-pad && it.left<box.right+pad && it.bottom>box.top-pad
    }.sortedBy {it.top}
    if(pdf!=null) return items to camera
    var dy=0f
    for (b in below) {
        if(b.top>box.bottom+dy+pad) break
        dy=maxOf(dy,b.bottom+pad-box.top)
    }
    if(dy==0f) return items to camera
    val shift=maxOf(0f,box.bottom+dy-camera.world(Point(size.x,size.y-145f)).y)
    return items.map {it.copy(start=it.start+Point(0f,dy))} to
        camera.copy(origin=camera.origin+Point(0f,minOf(shift,dy)))
}

fun Workspace.addDesign(items: List<Mark>) {
    val (placed,view)=board.placeNew(items,size)
    setCamera(view)
    edit(board.marks+placed)
    choose(Tool.Select)
    selected=placed.map {it.id}.toSet()
}

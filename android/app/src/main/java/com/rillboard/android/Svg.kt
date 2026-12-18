package com.rillboard.android

import java.io.Writer
import kotlin.math.*

private fun String.xml() = replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
    .replace("'","&apos;").replace("\"","&quot;")

fun Board.writeSvg(output: Writer) = with(output) {
    val region=bounds()?.grow(20f) ?: Bounds(0f,0f,600f,800f)
    write("<svg xmlns='http://www.w3.org/2000/svg' viewBox='${region.left} ${region.top} ${region.width} ${region.height}'>")
    if (pdf==null) {
        fun backdrop(color: String) = write("<rect x='${region.left}' y='${region.top}' width='${region.width}' height='${region.height}' fill='$color'/>")
        backdrop(background)
        if (paper!=Paper.Plain) {
            val d=if(paper==Paper.Ruled) 32 else 22
            write("<defs><pattern id='paper' width='$d' height='$d' patternUnits='userSpaceOnUse'>")
            if(paper==Paper.Dots) write("<circle cx='1' cy='1' r='1' fill='#516387' opacity='.2'/>")
            else {
                val vertical=if(paper==Paper.Grid) "M0 0V$d" else ""
                write("<path d='M0 0H$d $vertical' stroke='#456398' opacity='.25'/>")
            }
            write("</pattern></defs>")
            backdrop("url(#paper)")
        }
    }
    fun point(p: Point)="${p.x},${p.y}"
    fun mark(m: Mark) = with(m) {
        val opts=style()
        val b=box
        val rect="x='${b.left}' y='${b.top}' width='${b.width}' height='${b.height}'"
        val dash=when(opts.optString("dash")) {
            "dashed" -> "stroke-dasharray='10 7'"
            "dotted" -> "stroke-dasharray='1 5'"
            else -> ""
        }
        var paint=if(fill=="transparent") "none" else fill
        if (paint!="none" && opts.optString("fillStyle")=="hachure") {
            write("<defs><pattern id='h$id' width='7' height='7' patternUnits='userSpaceOnUse'><path d='M0 7L7 0' stroke='$paint' stroke-width='1.5'/></pattern></defs>")
            paint="url(#h$id)"
        }
        val angleDeg=Math.toDegrees(angle.toDouble())
        write("<g transform='rotate($angleDeg ${b.center.x} ${b.center.y})' opacity='${opacity/100f}' stroke='$stroke' stroke-width='$width' stroke-linecap='round' stroke-linejoin='round' fill='$paint' $dash>")
        fun path(pts: List<Point>,closed: Boolean=false,hidden: Boolean=false) {
            val tag=if(closed) "polygon" else "polyline"
            val extra=if(hidden) "stroke-dasharray='5 4'" else ""
            write("<$tag points='${pts.joinToString(" ",transform=::point)}' $extra/>")
        }
        when(type) {
            "text" -> {
                val face=when(opts.optString("fontFace")) {
                    "serif","book" -> "serif"
                    "mono" -> "monospace"
                    "hand" -> "cursive"
                    else -> "sans-serif"
                }
                val weight=if(opts.optBoolean("bold")) "bold" else "normal"
                val font=if(opts.optBoolean("italic")) "italic" else "normal"
                val decoration=if(opts.optBoolean("underline")) "underline" else "none"
                text.lines().forEachIndexed { i,s ->
                    write("<text xml:space='preserve' x='${start.x}' y='${start.y+fontSize*(1.12f+1.4f*i)}' fill='$stroke' stroke='none' font-family='$face' font-size='$fontSize' font-weight='$weight' font-style='$font' text-decoration='$decoration'>${s.xml()}</text>")
                }
            }
            "rectangle" -> write("<rect $rect rx='3'/>")
            "ellipse" -> write("<ellipse cx='${b.center.x}' cy='${b.center.y}' rx='${b.width/2}' ry='${b.height/2}'/>")
            "diamond" -> path(listOf(Point(b.center.x,b.top),Point(b.right,b.center.y),Point(b.center.x,b.bottom),Point(b.left,b.center.y)),true)
            "line","arrow" -> {
                val end=start+delta
                path(listOf(start,end))
                if(type=="arrow") for (a in listOf(-.45f,.45f)) {
                    val tip=end-Point((delta.length()*.2f).coerceIn(8f,20f),0f).turn(atan2(delta.y,delta.x)+a)
                    path(listOf(end,tip))
                }
            }
            "image" -> write("<image $rect preserveAspectRatio='none' href='${image.orEmpty().xml()}'/>")
            "pencil" -> {
                val pts=points.map { it+start }
                if(pts.size==1) write("<circle cx='${pts[0].x}' cy='${pts[0].y}' r='${width/2}' fill='$stroke' stroke='none'/>")
                else if (nib==Nib.Pencil && pressures.size==points.size) {
                    for(i in 1 until pts.size) write("<path d='M${point(pts[i-1])}L${point(pts[i])}' stroke-width='${width*(.35f+1.1f*pressures[i])}'/>")
                } else if (opts.optBoolean("plotCurve")) path(pts)
                else {
                    write("<path fill='none' d='M${point(pts.first())}")
                    for(i in 1 until pts.lastIndex) write("Q${point(pts[i])} ${point((pts[i]+pts[i+1])*.5f)}")
                    write("L${point(pts.last())}'/>")
                }
            }
            "graphpaper" -> {
                val gap=opts.optInt("gridSize",20).coerceIn(5,100)
                for(vertical in listOf(true,false)) {
                    val n=min(1000,((if(vertical) b.width else b.height)/2/gap).toInt())
                    for(i in -n..n) {
                        val d=if(vertical) "M${b.center.x+i*gap} ${b.top}V${b.bottom}" else "M${b.left} ${b.center.y+i*gap}H${b.right}"
                        val alpha=if(i==0 && opts.optBoolean("showAxes",true)) 1f else .25f
                        write("<path d='$d' opacity='$alpha' stroke-width='.7'/>")
                    }
                }
            }
            else -> geometry?.let { shape ->
                path(shape.outline.map(::vertex),true)
                shape.edges.forEach { path(it.map(::vertex)) }
                shape.hidden.forEach { path(it.map(::vertex),hidden=true) }
            }
        }
        write("</g>")
    }
    for(m in marks) if(m.plot!=null) m.plotParts().forEach(::mark) else mark(m)
    write("</svg>")
    flush()
}

package com.rillboard.android

import org.json.JSONObject
import kotlin.math.*

data class Plot(val formulas: String, val xmin: Double, val xmax: Double, val ymin: Double, val ymax: Double) {
    val rows = formulas.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val size get() = Point(360f,288f+20f*rows.size)

    init {
        require(rows.size in 1..4) { "Enter one to four functions, one per line." }
        for ((a,b) in listOf(xmin to xmax,ymin to ymax)) {
            require(a in -1e6..1e6 && b in -1e6..1e6 && b-a>=.001) {
                "Use limits within ±1000000, with the maximum at least 0.001 above the minimum."
            }
        }
    }
    fun json() = JSONObject().put("formulas",formulas).put("xmin",xmin).put("xmax",xmax)
        .put("ymin",ymin).put("ymax",ymax)

    companion object {
        fun read(o: JSONObject) = Plot(o.getString("formulas"),o.getDouble("xmin"),o.getDouble("xmax"),
            o.getDouble("ymin"),o.getDouble("ymax"))
    }

    // Keep geometry independent of the camera and reuse it during dragging and export.
    val parts: List<Mark> by lazy {
        buildList {
            fun x(v: Double) = 54f+288f*((v-xmin)/(xmax-xmin)).toFloat()
            fun y(v: Double) = 252f-234f*((v-ymin)/(ymax-ymin)).toFloat()
            fun label(text: String, p: Point, color: String="#394456", font: Float=11f) {
                add(Mark("text",p,color,1f,Point(text.length*font*.58f,font*1.4f),text=text,fontSize=font))
            }
            fun grid(a: Point, b: Point, axis: Boolean) {
                add(Mark("line",a,if(axis) "#53617b" else "#cbd5e1",if(axis) 1.4f else .7f,b-a))
            }
            fun ticks(low: Double, high: Double, count: Int, emit: (Double,String)->Unit) {
                val raw = (high-low)/count
                val unit = 10.0.pow(floor(log10(raw)))
                val step = listOf(1.0,2.0,5.0,10.0).first { it*unit >= raw }*unit
                val first = ceil(low/step).toLong()
                for (i in first..floor(high/step).toLong()) {
                    val value = i*step
                    emit(value,java.math.BigDecimal.valueOf(step).multiply(java.math.BigDecimal.valueOf(i))
                        .stripTrailingZeros().toPlainString())
                }
            }
            ticks(xmin,xmax,7) { v,s ->
                grid(Point(x(v),18f),Point(x(v),252f),v==0.0)
                label(s,Point(x(v)-3f*s.length,254f))
            }
            ticks(ymin,ymax,6) { v,s ->
                grid(Point(54f,y(v)),Point(342f,y(v)),v==0.0)
                label(s,Point(48f-6.3f*s.length,y(v)-8f))
            }
            label("x",Point(349f,y(0.0.coerceIn(ymin,ymax))-8f))
            label("y",Point(x(0.0.coerceIn(xmin,xmax))-3f,0f))
            rows.forEachIndexed { index, row ->
                val f = FunctionParser(row).parse()
                val color = listOf("#244bc4","#d92f43","#008264","#9333ba")[index]
                val run = mutableListOf<Point>()
                val before = size
                fun flush() {
                    if (run.size>1) {
                        val a = run.first()
                        add(Mark("pencil",a,color,2.4f,run.last()-a,run.map { it-a },
                            extra="""{"plotCurve":true}"""))
                    }
                    run.clear()
                }
                // Refine steep segments to distinguish a steep line from a jump or pole.
                var samples=0
                fun segment(a: Double, u: Double, b: Double, v: Double, depth: Int) {
                    require(++samples<=12000) { "Too much detail. Narrow the x range." }
                    if (!u.isFinite() || !v.isFinite() || min(u,v)>ymax || max(u,v)<ymin) {
                        flush()
                        return
                    }
                    if (abs(v-u)>(ymax-ymin)/32) {
                        if (depth==0) { flush(); return }
                        val mid=(a+b)/2
                        val z=f(mid)
                        segment(a,u,mid,z,depth-1)
                        segment(mid,z,b,v,depth-1)
                        return
                    }
                    fun clipped(t: Double) = Point(x(a+(b-a)*t),y((u+(v-u)*t).coerceIn(ymin,ymax)))
                    if (run.isEmpty()) run.add(clipped(if (u in ymin..ymax) 0.0 else (u.coerceIn(ymin,ymax)-u)/(v-u)))
                    run.add(clipped(if (v in ymin..ymax) 1.0 else (v.coerceIn(ymin,ymax)-u)/(v-u)))
                    if (v !in ymin..ymax) flush()
                }
                var a=xmin
                var u=f(a)
                for (i in 1..576) {
                    val b=xmin+(xmax-xmin)*i/576
                    val v=f(b)
                    segment(a,u,b,v,8)
                    a=b
                    u=v
                }
                flush()
                require(size>before) { "Function ${index+1} isn’t visible. Check its domain or change the limits." }
                val legend = if (row.length>42) row.take(41)+"…" else row
                label(legend,Point(54f,278f+20f*index),color,13f)
            }
        }
    }
}

fun Mark.plotParts(): List<Mark> {
    val graph = requireNotNull(plot)
    val scale = delta.x/graph.size.x
    return graph.parts.map { part ->
        part.copy(start=start+part.start*scale,delta=part.delta*scale,
            points=part.points.map { it*scale },fontSize=part.fontSize*scale,width=part.width*scale,id=newId()).rotated(box.center,angle)
    }
}

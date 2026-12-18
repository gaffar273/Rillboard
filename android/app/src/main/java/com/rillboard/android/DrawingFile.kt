package com.rillboard.android

import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.number(name: String, fallback: Float = 0f) =
    optDouble(name, fallback.toDouble()).toFloat().also { require(it.isFinite()) }

private val hex = Regex("#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})")
private fun color(value: String, fallback: String): String {
    if (!hex.matches(value)) return fallback
    return if (value.length == 4) "#" + value.drop(1).map { "$it$it" }.joinToString("") else value
}

object DrawingFile {
    private fun encodeMark(m: Mark): JSONObject = with(m) {
        val obj = extra?.let { JSONObject(it) } ?: JSONObject()
        obj.put("id", id).put("type", type).put("x", start.x).put("y", start.y)
            .put("w", delta.x).put("h", delta.y).put("stroke", stroke).put("strokeWidth", width)
            .put("penStyle", nib.name.lowercase()).put("fill", fill).put("opacity", opacity)
            .put("angle", angle).put("rough", obj.optInt("rough",0)).put("fillStyle", obj.optString("fillStyle","solid"))
        if (plot != null) obj.put("plot",plot.json())
        if (image != null) obj.put("src", image)
        if (type == "text") obj.put("text", text).put("fontSize", fontSize)
            .put("fontFace", obj.optString("fontFace", "sans"))
        if (points.isNotEmpty()) {
            val array = JSONArray()
            points.forEachIndexed { i,p ->
                val xy = JSONArray().put(p.x).put(p.y)
                pressures.getOrNull(i)?.let { xy.put(it) }
                array.put(xy)
            }
            obj.put("points", array).put("smoothInk", true)
        }
        obj
    }

    fun encode(board: Board, local: Boolean = false): String = with(board) {
        val elements = JSONArray()
        marks.forEach { mark ->
            if (!local && mark.plot!=null) mark.plotParts().forEach { elements.put(encodeMark(it)) }
            else elements.put(encodeMark(mark))
        }
        JSONObject().put("type", "excalidraw").put("version", 2).put("source", "Rillboard")
            .apply { if(local && timeline!=null) put("timeline",timeline) }
            .apply { if (local && pdf != null) put("pageHeights",JSONArray(pdf.pages.map { it.height })) }
            .put("title", title).put("background", background).put("elements", elements)
            .put("paper", paper.name).put("viewX", camera.origin.x).put("viewY", camera.origin.y)
            .put("zoom", camera.zoom).toString()
    }

    private fun mark(o: JSONObject): Mark {
        val type = when (val t = o.getString("type")) {
            "plot" -> t
            "freedraw" -> "pencil"
            "pencil", "rectangle", "diamond", "ellipse", "line", "arrow", "text", "image", "graphpaper" -> t
            else -> if (t in shapesByKey) t else throw IllegalArgumentException("Unsupported drawing object: $t")
        }
        val points = mutableListOf<Point>()
        val pressure = mutableListOf<Float>()
        val start = Point(o.number("x"), o.number("y"))
        var delta = Point(o.number("w",o.number("width",100f)), o.number("h",o.number("height",100f)))
        val array = o.optJSONArray("points")
        if (type == "pencil") {
            require(array != null && array.length() > 0)
            for (i in 0 until array.length()) {
                val p = array.getJSONArray(i)
                val x = p.getDouble(0).toFloat()
                val y = p.getDouble(1).toFloat()
                require(x.isFinite() && y.isFinite())
                points.add(Point(x,y))
                if (p.length() > 2) pressure.add(p.getDouble(2).toFloat().coerceIn(.05f,1f))
            }
        } else if (type in listOf("line","arrow") && array != null && array.length() >= 2) {
            val end = array.getJSONArray(array.length()-1)
            delta = Point(end.getDouble(0).toFloat(),end.getDouble(1).toFloat())
            require(delta.length().isFinite())
        }
        val image = if (type == "image") o.getString("src").also {
            require(it.startsWith("data:image/") && it.contains(";base64,"))
        } else null
        val extra = JSONObject()
        for (key in listOf("bold","italic","underline","fontFace","dash","gridSize","showAxes","documentPage","plotCurve")) {
            if (o.has(key)) extra.put(key, o.get(key))
        }
        if (o.optInt("rough")>0) extra.put("rough",1)
        if (o.optString("fillStyle")=="hachure") {
            extra.put("fillStyle","hachure")
        }
        return Mark(type, start, color(o.optString("stroke",o.optString("strokeColor")), "#17181d"),
            o.number("strokeWidth",2f).coerceIn(.5f,20f), delta, points, o.optString("text"),
            o.number("fontSize",22f).coerceIn(.1f,10000f),
            Nib.entries.find { it.name.equals(o.optString("penStyle"), true) } ?: Nib.Pen,
            o.optInt("opacity",100).coerceIn(0,100), color(o.optString("fill", o.optString("backgroundColor")), "transparent"),
            pressure.takeIf { it.size == points.size }.orEmpty(), image, o.number("angle"),
            o.optString("id").takeIf { it.matches(Regex("[a-zA-Z0-9_-]{1,80}")) } ?: newId(),
            extra.takeIf { it.length() != 0 }?.toString(),
            if (type=="plot") Plot.read(o.getJSONObject("plot")).also { it.parts } else null)
    }

    // A saved desktop lesson opens as its final continuous drawing. Never replay
    // actions against a student's current board or change the source file.
    private fun lesson(steps: JSONArray, count: Int=steps.length()): JSONArray {
        val items = linkedMapOf<String,JSONObject>()
        fun add(o: JSONObject) { items[o.getString("id")] = o }
        for (i in 0 until count) {
            val step = steps.getJSONObject(i)
            step.optJSONArray("snapshot")?.let { snap ->
                items.clear()
                for (j in 0 until snap.length()) add(snap.getJSONObject(j))
            }
            val actions = step.getJSONArray("actions")
            for (j in 0 until actions.length()) {
                val a = actions.getJSONObject(j)
                when (a.getString("op")) {
                    "add" -> add(a.getJSONObject("element"))
                    "remove" -> items.remove(a.getString("id"))
                    "update" -> {
                        val target = items.getValue(a.getString("id"))
                        val changes = a.getJSONObject("changes")
                        changes.keys().forEach { target.put(it,changes.get(it)) }
                    }
                    else -> error("Unknown lesson action")
                }
            }
        }
        return JSONArray(items.values)
    }

    fun decode(json: String, fallbackName: String = "Untitled", local: Boolean = false): Board {
        val obj = JSONObject(json)
        val steps=obj.optJSONArray("steps")
        val timeline=if(local) obj.optString("timeline").takeIf { it.isNotEmpty() }
            else steps?.takeIf { it.length()>0 && !obj.has("elements") }?.toString()
        val array = obj.optJSONArray("elements") ?: lesson(requireNotNull(steps))
        val heights = if (local) obj.optJSONArray("pageHeights") else null
        return Board(pdf = heights?.let { Pages(List(it.length()) { i -> it.getDouble(i).toFloat() }) },
            title = obj.optString("title").trim().ifBlank { fallbackName },timeline=timeline,
            marks = readMarks(array), paper = Paper.entries.find { it.name == obj.optString("paper") } ?: Paper.Plain,
            background = color(obj.optString("background"), "#ffffff"),
            camera = if (local) Camera(Point(obj.number("viewX"), obj.number("viewY")),
                obj.number("zoom",1f).coerceIn(.02f,10f)) else Camera())
    }

    data class Frame(val marks: List<Mark>, val caption: String, val duration: Long, val count: Int)

    fun frame(timeline: String,index: Int): Frame {
        val steps=JSONArray(timeline)
        val step=steps.getJSONObject(index)
        return Frame(readMarks(lesson(steps,index+1)),step.optString("caption"),
            step.optLong("durationMs",4000L).coerceIn(1000L,60000L),steps.length())
    }

    private fun readMarks(array: JSONArray): List<Mark> {
        val ids = hashSetOf<String>()
        val marks = buildList {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                if (!o.optBoolean("isDeleted")) {
                    val m = mark(o)
                    add(if (ids.add(m.id)) m else m.copy(id = newId()))
                }
            }
        }
        return marks
    }
}

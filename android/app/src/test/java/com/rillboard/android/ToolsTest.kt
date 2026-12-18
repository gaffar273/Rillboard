package com.rillboard.android

import org.junit.Assert.*
import org.junit.Test

class ToolsTest {
    @Test fun boxSelectionIncludesOnlyEnclosedMarks() {
        val area = Bounds(0f,0f,100f,100f)
        val mark = Mark("rectangle",Point(90f,90f),"#000000",2f,Point(-80f,-80f))
        assertTrue(area.encloses(mark.bounds))
        assertFalse(area.encloses(mark.copy(angle=.785f).bounds))
    }
    @Test fun brushSplitsSparseInkAndUndoRestoresPressure() {
        val ink = Mark("pencil",Point(0f,0f),"#17181d",2f,
            points=listOf(Point(0f,0f),Point(100f,0f)), pressures=listOf(.1f,.9f))
        val pieces = ink.cut(Point(50f,0f),9f)
        assertEquals(2,pieces.size)
        assertEquals(40f,pieces.first().box.right,.01f)
        assertEquals(.58f,pieces.last().pressures.first(),.001f)
        assertNotEquals(pieces.first().id,pieces.last().id)
        val history = History()
        history.record(listOf(ink),pieces)
        assertEquals(listOf(ink),history.undo(pieces))
        assertEquals(pieces,history.redo(listOf(ink)))
        val line = ink.copy(type="line",points=emptyList(),pressures=emptyList(),delta=Point(100f,0f),angle=1.5707964f)
        assertEquals(2,line.cut(Point(50f,0f),5f).size)
    }
    @Test fun desktopOutlinesCanBeSelectedAndReopened() {
        assertEquals(14,shapesByKey.size)
        for ((key,shape) in shapesByKey) {
            val mark = Mark(key,Point(100f,100f),"#17181d",2f,Point(-100f,-100f))
            assertTrue(mark.hit(mark.vertex(shape.outline.first()),1f))
            assertEquals(mark,DrawingFile.decode(DrawingFile.encode(Board(marks=listOf(mark)))).marks.single())
        }
    }
    @Test fun layersRotationAndStyles() {
        val marks=(0..4).map { Mark("rectangle",Point(it*10f,0f),"#17181d",2f,id=it.toString()) }
        val selected=setOf("1","2")
        val moved=marks.layer(selected,true)
        assertEquals(listOf("0","3","1","2","4"),moved.map { it.id })
        assertEquals(marks,moved.layer(selected,false))
        val rotated=marks[2].rotated(Point(0f,0f),1.5707964f)
        assertEquals(20f,rotated.start.y,.001f)
        val mark=rotated.withStyle("fillStyle" to "hachure","dash" to "dotted")
        val result=DrawingFile.decode(DrawingFile.encode(Board(marks=listOf(mark)))).marks.single()
        assertEquals("hachure",result.style().getString("fillStyle"))
        assertEquals("dotted",result.style().getString("dash"))
    }
    @Test fun templatesAndGrid() {
        val source=java.io.File("src/main/assets/templates.json").readText()
        val designs=org.json.JSONArray(source)
        assertEquals(9,designs.length())
        for (i in 0 until designs.length()) assertTrue(DrawingFile.decode(designs.get(i).toString()).marks.isNotEmpty())
        val grid=Mark("graphpaper",Point(1f,3f),"#17181d",1f,Point(100f,200f))
            .withStyle("gridSize" to 30,"showAxes" to false)
        val copy=DrawingFile.decode(DrawingFile.encode(Board(marks=listOf(grid)))).marks.single()
        assertFalse(copy.style().getBoolean("showAxes"))
        assertEquals(30,copy.style().getInt("gridSize"))
    }
    @Test fun versionRetentionAndIsolation() {
        val dir=kotlin.io.path.createTempDirectory().toFile()
        val files=Versions(dir)
        val board=Board(title="Before")
        try {
            files.save(board,true,100000)
            files.save(board.copy(title="After"),false,100001)
            assertEquals(listOf(100000L),files.list(board.id))
            assertEquals("Before",files.read(board.id,100000).title)
            repeat(21) { files.save(board,true,100002L+it) }
            assertEquals(20,files.list(board.id).size)
            assertTrue(files.list("other").isEmpty())
        } finally {
            files.delete(board.id)
            dir.delete()
        }
    }
    @Test fun svgIsVectorAndEscapesText() {
        val plot=Plot("sin(x)",-4.0,4.0,-2.0,2.0)
        val marks=listOf(Mark("plot",Point(0f,0f),"#244bc4",1f,plot.size,plot=plot,angle=.4f),
            Mark("text",Point(5f,5f),"#17181d",1f,text="A & B <test>"),
            Mark("hexagon",Point(20f,20f),"#17181d",1f,Point(80f,100f)))
        val out=java.io.StringWriter()
        Board(marks=marks,paper=Paper.Grid).writeSvg(out)
        val svg=javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(out.toString().byteInputStream())
        assertEquals(1,svg.getElementsByTagName("polygon").length)
        assertTrue(svg.getElementsByTagName("polyline").length>0)
        assertTrue(svg.documentElement.textContent.contains("A & B <test>"))
    }
    @Test fun lessonReviewPreservesOriginalStepsAfterSaving() {
        val json="""{"steps":[{"caption":"First","actions":[{"op":"add","element":{"type":"text","id":"t","text":"Before"}}]},
            {"actions":[{"op":"update","id":"t","changes":{"text":"After"}}]}]}"""
        val board=DrawingFile.decode(json)
        val reopened=DrawingFile.decode(DrawingFile.encode(board,true),local=true)
        val source=requireNotNull(reopened.timeline)
        assertEquals("Before",DrawingFile.frame(source,0).marks.single().text)
        assertEquals("After",DrawingFile.frame(source,1).marks.single().text)
        assertEquals("After",reopened.marks.single().text)
    }

    @Test fun newDesignAvoidsExistingMarks() {
        val old=Mark("rectangle",Point(10f,10f),"#17181d",2f,Point(100f,200f))
        val board=Board(marks=listOf(old))
        val (placed,view)=board.placeNew(listOf(old.copy(id="new")),Point(400f,500f))
        assertTrue(placed.single().bounds.top>old.bounds.bottom)
        assertTrue(view.origin.y>0f)
    }
}

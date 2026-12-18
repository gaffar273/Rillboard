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
}

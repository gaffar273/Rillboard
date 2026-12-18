package com.rillboard.android

import org.junit.Assert.*
import org.junit.Test

class BoardTest {
    private val ink = Mark("pencil", Point(12f,14f), "#2244ff", 3f,
        points=listOf(Point(0f,0f),Point(100f,100f)), pressures=listOf(.3f,.8f))

    @Test fun transformsKeepPinchAnchor() {
        val camera = Camera(Point(-42f,30f),2f)
        val start = Point(32f,84f)
        val end = Point(112f,104f)
        assertEquals(camera.world(start),camera.transform(start,end,2f).world(end))
    }

    @Test fun eraserUsesInkInsteadOfBoundingRectangle() {
        assertTrue(ink.hit(Point(62f,64f),2f))
        assertFalse(ink.hit(Point(12f,94f),2f))
        val ellipse = Mark("ellipse",Point(10f,10f),"#000000",1f,Point(-20f,-20f))
        assertFalse(ellipse.hit(Point(0f,0f),1f))
        assertTrue(ellipse.hit(Point(0f,10f),1f))
    }

    @Test fun undoHasNoFixedDepthAndANewEditDropsRedo() {
        val history = History()
        var marks = emptyList<Mark>()
        repeat(155) {
            val next = marks+ink.copy(id=it.toString())
            history.record(marks,next)
            marks=next
        }
        repeat(155) {
            marks=history.undo(marks)
            assertEquals(154-it,marks.size)
        }
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
        marks=history.redo(marks)
        assertEquals("0",marks.single().id)
        assertTrue(history.canUndo)
        history.record(marks,emptyList())
        assertFalse(history.canRedo)
    }

    @Test fun longBoardAndPenPressureRoundTrip() {
        val original = Board(marks=List(2200) { ink.copy(id="ink_$it") },
            paper=Paper.Grid,camera=Camera(Point(40f,5500f),.75f))
        val reopened=DrawingFile.decode(DrawingFile.encode(original,true),local=true)
        assertEquals(original.marks,reopened.marks)
        assertEquals(original.camera,reopened.camera)
        assertEquals(original.paper,reopened.paper)
    }

    @Test fun pagesAreSeparateFromAnnotationsAndPersistLocally() {
        val pdf=Pages(List(1500){ 800f })
        val board=Board(marks=listOf(ink),pdf=pdf)
        val copy=DrawingFile.decode(DrawingFile.encode(board,true),local=true)
        assertEquals(1500,copy.pdf!!.pages.size)
        val last=copy.copy(camera=pdf.camera(1499,Point(400f,750f)))
        assertEquals(1499,last.currentPage())
        val tail = last.copy(camera=Camera(Point(0f,pdf.pages.last().top-55f),1.6f))
        assertEquals(1499,tail.currentPage())
        assertEquals(1,last.marks.size)
        assertNull(DrawingFile.decode(DrawingFile.encode(board)).pdf)
    }

    @Test fun lessonCorrectionsKeepEarlierWriting() {
        val lesson="""{"title":"Notes","steps":[
            {"actions":[{"op":"add","element":{"type":"text","id":"a","x":10,"y":20,"text":"Hello"}}]},
            {"actions":[{"op":"update","id":"a","changes":{"text":"Updated"}},
                        {"op":"add","element":{"type":"text","id":"b","x":10,"y":2000,"text":"Next"}}]}]}"""
        val notes=DrawingFile.decode(lesson)
        assertEquals(listOf("Updated","Next"),notes.marks.map { it.text })
        assertEquals(2000f,notes.marks.last().start.y)
    }
}

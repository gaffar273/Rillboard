package com.rillboard.android

import org.junit.Assert.*
import org.junit.Test

class PlotTest {
    @Test fun expressions() {
        assertEquals(-3.0,FunctionParser("y=-x^2 + 2sin(pi/2) - 1").parse()(2.0),.0001)
        assertEquals(512.0,FunctionParser("2^3^2").parse()(0.0),.0001)
        assertEquals(.25,FunctionParser("x^-2").parse()(2.0),.0001)
        for (bad in listOf("sin(","x+","a(x)","x^","1.2.3","x)","".padEnd(200,'-')))
            assertThrows(IllegalArgumentException::class.java) { FunctionParser(bad).parse() }
    }

    @Test fun discontinuitiesAndInvalidWindows() {
        val curves=Plot("1/x",-4.1,4.0,-3.0,3.0).parts.filter { it.type=="pencil" }
        assertEquals(2,curves.size)
        assertTrue(curves.first().box.right<curves.last().box.left)
        assertThrows(IllegalArgumentException::class.java) { Plot("x",1.0,1.0,-5.0,5.0) }
        assertThrows(IllegalArgumentException::class.java) { Plot("sqrt(x)",-4.0,-1.0,-5.0,5.0).parts }
    }

    @Test fun graphPersistsAndExportsAsDesktopGeometry() {
        val graph=Plot("x^2\nsin(x)",-6.0,6.0,-4.0,4.0)
        val m=Mark("plot",Point(10f,0f),"#244bc4",1f,graph.size,plot=graph)
        val board=Board(marks=listOf(m))
        assertEquals(m,DrawingFile.decode(DrawingFile.encode(board,true),local=true).marks.single())
        val exported=DrawingFile.decode(DrawingFile.encode(board)).marks
        assertEquals(2,exported.count { it.type=="pencil" })
        assertTrue(exported.all { it.type in listOf("text","pencil","line") })
    }
}

package com.rillboard.android

import android.view.KeyEvent
import android.view.KeyEvent.*

fun Workspace.shortcut(e: KeyEvent): Boolean {
    if (e.isAltPressed || e.isMetaPressed || e.repeatCount>0) return false
    fun draw(value: Shape) { shape=value; choose(Tool.Shapes) }
    if(e.isCtrlPressed) when(e.keyCode) {
        KEYCODE_Z -> step(!e.isShiftPressed)
        KEYCODE_Y -> step(false)
        KEYCODE_A -> { choose(Tool.Select); selected=board.marks.map { it.id }.toSet() }
        KEYCODE_D -> duplicate()
        KEYCODE_N -> open()
        KEYCODE_S -> panel=Panel.Export
        else -> return false
    } else when(e.keyCode) {
        KEYCODE_P,KEYCODE_7 -> { nib=previousNib; choose(Tool.Pen) }
        KEYCODE_G -> choose(Tool.Grid)
        KEYCODE_V -> choose(Tool.Select)
        KEYCODE_1 -> if(e.isShiftPressed) moveCamera(board.fit(size)) else choose(Tool.Select)
        KEYCODE_S -> choose(Tool.Lasso)
        KEYCODE_H -> choose(Tool.Hand)
        KEYCODE_T,KEYCODE_8 -> choose(Tool.Text)
        KEYCODE_E,KEYCODE_0 -> choose(Tool.Eraser)
        KEYCODE_R,KEYCODE_2 -> draw(Shape.Rectangle)
        KEYCODE_D,KEYCODE_3 -> draw(Shape.Diamond)
        KEYCODE_O,KEYCODE_4 -> draw(Shape.Ellipse)
        KEYCODE_A,KEYCODE_5 -> draw(Shape.Arrow)
        KEYCODE_L,KEYCODE_6 -> draw(Shape.Line)
        KEYCODE_ESCAPE -> selected=emptySet()
        KEYCODE_FORWARD_DEL,KEYCODE_DEL -> if(selected.isNotEmpty()) edit(board.marks.filterNot { it.id in selected })
        else -> return false
    }
    return true
}

package com.rillboard.android

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

enum class Dock(val alignment: Alignment) {
    Left(Alignment.CenterStart), Top(Alignment.TopCenter), Right(Alignment.CenterEnd), Bottom(Alignment.BottomCenter)
}

@Composable
fun Header(vm: Workspace) {
    BoxWithConstraints(Modifier.fillMaxWidth().background(Chrome)) {
        val wide = maxWidth >= 680.dp
        val item = Modifier.width(if(maxWidth < 360.dp) 40.dp else 46.dp).height(48.dp)
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal=10.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).clickable { vm.showBoards() }
                .padding(start=3.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo),"My boards",Modifier.size(31.dp))
                Spacer(Modifier.width(8.dp))
                if (wide || vm.welcome) {
                    Text("Rillboard",fontFamily=Geist,fontSize=20.sp,fontWeight=FontWeight.SemiBold,
                        letterSpacing=(-1).sp,maxLines=1)
                    if (wide) {
                        Spacer(Modifier.width(18.dp))
                        Box(Modifier.widthIn(max=175.dp)) { Pill(vm.board.title,R.drawable.ic_folder) { vm.showBoards() } }
                    }
                } else Column {
                    Text(vm.board.title,fontFamily=Geist,fontWeight=FontWeight.SemiBold,
                        fontSize=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis,letterSpacing=(-.4).sp)
                }
            }
            Control(R.drawable.ic_undo,"Undo",item,enabled=vm.canUndo) { vm.step(true) }
            Control(R.drawable.ic_redo,"Redo",item,enabled=vm.canRedo) { vm.step(false) }
            if (wide) {
                Spacer(Modifier.width(8.dp))
                Pill("Style",R.drawable.ic_settings) { vm.panel=Panel.Style }
                Spacer(Modifier.width(8.dp))
                Pill("Export",R.drawable.ic_export,true) { vm.panel=Panel.Export }
            } else Control(R.drawable.ic_export,"Export",item) { vm.panel=Panel.Export }
            Control(R.drawable.ic_menu,"Main menu",item) { vm.panel=Panel.Menu }
        }
    }
    HorizontalDivider(color=Edge)
}

@Composable
private fun ToolsBody(vm: Workspace, files: Files, expanded: Boolean, width: Dp, vertical: Boolean) {
    val item = if (vertical) Modifier.width(46.dp).height(width) else Modifier.width(width).height(46.dp)
    fun drawing(n: Nib) = vm.tool == Tool.Pen && vm.nib == n
    fun use(n: Nib) {
        if (drawing(n) && !vm.welcome) vm.panel=Panel.Style else {
            if (vm.nib != n) vm.thickness=n.thickness
            vm.nib=n
            vm.choose(Tool.Pen)
        }
    }
    Control(R.drawable.ic_hand,"Hand",item,vm.tool==Tool.Hand) { vm.choose(Tool.Hand) }
    val pen = vm.previousNib
    val icon = when (pen) {
        Nib.Pen -> R.drawable.ic_pen
        Nib.Pencil -> R.drawable.ic_pencil
        else -> R.drawable.ic_marker
    }
    Control(icon,pen.name,item,drawing(pen)) { use(pen) }
    Control(R.drawable.ic_highlighter,"Highlighter",item,drawing(Nib.Highlighter)) { use(Nib.Highlighter) }
    Control(R.drawable.ic_eraser,"Eraser",item,vm.tool==Tool.Eraser) {
        if (vm.tool==Tool.Eraser) vm.panel=Panel.Eraser else vm.choose(Tool.Eraser)
    }
    Control(R.drawable.ic_cursor,"Select",item,vm.tool==Tool.Select) {
        if (vm.tool==Tool.Select) vm.panel=Panel.Selection else vm.choose(Tool.Select)
    }
    if (expanded) {
        Control(R.drawable.ic_lasso,"Lasso",item,vm.tool==Tool.Lasso) { vm.choose(Tool.Lasso) }
        Control(vm.shape.icon,"Shapes",item,vm.tool==Tool.Shapes) { vm.panel=Panel.Shapes }
        Control(R.drawable.ic_graph,"Plot functions",item) { vm.graph() }
        Control(R.drawable.ic_text,"Text",item,vm.tool==Tool.Text) { vm.choose(Tool.Text) }
        Control(R.drawable.ic_image,"Insert image",item,click=files.photo)
        Box(if(vertical) Modifier.width(25.dp).height(1.dp).background(Edge)
            else Modifier.width(1.dp).height(25.dp).background(Edge))
        for ((hex,label) in listOf("#17181d" to "Black", "#244bc4" to "Blue", "#e03131" to "Red")) {
            Box(item.semantics { contentDescription=label }.clickable {
                if (drawing(Nib.Highlighter)) vm.highlight=hex else vm.ink=hex
            },Alignment.Center) {
                Box(Modifier.size(26.dp).border(1.5.dp,if(vm.color==hex) Accent else Color.Transparent,
                    CircleShape).padding(4.dp).background(Color(android.graphics.Color.parseColor(hex)),CircleShape))
            }
        }
    }
    Box(item.clip(CircleShape).semantics { contentDescription="Color and style" }
        .clickable(role=Role.Button) { vm.panel=Panel.Style },Alignment.Center) {
        val spectrum = listOf(0xffe03131,0xffffce2e,0xff22bd7c,0xff00a6e4,0xff244bc4,0xffae47e2,0xffe03131)
        Box(Modifier.size(28.dp).background(Brush.sweepGradient(spectrum.map { Color(it) }),CircleShape)
            .padding(3.dp).background(Color.White,CircleShape).padding(2.dp)
            .background(Color(android.graphics.Color.parseColor(vm.color)),CircleShape))
    }
    val extra = when (vm.tool) {
        Tool.Grid -> R.drawable.ic_grid
        Tool.Lasso -> R.drawable.ic_lasso
        Tool.Text -> R.drawable.ic_text
        Tool.Shapes -> vm.shape.icon
        else -> R.drawable.ic_plus
    }
    Control(if(expanded) R.drawable.ic_plus else extra,"More tools",item,!expanded && extra!=R.drawable.ic_plus) {
        vm.panel=Panel.Insert
    }
}

@Composable
fun Tools(vm: Workspace, files: Files) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tablet = maxWidth >= 600.dp && maxHeight >= 465.dp
        val dock = if (tablet) vm.dock else Dock.Bottom
        val vertical = dock==Dock.Left || dock==Dock.Right
        val along = if (vertical) maxHeight else maxWidth
        val expanded = tablet && along >= 620.dp
        val grip = if (tablet) 32.dp else 0.dp
        val count = if (expanded) 15 else 7
        val density = LocalDensity.current
        // Divide whole pixels so rounding every button cannot clip the last one.
        val width = with(density) {
            minOf(48.dp, ((along-34.dp-grip).roundToPx()/count).toDp())
        }
        val container = constraints
        var drag by remember(dock) { mutableStateOf(Offset.Zero) }
        val alignment = dock.alignment
        val palette = Modifier.align(alignment).padding(10.dp)
            .offset { IntOffset(drag.x.roundToInt(),drag.y.roundToInt()) }
        if (!vm.welcome) {
            val leftPad = if (dock==Dock.Left) 74.dp else 12.dp
            val rightPad = if (dock==Dock.Right) 74.dp else 12.dp
            val bottomPad = if (dock==Dock.Bottom && !vm.collapsed) 80.dp else 12.dp
            if (vm.selected.isEmpty()) {
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(start=leftPad,end=rightPad,bottom=bottomPad),
                    verticalAlignment=Alignment.CenterVertically) {
                    Surface(onClick={ vm.panel=Panel.Zoom },shape=RoundedCornerShape(12.dp),
                        color=Chrome,border=BorderStroke(1.dp,Edge)) {
                        Row(Modifier.padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                            Glyph(R.drawable.ic_fit,"View",size=16)
                            Spacer(Modifier.width(7.dp))
                            Text("${(vm.board.camera.zoom*100).roundToInt()}%",fontSize=13.sp,fontWeight=FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (vm.board.pdf==null) when (vm.tool) {
                        Tool.Eraser -> {
                            val mode = if (vm.eraser==Eraser.Brush) "Brush · "+vm.brushSize.toInt()+" dp" else vm.eraser.name
                            Pill(mode,R.drawable.ic_eraser) { vm.panel=Panel.Eraser }
                        }
                        Tool.Select -> Pill("Box or lasso",R.drawable.ic_lasso) { vm.panel=Panel.Selection }
                        else -> Unit
                    }
                    vm.board.pdf?.let { pdf ->
                        Surface(onClick={vm.panel=Panel.Page},shape=RoundedCornerShape(12.dp),
                            color=Chrome,border=BorderStroke(1.dp,Edge)) {
                            Text("Page ${vm.board.currentPage()+1} / ${pdf.pages.size}",
                                Modifier.padding(horizontal=13.dp,vertical=9.dp),fontSize=13.sp,color=Accent)
                        }
                    }
                }
            }
        }
        if (vm.collapsed) {
            Surface(palette,shape=CircleShape,shadowElevation=5.dp,color=MaterialTheme.colorScheme.surface) {
                Control(R.drawable.ic_pencil,"Expand tools",Modifier.size(50.dp),true) { vm.collapsed=false }
            }
        } else Surface(palette,shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surface,
            shadowElevation=6.dp,border=BorderStroke(1.dp,Edge)) {
            val handle: @Composable ()->Unit = {
                if (tablet) {
                    val handleSize = if(vertical) Modifier.size(46.dp,32.dp) else Modifier.size(32.dp,46.dp)
                    Box(handleSize.semantics { contentDescription="Drag to dock or tap to minimize" }
                        .clickable { vm.collapsed=true }
                        .pointerInput(dock,container) {
                            detectDragGestures(onDragCancel={drag=Offset.Zero},onDragEnd={
                                val px = with(density) { 36.dp.toPx() }
                                val offset = with(density) { width.toPx()*count/2f }
                                val x = when (dock) { Dock.Left -> px; Dock.Right -> container.maxWidth-px; else -> container.maxWidth/2f-offset }
                                val y = when (dock) { Dock.Top -> px; Dock.Bottom -> container.maxHeight-px; else -> container.maxHeight/2f-offset }
                                val center = Offset(x,y)+drag
                                vm.setDockPosition(listOf(Dock.Left to center.x,Dock.Right to container.maxWidth-center.x,
                                    Dock.Top to center.y,Dock.Bottom to container.maxHeight-center.y).minBy { it.second }.first)
                                drag=Offset.Zero
                            }) { change, amount -> change.consume(); drag+=amount }
                        },Alignment.Center) {
                        Box((if(vertical) Modifier.size(24.dp,4.dp) else Modifier.size(4.dp,24.dp))
                            .background(Color(0xffbfc2cb),CircleShape))
                    }
                }
            }
            if (vertical) Column(Modifier.padding(5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                handle()
                ToolsBody(vm,files,expanded,width,true)
            } else Row(Modifier.padding(5.dp),verticalAlignment=Alignment.CenterVertically) {
                handle()
                ToolsBody(vm,files,expanded,width,false)
            }
        }
    }
}

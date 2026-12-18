package com.rillboard.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*

@Composable
private fun Orbits(modifier: Modifier) {
    Canvas(modifier) {
        drawRect(Brush.radialGradient(listOf(Color(0xff315ab3),Color(0xff121c30)),
            Offset(size.width*.8f,size.height*.85f),size.maxDimension*.8f))
        val spacing=20.dp.toPx()
        for (i in 0..(size.width/spacing).toInt())
            drawLine(Color(0x19bad0ff),Offset(i*spacing,0f),Offset(i*spacing,size.height))
        for (i in 0..(size.height/spacing).toInt())
            drawLine(Color(0x19bad0ff),Offset(0f,i*spacing),Offset(size.width,i*spacing))
        fun ellipse(angle: Float, w: Float, h: Float, color: Color) {
            val rect = Size(size.width*w,size.height*h)
            rotate(angle) { drawOval(color,center-rect.center,rect,style=Stroke(1.dp.toPx())) }
        }
        ellipse(36f,.56f,.68f,Color(0xaaa0bfff))
        ellipse(-42f,.82f,.46f,Color(0xcce4ecff))
        ellipse(21f,.62f,.32f,Color(0x77abc7ff))
        drawCircle(Brush.radialGradient(listOf(Color(0x77a0bfff), Color.Transparent),center,22.dp.toPx()),22.dp.toPx())
        drawCircle(Color.White,4.dp.toPx())
    }
}

@Composable
fun Welcome(vm: Workspace, files: Files, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().padding(horizontal=18.dp,vertical=78.dp),
        contentAlignment=Alignment.Center) {
        val large = maxWidth >= 560.dp
        val short = maxHeight < 245.dp
        val narrow = maxWidth < 326.dp
        Surface(Modifier.widthIn(max=if (large) 600.dp else 414.dp).fillMaxWidth(),
            color=Chrome,shape=RoundedCornerShape(23.dp),border=BorderStroke(1.dp,Edge),shadowElevation=10.dp) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal=if (narrow) 12.dp else 24.dp,vertical=if (short) 8.dp else 24.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        val title = if (large) 49.sp else if (narrow) 32.sp else 37.sp
                        Text("Your ",fontFamily=Geist,fontWeight=FontWeight.SemiBold,fontSize=title,letterSpacing=(-2).sp)
                        Text("whiteboard",fontFamily=Serif,fontSize=title*1.17f,color=Accent,letterSpacing=(-1).sp,maxLines=1)
                    }
                    if (!short) {
                        Spacer(Modifier.height(8.dp))
                        Text("Sketch ideas, draw diagrams, and work through lessons.",color=Muted,
                            fontFamily=Geist,fontSize=15.sp,lineHeight=22.sp)
                    }
                    Spacer(Modifier.height(if (short) 4.dp else 18.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Pill("Start drawing",R.drawable.ic_pencil,true,true) { vm.choose(Tool.Pen) }
                        Pill("My boards",R.drawable.ic_folder,rounded=true) { vm.showBoards() }
                    }
                    if (!short) {
                        Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                            fun openTemplates() { vm.panel=Panel.Templates }
                            listOf("Open a file" to files.open,"Import PDF" to files.pdf,
                                "Templates" to ::openTemplates).forEach { (label,action) ->
                                Text(label,Modifier.clickable(onClick=action).padding(vertical=9.dp),
                                    color=Accent,fontSize=13.sp,fontFamily=Geist,
                                    fontWeight=FontWeight.SemiBold,textDecoration=TextDecoration.Underline)
                            }
                        }
                    }
                }
                if (large) Orbits(Modifier.fillMaxHeight().fillMaxWidth(.32f))
            }
        }
    }
}

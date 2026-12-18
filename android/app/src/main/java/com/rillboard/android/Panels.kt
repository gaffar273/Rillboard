package com.rillboard.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import java.text.DateFormat
import java.util.Date

@Composable
private fun Item(icon: Int, title: String, note: String = "", selected: Boolean = false, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
        .background(if (selected) Selected else Color.Transparent)
        .clickable(role=Role.Button,onClick=click).heightIn(min=48.dp).padding(horizontal=10.dp,vertical=7.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        Glyph(icon,color=Accent)
        Column(Modifier.weight(1f)) {
            Text(title,fontFamily=Geist,fontSize=15.sp,fontWeight=FontWeight.SemiBold,
                maxLines=2,overflow=TextOverflow.Ellipsis)
            if (note.isNotEmpty()) Text(note,color=Muted,fontFamily=Geist,fontSize=12.sp)
        }
        if (selected) Glyph(R.drawable.ic_check,color=Accent)
    }
}

@Composable
private fun Field(value: String, label: String, multiline: Boolean=false, number: Boolean=false, change: (String)->Unit) {
    OutlinedTextField(value,change,Modifier.fillMaxWidth().padding(vertical=5.dp),label={ Text(label) },
        singleLine=!multiline,minLines=if (multiline) 3 else 1,maxLines=if (multiline) 8 else 1,
        keyboardOptions=KeyboardOptions(keyboardType=if (number) KeyboardType.Number else KeyboardType.Text),
        shape=RoundedCornerShape(12.dp))
}

@Composable
private fun Done(label: String, enabled: Boolean=true, click: ()->Unit) {
    Button(onClick=click,enabled=enabled,modifier=Modifier.fillMaxWidth().padding(top=10.dp).height(48.dp)) {
        Text(label,fontFamily=Geist,fontWeight=FontWeight.SemiBold)
    }
}

@Composable
private fun Label(text: String) {
    Text(text,Modifier.padding(start=5.dp,top=12.dp,bottom=6.dp),color=Muted,fontFamily=Geist,fontSize=13.sp)
}

@Composable
private fun Style(vm: Workspace) {
    Label("Writing tool")
    Row(Modifier.fillMaxWidth()) {
        Nib.entries.forEachIndexed { i,nib ->
            val chosen = vm.nib == nib && vm.tool == Tool.Pen
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                .background(if (chosen) Selected else Color.Transparent)
                .clickable {
                    vm.tool=Tool.Pen
                    vm.selected=emptySet()
                    if (nib != Nib.Highlighter) vm.previousNib=nib
                    vm.nib=nib
                    vm.thickness=nib.thickness
                }.padding(vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Glyph(listOf(R.drawable.ic_pen,R.drawable.ic_pencil,R.drawable.ic_marker,R.drawable.ic_highlighter)[i],
                    color=if(chosen) Accent else Ink)
                Text(if(i==3) "Highlight" else nib.name,fontSize=12.sp,color=if(chosen) Accent else Ink)
            }
        }
    }
    Label("Ink color")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        listOf("#17181d" to "Black","#244bc4" to "Blue","#e03131" to "Red","#087f5b" to "Green",
            "#8c38bf" to "Purple","#ff922b" to "Orange","#ffce2e" to "Yellow").forEach { (hex,name) ->
            val chosen = vm.color==hex
            Box(Modifier.weight(1f).height(46.dp).semantics { contentDescription=name; selected=chosen }
                .clickable {
                    if (vm.tool == Tool.Pen && vm.nib==Nib.Highlighter) vm.highlight=hex else vm.ink=hex
                },Alignment.Center) {
                Box(Modifier.size(36.dp).border(if(chosen) 2.dp else 0.dp,if(chosen) Accent else Color.Transparent,
                    CircleShape).padding(4.dp).background(Color(android.graphics.Color.parseColor(hex)),CircleShape))
                if(chosen) Glyph(R.drawable.ic_check,color=if (hex=="#ffce2e") Ink else Color.White,size=17)
            }
        }
    }
    if (vm.tool == Tool.Text) {
        Label("Text size   ${vm.fontSize.toInt()}")
        Slider(vm.fontSize,{ vm.fontSize=it },valueRange=8f..96f)
    } else {
        Label("Stroke width   ${"%.1f".format(vm.thickness)}")
        Slider(vm.thickness,{ vm.thickness=it },valueRange=.5f..20f)
    }
    if (vm.tool==Tool.Shapes) Row(verticalAlignment=Alignment.CenterVertically) {
        Checkbox(vm.filled,{ vm.filled=it }); Text("Fill shapes")
    }
    HorizontalDivider(color=Edge)
    Label("Paper")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        Paper.entries.forEach { p ->
            val chosen = vm.board.paper==p
            Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                .background(if (chosen) Selected else Color.Transparent)
                .clickable { vm.update(vm.board.copy(paper=p)) }.padding(vertical=12.dp),Alignment.Center) {
                Text(p.name,color=if(chosen) Accent else Ink)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Stylus only",fontWeight=FontWeight.SemiBold)
            Text("Use fingers to move the board.",color=Muted,fontSize=12.sp)
        }
        Switch(vm.stylusOnly,{vm.stylusOnly=it})
    }
    Done("Done") { vm.welcome=false; vm.panel=null }
}

@Composable
private fun LibraryPanel(vm: Workspace) {
    var search by remember { mutableStateOf("") }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Pill("New board",R.drawable.ic_plus,true) { vm.open() }
        Pill("Templates",R.drawable.ic_sparkles) { vm.panel=Panel.Templates }
    }
    Field(search,"Search boards or folders") { search=it }
    val entries = vm.entries.filter { (it.title+" "+it.folder).contains(search.trim(),ignoreCase=true) }
    if (entries.isEmpty()) Label("No matching boards")
    for (entry in entries) {
        val active=vm.board.id==entry.id
        val date=DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(entry.modified))
        Item(R.drawable.ic_folder,entry.title,listOf(entry.folder,date).filter { it.isNotEmpty() }.joinToString(" · "),active) {
            if (active) { vm.panel=null; vm.welcome=false } else vm.open(entry.id)
        }
    }
}

@Composable
fun Panels(vm: Workspace, files: Files) {
    val panel=vm.panel ?: return
    val board=vm.board
    val title = when (panel) {
        Panel.Style -> "Style"
        Panel.Insert -> "Drawing tools"
        Panel.Zoom -> "View"
        Panel.Menu -> board.title
        Panel.Boards -> "My boards"
        Panel.Details -> "Board details"
        Panel.Export -> "Export"
        Panel.Shapes -> "Shapes"
        Panel.Text -> if(vm.textRequest.original!=null) "Edit text" else "Add text"
        Panel.Delete -> "Delete this board?"
        Panel.Templates -> "Templates"
        Panel.Page -> "Go to page"
        Panel.Help -> "Using Rillboard"
    }
    Dialog({ vm.panel=null },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(horizontal=16.dp,vertical=20.dp).widthIn(max=460.dp).fillMaxWidth(),
            shape=RoundedCornerShape(22.dp),color=Color.White) {
            Column(Modifier.padding(17.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f).padding(start=6.dp),fontSize=22.sp,fontWeight=FontWeight.SemiBold,
                        fontFamily=Geist,letterSpacing=(-.8).sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Control(R.drawable.ic_close,"Close") { vm.panel=null }
                }
                key(panel) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        when (panel) {
                            Panel.Insert -> {
                                Item(R.drawable.ic_cursor,"Select and resize") { vm.choose(Tool.Select) }
                                Item(R.drawable.ic_rectangle,"Shapes and arrows") { vm.panel=Panel.Shapes }
                                Item(R.drawable.ic_text,"Text") { vm.choose(Tool.Text) }
                                Item(R.drawable.ic_image,"Insert image",click=files.photo)
                                Item(R.drawable.ic_settings,"Style and paper") { vm.panel=Panel.Style }
                                Item(R.drawable.ic_minus,"Minimize toolbar") { vm.collapsed=true; vm.panel=null }
                            }
                            Panel.Zoom -> {
                                fun zoom(ratio:Float) {
                                    val center=vm.size*.5f
                                    vm.moveCamera(board.camera.transform(center,center,ratio))
                                }
                                Item(R.drawable.ic_fit,if (board.pdf==null) "Fit drawing" else "Fit page width") {
                                    vm.moveCamera(board.fit(vm.size)); vm.panel=null
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,
                                    verticalAlignment=Alignment.CenterVertically) {
                                    Control(R.drawable.ic_minus,"Zoom out") { zoom(.8f) }
                                    TextButton(onClick={zoom(1f/board.camera.zoom)}) { Text("Reset to 100%") }
                                    Control(R.drawable.ic_plus,"Zoom in") { zoom(1.25f) }
                                }
                                Done("Done") { vm.panel=null }
                            }
                            Panel.Menu -> {
                                Item(R.drawable.ic_plus,"New board") { vm.open() }
                                Item(R.drawable.ic_folder,"My boards",board.folder) { vm.showBoards() }
                                Item(R.drawable.ic_pencil,"Rename or move") { vm.panel=Panel.Details }
                                Item(R.drawable.ic_settings,"Style and paper") { vm.panel=Panel.Style }
                                Item(R.drawable.ic_sparkles,"Templates") { vm.panel=Panel.Templates }
                                HorizontalDivider(color=Edge)
                                Item(R.drawable.ic_file,"Open a file","Drawing, saved lesson or PDF",click=files.open)
                                Item(R.drawable.ic_download,"Import PDF",click=files.pdf)
                                Item(R.drawable.ic_image,"Insert image",click=files.photo)
                                Item(R.drawable.ic_export,"Export") { vm.panel=Panel.Export }
                                HorizontalDivider(color=Edge)
                                Item(R.drawable.ic_shield,"Using Rillboard") { vm.panel=Panel.Help }
                                Item(R.drawable.ic_trash,"Delete board") { vm.panel=Panel.Delete }
                            }
                            Panel.Delete -> {
                                Text("This removes “${board.title}” and its annotations from this device. Original files stay in place.")
                                Done("Delete board") { vm.open(deleteCurrent=true) }
                                TextButton(onClick={vm.panel=null}) { Text("Cancel") }
                            }
                            Panel.Boards -> LibraryPanel(vm)
                            Panel.Details -> {
                                var name by remember { mutableStateOf(board.title) }
                                var folder by remember { mutableStateOf(board.folder) }
                                Field(name,"Board name") { name=it }
                                Field(folder,"Folder") { folder=it }
                                Done("Save details",name.isNotBlank()) {
                                    vm.update(board.copy(title=name.trim(),folder=folder.trim()))
                                    vm.panel=null
                                }
                            }
                            Panel.Templates -> {
                                Label("Start a new board")
                                Paper.entries.forEachIndexed { i,p ->
                                    Item(R.drawable.ic_grid,listOf("Blank canvas","Dot journal","Graph paper","Ruled notebook")[i]) {
                                        vm.open(fresh=Board(title=p.name+" board",paper=p))
                                    }
                                }
                            }
                            Panel.Export -> {
                                val pdf=board.pdf!=null
                                Item(R.drawable.ic_file,"Save as PDF",if (pdf) "All pages with on-page annotations" else "The entire board") {
                                    files.export(Format.PDF)
                                }
                                Item(R.drawable.ic_image,"Save as PNG",if (pdf) "Page ${board.currentPage()+1}" else "The entire board") {
                                    files.export(Format.PNG)
                                }
                                Item(R.drawable.ic_save,"Save editable drawing",
                                    if (pdf) "Annotations only, including notes outside pages" else "Open on Android or desktop") {
                                    files.export(Format.Drawing)
                                }
                            }
                            Panel.Shapes -> Shape.entries.forEach { shape ->
                                Item(shape.icon,shape.name,selected=vm.shape==shape && vm.tool==Tool.Shapes) {
                                    vm.shape=shape; vm.choose(Tool.Shapes)
                                }
                            }
                            Panel.Style -> Style(vm)
                            Panel.Text -> {
                                val request=vm.textRequest
                                val original=request.original
                                var text by remember { mutableStateOf(original?.text.orEmpty()) }
                                Field(text,"Text",multiline=true) { text=it }
                                Done(if(original==null) "Add text" else "Save text",text.isNotBlank()) {
                                    val mark=textMark(text,request.at,original?.fontSize ?: vm.fontSize,vm.ink,original)
                                    vm.edit(if(original==null) board.marks+mark else board.marks.map { if(it==original) mark else it })
                                    vm.panel=null
                                }
                            }
                            Panel.Page -> board.pdf?.let { pdf ->
                                var page by remember { mutableStateOf("") }
                                Field(page,"Page 1–${pdf.pages.size}",number=true) { page=it }
                                fun jump(index: Int) { vm.moveCamera(pdf.camera(index,vm.size)); vm.panel=null }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                    TextButton(onClick={ jump(0) }) { Text("First page") }
                                    TextButton(onClick={ jump(pdf.pages.lastIndex) }) { Text("Last page") }
                                }
                                Done("Go",page.toIntOrNull() in 1..pdf.pages.size) { jump(page.toInt()-1) }
                            }
                            Panel.Help -> Text("""Draw with one finger or a stylus. Tap the active pen to choose a nib and ink color.

On tablets, drag the toolbar grip to dock it on any edge. Tap the grip to minimize. On phones, use More tools to minimize.

Use two fingers to pan and pinch to zoom. The hand tool lets you scroll with one finger.

Select a mark or loop around several with the lasso. Drag to move, or pull the blue handle to resize. Tap text with the text tool to edit it.

The eraser removes whole strokes. Use Select to delete an image.

PDF pages stay behind your ink. Tap the page number to jump. PDF export includes marks inside page boundaries.""",
                                Modifier.padding(6.dp),fontFamily=Geist,lineHeight=23.sp)
                        }
                    }
                }
            }
        }
    }
}

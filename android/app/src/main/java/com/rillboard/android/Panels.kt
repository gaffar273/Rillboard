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
import androidx.compose.ui.graphics.nativeCanvas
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
fun Field(value: String, label: String, multiline: Boolean=false, number: Boolean=false, change: (String)->Unit) {
    OutlinedTextField(value,change,Modifier.fillMaxWidth().padding(vertical=5.dp),label={ Text(label) },
        singleLine=!multiline,minLines=if (multiline) 3 else 1,maxLines=if (multiline) 8 else 1,
        keyboardOptions=KeyboardOptions(keyboardType=if (number) KeyboardType.Number else KeyboardType.Text),
        shape=RoundedCornerShape(12.dp))
}

@Composable
fun Done(label: String, enabled: Boolean=true, click: ()->Unit) {
    Button(onClick=click,enabled=enabled,modifier=Modifier.fillMaxWidth().padding(top=10.dp).height(48.dp)) {
        Text(label,fontFamily=Geist,fontWeight=FontWeight.SemiBold)
    }
}

@Composable
fun Label(text: String) {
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
    if (vm.tool==Tool.Shapes) {
        Choices(listOf("clean","hand-drawn"),if(vm.rough) "hand-drawn" else "clean") { vm.rough=it=="hand-drawn" }
        Choices(listOf("solid","dashed","dotted"),vm.dash) { vm.dash=it }
        if (vm.filled) Choices(listOf("solid","hachure"),if(vm.hatch) "hachure" else "solid") { vm.hatch=it=="hachure" }
    }
    if (vm.tool==Tool.Shapes || (vm.tool==Tool.Pen && vm.nib!=Nib.Highlighter)) {
        Label("Opacity  "+vm.opacity+"%")
        Slider(vm.opacity.toFloat(),{vm.opacity=it.toInt()},valueRange=5f..100f)
    }
    HorizontalDivider(color=Edge)
    Label("App theme")
    Choices(listOf("light","dark","system"),vm.theme,vm::changeTheme)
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
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text("Keep shape tool active",Modifier.weight(1f))
        Switch(vm.keepTool,{vm.keepTool=it})
    }
    Done("Done") { vm.welcome=false; vm.panel=null }
}

private fun versionDate(time: Long)=DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.MEDIUM).format(Date(time))

@Composable
private fun LibraryPanel(vm: Workspace) {
    var search by remember { mutableStateOf("") }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Pill("New board",R.drawable.ic_plus,true) { vm.open() }
        Pill("Templates",R.drawable.ic_sparkles) { vm.panel=Panel.Templates }
    }
    Field(search,"Search boards or folders") { search=it }
    var folder by remember { mutableStateOf<String?>(null) }
    val folders=vm.entries.map { it.folder }.distinct().sorted()
    if (folders.size>1) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        FilterChip(folder==null,{folder=null},{Text("All folders")})
        for (name in folders) FilterChip(folder==name,{folder=name},{Text(name.ifBlank { "Unfiled" })})
    }
    val entries = vm.entries.filter { (folder==null || it.folder==folder) && (it.title+" "+it.folder).contains(search.trim(),ignoreCase=true) }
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
        Panel.Eraser -> "Eraser"
        Panel.PdfRange -> "Import PDF"
        Panel.Replay -> "Review lesson"
        Panel.Advanced -> "Advanced graphs"
        Panel.Calculator -> "Symbolic calculator"
        Panel.Versions -> "Version history"
        Panel.Restore -> "Restore version?"
        Panel.Clear -> "Clear canvas?"
        Panel.Library -> "Drawing library"
        Panel.Grid -> "Blank graph paper"
        Panel.Properties -> "Selection properties"
        Panel.Graph -> if(vm.editingGraph==null) "Plot functions" else "Edit graph"
        Panel.Selection -> "Selection"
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
        Panel.License -> "License"
    }
    Dialog({ vm.panel=null },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(horizontal=16.dp,vertical=20.dp).widthIn(max=460.dp).fillMaxWidth(),
            shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(17.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f).padding(start=6.dp),fontSize=22.sp,fontWeight=FontWeight.SemiBold,
                        fontFamily=Geist,letterSpacing=(-.8).sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Control(R.drawable.ic_close,"Close") { vm.panel=null }
                }
                key(panel) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        when (panel) {
                            Panel.Eraser -> {
                                fun use(mode: Eraser) { vm.eraser=mode; vm.choose(Tool.Eraser) }
                                Item(R.drawable.ic_rectangle,"Object","Remove a whole mark.",vm.eraser==Eraser.Object) { use(Eraser.Object) }
                                Item(R.drawable.ic_eraser,"Brush","Cut through ink and lines.",vm.eraser==Eraser.Brush) { use(Eraser.Brush) }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                                    for (size in listOf(8,20,40)) {
                                        FilterChip(vm.brushSize==size.toFloat(),{
                                            vm.brushSize=size.toFloat()
                                            use(Eraser.Brush)
                                        },{ Text("$size dp") })
                                    }
                                }
                                Item(R.drawable.ic_fit,"Area","Drag around marks to erase.",vm.eraser==Eraser.Area) { use(Eraser.Area) }
                            }
                            Panel.Selection -> {
                                Item(R.drawable.ic_cursor,"Select","Tap a mark or drag a box around several.") { vm.choose(Tool.Select) }
                                Item(R.drawable.ic_lasso,"Lasso","Draw a loop around marks.") { vm.choose(Tool.Lasso) }
                                Item(R.drawable.ic_check,"Select all") {
                                    vm.choose(Tool.Select)
                                    vm.selected=board.marks.map { it.id }.toSet()
                                }
                            }
                            Panel.Grid -> {
                                Label("Grid spacing")
                                Choices(listOf("10","20","30","40"),vm.gridSize.toString()) { vm.gridSize=it.toInt() }
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(vm.axes,{vm.axes=it})
                                    Text("Show axes")
                                }
                                Done("Drag to draw grid") {vm.choose(Tool.Grid)}
                            }
                            Panel.PdfRange -> {
                                val context=androidx.compose.ui.platform.LocalContext.current.applicationContext
                                val uri=requireNotNull(vm.importUri)
                                Done("Import all pages") { vm.loadFile { context.importBoard(uri) } }
                                Label("Or choose a page range")
                                var from by remember { mutableStateOf("1") }
                                var to by remember { mutableStateOf("") }
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.weight(1f)) { Field(from,"First page",number=true) {from=it} }
                                    Box(Modifier.weight(1f)) { Field(to,"Last page",number=true) {to=it} }
                                }
                                val first=from.toIntOrNull() ?: 0
                                val last=to.toIntOrNull() ?: 0
                                Done("Import selected pages",first>0 && last>=first) {
                                    vm.loadFile { context.importBoard(uri,first..last) }
                                }
                            }
                            Panel.Replay -> board.timeline?.let { Replay(it) }
                            Panel.Advanced -> AdvancedGraph(vm)
                            Panel.Calculator -> Calculator(vm)
                            Panel.Versions -> {
                                Label("Up to 20 local versions. Earlier work is saved automatically as you edit, at most once a minute.")
                                Done("Save a version now") { vm.versions(true) }
                                for (time in vm.versions) Item(R.drawable.ic_undo,versionDate(time),"Restore this version") {
                                    vm.restoreStamp=time
                                    vm.panel=Panel.Restore
                                }
                            }
                            Panel.Restore -> {
                                Text("Restore the drawing from "+versionDate(vm.restoreStamp)+"? The current drawing will be saved in history first.")
                                Done("Restore version") { vm.restore() }
                                TextButton(onClick={vm.panel=Panel.Versions}) { Text("Cancel") }
                            }
                            Panel.Clear -> {
                                Text("Remove all marks from this board? You can undo this. Imported PDF pages stay in place.")
                                Done("Clear canvas") { vm.edit(emptyList()); vm.panel=null }
                                TextButton(onClick={vm.panel=null}) { Text("Cancel") }
                            }
                            Panel.Library -> Designs(vm,false)
                            Panel.Properties -> Properties(vm)
                            Panel.Graph -> GraphPanel(vm)
                            Panel.Insert -> {
                                Item(R.drawable.ic_graph,"Plot functions","Draw one or more curves on shared axes.") { vm.graph() }
                                Item(R.drawable.ic_graph,"Advanced graphs","Implicit, polar, parametric and calculus") { vm.panel=Panel.Advanced }
                                Item(R.drawable.ic_calculator,"Symbolic calculator") { vm.panel=Panel.Calculator }
                                Item(R.drawable.ic_grid,"Blank graph paper") { vm.panel=Panel.Grid }
                                Item(R.drawable.ic_lasso,"Selection and lasso") { vm.panel=Panel.Selection }
                                Item(R.drawable.ic_rectangle,"Shapes and arrows") { vm.panel=Panel.Shapes }
                                Item(R.drawable.ic_text,"Text") { vm.choose(Tool.Text) }
                                Item(R.drawable.ic_image,"Insert image",click=files.photo)
                                Item(R.drawable.ic_folder,"Drawing library") { vm.panel=Panel.Library }
                                Item(R.drawable.ic_eraser,"Eraser options",vm.eraser.name) { vm.panel=Panel.Eraser }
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
                                if(board.timeline!=null) Item(R.drawable.ic_arrow,"Review lesson") { vm.panel=Panel.Replay }
                                Item(R.drawable.ic_undo,"Version history") { vm.versions() }
                                Item(R.drawable.ic_fit,"Present drawing","Pan, zoom or use a laser pointer.") { vm.present(true) }
                                Item(R.drawable.ic_pencil,"Rename or move") { vm.panel=Panel.Details }
                                Item(R.drawable.ic_settings,"Style and paper") { vm.panel=Panel.Style }
                                Item(R.drawable.ic_sparkles,"Templates") { vm.panel=Panel.Templates }
                                HorizontalDivider(color=Edge)
                                Item(R.drawable.ic_file,"Open a file","Drawing, saved lesson, PDF, DOCX or PPTX",click=files.open)
                                Item(R.drawable.ic_download,"Import PDF",click=files.pdf)
                                Item(R.drawable.ic_image,"Insert image",click=files.photo)
                                Item(R.drawable.ic_export,"Export") { vm.panel=Panel.Export }
                                HorizontalDivider(color=Edge)
                                Item(R.drawable.ic_shield,"Using Rillboard") { vm.panel=Panel.Help }
                                Item(R.drawable.ic_file,"License","Rillboard Educational Use License") { vm.panel=Panel.License }
                                Item(R.drawable.ic_eraser,"Clear canvas") { vm.panel=Panel.Clear }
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
                                Designs(vm,true)
                                Label("Paper")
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
                                Item(R.drawable.ic_image,"Transparent PNG",if(pdf) "All annotations only" else "Without paper or background") {
                                    files.export(Format.Transparent)
                                }
                                Item(R.drawable.ic_export,"Save as SVG",if(pdf) "All annotations only" else "Scalable vector drawing") {
                                    files.export(Format.SVG)
                                }
                                Item(R.drawable.ic_save,"Save editable drawing",
                                    if (pdf) "Annotations only, including notes outside pages" else "Open on Android or desktop") {
                                    files.export(Format.Drawing)
                                }
                            }
                            Panel.Shapes -> {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(vm.filled,{ vm.filled=it })
                                    Text("Fill shapes")
                                }
                                for ((solid, group) in Shape.entries.groupBy { it.edges.isNotEmpty() }) {
                                    Text(if (solid) "3D shapes" else "Plane shapes",Modifier.padding(8.dp),color=Muted)
                                    for (row in group.chunked(3)) Row(Modifier.fillMaxWidth()) {
                                        for (shape in row) {
                                            val active = vm.shape==shape && vm.tool==Tool.Shapes
                                            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                                .background(if(active) Selected else Color.Transparent)
                                                .clickable { vm.shape=shape; vm.choose(Tool.Shapes) }
                                                .padding(vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                                Glyph(shape.icon,color=Accent,size=25)
                                                Text(shape.label,fontSize=12.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                                            }
                                        }
                                        repeat(3-row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                            Panel.Style -> Style(vm)
                            Panel.Text -> {
                                val request=vm.textRequest
                                val original=request.original
                                var text by remember { mutableStateOf(original?.text.orEmpty()) }
                                val style=original?.style()
                                var face by remember { mutableStateOf(style?.optString("fontFace","sans") ?: "sans") }
                                var size by remember { mutableFloatStateOf(original?.fontSize ?: vm.fontSize) }
                                var color by remember { mutableStateOf(original?.stroke ?: vm.ink) }
                                var bold by remember { mutableStateOf(style?.optBoolean("bold")==true) }
                                var italic by remember { mutableStateOf(style?.optBoolean("italic")==true) }
                                var underline by remember { mutableStateOf(style?.optBoolean("underline")==true) }
                                Field(text,"Text",multiline=true) { text=it }
                                Choices(listOf("sans","serif","mono","hand"),face) {face=it}
                                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    FilterChip(bold,{bold=!bold},{Text("Bold")})
                                    FilterChip(italic,{italic=!italic},{Text("Italic")})
                                    FilterChip(underline,{underline=!underline},{Text("Underline")})
                                }
                                Swatches(color) {color=it}
                                Label("Text size  "+size.toInt())
                                Slider(size,{size=it},valueRange=8f..200f)
                                Done(if(original==null) "Add text" else "Save text",text.isNotBlank()) {
                                    val base=(original ?: Mark("text",request.at,color,1f)).copy(stroke=color)
                                        .withStyle("fontFace" to face,"bold" to bold,"italic" to italic,"underline" to underline)
                                    val mark=textMark(text,request.at,size,color,base)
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
                            Panel.License -> {
                                val assets = androidx.compose.ui.platform.LocalContext.current.assets
                                val terms = remember(assets) {
                                    assets.open("LICENSE").bufferedReader().use { it.readText() }
                                }
                                androidx.compose.foundation.text.selection.SelectionContainer {
                                    Text(terms, Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Panel.Help -> Text("""Keyboard shortcuts
P pen · E eraser · V select · S lasso · H hand · G graph paper · T text · R rectangle · O ellipse · A arrow. Ctrl+Z undoes and Ctrl+Shift+Z redoes. Ctrl+A selects all, Ctrl+D duplicates, and Delete removes a selection. Shift+1 fits the board.

Draw with one finger or a stylus. Tap the active pen to choose a nib and ink color.

On tablets, drag the toolbar grip to dock it on any edge. Tap the grip to minimize. On phones, use More tools to minimize.

Use two fingers to pan and pinch to zoom. The hand tool lets you scroll with one finger.

Tap Select and drag a box around marks. Tap Select again for Lasso or Select all. Drag to move, or pull the blue handle to resize. Tap text with the text tool to edit it.

Tap Eraser again to choose Object, Brush or Area. Brush cuts ink and lines. Use Select to delete an image.

Open More tools for shapes and graphs. Select a graph and tap the graph icon to edit its equations or limits.

PDF pages stay behind your ink. Tap the page number to jump. PDF export includes marks inside page boundaries.""",
                                Modifier.padding(6.dp),fontFamily=Geist,lineHeight=23.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphPanel(vm: Workspace) {
    val old = vm.editingGraph?.plot
    var formulas by remember { mutableStateOf(old?.formulas ?: vm.graphInput) }
    var limits by remember { mutableStateOf(listOf(old?.xmin,old?.xmax,old?.ymin,old?.ymax)
        .mapIndexed { i,n -> n?.toString() ?: listOf("-6","6","-4","4")[i] }) }
    var error by remember { mutableStateOf<String?>(null) }
    fun parseGraph(): Plot {
        val n=limits.map { it.trim().replace('−','-').toDoubleOrNull()
            ?: throw IllegalArgumentException("Enter a number for each limit.") }
        return Plot(formulas,n[0],n[1],n[2],n[3]).also { it.parts }
    }
    var preview by remember { mutableStateOf<Plot?>(null) }
    LaunchedEffect(formulas,limits) {
        preview=null
        kotlinx.coroutines.delay(180)
        val parsed=try { parseGraph() } catch (_: IllegalArgumentException) { null }
        preview=parsed
    }
    Box(Modifier.fillMaxWidth().height(130.dp),Alignment.Center) {
        preview?.let { DesignPreview(it.parts,128) } ?: Text("Graph preview",color=Muted)
    }
    Field(formulas,"Functions of x · one per line",multiline=true) { formulas=it; error=null }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.SpaceEvenly) {
        for (sample in listOf("x^2","sin(x)","1/x","sqrt(x)")) {
            AssistChip(onClick={ formulas=sample; error=null },label={ Text(sample,fontSize=12.sp) })
        }
    }
    Text("Up to 4 curves · radians · use ^ for powers",fontSize=13.sp,color=Muted)
    for (axis in 0..1) Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        for (i in 2*axis..2*axis+1) Box(Modifier.weight(1f)) {
            Field(limits[i],listOf("X min","X max","Y min","Y max")[i]) { value ->
                limits=limits.toMutableList().apply { set(i,value) }
                error=null
            }
        }
    }
    error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
    Done(if (old==null) "Plot graph" else "Update graph") {
        try {
            vm.place(preview ?: parseGraph())
        } catch (e: IllegalArgumentException) {
            error=e.message
        }
    }
}

@Composable
fun Choices(options: List<String>, value: String, change: (String)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        for (option in options) FilterChip(value==option,{change(option)},{
            Text(when(option) {
                "hachure" -> "Hatched"
                "sans" -> "Sans"
                else -> option.replaceFirstChar { it.uppercase() }
            })
        })
    }
}

@Composable
private fun Swatches(value: String?, change: (String)->Unit) {
    Row(Modifier.fillMaxWidth()) {
        for ((name,hex) in listOf("Black" to "#17181d","Blue" to "#244bc4","Red" to "#e03131",
            "Green" to "#087f5b","Purple" to "#8c38bf","Orange" to "#ff922b","Yellow" to "#ffce2e","White" to "#ffffff")) {
            Box(Modifier.weight(1f).height(42.dp).semantics { contentDescription=name; selected=value==hex }
                .clickable { change(hex) },Alignment.Center) {
                Box(Modifier.size(32.dp).border(if(value==hex) 2.dp else 1.dp,if(value==hex) Accent else Edge,CircleShape)
                    .padding(4.dp).background(Color(android.graphics.Color.parseColor(hex)),CircleShape))
            }
        }
    }
}

@Composable
private fun Properties(vm: Workspace) {
    val marks=vm.board.marks.filter { it.id in vm.selected }
    val first=marks.firstOrNull() ?: return
    Label("Layers")
    Row {
        for (forward in listOf(false,true)) TextButton(onClick={
            vm.changeSelection(vm.board.marks.layer(vm.selected,forward))
        }) { Text(if(forward) "Bring forward" else "Send backward") }
    }
    Label("Rotate selection")
    Row {
        for (degrees in listOf(-90,-15,15,90)) TextButton(onClick={vm.rotate(degrees.toFloat())}) {
            Text(if(degrees>0) "+$degrees°" else "$degrees°")
        }
    }
    var color by remember { mutableStateOf<String?>(null) }
    var fill by remember { mutableStateOf<String?>(null) }
    var hatch by remember { mutableStateOf<String?>(null) }
    var rough by remember { mutableStateOf<Boolean?>(null) }
    var dash by remember { mutableStateOf<String?>(null) }
    var opacity by remember { mutableStateOf<Int?>(null) }
    var width by remember { mutableStateOf<Float?>(null) }
    fun shape(m: Mark) = m.geometry!=null || m.type in listOf("rectangle","diamond","ellipse")
    fun line(m: Mark) = shape(m) || m.type=="line" || m.type=="arrow"
    if (marks.any { it.type!="image" && it.plot==null }) {
        HorizontalDivider(color=Edge)
        Label("Ink color")
        Swatches(color ?: first.stroke) { color=it }
    }
    if (marks.any { line(it) || it.type=="pencil" }) {
        Label("Stroke width  "+"%.1f".format(width ?: first.width))
        Slider(width ?: first.width,{width=it},valueRange=.5f..20f)
    }
    if (marks.any(::line)) Choices(listOf("clean","hand-drawn"),
        if(rough ?: (first.style().optInt("rough")>0)) "hand-drawn" else "clean") {rough=it=="hand-drawn"}
    if (marks.any(::line)) Choices(listOf("solid","dashed","dotted"),dash ?: first.style().optString("dash","solid")) { dash=it }
    if (marks.any(::shape)) {
        Label("Fill color")
        Swatches(fill ?: first.fill) { fill=it }
        Choices(listOf("transparent","solid","hachure"),if ((fill ?: first.fill)=="transparent") "transparent"
            else hatch ?: first.style().optString("fillStyle","solid")) {
            if (it=="transparent") fill=it else {
                hatch=it
                if ((fill ?: first.fill)=="transparent") fill="#ffce2e"
            }
        }
    }
    if (marks.any { it.plot==null }) {
        Label("Opacity  "+(opacity ?: first.opacity)+"%")
        Slider((opacity ?: first.opacity).toFloat(),{opacity=it.toInt()},valueRange=5f..100f)
    }
    Done("Done") {
        vm.changeSelection(vm.board.marks.map { m ->
            if (m.id !in vm.selected || m.plot!=null) m else {
                var next=m.copy(stroke=if (m.image!=null) m.stroke else color ?: m.stroke,
                    opacity=opacity ?: m.opacity,fill=if(shape(m)) fill ?: m.fill else m.fill,
                    width=if(line(m) || m.type=="pencil") width ?: m.width else m.width)
                if (line(m)) rough?.let { next=next.withStyle("rough" to if(it) 1 else 0) }
                if (line(m)) dash?.let { next=next.withStyle("dash" to it) }
                if (shape(m)) hatch?.let { next=next.withStyle("fillStyle" to it) }
                next
            }
        })
        vm.panel=null
    }
}

@Composable
fun DesignPreview(marks: List<Mark>, height: Int) {
    val renderer=remember { Renderer() }
    val box=remember(marks) { marks.map { it.bounds }.reduce(Bounds::union).grow(4f) }
    Canvas(Modifier.fillMaxWidth().height(height.dp).background(Color.White,RoundedCornerShape(6.dp))) {
        val scale=minOf(size.width/box.width,size.height/box.height)
        val canvas=drawContext.canvas.nativeCanvas
        canvas.save()
        canvas.translate(size.width/2,size.height/2)
        canvas.scale(scale,scale)
        canvas.translate(-box.center.x,-box.center.y)
        renderer.drawMarks(canvas,marks,box)
        canvas.restore()
    }
}

@Composable
private fun Designs(vm: Workspace, fresh: Boolean) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val designs=remember {
        val items=context.assets.open("templates.json").bufferedReader().use { org.json.JSONArray(it.readText()) }
        List(items.length()) { index ->
            val board=DrawingFile.decode(items.getJSONObject(index).toString())
            board.copy(marks=board.marks.map { if(it.type=="text") textMark(it.text,it.start,it.fontSize,it.stroke,it) else it })
        }
    }
    Label(if(fresh) "Start a new board" else "Insert into this board")
    for (pair in designs.chunked(2)) Row(Modifier.fillMaxWidth()) {
        for (design in pair) Column(Modifier.weight(1f).padding(4.dp)
            .border(1.dp,Edge,RoundedCornerShape(12.dp)).clickable {
                val size=Point(vm.size.x*.85f,(vm.size.y-130f).coerceAtLeast(100f))
                val camera=design.fit(size)
                if (fresh) {
                    vm.open(fresh=design.copy(camera=camera.copy(origin=camera.origin-Point(vm.size.x*.075f,10f)*(1f/camera.zoom))))
                } else {
                    vm.insertDesign(design)
                }
            }.padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            DesignPreview(design.marks,66)
            Text(design.title,fontSize=13.sp)
        }
        if (pair.size==1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Replay(timeline: String) {
    var index by remember { mutableIntStateOf(0) }
    var playing by remember {mutableStateOf(false)}
    var frame by remember {mutableStateOf<DrawingFile.Frame?>(null)}
    LaunchedEffect(index) {
        frame=null
        frame=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { DrawingFile.frame(timeline,index) }.getOrNull()
        }
    }
    val page=frame
    LaunchedEffect(playing,page) {
        if (playing && page!=null) {
            kotlinx.coroutines.delay(page.duration)
            if(index+1<page.count) index++ else playing=false
        }
    }
    if(page!=null) {
        Label("Step "+(index+1)+" of "+page.count)
        if(page.marks.isNotEmpty()) DesignPreview(page.marks,280)
        Text(page.caption)
    } else Label("Loading step…")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        TextButton(enabled=index>0,onClick={playing=false;index--}) {Text("Previous")}
        TextButton(onClick={
            if(!playing && page!=null && index+1==page.count) index=0
            playing=!playing
        }) {Text(if(playing) "Pause" else "Play")}
        TextButton(enabled=page!=null && index+1<page.count,onClick={playing=false;index++}) {Text("Next")}
    }
}

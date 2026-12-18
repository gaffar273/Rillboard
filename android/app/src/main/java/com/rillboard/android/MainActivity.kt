package com.rillboard.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*


val Chrome = Color(0xfff7f6f2)
val Ink = Color(0xff17181d)
val Muted = Color(0xff5e606a)
val Edge = Color(0xffe4e2da)
val Accent = Color(0xff2349b6)
val Action = Color(0xff244bc4)
val Selected = Color(0xffeaf0fe)
val Geist = FontFamily(Font(R.font.geist),Font(R.font.geist_semibold,FontWeight.SemiBold))
val Serif = FontFamily(Font(R.font.instrument))
val scheme = lightColorScheme(primary=Action, onPrimary=Color.White, secondary=Accent,
    surface=Color.White, onSurface=Ink, background=Color.White, outline=Edge,
    surfaceContainerHigh=Chrome, surfaceContainerLow=Chrome, surfaceContainer=Chrome)

class MainActivity : ComponentActivity() {
    private val vm by viewModels<Workspace>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme=scheme) {
                CompositionLocalProvider(LocalContentColor provides Ink) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontFamily=Geist)) {
                        Rillboard(vm)
                    }
                }
            }
        }
    }
}

class Files(val open: () -> Unit, val pdf: () -> Unit, val photo: () -> Unit, val export: (Format) -> Unit)

@Composable
private fun fileActions(vm: Workspace): Files {
    val context = LocalContext.current.applicationContext
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val load = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            vm.loadFile { context.importBoard(uri) }
        }
    }
    val insert = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val board = vm.board
            val size = vm.size
            vm.loading = true
            try {
                val mark = withContext(Dispatchers.IO) { resolver.photo(uri,board,size) }
                vm.edit(board.marks + mark)
                vm.choose(Tool.Select)
                vm.selected = setOf(mark.id)
            } catch (_: Exception) { vm.messages.trySend("Couldn’t insert this image.") }
            finally { vm.loading = false }
        }
    }
    val creators = Format.entries.associateWith { format ->
        rememberLauncherForActivityResult(CreateDocument(format.mime)) { uri ->
            if (uri != null) scope.launch {
                val board = vm.board
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(resolver.openOutputStream(uri,"wt")).use { board.export(context,format,it) }
                    }
                    vm.messages.trySend("Saved ${format.extension.uppercase()} file")
                } catch (e: Exception) {
                    vm.messages.trySend((e as? IllegalArgumentException)?.message ?: "Couldn’t export this board.")
                }
            }
        }
    }
    return Files(
        open={ vm.panel=null; load.launch(arrayOf("*/*")) },
        pdf={ vm.panel=null; load.launch(arrayOf("application/pdf")) },
        photo={ vm.panel=null; insert.launch(arrayOf("image/*")) },
        export={ format ->
            vm.panel=null
            creators.getValue(format).launch(vm.board.title.replace('/','-')+"."+format.extension)
        }
    )
}

@Composable
fun Glyph(id: Int, label: String? = null, color: Color = LocalContentColor.current, size: Int = 21) {
    Icon(painterResource(id), label, Modifier.size(size.dp), tint=color)
}

@Composable
fun Control(icon: Int, label: String, modifier: Modifier = Modifier.size(44.dp),
            active: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(if (active) Selected else Color.Transparent)
        .semantics { if (active) selected = true }
        .clickable(enabled=enabled, role=Role.Button, onClick=click),contentAlignment=Alignment.Center) {
        Glyph(icon,label,when { active -> Accent; enabled -> Ink; else -> Ink.copy(alpha=.28f) })
    }
}

@Composable
fun Pill(text: String, icon: Int, primary: Boolean = false, rounded: Boolean = false, click: () -> Unit) {
    Surface(onClick=click, shape=RoundedCornerShape(if (rounded) 30.dp else 10.dp),
        color=if (primary) Action else Color.White, contentColor=if (primary) Color.White else Ink,
        border=if (primary) null else BorderStroke(1.dp,Edge)) {
        Row(Modifier.heightIn(min=40.dp).padding(horizontal=12.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            Glyph(icon,size=17)
            Text(text,fontFamily=Geist,fontSize=13.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun Strip(modifier: Modifier = Modifier, color: Color = Chrome, content: @Composable RowScope.() -> Unit) {
    Surface(modifier,shape=RoundedCornerShape(14.dp),shadowElevation=3.dp,color=color,border=BorderStroke(1.dp,Edge)) {
        Row(Modifier.padding(4.dp),verticalAlignment=Alignment.CenterVertically,content=content)
    }
}

val Shape.icon get() = when (this) {
    Shape.Rectangle -> R.drawable.ic_rectangle
    Shape.Ellipse -> R.drawable.ic_ellipse
    Shape.Diamond -> R.drawable.ic_diamond
    Shape.Line -> R.drawable.ic_line
    Shape.Arrow -> R.drawable.ic_arrow
}

@Composable
private fun Rillboard(vm: Workspace) {
    val files = fileActions(vm)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { for (message in vm.messages) snackbar.showSnackbar(message) }
    BackHandler(vm.panel == null && vm.selected.isNotEmpty()) { vm.selected = emptySet() }
    Box(Modifier.fillMaxSize().background(Chrome).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize().background(Color.White)) {
            Header(vm)
            Box(Modifier.weight(1f).clipToBounds()) {
                AndroidView(factory={ BoardView(it,vm) }, modifier=Modifier.fillMaxSize(),
                    update={ view ->
                        vm.board; vm.selected; vm.welcome
                        view.invalidate()
                    })
                if (vm.welcome) Welcome(vm,files,Modifier.align(Alignment.Center))
                if (vm.selected.isNotEmpty()) Strip(Modifier.align(Alignment.BottomCenter).padding(bottom=76.dp)) {
                    val mark = vm.board.marks.singleOrNull { it.id in vm.selected }
                    if (mark?.type=="text") Control(R.drawable.ic_pencil,"Edit text") { vm.requestText(mark.start,mark) }
                    Control(R.drawable.ic_copy,"Duplicate") { vm.duplicate() }
                    Control(R.drawable.ic_trash,"Delete selection") { vm.edit(vm.board.marks.filterNot { it.id in vm.selected }) }
                    Control(R.drawable.ic_close,"Deselect") { vm.selected=emptySet() }
                }
                Tools(vm,files)
                if (vm.failed) Button(onClick=vm::save,Modifier.align(Alignment.TopCenter).padding(top=76.dp)) {
                    Text("Unsaved changes · Retry")
                }
            }
        }
        SnackbarHost(snackbar,Modifier.align(Alignment.BottomCenter).padding(bottom=76.dp))
        if (vm.loading) Box(Modifier.fillMaxSize().background(Chrome.copy(alpha=.8f))
            .clickable(interactionSource=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication=null) {},Alignment.Center) { CircularProgressIndicator() }
        Panels(vm,files)
    }
}

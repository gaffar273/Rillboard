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


val Chrome @Composable get() = MaterialTheme.colorScheme.surfaceContainer
val Ink @Composable get() = MaterialTheme.colorScheme.onSurface
val Muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Edge @Composable get() = MaterialTheme.colorScheme.outlineVariant
val Accent @Composable get() = MaterialTheme.colorScheme.secondary
val Action = Color(0xff244bc4)
val Selected @Composable get() = MaterialTheme.colorScheme.secondaryContainer
val Geist = FontFamily(Font(R.font.geist),Font(R.font.geist_semibold,FontWeight.SemiBold))
val Serif = FontFamily(Font(R.font.instrument))
private val light=lightColorScheme(primary=Action,onPrimary=Color.White,secondary=Color(0xff2349b6),
    surface=Color.White,onSurface=Color(0xff17181d),onSurfaceVariant=Color(0xff5e606a),
    background=Color.White,outlineVariant=Color(0xffe4e2da),secondaryContainer=Color(0xffeaf0fe),
    surfaceContainer=Color(0xfff7f6f2))
private val dark=darkColorScheme(primary=Color(0xffb5c9ff),secondary=Color(0xffb5c9ff),
    onSurface=Color(0xfff7f6f2),surface=Color(0xff22242c),surfaceContainer=Color(0xff17181d),
    secondaryContainer=Color(0xff304477),outlineVariant=Color(0xff505364))

class MainActivity : ComponentActivity() {
    private val vm by viewModels<Workspace>()
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (!vm.loading && vm.panel==null && !vm.presenting && vm.shortcut(event)) return true
        return super.onKeyDown(keyCode,event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val night=vm.theme=="dark" || (vm.theme=="system" && isSystemInDarkTheme())
            SideEffect {
                val bars=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
                bars.isAppearanceLightStatusBars=!night
                bars.isAppearanceLightNavigationBars=!night
            }
            MaterialTheme(colorScheme=if(night) dark else light) {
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
            if (resolver.getType(uri)=="application/pdf" || resolver.name(uri).endsWith(".pdf",true)) {
                vm.importUri=uri
                vm.panel=Panel.PdfRange
            } else vm.loadFile { context.importBoard(uri) }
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
        color=if (primary) Action else MaterialTheme.colorScheme.surface, contentColor=if (primary) Color.White else Ink,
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


@Composable
private fun Rillboard(vm: Workspace) {
    val files = fileActions(vm)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { for (message in vm.messages) snackbar.showSnackbar(message) }
    BackHandler(vm.panel == null && vm.selected.isNotEmpty()) { vm.selected = emptySet() }
    Box(Modifier.fillMaxSize().background(Chrome).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize().background(Color.White)) {
            if (!vm.presenting) Header(vm)
            Box(Modifier.weight(1f).clipToBounds()) {
                AndroidView(factory={ BoardView(it,vm) }, modifier=Modifier.fillMaxSize(),
                    update={ view ->
                        vm.board; vm.selected; vm.welcome
                        view.invalidate()
                    })
                if (vm.welcome) Welcome(vm,files,Modifier.align(Alignment.Center))
                if (vm.selected.isNotEmpty()) Strip(Modifier.align(Alignment.BottomCenter).padding(bottom=76.dp)) {
                    val mark = vm.board.marks.singleOrNull { it.id in vm.selected }
                    if (mark?.plot!=null) Control(R.drawable.ic_graph,"Edit graph") { vm.graph(mark) }
                    if (mark?.type=="text") Control(R.drawable.ic_pencil,"Edit text") { vm.requestText(mark.start,mark) }
                    Control(R.drawable.ic_settings,"Selection properties") { vm.panel=Panel.Properties }
                    Control(R.drawable.ic_copy,"Duplicate") { vm.duplicate() }
                    Control(R.drawable.ic_trash,"Delete selection") { vm.edit(vm.board.marks.filterNot { it.id in vm.selected }) }
                    Control(R.drawable.ic_close,"Deselect") { vm.selected=emptySet() }
                }
                if (vm.presenting) {
                    BackHandler { vm.present(false) }
                    Strip(Modifier.align(Alignment.BottomCenter).padding(bottom=14.dp)) {
                        Control(R.drawable.ic_hand,"Pan",active=!vm.laser) { vm.laser=false }
                        Control(R.drawable.ic_laser,"Laser pointer",active=vm.laser) { vm.laser=true }
                        Control(R.drawable.ic_fit,"Fit") { vm.setCamera(vm.board.fit(vm.size)) }
                        Control(R.drawable.ic_close,"Exit presentation") { vm.present(false) }
                    }
                } else Tools(vm,files)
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

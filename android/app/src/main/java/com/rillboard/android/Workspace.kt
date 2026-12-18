package com.rillboard.android

import android.app.Application
import android.util.AtomicFile
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

data class Entry(val id: String, val title: String, val folder: String, val modified: Long)

private class Library(app: Application) {
    private val root = File(app.filesDir, "boards").apply { mkdirs() }
    private val preferences = app.getSharedPreferences("workspace", 0)
    private fun file(id: String) = AtomicFile(File(root, "$id.board"))

    fun list() = root.listFiles().orEmpty().filter { it.extension == "board" }.mapNotNull { f ->
        runCatching {
            DataInputStream(file(f.nameWithoutExtension).openRead()).use {
                Entry(f.nameWithoutExtension, it.readUTF(), it.readUTF(), f.lastModified())
            }
        }.getOrNull()
    }.sortedByDescending { it.modified }

    fun load(id: String): Board = DataInputStream(BufferedInputStream(file(id).openRead())).use {
        val title = it.readUTF()
        val folder = it.readUTF()
        DrawingFile.decode(it.reader().readText(), local = true).copy(id = id, title = title, folder = folder)
    }

    fun current() = preferences.getString("current", null)
    fun select(id: String) { preferences.edit().putString("current", id).apply() }
    fun delete(id: String) {
        file(id).delete()
        File(root.parentFile, "$id.pdf").delete()
    }
    fun save(board: Board) {
        val target = file(board.id)
        val stream = target.startWrite()
        try {
            val out = DataOutputStream(BufferedOutputStream(stream))
            out.writeUTF(board.title)
            out.writeUTF(board.folder)
            out.write(DrawingFile.encode(board, local=true).toByteArray())
            out.flush()
            target.finishWrite(stream)
            select(board.id)
        } catch (e: Exception) {
            target.failWrite(stream)
            throw e
        }
    }
}

data class TextRequest(val at: Point, val original: Mark? = null)
enum class Panel { Graph, Eraser, Selection, Insert, Zoom, Menu, Boards, Details, Style, Shapes, Export, Templates, Page, Delete, Text, Help }

class Workspace(app: Application) : AndroidViewModel(app) {
    private val library = Library(app)
    private var history by mutableStateOf(History())
    var board by mutableStateOf(Board())
        private set
    var entries by mutableStateOf(emptyList<Entry>())
    var panel by mutableStateOf<Panel?>(null)
    var loading by mutableStateOf(true)
    var failed by mutableStateOf(false)
    var welcome by mutableStateOf(false)
    var size by mutableStateOf(Point(360f,600f))
    var tool by mutableStateOf(Tool.Pen)
    var nib by mutableStateOf(Nib.Pen)
    private val prefs = app.getSharedPreferences("tools",0)
    var dock by mutableStateOf(Dock.valueOf(prefs.getString("dock","Bottom")!!))
        private set
    fun setDockPosition(position: Dock) {
        dock = position
        prefs.edit().putString("dock",position.name).apply()
    }
    var collapsed by mutableStateOf(false)
    var previousNib by mutableStateOf(Nib.Pen)
    var eraser by mutableStateOf(Eraser.Object)
    var brushSize by mutableFloatStateOf(20f)
    var shape by mutableStateOf(Shape.Rectangle)
    var ink by mutableStateOf("#17181d")
    var highlight by mutableStateOf("#ffce2e")
    var thickness by mutableFloatStateOf(nib.thickness)
    var fontSize by mutableFloatStateOf(22f)
    var filled by mutableStateOf(false)
    var stylusOnly by mutableStateOf(false)
    var selected by mutableStateOf(emptySet<String>())
    var editingGraph by mutableStateOf<Mark?>(null)
    fun graph(mark: Mark? = null) {
        editingGraph = mark
        panel = Panel.Graph
    }

    fun place(graph: Plot) {
        val original = editingGraph
        val zoom = board.camera.zoom
        val scale = original?.let { it.delta.x/graph.size.x } ?:
            minOf((size.x-52f)/graph.size.x,(size.y-200f).coerceAtLeast(110f)/graph.size.y,1.65f)
                .coerceAtLeast(.1f)/zoom
        val extent = graph.size*scale
        val at = original?.start ?: board.camera.world(Point(size.x/2,(size.y-120f).coerceAtLeast(100f)/2))-extent*.5f
        val next = Mark("plot",at,"#244bc4",1f,extent,plot=graph,id=original?.id ?: newId())
        edit(if (original==null) board.marks+next else board.marks.map { if(it.id==original.id) next else it })
        choose(Tool.Select)
        selected=setOf(next.id)
        editingGraph=null
    }

    var textRequest by mutableStateOf(TextRequest(Point(0f,0f)))
    val messages = Channel<String>(Channel.BUFFERED)
    val color get() = if (tool == Tool.Pen && nib == Nib.Highlighter) highlight else ink
    private val jobs = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var revision = 0L

    init {
        // One writer serializes edits, board switches and deletes, including across rotation.
        viewModelScope.launch {
            for (job in jobs) try { job() } catch (e: Exception) {
                if (e is CancellationException) throw e
                messages.trySend("Couldn’t open that board. Your saved file is unchanged.")
                loading = false
            }
        }
        jobs.trySend {
            val current = withContext(Dispatchers.IO) { library.current()?.let(library::load) }
            if (current == null) {
                welcome = true
                save()
            } else {
                board = current
                welcome = current.marks.isEmpty() && current.pdf == null
            }
            loading = false
        }
    }

    fun save() {
        val pending = board
        val version = ++revision
        jobs.trySend {
            if (version == revision) {
                try {
                    withContext(Dispatchers.IO) { library.save(pending) }
                    failed = false
                } catch (e: Exception) {
                    failed = true
                    messages.trySend("Save failed. Check storage or export a copy.")
                }
            }
        }
    }

    fun showBoards() {
        jobs.trySend {
            entries = withContext(Dispatchers.IO) { library.list() }
            panel = Panel.Boards
        }
    }

    fun open(id: String? = null, fresh: Board = Board(), deleteCurrent: Boolean = false) {
        val oldId = board.id
        loading = true
        panel = null
        jobs.trySend {
            if (failed && !deleteCurrent) {
                loading = false
                messages.trySend("Retry saving before switching boards.")
                return@trySend
            }
            val next = withContext(Dispatchers.IO) {
                val next = if (id == null) fresh.also(library::save) else library.load(id)
                library.select(next.id)
                if (deleteCurrent) library.delete(oldId)
                next
            }
            board = next
            history = History()
            selected = emptySet()
            failed = false
            tool = Tool.Pen
            loading = false
            welcome = false
        }
    }

    fun choose(value: Tool) {
        welcome = false
        if (value != Tool.Select) selected = emptySet()
        tool = value
        panel = null
    }

    fun setCamera(value: Camera) { board = board.copy(camera = value) }
    fun moveCamera(value: Camera) { setCamera(value); save() }
    fun update(value: Board) { board = value; save() }

    fun edit(marks: List<Mark>) {
        if (marks == board.marks) return
        history.record(board.marks,marks)
        selected = emptySet()
        welcome = false
        update(board.copy(marks = marks))
    }
    val canUndo get() = history.canUndo
    val canRedo get() = history.canRedo
    fun step(back: Boolean) {
        val marks = if (back) history.undo(board.marks) else history.redo(board.marks)
        selected = emptySet()
        update(board.copy(marks = marks))
    }
    fun duplicate() {
        val copies = board.marks.filter { it.id in selected }.map {
            it.copy(id = newId(), start = it.start + Point(16f,16f) * (1f / board.camera.zoom))
        }
        edit(board.marks + copies)
        selected = copies.map { it.id }.toSet()
    }

    fun requestText(p: Point, mark: Mark? = null) {
        textRequest = TextRequest(p, mark)
        panel = Panel.Text
    }

    fun loadFile(block: suspend () -> Board) {
        panel = null
        loading = true
        viewModelScope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { block() }
                val camera = imported.pdf?.camera(0,size) ?: imported.fit(size)
                open(fresh = imported.copy(camera = camera))
            } catch (ex: Exception) {
                loading = false
                messages.trySend((ex as? IllegalArgumentException)?.message ?: "Couldn’t read this file.")
            }
        }
    }
}

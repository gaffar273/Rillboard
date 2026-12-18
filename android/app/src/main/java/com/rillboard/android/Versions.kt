package com.rillboard.android

import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// The original PDF belongs to the board. Snapshots contain only its layout and annotations.
class Versions(private val root: File) {
    private fun directory(id: String)=File(root,id)
    fun list(id: String)=directory(id).listFiles().orEmpty().mapNotNull {
        if(it.extension=="gz") it.nameWithoutExtension.toLongOrNull() else null
    }.sortedDescending()

    fun save(board: Board, manual: Boolean=false, time: Long=System.currentTimeMillis()) {
        val dir=directory(board.id)
        val entries=list(board.id)
        val last=entries.firstOrNull() ?: 0L
        if (!manual && time>=last && time-last<60000) return
        dir.mkdirs()
        val pending=File(dir,"writing.tmp")
        val stamp=maxOf(last+1,time)
        GZIPOutputStream(pending.outputStream().buffered()).bufferedWriter().use {
            it.write(DrawingFile.encode(board,local=true))
        }
        check(pending.renameTo(File(dir,"$stamp.gz")))
        entries.drop(19).forEach { File(dir,"$it.gz").delete() }
    }

    fun read(id: String, stamp: Long): Board {
        val file=File(directory(id),"$stamp.gz")
        return GZIPInputStream(file.inputStream()).bufferedReader().use {
            DrawingFile.decode(it.readText(),local=true).copy(id=id)
        }
    }

    fun delete(id: String) {
        val dir=directory(id)
        dir.listFiles().orEmpty().forEach { it.delete() }
        dir.delete()
    }
}

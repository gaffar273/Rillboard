package com.rillboard.android

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.*

enum class Format(val mime: String, val extension: String) {
    Drawing("application/octet-stream","excalidraw"), PNG("image/png","png"), PDF("application/pdf","pdf")
}

fun ContentResolver.name(uri: Uri): String =
    query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Untitled"

private fun ContentResolver.bytes(uri: Uri): ByteArray {
    val out = ByteArrayOutputStream()
    requireNotNull(openInputStream(uri)).use { input ->
        val buf = ByteArray(32768)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf,0,n)
        }
    }
    return out.toByteArray()
}

private fun Bitmap.asMark(at: Point, width: Float, document: Boolean): Mark {
    val out = ByteArrayOutputStream()
    val png = !document && hasAlpha()
    compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,88,out)
    val data = "data:image/${if (png) "png" else "jpeg"};base64," +
        Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
    return Mark("image",at,"#17181d",1f,Point(width,width*height/this.width),image=data,
        extra=if (document) """{"documentPage":true}""" else null)
}

fun ContentResolver.photo(uri: Uri, board: Board, size: Point): Mark {
    val img = bitmap(bytes(uri))
    val width = min(size.x,size.y * img.width/img.height)*.72f/board.camera.zoom
    val center = board.camera.world(size*.5f)
    return img.asMark(center-Point(width,width*img.height/img.width)*.5f,width,false)
}

fun Context.importBoard(uri: Uri): Board = with(contentResolver) {
    val filename = name(uri)
    val title = filename.substringBeforeLast('.')
    if (!filename.endsWith(".pdf",true) && getType(uri)!="application/pdf")
        return DrawingFile.decode(requireNotNull(openInputStream(uri)).bufferedReader().use { it.readText() },title)
    val board = Board(title=title, background="#e8e9ec")
    val file = pdfFile(board.id)
    try {
        requireNotNull(openInputStream(uri)).use { input -> file.outputStream().use { input.copyTo(it) } }
        val pages = file.renderer().use { pdf ->
            Pages(List(pdf.pageCount) { i -> pdf.openPage(i).use { 600f * it.height / it.width } })
        }
        board.copy(pdf=pages)
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

fun Board.export(context: Context, format: Format, output: OutputStream) {
    if (pdf != null && format != Format.Drawing) {
        exportDocument(context,format,output)
        return
    }
    if (format == Format.Drawing) {
        output.write(DrawingFile.encode(this).toByteArray())
        return
    }
    val region = bounds()?.grow(20f) ?: Bounds(0f,0f,600f,800f)
    val renderer = Renderer()
    if (format == Format.PNG) {
        val scale = min(3f, min(4096f/max(region.width,region.height),sqrt(8e6f/(region.width*region.height))))
        val img = Bitmap.createBitmap(ceil(region.width*scale).toInt().coerceAtLeast(1),
            ceil(region.height*scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(img)
        canvas.scale(scale,scale)
        canvas.translate(-region.left,-region.top)
        renderer.render(canvas,this,region,scale)
        check(img.compress(Bitmap.CompressFormat.PNG,100,output))
        img.recycle()
    } else {
        val pdf = PdfDocument()
        try {
            val scale = min(547f/region.width,2f)
            val pageHeight = 794f/scale
            val count = ceil(region.height/pageHeight).toInt()
            repeat(count) { i ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(595,842,i+1).create())
                val top = region.top + i*pageHeight
                val view = Bounds(region.left,top,region.right,top+pageHeight)
                page.canvas.apply {
                    clipRect(24,24,571,818)
                    translate(24f,24f)
                    scale(scale,scale)
                    translate(-region.left,-top)
                    renderer.render(this,this@export,view,scale)
                }
                pdf.finishPage(page)
            }
            pdf.writeTo(output)
        } finally { pdf.close() }
    }
}

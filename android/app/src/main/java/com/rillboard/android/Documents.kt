package com.rillboard.android

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.View
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors
import kotlin.math.*

class Pages(heights: List<Float>) {
    init { require(heights.isNotEmpty()) }
    val pages = buildList {
        var top = 0f
        for (height in heights) {
            require(height.isFinite() && height > 0)
            add(Bounds(0f,top,600f,top+height))
            top += height+24f
        }
    }
    fun index(y: Float): Int {
        val found = pages.binarySearch { it.bottom.compareTo(y) }
        return (if (found < 0) -found-1 else found).coerceIn(pages.indices)
    }
    fun camera(page: Int, size: Point): Camera {
        val zoom = ((size.x-24)/600f).coerceIn(.02f,2f)
        return Camera(Point(300f-size.x/(2*zoom),pages[page].top-12/zoom),zoom)
    }
}

fun Board.currentPage(): Int {
    val doc = pdf ?: return 0
    val index = doc.index(camera.origin.y)
    val page = doc.pages[index]
    // Ignore the previous page's trailing sliver when zooming out.
    val visible = page.bottom - camera.origin.y
    return if (visible < min(112f/camera.zoom, page.height * .5f))
        (index+1).coerceAtMost(doc.pages.lastIndex) else index
}
fun Context.pdfFile(id: String) = File(filesDir,"$id.pdf")
fun File.renderer(): PdfRenderer {
    val fd = ParcelFileDescriptor.open(this,ParcelFileDescriptor.MODE_READ_ONLY)
    return try { PdfRenderer(fd) } catch (ex: Exception) { fd.close(); throw ex }
}

private fun Bounds.raster(longSide: Int): Bitmap {
    val scale = longSide / max(width,height)
    return Bitmap.createBitmap(max(1,(width*scale).roundToInt()), max(1,(height*scale).roundToInt()),
        Bitmap.Config.ARGB_8888)
}

private fun PdfRenderer.render(index: Int, img: Bitmap) {
    img.eraseColor(Color.WHITE)
    openPage(index).use { it.render(img,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
}

// The worker owns the native reader. Only visible page bitmaps occupy the cache.
class PageCache(private val view: View) {
    private val worker = Executors.newSingleThreadExecutor()
    private val cache = object : LruCache<Int,Bitmap>(32*1024*1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var reader: PdfRenderer? = null
    private val pending = mutableSetOf<Int>()
    private val errors = mutableSetOf<Int>()
    @Volatile private var owner: String? = null
    @Volatile private var visible = IntRange.EMPTY

    fun draw(canvas: Canvas, board: Board, viewport: Bounds, scale: Float) {
        val pdf = board.pdf
        val id = if (pdf == null) null else board.id
        if (id != owner) {
            owner = id
            pending.clear()
            errors.clear()
            cache.evictAll()
            worker.execute { reader?.close(); reader = null }
        }
        if (pdf == null || id == null) return
        visible = pdf.index(viewport.top)..pdf.index(viewport.bottom)
        for (n in visible) {
            val page = pdf.pages[n]
            if (page.top > viewport.bottom || page.bottom < viewport.top) continue
            paint.color = Color.WHITE
            canvas.drawRect(page.rect(),paint)
            val image = cache.get(n)
            if (image != null) canvas.drawBitmap(image,null,page.rect(),paint)
            if (n in errors) {
                paint.color = Color.DKGRAY
                paint.textSize = 20f
                canvas.drawText("Couldn’t render page ${n+1}",24f,page.top+44f,paint)
                continue
            }
            val resolution = (scale*max(page.width,page.height)).roundToInt().coerceIn(160,1920)
            if (image != null && max(image.width,image.height) >= resolution*.8f) continue
            if (!pending.add(n)) continue
            worker.execute {
                if (id != owner) return@execute
                if (n !in visible) {
                    view.post { if (owner == id) { pending.remove(n); view.invalidate() } }
                    return@execute
                }
                val result = runCatching {
                    val pdfReader = reader ?: view.context.pdfFile(id).renderer().also { reader=it }
                    page.raster(resolution).also { pdfReader.render(n,it) }
                }
                view.post {
                    if (owner == id) {
                        pending.remove(n)
                        result.onSuccess { cache.put(n,it) }.onFailure { errors.add(n) }
                        view.invalidate()
                    }
                }
            }
        }
    }
    fun close() {
        owner = null
        worker.execute { reader?.close() }
        worker.shutdown()
        cache.evictAll()
    }
}

fun Board.exportDocument(context: Context, format: Format, output: OutputStream) {
    val pages = requireNotNull(pdf).pages
    val file = context.pdfFile(id)
    val renderer = Renderer()
    fun overlay(img: Bitmap, box: Bounds, layer: List<Mark>) {
        val c = Canvas(img)
        c.scale(img.width/box.width,img.height/box.height)
        c.translate(-box.left,-box.top)
        renderer.drawMarks(c,layer,box)
    }
    if (format == Format.PNG) {
        val index = currentPage()
        val box = pages[index]
        val img = box.raster(2200)
        file.renderer().use { it.render(index,img) }
        overlay(img,box,marks)
        check(img.compress(Bitmap.CompressFormat.PNG,100,output))
        img.recycle()
        return
    }
    if (marks.isEmpty()) {
        file.inputStream().use { it.copyTo(output) }
        return
    }
    // Preserve the original searchable PDF and add transparent ink only on
    // annotated pages. Unmarked pages are never converted to bitmaps.
    PDFBoxResourceLoader.init(context)
    val grouped = mutableMapOf<Int,MutableList<Mark>>()
    for (m in marks) {
        for (i in pdf.index(m.bounds.top)..pdf.index(m.bounds.bottom)) {
            grouped.getOrPut(i) { mutableListOf() }.add(m)
        }
    }
    val memory = MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)
    PDDocument.load(file,memory).use { doc ->
        for ((i,layer) in grouped) {
            val box = pages[i]
            val page = doc.getPage(i)
            val crop = page.cropBox
            val img = box.raster(2000)
            overlay(img,box,layer)
            val picture = LosslessFactory.createFromImage(doc,img)
            img.recycle()
            PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,true).use { stream ->
                val w = crop.width
                val h = crop.height
                stream.transform(Matrix.getTranslateInstance(crop.lowerLeftX,crop.lowerLeftY))
                val transform = when (page.rotation) {
                    90 -> Matrix(0f,h,-w,0f,w,0f)
                    180 -> Matrix(-w,0f,0f,-h,w,h)
                    270 -> Matrix(0f,-h,w,0f,0f,h)
                    else -> Matrix(w,0f,0f,h,0f,0f)
                }
                stream.drawImage(picture,transform)
            }
        }
        doc.save(output)
    }
}

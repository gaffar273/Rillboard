package com.rillboard.android

import android.text.TextPaint
import java.io.File
import java.net.URI
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

data class OfficeBlock(val text: String="",val heading: Boolean=false,val image: String?=null)

// Resolve relationships inside the archive only. Never fetch remote links.
class Office(private val archive: ZipFile) {
    private var budget=24L*1024*1024
    private val factory=SAXParserFactory.newInstance().apply { isNamespaceAware=true }

    fun bytes(name: String): ByteArray {
        val entry=requireNotNull(archive.getEntry(name)) { "Missing document part." }
        require(entry.size in 0..budget) { "Document too large to reflow. Try importing a PDF." }
        budget-=entry.size
        val data=ByteArray(entry.size.toInt())
        java.io.DataInputStream(archive.getInputStream(entry)).use { it.readFully(data) }
        return data
    }

    private fun parse(name: String,handler: DefaultHandler) {
        val data=bytes(name)
        val xml=data.toString(Charsets.UTF_8)
        require(!xml.contains("<!DOCTYPE",true) && !xml.contains('\u0000')) { "Unsupported document XML." }
        factory.newSAXParser().parse(org.xml.sax.InputSource(xml.reader()),handler)
    }

    private fun links(name: String): Map<String,String> {
        val path=name.substringBeforeLast('/')+"/_rels/"+name.substringAfterLast('/')+".rels"
        val links=mutableMapOf<String,String>()
        if (archive.getEntry(path)!=null) parse(path,object: DefaultHandler() {
            override fun startElement(uri: String,local: String,q: String,a: Attributes) {
                if(local!="Relationship" || a.getValue("TargetMode")=="External") return
                val target=a.getValue("Target") ?: return
                val resolved=URI("/$name").resolve(target.replace(" ","%20")).normalize()
                if (resolved.scheme==null && resolved.authority==null)
                    links[a.getValue("Id")]=resolved.path.removePrefix("/")
            }
        })
        return links
    }

    fun read(slides: Boolean): List<OfficeBlock> {
        val parts=mutableListOf<String>()
        if (slides) {
            val presentation="ppt/presentation.xml"
            val rel=links(presentation)
            parse(presentation,object: DefaultHandler() {
                override fun startElement(uri: String,local: String,q: String,a: Attributes) {
                    if(local=="sldId") for(i in 0 until a.length)
                        if(a.getLocalName(i)=="id" && a.getURI(i).isNotEmpty()) rel[a.getValue(i)]?.let(parts::add)
                }
            })
        } else parts.add("word/document.xml")
        val blocks=mutableListOf<OfficeBlock>()
        for ((index,part) in parts.withIndex()) {
            if(slides) blocks.add(OfficeBlock("Slide "+(index+1),true))
            val rel=links(part)
            parse(part,object: DefaultHandler() {
                val text=StringBuilder()
                var writing=false
                var heading=false
                var cell=false
                fun flush() {
                    if(text.isNotBlank()) blocks.add(OfficeBlock(text.toString().trim(),heading))
                    text.clear()
                    heading=false
                    require(blocks.size<=12000) { "Too many paragraphs. Import a PDF instead." }
                }
                override fun startElement(uri: String,local: String,q: String,a: Attributes) {
                    when(local) {
                        "t" -> writing=true
                        "tc" -> cell=true
                        "tab" -> text.append("    ")
                        "br" -> text.append('\n')
                        "numPr" -> text.append("• ")
                        "pStyle" -> heading=(0 until a.length).any {
                            a.getValue(it).startsWith("heading",true) || a.getValue(it)=="Title"
                        }
                        "blip" -> for(i in 0 until a.length) if(a.getLocalName(i)=="embed") {
                            val image=rel[a.getValue(i)] ?: continue
                            if(image.endsWith(".png",true) || image.endsWith(".jpg",true) || image.endsWith(".jpeg",true)) {
                                flush()
                                blocks.add(OfficeBlock(image=image))
                            }
                        }
                    }
                }
                override fun characters(ch: CharArray,start: Int,length: Int) {
                    if(writing) text.append(ch,start,length)
                }
                override fun endElement(uri: String,local: String,q: String) {
                    when(local) {
                        "t" -> writing=false
                        "p" -> if(cell) text.append("  ") else flush()
                        "tc" -> {cell=false; text.append("    ")}
                        "tr" -> flush()
                    }
                }
            })
        }
        require(blocks.isNotEmpty()) { "No readable content found." }
        return blocks
    }
}

fun officeBoard(file: File,title: String,slides: Boolean): Board = ZipFile(file).use { zip ->
    val office=Office(zip)
    val paint=TextPaint()
    var y=24f
    var imageBytes=0
    val marks=office.read(slides).map { block ->
        val mark=if(block.image!=null) {
            val img=bitmap(office.bytes(block.image))
            try {
                val width=minOf(520f,img.width.toFloat(),500f*img.width/img.height)
                img.asMark(Point(32f,y),width,true).also {
                    imageBytes+=it.image.orEmpty().length
                    require(imageBytes<=24000000) { "Too many pictures. Import a PDF instead." }
                }
            } finally { img.recycle() }
        } else {
            paint.textSize=if(block.heading) 25f else 17f
            val lines=mutableListOf<String>()
            for (line in block.text.lines()) {
                var start=0
                do {
                    var end=start+paint.breakText(line,start,line.length,true,536f,null)
                    if(end<line.length) {
                        val space=line.lastIndexOf(' ',end)
                        if(space>start) end=space+1
                    }
                    end=end.coerceAtLeast(start+1).coerceAtMost(line.length)
                    lines.add(line.substring(start,end))
                    start=end
                } while(start<line.length)
            }
            textMark(lines.joinToString("\n"),Point(32f,y),paint.textSize,if(block.heading) "#244bc4" else "#17181d")
        }
        y+=mark.box.height+14f
        mark
    }
    Board(title=title,marks=marks)
}

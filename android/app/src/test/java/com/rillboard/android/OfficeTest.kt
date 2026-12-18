package com.rillboard.android

import org.junit.Assert.*
import org.junit.Test
import java.util.zip.*

class OfficeTest {
    private fun read(slides: Boolean,vararg files: Pair<String,String>): List<OfficeBlock> {
        val file=java.io.File.createTempFile("archive",".zip")
        try {
            ZipOutputStream(file.outputStream()).use { out ->
                for ((name,xml) in files) {
                    out.putNextEntry(ZipEntry(name))
                    out.write(xml.toByteArray())
                    out.closeEntry()
                }
            }
            return ZipFile(file).use { Office(it).read(slides) }
        } finally {file.delete()}
    }

    @Test fun headingRunsAndImages() {
        val items=read(false,"word/document.xml" to """<doc xmlns:w="urn:word">
            <w:p><w:pStyle w:val="Heading1"/><w:t>Hello </w:t><w:t>there</w:t></w:p>
            <w:blip w:embed="a"/></doc>""",
            "word/_rels/document.xml.rels" to """<Relationships><Relationship Id="a" Target="media/photo.png"/></Relationships>""")
        assertEquals(listOf(OfficeBlock("Hello there",true),OfficeBlock(image="word/media/photo.png")),items)
    }

    @Test fun slideOrderUsesPresentationRelationships() {
        val items=read(true,"ppt/presentation.xml" to """<doc xmlns:r="urn:links"><sldId r:id="b"/><sldId r:id="a"/></doc>""",
            "ppt/_rels/presentation.xml.rels" to """<Relationships><Relationship Id="a" Target="slides/slide1.xml"/>
                <Relationship Id="b" Target="slides/slide2.xml"/></Relationships>""",
            "ppt/slides/slide1.xml" to "<p><t>Last</t></p>","ppt/slides/slide2.xml" to "<p><t>First</t></p>")
        assertEquals(listOf("Slide 1","First","Slide 2","Last"),items.map {it.text})
    }
}

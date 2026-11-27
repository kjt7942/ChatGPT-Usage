package com.guberdev.codexusage

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoPathTest {
    @Test
    fun `blossom arc flags are separate Android path parameters`() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val arcs = Regex("[Aa]([^A-Za-z]+)")
        val numbers = Regex("-?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")
        for (name in listOf("ic_chatgpt_blossom", "ic_usage_foreground")) {
            val path = parser.parse(File("src/main/res/drawable/$name.xml"))
                .getElementsByTagName("path").item(0).attributes.getNamedItem("android:pathData").nodeValue
            val groups = arcs.findAll(path).toList()
            assertTrue("$name contains blossom arcs", groups.isNotEmpty())
            for (arc in groups) {
                val parameters = numbers.findAll(arc.groupValues[1]).map { it.value }.toList()
                assertTrue("Malformed Android arc: ${arc.value}", parameters.size == 7 &&
                    parameters[3] in listOf("0", "1") && parameters[4] in listOf("0", "1"))
            }
        }
    }
}

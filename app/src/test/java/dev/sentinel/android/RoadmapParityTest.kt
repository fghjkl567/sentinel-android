package dev.sentinel.android

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadmapParityTest {

    @Test
    fun russianAndEnglishRoadmapsHaveMatchingChecklistSections() {
        val docsDir = locateDocsDir()
        val ru = File(docsDir, "ROADMAP.md").readText(Charsets.UTF_8)
        val en = File(docsDir, "ROADMAP.en.md").readText(Charsets.UTF_8)

        fun sections(text: String): List<List<String>> {
            val sectionRegex = Regex("(?m)^## ")
            val itemRegex = Regex("(?m)^- \\[([ x])\\]")
            return text.split(sectionRegex).drop(1).map { part ->
                itemRegex.findAll(part).map { it.groupValues[1] }.toList()
            }
        }

        val enSections = sections(en)
        assertTrue("Expected non-empty roadmap sections", enSections.isNotEmpty())
        assertEquals(enSections, sections(ru))

        val cyrillic = Regex("[А-Яа-яЁё]")
        for (line in ru.lines()) {
            if (line.startsWith("- [") || line.startsWith("  - ")) {
                assertTrue("Expected Russian text in line: $line", cyrillic.containsMatchIn(line))
            }
        }
    }

    private fun locateDocsDir(): File {
        val candidates = listOf(
            File("../docs"),
            File("docs")
        )
        val found = candidates.firstOrNull { File(it, "ROADMAP.md").isFile }
        assertTrue("Could not locate docs/ from ${File(".").absolutePath}", found != null)
        return found!!
    }
}

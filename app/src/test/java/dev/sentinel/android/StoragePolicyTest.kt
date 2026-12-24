package dev.sentinel.android

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class StoragePolicyTest {

    @Test
    fun manifestAndExtractionRulesExcludeAllBackupAndTransferDomains() {
        val mainDir = locateMainDir()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val manifest = factory.newDocumentBuilder().parse(File(mainDir, "AndroidManifest.xml"))
        val app = manifest.getElementsByTagName("application").item(0) as Element
        val androidNs = "http://schemas.android.com/apk/res/android"
        assertEquals("false", app.getAttributeNS(androidNs, "allowBackup"))
        assertEquals("false", app.getAttributeNS(androidNs, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttributeNS(androidNs, "dataExtractionRules"))

        val rules = factory.newDocumentBuilder().parse(File(mainDir, "res/xml/data_extraction_rules.xml"))
        val expectedDomains = setOf(
            "root", "file", "sharedpref", "database", "external",
            "device_root", "device_file", "device_sharedpref", "device_database"
        )
        for (mode in listOf("cloud-backup", "device-transfer")) {
            val modeNodes = rules.getElementsByTagName(mode)
            assertEquals("Missing $mode section", 1, modeNodes.length)
            val section = modeNodes.item(0) as Element
            assertEquals("Unexpected <include> in $mode", 0, section.getElementsByTagName("include").length)
            val excludes = section.getElementsByTagName("exclude")
            val domains = mutableSetOf<String>()
            for (i in 0 until excludes.length) {
                val el = excludes.item(i) as Element
                if (el.getAttribute("path") == ".") {
                    domains += el.getAttribute("domain")
                }
            }
            assertEquals("Excluded domains mismatch in $mode", expectedDomains, domains)
        }
    }

    private fun locateMainDir(): File {
        val candidates = listOf(
            File("src/main"),
            File("app/src/main")
        )
        val found = candidates.firstOrNull { File(it, "AndroidManifest.xml").isFile }
        assertTrue("Could not locate app/src/main from ${File(".").absolutePath}", found != null)
        return found!!
    }
}

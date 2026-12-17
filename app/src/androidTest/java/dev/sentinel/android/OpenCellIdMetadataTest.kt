package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class OpenCellIdMetadataTest {

    @Test
    fun absentNullAndMalformedOptionalFieldsRemainUnknown() {
        for (value in listOf("null", "-2", "1.5", "true", "2147483648", "\"bad\"")) {
            val json = org.json.JSONObject("""{"samples":$value}""")
            assertNull(value, OpenCellIdLookup.nonNegativeInt(json, "samples"))
        }
        val json = org.json.JSONObject("""{"samples":"12","range":0}""")
        assertEquals(12, OpenCellIdLookup.nonNegativeInt(json, "samples"))
        assertEquals(0, OpenCellIdLookup.nonNegativeInt(json, "range"))
        assertNull(OpenCellIdLookup.nonNegativeInt(json, "absent"))
    }
}

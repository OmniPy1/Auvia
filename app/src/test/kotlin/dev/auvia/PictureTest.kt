package dev.auvia

import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PictureTest {
    @Test fun onePngIsAcceptedAndAUrlIsNot() {
        val png = ByteArray(32)
        png[0] = 0x89.toByte(); png[1] = 0x50.toByte(); png[2] = 0x4E.toByte(); png[3] = 0x47.toByte()
        val raw = JSONObject().put("data", JSONArray().put(JSONObject()
            .put("media_type", "image/png")
            .put("b64_json", Base64.getEncoder().encodeToString(png)))).toString()
        assertTrue(imagePng(raw).contentEquals(png))
        assertThrows(Exception::class.java) { imagePng("""{"data":[{"url":"https://example.test/a.png"}]}""") }
        val body = imageRequest("gpt-image-1.5", "A square icon")
        assertTrue(body.contains("\"output_format\":\"png\""))
        assertFalse(body.contains("sk-or-"))
        assertThrows(Exception::class.java) { imageRequest("https://example.test", "A square icon") }
    }
}

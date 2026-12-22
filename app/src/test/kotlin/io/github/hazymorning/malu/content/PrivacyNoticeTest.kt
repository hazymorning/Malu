package io.github.hazymorning.malu.content

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** PRIVACY.md is the notice the app shows, word for word, in English; the app shows it in German as well. */
class PrivacyNoticeTest {
    private val entries = listOf(
        "home_assistant" to "privacy_home_assistant",
        "privacy_network" to "privacy_network_detail",
        "privacy_dashboard" to "privacy_dashboard_detail",
        "github" to "privacy_github",
        "privacy_tracking" to "privacy_tracking_detail",
        "privacy_phone" to "privacy_phone_detail",
        "privacy_template" to "privacy_template_detail",
        "privacy_sign_out" to "privacy_sign_out_detail",
    )

    private fun strings(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent.replace("\\'", "'").replace("\\\"", "\"") }
    }

    private fun section(texts: Map<String, String>) = "# ${texts.getValue("privacy")}\n\n" +
        entries.joinToString("\n\n") { (title, detail) -> "**${texts.getValue(title)}.** ${texts.getValue(detail)}" } + "\n"

    @Test
    fun theDocumentSaysWhatTheAppSays() {
        val english = strings(File("src/main/res/values/strings_licences.xml"))
        assertEquals(section(english), File("../PRIVACY.md").readText())
    }
}

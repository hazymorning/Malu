package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PictureProxyTest {
    private val server = MockWebServer()

    @Before
    fun start() {
        server.start()
    }

    @After
    fun stop() {
        server.close()
    }

    private fun entity(id: String, attributes: String, state: String = "on") =
        id to EntityState(id, state, HaJson.parseToJsonElement(attributes).jsonObject)

    private fun proxy(vararg entities: Pair<String, EntityState>): PictureProxy {
        val snapshot = EntitySnapshot(entities.toMap())
        return PictureProxy(lazyOf(OkHttpClient())) { snapshot.addresses }
    }

    @Test
    fun aPictureThatAnEntityNamesIsFetched() {
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "image/webp").body("webp").build())
        // Home Assistant may write an address as people do; the page asks for it as a browser writes it.
        val written = "HTTP://${server.hostName.uppercase()}:${server.port}/api/media/recipes/a31f/Abbey Road.webp?version=GZGR"
        val proxy = proxy(entity("sensor.recipe", """{"friendly_name":"Recipe","bild":"$written"}"""))
        val answer = proxy.fetch(server.url("/api/media/recipes/a31f/Abbey%20Road.webp?version=GZGR").toString())
        assertEquals("image/webp", (answer as PictureProxy.Answer.Picture).type)
        assertEquals("webp", answer.body.use { it.readBytes().decodeToString() })
        assertEquals("image/*", server.takeRequest().headers["Accept"])
    }

    @Test
    fun anAddressNoEntityNamesIsRefusedWithoutAnyRequest() {
        val cover = server.url("/cover.jpg")
        val relay = server.url("/relay/0?turn=on")
        val proxy = proxy(
            entity("media_player.tv", """{"entity_picture":"$cover"}"""),
            // A page may set a text's state, so a state names nothing.
            entity("input_text.note", "{}", state = relay.toString()),
        )
        val sources = listOf(relay.toString(), "$cover?turn=on", server.url("/").toString(), "/cover.jpg", "javascript:alert(1)", "", null)
        for (source in sources) assertEquals(source, 403, (proxy.fetch(source) as PictureProxy.Answer.Refused).code)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aPictureThatMovedIsFetchedAtHomeOnlyFromAnAddressAnEntityNames() {
        fun movedTo(path: String) = server.enqueue(MockResponse.Builder().code(302).addHeader("Location", path).build())
        val cover = server.url("/cover.jpg").toString()
        val proxy = proxy(entity("media_player.tv", """{"entity_picture":"$cover","art":"${server.url("/art.jpg")}"}"""))
        movedTo("/relay/0?turn=on")
        assertEquals(502, (proxy.fetch(cover) as PictureProxy.Answer.Refused).code)
        assertEquals("nothing asked the relay", 1, server.requestCount)
        movedTo("/art.jpg")
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "image/webp").body("webp").build())
        assertEquals("webp", (proxy.fetch(cover) as PictureProxy.Answer.Picture).body.use { it.readBytes().decodeToString() })
    }

    @Test
    fun addressesCountWhereverTheAttributesHoldThemButHomeAssistantsOwnPathsAreForwarded() {
        val own = "/api/media_player_proxy/media_player.tv?token=abc&cache=1"
        val snapshot = EntitySnapshot(
            mapOf(
                entity("sensor.upcoming", """{"data":[{"poster":"https://image.example/a.jpg"}],"count":1,"note":null}"""),
                entity("media_player.tv", """{"entity_picture":"$own","friendly_name":"https Living room"}"""),
            ),
        )
        assertEquals(setOf<HttpUrl>("https://image.example/a.jpg".toHttpUrl()), snapshot.addresses)
        assertTrue(forwarded(own.substringBefore('?')))
    }
}

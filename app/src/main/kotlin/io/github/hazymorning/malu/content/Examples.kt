package io.github.hazymorning.malu.content

import androidx.annotation.StringRes
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards.attr
import io.github.hazymorning.malu.content.Cards.bluetooth
import io.github.hazymorning.malu.content.Cards.built
import io.github.hazymorning.malu.content.Cards.deviceClass
import io.github.hazymorning.malu.content.Cards.escape
import io.github.hazymorning.malu.content.Cards.foretells
import io.github.hazymorning.malu.content.Cards.groups
import io.github.hazymorning.malu.content.Cards.hasVolume
import io.github.hazymorning.malu.content.Cards.icon
import io.github.hazymorning.malu.content.Cards.ids
import io.github.hazymorning.malu.content.Cards.isBattery
import io.github.hazymorning.malu.content.Cards.isOpening
import io.github.hazymorning.malu.content.Cards.isPower
import io.github.hazymorning.malu.content.Cards.isPurifier
import io.github.hazymorning.malu.content.Cards.isWindow
import io.github.hazymorning.malu.content.Cards.members
import io.github.hazymorning.malu.content.Cards.show
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.Area
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.Rooms

/** The first dashboard, in the Malu style, made from the person's own home: a room for each area, else one for the home. */
object Examples {
    fun create(texts: Cards.Texts, catalog: Catalog, rooms: Rooms, home: String?): List<Block> {
        val plan = Plan(catalog, rooms, home?.takeIf { it.isNotBlank() } ?: texts(R.string.example_home))
        val modules = start(plan, texts) + favorites(plan, texts) + lights(plan, texts) + music(plan, texts) +
            plan.rooms.flatMap { room(it, texts) } + more(plan, texts) + people(plan, texts) + fixed(plan, texts)
        return MaluStyle.blocks(texts, music = plan.hasMedia) + modules.map { Block(kind = BlockKind.MODULE, name = it.name, content = it.content) }
    }

    private class Module(val name: String, val content: String)

    private class Plan(catalog: Catalog, private val registry: Rooms, val home: String) {
        private val present = catalog.entities.filter { it.entityId !in registry.leftOut }.let { known -> known.filter(::usable).ifEmpty { known } }

        /** Light groups whose lamps stand in two rooms or more belong to the whole home. */
        val wholeHome = present.filter { it.domain == "light" && registry.areasOf(it, catalog::entity).size >= 2 }

        /** A speaker and its Music Assistant player are one speaker, which its own player stands for. */
        val twins = registry.twins.filterKeys { speaker -> present.any { it.entityId == speaker } }

        val shown = present.filter { it !in wholeHome && it.entityId !in twins.values }

        /** What stands on the same device, often for diagnostics. */
        private val devices = catalog.entities.filter { "restored" !in it.attributes }.groupBy { registry.deviceOf[it.entityId] }

        private fun deviceOf(entity: EntityState) = registry.deviceOf[entity.entityId]?.let(devices::get).orEmpty()

        /** What a tile also tells of its device. */
        private val siblings = shown.associate { it.entityId to siblings(it, deviceOf(it)) }

        /** How a vacuum gets on, what a plug draws, and how humid it is where a sensor tells how warm; one of several is of none. */
        private fun siblings(entity: EntityState, device: List<EntityState>): List<EntityState> = when (entity.domain) {
            "vacuum" -> listOfNotNull(
                device.firstOrNull { it.isBattery() },
                device.firstOrNull { it.domain == "sensor" && it.attribute("unit_of_measurement") == "%" && PROGRESS.containsMatchIn(it.entityId) },
                device.firstOrNull { it.domain == "sensor" && ROOM_NOW.containsMatchIn(it.entityId) },
            ) + device.filter { it.domain == "image" && usable(it) }
            "switch" -> device.filter { it.isPower() }
                .takeIf { power -> power.size == 1 && device.count { it.domain == "switch" && it.entityId !in registry.leftOut } == 1 }.orEmpty()
            "sensor" -> device.filter { entity.reads("temperature") && it.reads("humidity") && it in shown }.takeIf { it.size == 1 }.orEmpty()
            else -> emptyList()
        }

        /** The remote on the device of a player, with the commands for its keys as its integration calls them. */
        private val remotes = shown.filter { it.domain == "media_player" }.mapNotNull { player ->
            deviceOf(player).filter { it.domain == "remote" }.firstNotNullOfOrNull { remote ->
                REMOTES[registry.platformOf[remote.entityId]]?.let { player.entityId to "${remote.entityId} $it" }
            }
        }.toMap()

        private val views = mutableSetOf(START, FAVORITES, LIGHTS, MEDIA, GROUP, MORE, PEOPLE, INFO)

        private val inAreas = registry.areas.mapNotNull { area ->
            val contents = Contents(shown.filter { registry.areaOf[it.entityId] == area.id }, area.name, area, siblings, remotes, automations = true)
            if (contents.empty) null else Room(claim(slug(area.id)), area.name, area, contents)
        }
        val rooms = inAreas.ifEmpty {
            val contents = Contents(shown, home, null, siblings, remotes, automations = false)
            if (contents.empty) emptyList() else listOf(Room(claim(HOME), home, null, contents))
        }

        /** What lies in no area, where the home has rooms; only so much of each kind, so that it stays calm. */
        val elsewhere = Contents(
            if (inAreas.isEmpty()) emptyList() else shown.filter { it.entityId !in registry.areaOf },
            place = "",
            area = null,
            siblings = siblings,
            remotes = remotes,
            automations = false,
            most = MAX_ELSEWHERE,
        )
        val weather = shown.filter { it.domain == "weather" }
        val warnings = shown.filter { it.domain == "sensor" && registry.platformOf[it.entityId] == WEATHER_WARNINGS }
        val people = shown.filter { it.domain == "person" }
        val calendars = shown.filter { it.domain == "calendar" }.take(MAX_ELSEWHERE)
        val todos = shown.filter { it.domain == "todo" }.sortedBy { it.friendlyName.lowercase() }.take(MAX_ELSEWHERE)

        val lights = rooms.flatMap { it.contents.lights } + elsewhere.lights

        /** Every player of the music view in the order of the rooms, named by its room, and by itself where the room has more. */
        val speakers: List<Pair<EntityState, String>> = rooms.flatMap { room ->
            val media = room.contents.media
            media.map { player ->
                val name = room.contents.name(player)
                player to if (room.area == null) name else if (media.size == 1 || name == room.name) room.name else "${room.name} · $name"
            }
        } + elsewhere.media.map { it to it.friendlyName }
        val players = speakers.map { it.first }

        val hasLights = wholeHome.isNotEmpty() || lights.isNotEmpty()
        val hasMedia = players.isNotEmpty()
        /** The sensors that say how warm and how humid the rooms are, where at least two of them do. */
        val ranges = listOf(rooms.mapNotNull { it.contents.temperature }, rooms.mapNotNull { it.contents.humidity }).filter { it.size >= 2 }
        val hasMore = (weather + warnings + calendars + todos).isNotEmpty() || !elsewhere.empty || ranges.isNotEmpty()
        val grouping = players.count { it.groups() } >= 2

        val subviews = listOfNotNull(FAVORITES, LIGHTS.takeIf { hasLights }, MEDIA.takeIf { hasMedia }, GROUP.takeIf { grouping }) +
            rooms.map { it.view } + listOfNotNull(MORE.takeIf { hasMore }, PEOPLE.takeIf { people.isNotEmpty() }, INFO)

        private fun claim(wanted: String): String {
            var name = wanted
            var next = 2
            while (!views.add(name)) name = "$wanted-${next++}"
            return name
        }
    }

    private fun start(plan: Plan, texts: Cards.Texts): List<Module> {
        fun label(@StringRes text: Int) = attr("aria-label", texts(text))
        val pick = """<button class="pick" popovertarget="$SPEAKERS" data-in="$MEDIA"${label(R.string.example_choose_speaker)}>""" +
            """${icon("speaker")}<span class="name" data-picked></span>${icon("down", "chevron")}</button>"""
        val group = """<a class="round key" href="#$GROUP" data-view-link="$GROUP" data-in="$MEDIA"${label(R.string.example_group_speakers)}>""" +
            """${icon("link")}<span class="badge" data-together></span></a>"""
        // The page's first link names its start view.
        val back = listOfNotNull(
            """<a class="round key" href="#" data-view-link="$START" data-back${label(R.string.example_back)}>${icon("back")}</a>""",
            pick.takeIf { plan.speakers.size > 1 },
            """<button class="round key" popovertarget="$SHEET" data-in="$FAVORITES"${label(R.string.example_edit_favorites)}>${icon("tune")}</button>""",
            group.takeIf { plan.grouping },
        )
        val warned = """<span class="badge"${attr("data-count", plan.warnings.joinToString(" ", transform = Cards::warns))}></span>""".takeIf { plan.warnings.isNotEmpty() }
        val top = listOfNotNull(
            """<a class="round key" href="#$MORE" data-view-link="$MORE"${label(R.string.example_more)}>${icon("menu")}${warned.orEmpty()}</a>""".takeIf { plan.hasMore },
            faces(plan.people, texts).takeIf { plan.people.isNotEmpty() },
        )
        val rooms = plan.rooms.joinToString("\n") { roomCard(it) }
        return listOfNotNull(
            Module(texts(R.string.example_back), bar(plan.subviews, back)),
            Module(texts(R.string.example_top), bar(listOf(START), top)).takeIf { top.isNotEmpty() },
            Module(texts(R.string.example_greeting), greeting(plan, texts)),
            Module(texts(R.string.example_rooms), """<nav class="rooms" data-view="$START"${label(R.string.example_rooms)}>""" + "\n$rooms\n</nav>").takeIf { plan.rooms.isNotEmpty() },
        )
    }

    private fun bar(views: List<String>, keys: List<String>) =
        keys.joinToString("\n", """<div class="top"${attr("data-view", views.joinToString(" "))}>""" + "\n", "\n</div>") { it.prependIndent("  ") }

    /** Every device and every to-do list can be a favorite; [defaults] are the first ones. */
    private fun favorites(plan: Plan, texts: Cards.Texts): List<Module> {
        val title = texts(R.string.example_favorites)
        val pool = plan.wholeHome.map { Favorite(it, plan.home) } +
            plan.rooms.flatMap { room -> room.contents.favorites().map { Favorite(it, room.name, room.contents) } } +
            plan.elsewhere.favorites().map { Favorite(it, plan.elsewhere.partOf(it, texts), plan.elsewhere) } +
            plan.todos.map { Favorite(it, texts(R.string.example_todo_list)) }
        val tiles = pool.joinToString("") { (entity, where, from) ->
            "      ${Cards.tile(entity, entity.friendlyName, where, from?.info(entity).orEmpty(), from?.remote(entity))}\n"
        }
        val chosen = defaults(plan.rooms.map { it.contents } + plan.elsewhere, plan.todos)
        return listOf(
            Module("$title · ${texts(R.string.example_header)}", head(FAVORITES, "<p data-fav-count></p>", title)),
            Module(
                title,
                """
                |<section data-view="$START $FAVORITES">
                |  <div class="section-head" data-in="$START"><h2>${escape(title)}</h2><button popovertarget="$SHEET">${escape(texts(R.string.example_edit))}</button></div>
                |  <div class="grid"${attr("data-favorites", chosen.joinToString(" "))}>
                |    <template>
                |$tiles    </template>
                |  </div>
                |${sheet(texts)}
                |</section>
                """.trimMargin(),
            ),
        )
    }

    private fun sheet(texts: Cards.Texts): String {
        val close = """<button class="round" popovertarget="$SHEET" popovertargetaction="hide"${attr("aria-label", texts(R.string.example_popup_close))}>${icon("close")}</button>"""
        val field = """<input type="search"${attr("placeholder", texts(R.string.example_search))}${attr("aria-label", texts(R.string.example_search_devices))}""" +
            """ autocomplete="off" autocapitalize="off" spellcheck="false" enterkeyhint="search">"""
        val clear = """<button class="clear" type="button"${attr("aria-label", texts(R.string.example_clear_search))} hidden>${icon("close")}</button>"""
        return """
            |  <div class="sheet" id="$SHEET" popover>
            |    <div class="section-head"><h2>${escape(texts(R.string.example_edit_favorites))}</h2>$close</div>
            |    <p class="hint">${escape(texts(R.string.example_favorites_hint))}</p>
            |    <div class="search">${icon("search")}$field$clear</div>
            |    <div class="grid"></div>
            |    <p class="hint found" hidden>${escape(texts(R.string.example_nothing_found))}</p>
            |  </div>
        """.trimMargin()
    }

    /** [from] are the contents it lies among, which know what its tile also tells. */
    private data class Favorite(val entity: EntityState, val where: String, val from: Contents? = null)

    private fun lights(plan: Plan, texts: Cards.Texts): List<Module> {
        if (!plan.hasLights) return emptyList()
        val title = texts(R.string.example_lights)
        val line = "<p>${count(plan.lights, texts(R.string.example_all_lights_off))}</p>"
        val head = Module("$title · ${texts(R.string.example_header)}", head(LIGHTS, line, title))
        if (plan.wholeHome.isEmpty()) return listOf(head)
        val tiles = Cards.grid(plan.wholeHome.map { Cards.tile(it, it.friendlyName) })
        return listOf(head, Module("$title · ${plan.home}", section(listOf(LIGHTS), tiles, where = plan.home)))
    }

    private fun music(plan: Plan, texts: Cards.Texts): List<Module> {
        if (!plan.hasMedia) return emptyList()
        val player = Module("${texts(R.string.example_media)} · ${texts(R.string.example_player)}", player(plan, texts))
        if (!plan.grouping) return listOf(player)
        val title = texts(R.string.example_group_speakers)
        val party = texts(R.string.example_party)
        val together = texts(R.string.example_together)
        val volume = texts(R.string.example_volume)
        return listOf(
            player,
            Module("$title · ${texts(R.string.example_header)}", head(GROUP, "<p data-together-line></p>", title)),
            Module("$title · $party", section(listOf(GROUP), Cards.grid(listOf(built("button", "tile media wide", listOf("data-party" to null), icon("link"), escape(party)))))),
            Module("$title · $together", section(listOf(GROUP), """<div class="grid" data-joins></div>""", "<h2 data-together-title>${escape(together)}</h2>")),
            Module("$title · $volume", section(listOf(GROUP), """<div class="balance" data-balance><div class="grid"></div></div>""", h2(volume))),
        )
    }

    /** The speakers' rows tell the page which Music Assistant player belongs to each, also where there is no choice. */
    private fun player(plan: Plan, texts: Cards.Texts): String {
        fun label(@StringRes text: Int) = attr("aria-label", texts(text))
        fun key(action: String, look: String, @StringRes text: Int, face: String, state: String = "") =
            """<button class="$look" data-do="media_player.$action"${label(text)}$state>$face</button>"""
        fun step(direction: Int, @StringRes text: Int, glyph: String) =
            """<button class="step-key" data-step="$direction"${label(text)}>${icon(glyph)}</button>"""
        val off = attr("aria-pressed", "false")
        val title = """<h2 class="title"><span class="run"><span class="said">${escape(texts(R.string.example_nothing_playing))}</span>""" +
            """<span class="copy" aria-hidden="true"></span></span></h2>"""
        val bluetooth = """<button class="round key bluetooth"${label(R.string.example_bluetooth)}$off hidden>${icon("bluetooth")}</button>"""
            .takeIf { plan.players.any { it.bluetooth() != null } }.orEmpty()
        val faces = icon("play", "when-paused") + icon("pause", "when-playing") + icon("power", "when-off")
        val volume = built(
            tag = "div",
            classes = "tile meter media wide level",
            attributes = listOfNotNull(
                "data-drag" to "volume", "role" to "slider", "aria-label" to texts(R.string.example_volume), ("aria-controls" to VOLUMES).takeIf { plan.grouping },
            ),
            icon = Cards.VOLUME_FILL + icon("volume"),
            face = escape(texts(R.string.example_volume)),
            after = icon("down", "chevron spread", " hidden").takeIf { plan.grouping }.orEmpty(),
        )
        val volumes = """  <div class="popup volumes" id="$VOLUMES" popover><div class="grid" data-volumes></div></div>""" + "\n"
        val speakers = plan.speakers.joinToString("\n") { (speaker, name) ->
            """    <button class="option"${attr("data-speaker", speaker.entityId)}${plan.twins[speaker.entityId]?.let { attr("data-twin", it) }.orEmpty()} data-press>""" +
                """<span class="name">${escape(name)}</span>${icon("check")}</button>"""
        }
        return """
            |<section class="player" data-view="$MEDIA"${attr("data-speakers", ids(plan.players))}>
            |  <span class="art" aria-hidden="true">${icon("music")}<img alt=""></span>
            |  <div class="about"><div class="words">$title<p class="artist"></p></div>$bluetooth</div>
            |  <div class="transport">
            |    ${key("shuffle_set", "round shuffle", R.string.example_shuffle, icon("shuffle"), off)}
            |    ${key("media_previous_track", "round", R.string.example_previous, icon("prev"))}
            |    ${key("media_play_pause", "round main", R.string.example_play, faces)}
            |    ${key("media_next_track", "round", R.string.example_next, icon("next"))}
            |    ${key("repeat_set", "round repeat", R.string.example_repeat, icon("repeat"), off)}
            |  </div>
            |  <div class="level-row">
            |    ${step(-1, R.string.example_quieter, "minus")}
            |    $volume
            |    ${step(1, R.string.example_louder, "plus")}
            |  </div>
            |${volumes.takeIf { plan.grouping }.orEmpty()}  <div class="popup speakers" id="$SPEAKERS" popover>
            |$speakers
            |  </div>
            |</section>
        """.trimMargin()
    }

    private fun room(room: Room, texts: Cards.Texts): List<Module> {
        val status = room.status()
        val line = if (status.isEmpty()) "" else "<p>${status.joinToString(" · ")}</p>"
        val head = Module("${room.name} · ${texts(R.string.example_header)}", head(room.view, line, room.name))
        return listOf(head) + room.contents.parts(texts, headed = true).map { it.module(room.view, room.name, where = room.name) }
    }

    /** First the day, with its weather, its events and what is to do, then the climate of the home and what lies in no room. */
    private fun more(plan: Plan, texts: Cards.Texts): List<Module> {
        if (!plan.hasMore) return emptyList()
        val title = texts(R.string.example_more)
        val weather = plan.weather.firstOrNull()
        val (climate, others) = plan.elsewhere.parts(texts, headed = false, plan.ranges.map { Cards.range(it, texts) })
            .partition { it.title == texts(R.string.example_climate) }
        fun part(@StringRes title: Int, tiles: List<String>, where: String? = null) =
            Module(texts(title), section(listOf(MORE), Cards.grid(tiles), h2(texts(title)), where)).takeIf { tiles.isNotEmpty() }
        fun tiles(entities: List<EntityState>) = entities.map { Cards.tile(it, it.friendlyName) }
        val days = weather?.let { if (it.foretells()) Cards.forecast(it) else Cards.weather(it) }
        return listOfNotNull(
            Module("$title · ${texts(R.string.example_header)}", head(MORE, weather?.let { "<p>${show(it.entityId, "weather")}</p>" }.orEmpty(), title)),
            part(R.string.example_weather, plan.warnings.map { Cards.warning(it, texts) } + listOfNotNull(days) + tiles(plan.weather.drop(1))),
            part(R.string.example_calendar, tiles(plan.calendars)),
            part(R.string.example_lists, tiles(plan.todos), where = texts(R.string.example_todo_list)),
        ) + (climate + others).map { it.module(MORE, title) }
    }

    private fun people(plan: Plan, texts: Cards.Texts): List<Module> {
        if (plan.people.isEmpty()) return emptyList()
        val title = texts(R.string.example_people)
        return listOf(
            Module("$title · ${texts(R.string.example_header)}", head(PEOPLE, "<p>${count(plan.people, texts(R.string.example_nobody_home))}</p>", title)),
            Module(title, section(listOf(PEOPLE), Cards.grid(plan.people.map { Cards.tile(it, it.friendlyName) }))),
        )
    }

    private fun fixed(plan: Plan, texts: Cards.Texts): List<Module> {
        fun label(@StringRes text: Int) = attr("aria-label", texts(text))
        fun key(view: String, tint: String, @StringRes text: Int, glyph: String, counted: List<EntityState>) =
            """<a class="$tint" href="#$view" data-view-link="$view"${label(text)}>${icon(glyph)}<span class="badge"${attr("data-count", ids(counted))}></span></a>"""
        val keys = listOfNotNull(
            key(MEDIA, "media", R.string.example_media, "music", plan.players).takeIf { plan.hasMedia },
            key(LIGHTS, "lamp", R.string.example_lights, "bulb", plan.lights).takeIf { plan.hasLights },
            """<a href="#$FAVORITES" data-view-link="$FAVORITES"${label(R.string.example_favorites)}>${icon("star")}</a>""",
            """<button class="malu-settings"${label(R.string.example_settings)}>${icon("gear")}</button>""",
        )
        return listOfNotNull(
            Module(
                texts(R.string.example_more_info),
                """
                |<section class="info" data-view="$INFO">
                |  <header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header>
                |  <div class="info-body"></div>
                |</section>
                """.trimMargin(),
            ),
            Module(
                texts(R.string.example_mini_player),
                """
                |<aside class="mini"${label(R.string.example_playback)} hidden>
                |  <div class="mini-track"></div>
                |  <div class="mini-dots" hidden></div>
                |</aside>
                """.trimMargin(),
            ).takeIf { plan.hasMedia },
            Module(
                texts(R.string.example_menu),
                keys.joinToString("\n", """<nav class="menu-bar"${label(R.string.example_main_menu)}>""" + "\n", "\n</nav>") { "  $it" },
            ),
        )
    }

    private class Room(val view: String, val name: String, val area: Area?, val contents: Contents) {
        fun status(humidity: Boolean = true): List<String> = listOfNotNull(
            contents.reading(contents.temperature, "current_temperature", "temp"),
            contents.reading(contents.humidity, "current_humidity", "pct").takeIf { humidity },
            contents.counted.takeIf { it.isNotEmpty() }?.let { "<span${attr("data-count", ids(it))}></span>" },
        )
    }

    /** [lamps] also show among all lights. */
    private class Part(val title: String, val body: String, val lamps: Boolean = false) {
        /** Among all lights it goes by the name of its [place]. */
        fun module(view: String, place: String, where: String? = null): Module {
            val heading = if (lamps) titles(LIGHTS to place, view to title) else h2(title)
            return Module("$place · $title", section(listOfNotNull(view, LIGHTS.takeIf { lamps }), body, heading, where))
        }
    }

    /** What a room, or the rest of the home, shows: at most [most] of each kind, named without the place's own name. */
    private class Contents(
        private val entities: List<EntityState>,
        val place: String,
        area: Area?,
        private val siblings: Map<String, List<EntityState>>,
        private val remotes: Map<String, String>,
        automations: Boolean,
        private val most: Int = Int.MAX_VALUE,
    ) {
        private fun named(list: List<EntityState>) = list.sortedBy { name(it).lowercase() }.take(most)
        private fun of(domain: String) = named(entities.filter { it.domain == domain })

        val media = of("media_player")
        // Groups of lights first, as they switch the others along.
        val lights = entities.filter { it.domain == "light" }
            .sortedWith(compareBy<EntityState> { it.members().isEmpty() }.thenBy { name(it).lowercase() })
            .take(most)
        val scenes = of("scene")
        val climates = of("climate")
        val airs = of("fan") + of("humidifier")
        val temperatures = named(entities.filter { it.reads("temperature") })
        val humidities = named(entities.filter { it.reads("humidity") })
        val openings = named(entities.filter { it.isOpening() })
        val windows = openings.filter { it.isWindow() }
        val devices = (DEVICES + listOfNotNull("automation".takeIf { automations })).flatMap(::of)
        val cameras = of("camera")
        private val others = listOf(media, lights, scenes, climates, airs, openings, devices, cameras)
        val empty = others.all { it.isEmpty() } && temperatures.isEmpty() && humidities.isEmpty()

        /** What the line of the place says is on: also that it is heated or a window open, but these alone make no line. */
        val counted = (lights + media + (airs + devices).filter { it.domain in COUNTED && !it.isPurifier() })
            .let { on -> if (on.isEmpty()) on else on + climates.filter { "hvac_action" in it.attributes } + windows }

        /**
         * The readings an area goes by: the sensors it names, else its first ones. Outside areas a sensor may stand
         * anywhere, so none speaks for the place.
         */
        val temperature = area?.let { room -> temperatures.firstOrNull { it.entityId == room.temperature } ?: temperatures.firstOrNull() }
        val humidity = area?.let { room -> humidities.firstOrNull { it.entityId == room.humidity } ?: humidities.firstOrNull() }

        /** A thermostat rests while a window of its room is open; outside areas any window may stand in another one. */
        private val aroundThermostat = listOfNotNull(temperature, humidity) + if (area == null) emptyList() else windows

        fun name(entity: EntityState) = shortName(entity.friendlyName, place)

        /**
         * What a tile also tells, or its more-info view: the room of a thermostat, how warm it is at a door or a window, or
         * other entities of the same device.
         */
        fun info(entity: EntityState): List<EntityState> = when {
            entity.domain == "climate" -> aroundThermostat
            entity.isOpening() -> listOfNotNull(temperature)
            else -> siblings[entity.entityId].orEmpty()
        }

        fun remote(entity: EntityState): String? = remotes[entity.entityId]

        private fun tile(entity: EntityState) = Cards.tile(entity, name(entity), info = info(entity), remote = remote(entity))

        /** The place a favorite from the rest of the home names: the part it shows in. */
        fun partOf(entity: EntityState, texts: Cards.Texts) = when (entity.domain) {
            "light" -> texts(R.string.example_lights)
            "media_player" -> texts(R.string.example_media)
            "climate", "fan", "humidifier" -> texts(R.string.example_climate)
            else -> texts(R.string.example_devices)
        }

        fun favorites() = lights + media + climates + airs + devices

        /** The parts of a view; one that is [headed] by the place's readings gives them no tile of their own. [ranges] stand first in its climate. */
        fun parts(texts: Cards.Texts, headed: Boolean, ranges: List<String> = emptyList()): List<Part> = listOfNotNull(
            Part(texts(R.string.example_media), mediaGrid(texts)).takeIf { media.isNotEmpty() },
            Part(texts(R.string.example_lights), Cards.folded(lights.map(::tile), LAMPS_AT_A_GLANCE, texts), lamps = true).takeIf { lights.isNotEmpty() },
            Part(texts(R.string.example_scenes), Cards.scenes(scenes.map { it to name(it) }, texts)).takeIf { scenes.isNotEmpty() },
            Part(texts(R.string.example_devices), Cards.grid(devices.map(::tile))).takeIf { devices.isNotEmpty() },
            (ranges + climate(headed)).takeIf { it.isNotEmpty() }?.let { Part(texts(R.string.example_climate), Cards.grid(it)) },
            Part(texts(R.string.example_cameras), cameras.joinToString("\n") { Cards.camera(it, name(it)) }).takeIf { cameras.isNotEmpty() },
        )

        /**
         * Each player with a volume first, beside it; the other players and the Bluetooth sources follow, so that none
         * pushes a volume off its player's row.
         */
        private fun mediaGrid(texts: Cards.Texts): String {
            val (paired, single) = media.partition { it.hasVolume() }
            val sources = media.mapNotNull { player ->
                player.bluetooth()?.let { Cards.source(player, it, if (media.size > 1) name(player) else texts(R.string.example_source)) }
            }
            return Cards.grid(
                paired.flatMap { listOf(tile(it), Cards.volume(it, texts(R.string.example_volume))) } + single.map(::tile) + sources,
            )
        }

        /**
         * The readings that the head shows get no tile, unless the place has nothing else to show. How warm and how humid it is
         * at a sensor stands on one tile, by the name that both readings begin with.
         */
        private fun climate(headed: Boolean): List<String> {
            val readings = temperatures + humidities - if (headed && others.any { it.isNotEmpty() }) setOfNotNull(temperature, humidity) else emptySet()
            val pairs = readings.mapNotNull { first ->
                val second = siblings[first.entityId]?.singleOrNull()?.takeIf { it in readings } ?: return@mapNotNull null
                sharedName(name(first), name(second)).takeIf { it.isNotEmpty() }?.let { Triple(first, second, it) }
            }
            val single = readings - pairs.flatMapTo(HashSet()) { (first, second) -> listOf(first, second) }
            return (climates + openings + airs).map(::tile) + pairs.map { (first, second, name) -> Cards.tile(first, name, info = listOf(second)) } +
                single.map { Cards.tile(it, name(it)) }
        }

        /** The live value of a reading: the place's own sensor, else a thermostat's. */
        fun reading(sensor: EntityState?, attribute: String, format: String): String? {
            if (sensor != null) return show(sensor.entityId, format)
            val climate = climates.firstOrNull { it.attributes[attribute] != null } ?: return null
            return show("${climate.entityId}:$attribute", format)
        }
    }

    /**
     * Home Assistant marks an entity that no integration provides any more as restored, and one it has no state for yet as
     * unknown; a scene that never ran is unknown and works all the same. One that is only unavailable now, such as a lamp
     * switched off at the wall, stays.
     */
    private fun usable(entity: EntityState) = "restored" !in entity.attributes && (entity.state != "unknown" || entity.domain == "scene")

    private fun EntityState.reads(kind: String) = domain == "sensor" && deviceClass() == kind && state.toDoubleOrNull() != null

    /** The areas a light group's lamps stand in, also through the groups within it. */
    private fun Rooms.areasOf(group: EntityState, entity: (String) -> EntityState?): Set<String> {
        val seen = HashSet<String>()
        val areas = HashSet<String>()
        fun visit(id: String) {
            if (!seen.add(id)) return
            val members = entity(id)?.members().orEmpty()
            if (members.isEmpty()) areaOf[id]?.let(areas::add) else members.forEach(::visit)
        }
        group.members().forEach(::visit)
        return areas
    }

    /** The first thermostat, a player, a switch and two to-do lists, and lights from different rooms for the rest. */
    private fun defaults(places: List<Contents>, todos: List<EntityState>): List<String> {
        val players = places.flatMap { it.media }
        val devices = places.flatMap { it.devices }
        val others = listOfNotNull(
            places.flatMap { it.climates }.firstOrNull(),
            players.firstOrNull { it.state == "playing" } ?: players.firstOrNull(),
            devices.firstOrNull { it.domain == "switch" } ?: devices.firstOrNull { it.domain == "input_boolean" },
        ) + todos.take(START_TODOS)
        val lights = places.flatMap { it.lights.withIndex() }.sortedBy { it.index }.take(START_FAVORITES - others.size).map { it.value }
        return (lights + others).map { it.entityId }
    }

    private fun greeting(plan: Plan, texts: Cards.Texts): String {
        val inRooms = plan.rooms.map { it.contents }
        val sensors = listOf(
            "data-temperature" to ids(inRooms.flatMap { it.temperatures }),
            "data-humidity" to ids(inRooms.flatMap { it.humidities }),
            "data-windows" to ids(inRooms.flatMap { it.windows }),
            "data-vacuums" to ids(plan.shown.filter { it.domain == "vacuum" }),
            "data-people" to ids(plan.people),
            "data-outside" to plan.weather.firstOrNull()?.entityId.orEmpty(),
            "data-home" to plan.home,
        ).filter { it.second.isNotEmpty() }.joinToString("") { (key, value) -> attr(key, value) }
        val first = """<span><span class="word">${escape(texts(R.string.example_no_readings_first))}</span><span class="warmth"></span></span>"""
        val second = """<span class="around">${escape(texts(R.string.example_no_readings_second))}</span>"""
        return """
            |<header class="greeting" data-view="$START">
            |  <p${attr("data-today", plan.calendars.firstOrNull()?.entityId)}></p>
            |  <h1 class="climate"$sensors>$first$second</h1>
            |</header>
        """.trimMargin()
    }

    private fun faces(people: List<EntityState>, texts: Cards.Texts): String {
        val faces = people.take(MAX_FACES).joinToString("\n") { person ->
            val name = person.friendlyName.trim()
            val initial = name.take(if (name.firstOrNull()?.isHighSurrogate() == true) 2 else 1).uppercase()
            """  <span class="face"${attr("data-person", person.entityId)}>${escape(initial)}<img alt=""></span>"""
        }
        return """<a class="people" href="#$PEOPLE" data-view-link="$PEOPLE"${attr("aria-label", texts(R.string.example_people))}>""" + "\n$faces\n</a>"
    }

    /** The page fills in the area's picture later; until then, and without one, the room shows its tone. */
    private fun roomCard(room: Room): String {
        val area = room.area?.let { attr("data-area", it.id) }.orEmpty()
        val tone = attr("style", "--tone: var(--room-${Cards.tone(room.area?.id ?: room.name)})")
        val status = room.status(humidity = false)
        val line = if (status.isEmpty()) "" else """<span class="status">${status.joinToString(" · ")}</span>"""
        return """
            |  <a class="room"${attr("href", "#${room.view}")}${attr("data-view-link", room.view)}$area>
            |    <span class="picture"$tone aria-hidden="true"><img alt=""></span>
            |    <span class="text"><span class="name">${escape(room.name)}</span>$line</span>
            |  </a>
        """.trimMargin()
    }

    private fun head(view: String, line: String, title: String) =
        listOf("""<header class="greeting"${attr("data-view", view)}>""", "  $line", "  <h1>${escape(title)}</h1>", "</header>").filter { it.isNotBlank() }.joinToString("\n")

    /** A [heading] over the [body]; [where] names the place that the more-info view of its cards shows. */
    private fun section(views: List<String>, body: String, heading: String? = null, where: String? = null): String = listOfNotNull(
        "<section${attr("data-view", views.joinToString(" "))}${where?.let { attr("data-where", it) }.orEmpty()}>",
        heading?.let { """  <div class="section-head">$it</div>""" },
        body.prependIndent("  "),
        "</section>",
    ).joinToString("\n")

    private fun h2(text: String) = "<h2>${escape(text)}</h2>"

    /** A heading that reads differently in each view, such as the room's name among all lights and "Lights" in the room. */
    private fun titles(vararg titles: Pair<String, String>) =
        titles.joinToString("", "<h2>", "</h2>") { (view, title) -> "<span${attr("data-in", view)}>${escape(title)}</span>" }

    private fun count(entities: List<EntityState>, none: String) = "<span${attr("data-count", ids(entities))}${attr("data-none", none)}></span>"

    /** A name without the name of the place it stands in, such as "Ceiling" for "Kitchen ceiling" in the kitchen. */
    internal fun shortName(name: String, place: String): String {
        if (place.isBlank()) return name
        val left = name.replace(Regex("(?iu)(^|\\s)${Regex.escape(place)}(?=[\\s:,·–-]|$)"), " ")
            .trim(' ', ':', ',', '·', '–', '-').replace(Regex("\\s+"), " ")
        return if (left.isEmpty()) name else left.replaceFirstChar { it.uppercaseChar() }
    }

    /** The words that two names begin with alike, such as "Balcony" for "Balcony temperature" and "Balcony humidity". */
    internal fun sharedName(first: String, second: String): String =
        first.split(' ').zip(second.split(' ')).takeWhile { (one, other) -> one.equals(other, ignoreCase = true) }.joinToString(" ") { it.first }

    private fun slug(id: String) = id.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').ifEmpty { HOME }

    const val START = "start"
    const val FAVORITES = "favorites"
    const val LIGHTS = "lights"
    const val MEDIA = "media"
    const val GROUP = "group"
    const val MORE = "more"
    const val PEOPLE = "people"
    const val INFO = "info"
    private const val HOME = "home"
    private const val SHEET = "favorites-edit"
    private const val SPEAKERS = "speakers"
    private const val VOLUMES = "volumes"

    private const val START_FAVORITES = 6
    private const val START_TODOS = 2
    private const val MAX_FACES = 5
    private const val MAX_ELSEWHERE = 12
    private const val LAMPS_AT_A_GLANCE = 4
    private val DEVICES = listOf("switch", "input_boolean", "cover", "vacuum", "lock", "script")
    private val COUNTED = setOf("switch", "input_boolean", "fan", "humidifier")

    /** What integrations call the keys of their remotes, in this order: up, left, OK, right, down, back and home. */
    private val REMOTES = mapOf(
        "androidtv_remote" to "DPAD_UP DPAD_LEFT DPAD_CENTER DPAD_RIGHT DPAD_DOWN BACK HOME",
        "androidtv" to "UP LEFT CENTER RIGHT DOWN BACK HOME",
        "apple_tv" to "up left select right down menu home",
        "roku" to "up left select right down back home",
        "samsungtv" to "KEY_UP KEY_LEFT KEY_ENTER KEY_RIGHT KEY_DOWN KEY_RETURN KEY_HOME",
        "braviatv" to "Up Left Confirm Right Down Return Home",
        "philips_js" to "CursorUp CursorLeft Confirm CursorRight CursorDown Back Home",
        "panasonic_viera" to "up left enter right down back home",
        "vizio" to "up left ok right down back smartcast",
        "directv" to "up left select right down back",
    )
    private const val WEATHER_WARNINGS = "dwd_weather_warnings"

    /** How the integrations of vacuums name the sensors for the work done and for the room the vacuum is in. */
    private val PROGRESS = Regex("progress|fortschritt")
    private val ROOM_NOW = Regex("current_room|aktueller_raum")
}

package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards.OPENINGS
import io.github.hazymorning.malu.content.Cards.attr
import io.github.hazymorning.malu.content.Cards.bluetooth
import io.github.hazymorning.malu.content.Cards.deviceClass
import io.github.hazymorning.malu.content.Cards.escape
import io.github.hazymorning.malu.content.Cards.groups
import io.github.hazymorning.malu.content.Cards.hasVolume
import io.github.hazymorning.malu.content.Cards.isBattery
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
        val words = Words(texts)
        val plan = Plan(catalog, rooms, home?.takeIf { it.isNotBlank() } ?: texts.string(R.string.example_home))
        val modules = start(plan, words) + favorites(plan, words) + lights(plan, words) + music(plan, words) +
            plan.rooms.flatMap { room(it, words) } + more(plan, words) + fixed(plan, words)
        return MaluStyle.blocks(texts, music = plan.hasMedia) + modules.map { Block(kind = BlockKind.MODULE, name = it.name, content = it.content) }
    }

    private class Module(val name: String, val content: String)

    private class Plan(catalog: Catalog, registry: Rooms, val home: String) {
        private val present = catalog.entities.filter { it.entityId !in registry.leftOut }.let { known -> known.filter(::usable).ifEmpty { known } }

        /** Light groups whose lamps stand in two rooms or more belong to the whole home. */
        val wholeHome = present.filter { it.domain == "light" && registry.areasOf(it, catalog::entity).size >= 2 }

        /** A speaker and its Music Assistant player are one speaker, which its own player stands for. */
        val twins = registry.twins.filterKeys { speaker -> present.any { it.entityId == speaker } }

        val shown = present.filter { it !in wholeHome && it.entityId !in twins.values }

        /** A vacuum's battery and maps are entities of its device, often ones for diagnostics. */
        private val siblings = shown.filter { it.domain == "vacuum" }.associate { vacuum ->
            val device = registry.deviceOf[vacuum.entityId]
            val parts = catalog.entities.filter { device != null && registry.deviceOf[it.entityId] == device && usable(it) }
            vacuum.entityId to listOfNotNull(parts.firstOrNull { it.isBattery() }) + parts.filter { it.domain == "image" }
        }

        private val views = mutableSetOf(START, FAVORITES, LIGHTS, MEDIA, GROUP, MORE, PEOPLE, INFO)

        private val inAreas = registry.areas.mapNotNull { area ->
            val contents = Contents(shown.filter { registry.areaOf[it.entityId] == area.id }, area.name, area, siblings, automations = true)
            if (contents.empty) null else Room(claim(slug(area.id)), area.name, area, contents)
        }
        val rooms = inAreas.ifEmpty {
            val contents = Contents(shown, home, null, siblings, automations = false)
            if (contents.empty) emptyList() else listOf(Room(claim(HOME), home, null, contents))
        }

        /** What lies in no area, where the home has rooms; only so much of each kind, so that it stays calm. */
        val elsewhere = Contents(
            if (inAreas.isEmpty()) emptyList() else shown.filter { it.entityId !in registry.areaOf },
            place = "",
            area = null,
            siblings = siblings,
            automations = false,
            most = MOST_ELSEWHERE,
        )
        val weather = shown.filter { it.domain == "weather" }
        val people = shown.filter { it.domain == "person" }
        val calendars = shown.filter { it.domain == "calendar" }.take(MOST_ELSEWHERE)
        val todos = shown.filter { it.domain == "todo" }.sortedBy { it.friendlyName.lowercase() }.take(MOST_ELSEWHERE)

        val lights = rooms.flatMap { it.contents.lights }

        /** Every player of the music view in the order of the rooms, named by its room, and by itself where the room has more. */
        val speakers: List<Pair<EntityState, String>> = rooms.flatMap { room ->
            val media = room.contents.media
            media.map { it to if (room.area == null) room.contents.name(it) else if (media.size == 1) room.name else "${room.name} · ${room.contents.name(it)}" }
        } + elsewhere.media.map { it to it.friendlyName }
        val players = speakers.map { it.first }

        val hasLights = wholeHome.isNotEmpty() || lights.isNotEmpty()
        val hasMedia = players.isNotEmpty()
        val hasMore = weather.isNotEmpty() || people.isNotEmpty() || calendars.isNotEmpty() || todos.isNotEmpty() || !elsewhere.empty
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

    private fun start(plan: Plan, words: Words): List<Module> {
        val modules = mutableListOf<Module>()
        val pick = if (plan.hasMedia && plan.speakers.size > 1) {
            "  <button class=\"pick\" popovertarget=\"$SPEAKERS\" data-in=\"$MEDIA\"${attr("aria-label", words.chooseSpeaker)}>" +
                "${icon("speaker")}<span class=\"name\" data-picked></span>${icon("down", "chevron")}</button>\n"
        } else {
            ""
        }
        val group = if (plan.grouping) {
            "  <a class=\"round key\" href=\"#$GROUP\" data-view-link=\"$GROUP\" data-in=\"$MEDIA\"${attr("aria-label", words.groupSpeakers)}>" +
                "${icon("link")}<span class=\"badge\" data-together></span></a>\n"
        } else {
            ""
        }
        // The page's first link names its start view.
        modules += Module(
            words.back,
            "<div class=\"top\"${attr("data-view", plan.subviews.joinToString(" "))}>\n" +
                "  <a class=\"round key\" href=\"#\" data-view-link=\"$START\" data-back${attr("aria-label", words.back)}>${icon("back")}</a>\n" +
                pick +
                "  <button class=\"round key\" popovertarget=\"$SHEET\" data-in=\"$FAVORITES\"${attr("aria-label", words.editFavorites)}>" +
                "${icon("tune")}</button>\n" +
                group +
                "</div>",
        )
        if (plan.hasMore) {
            val faces = if (plan.people.isEmpty()) "" else "\n" + faces(plan.people, words)
            modules += Module(
                words.top,
                "<div class=\"top\" data-view=\"$START\">\n" +
                    "  <a class=\"round key\" href=\"#$MORE\" data-view-link=\"$MORE\"${attr("aria-label", words.more)}>${icon("menu")}</a>" +
                    "$faces\n</div>",
            )
        }
        modules += Module(words.greeting, greeting(plan, words))
        if (plan.rooms.isNotEmpty()) {
            val cards = plan.rooms.joinToString("\n") { roomCard(it) }
            modules += Module(words.rooms, "<nav class=\"rooms\" data-view=\"$START\"${attr("aria-label", words.rooms)}>\n$cards\n</nav>")
        }
        return modules
    }

    /** Every device and every to-do list can be a favorite; [defaults] are the first ones. */
    private fun favorites(plan: Plan, words: Words): List<Module> {
        val pool = plan.wholeHome.map { Favorite(it, plan.home) } +
            plan.rooms.flatMap { room -> room.contents.favorites().map { Favorite(it, room.name, room.contents.info(it)) } } +
            plan.elsewhere.favorites().map { Favorite(it, plan.elsewhere.partOf(it, words), plan.elsewhere.info(it)) } +
            plan.todos.map { Favorite(it, words.todoList) }
        val tiles = pool.joinToString("") { "    ${Cards.tile(it.entity, it.entity.friendlyName, where = it.where, info = it.info)}\n" }
        val chosen = defaults(plan.rooms.map { it.contents } + plan.elsewhere, plan.todos)
        return listOf(
            Module("${words.favorites} · ${words.header}", head(FAVORITES, "<p data-fav-count></p>", words.favorites)),
            Module(
                words.favorites,
                "<section data-view=\"$START $FAVORITES\">\n" +
                    "  <div class=\"section-head\" data-in=\"$START\"><h2>${escape(words.favorites)}</h2>" +
                    "<button popovertarget=\"$SHEET\">${escape(words.edit)}</button></div>\n" +
                    "  <div class=\"grid\"${attr("data-favorites", chosen.joinToString(" "))}>\n$tiles  </div>\n" +
                    "  <div class=\"sheet\" id=\"$SHEET\" popover>\n" +
                    "    <div class=\"section-head\"><h2>${escape(words.editFavorites)}</h2><button class=\"round\" " +
                    "popovertarget=\"$SHEET\" popovertargetaction=\"hide\"${attr("aria-label", words.close)}>${icon("close")}</button></div>\n" +
                    "    <p class=\"hint\">${escape(words.favoritesHint)}</p>\n" +
                    "    <div class=\"search\">${icon("search")}<input type=\"search\"${attr("placeholder", words.search)}" +
                    "${attr("aria-label", words.searchDevices)} autocomplete=\"off\" autocapitalize=\"off\" spellcheck=\"false\" " +
                    "enterkeyhint=\"search\"><button class=\"clear\" type=\"button\"${attr("aria-label", words.clearSearch)} " +
                    "hidden>${icon("close")}</button></div>\n" +
                    "    <div class=\"grid\"></div>\n" +
                    "    <p class=\"hint found\" hidden>${escape(words.nothingFound)}</p>\n" +
                    "  </div>\n" +
                    "</section>",
            ),
        )
    }

    private class Favorite(val entity: EntityState, val where: String, val info: List<EntityState> = emptyList())

    private fun lights(plan: Plan, words: Words): List<Module> {
        if (!plan.hasLights) return emptyList()
        val head = Module("${words.lights} · ${words.header}", head(LIGHTS, "<p>${count(plan.lights, words.allLightsOff)}</p>", words.lights))
        if (plan.wholeHome.isEmpty()) return listOf(head)
        val tiles = Cards.grid(plan.wholeHome.map { Cards.tile(it, it.friendlyName, wide = true) })
        return listOf(head, Module("${words.lights} · ${plan.home}", section(listOf(LIGHTS), null, listOf(tiles), plan.home)))
    }

    private fun music(plan: Plan, words: Words): List<Module> {
        if (!plan.hasMedia) return emptyList()
        val player = Module("${words.media} · ${words.player}", player(plan, words))
        if (!plan.grouping) return listOf(player)
        val party = "<button class=\"tile media wide\" data-party>${icon("link")}<span class=\"text\"><span class=\"name\">${escape(words.party)}</span>" +
            "<span class=\"status\"></span></span></button>"
        return listOf(
            player,
            Module("${words.groupSpeakers} · ${words.header}", head(GROUP, "<p data-together-line></p>", words.groupSpeakers)),
            Module("${words.groupSpeakers} · ${words.party}", section(listOf(GROUP), null, listOf(Cards.grid(listOf(party))))),
            Module(
                "${words.groupSpeakers} · ${words.together}",
                "<section data-view=\"$GROUP\">\n" +
                    "  <div class=\"section-head\"><h2 data-together-title>${escape(words.together)}</h2></div>\n" +
                    "  <div class=\"grid\" data-joins></div>\n" +
                    "</section>",
            ),
            Module(
                "${words.groupSpeakers} · ${words.volume}",
                "<section data-view=\"$GROUP\">\n" +
                    "  <div class=\"section-head\"><h2>${escape(words.volume)}</h2></div>\n" +
                    "  <div class=\"balance\" data-balance><div class=\"grid\"></div></div>\n" +
                    "</section>",
            ),
        )
    }

    /** The speakers' rows tell the page which Music Assistant player belongs to each, also where there is no choice. */
    private fun player(plan: Plan, words: Words): String {
        fun key(classes: String, action: String, label: String, inner: String, pressed: Boolean = false) =
            "<button class=\"$classes\" data-do=\"$action\"${attr("aria-label", label)}${if (pressed) " aria-pressed=\"false\"" else ""}>$inner</button>"
        val bluetooth = if (plan.speakers.any { it.first.bluetooth() != null }) {
            "<button class=\"round key bluetooth\"${attr("aria-label", words.bluetooth)} aria-pressed=\"false\" hidden>${icon("bluetooth")}</button>"
        } else {
            ""
        }
        val main = icon("play", "when-paused") + icon("pause", "when-playing") + icon("power", "when-off")
        val rows = plan.speakers.joinToString("\n") { (speaker, name) ->
            "    <button class=\"option\"${attr("data-speaker", speaker.entityId)}${plan.twins[speaker.entityId]?.let { attr("data-twin", it) }.orEmpty()}>" +
                "<span class=\"thumb\" aria-hidden=\"true\"><img alt=\"\"></span>${icon(if (speaker.deviceClass() == "tv") "tv" else "speaker")}" +
                "<span class=\"text\"><span class=\"name\">${escape(name)}</span><span class=\"status\"></span></span></button>"
        }
        return "<section class=\"player\" data-view=\"$MEDIA\"${attr("data-speakers", plan.speakers.joinToString(" ") { it.first.entityId })}>\n" +
            "  <span class=\"art\" aria-hidden=\"true\">${icon("music")}<img alt=\"\"><img alt=\"\"></span>\n" +
            "  <div class=\"about\"><div class=\"words\"><h2 class=\"title\"><span class=\"run\"><span class=\"said\">${escape(words.nothingPlaying)}</span>" +
            "<span class=\"copy\" aria-hidden=\"true\"></span></span></h2><p class=\"artist\"></p></div>$bluetooth</div>\n" +
            "  <div class=\"transport\">\n" +
            "    ${key("round shuffle", "media_player.shuffle_set", words.shuffle, icon("shuffle"), pressed = true)}\n" +
            "    ${key("round", "media_player.media_previous_track", words.previous, icon("prev"))}\n" +
            "    ${key("round main", "media_player.media_play_pause", words.play, main)}\n" +
            "    ${key("round", "media_player.media_next_track", words.next, icon("next"))}\n" +
            "    ${key("round repeat", "media_player.repeat_set", words.repeat, icon("repeat"), pressed = true)}\n" +
            "  </div>\n" +
            "  <div class=\"level-row\">\n" +
            "    <button class=\"step-key\" data-step=\"-1\"${attr("aria-label", words.quieter)}>${icon("minus")}</button>\n" +
            "    <div class=\"tile meter media wide level\" data-drag=\"volume\" role=\"slider\"${attr("aria-label", words.volume)}" +
            (if (plan.grouping) " aria-controls=\"$VOLUMES\"" else "") + ">${Cards.VOLUME_FILL}${icon("volume")}" +
            "<span class=\"text\"><span class=\"name\">${escape(words.volume)}</span><span class=\"status\"></span></span>" +
            (if (plan.grouping) "<svg class=\"icon chevron spread\" hidden><use href=\"#down\"/></svg>" else "") + "</div>\n" +
            "    <button class=\"step-key\" data-step=\"1\"${attr("aria-label", words.louder)}>${icon("plus")}</button>\n" +
            "  </div>\n" +
            (if (plan.grouping) "  <div class=\"popup volumes\" id=\"$VOLUMES\" popover><div class=\"grid\" data-volumes></div></div>\n" else "") +
            "  <div class=\"popup speakers\" id=\"$SPEAKERS\" popover>\n$rows\n  </div>\n" +
            "</section>"
    }

    private fun room(room: Room, words: Words): List<Module> {
        val status = room.status()
        val head = Module("${room.name} · ${words.header}", head(room.view, if (status.isEmpty()) "" else "<p>${status.joinToString(" · ")}</p>", room.name))
        return listOf(head) + room.contents.parts(words, room.view).map { part ->
            val views = listOfNotNull(room.view, LIGHTS.takeIf { part.inLights })
            val heading = if (part.inLights) titles(LIGHTS to room.name, room.view to part.title) else escape(part.title)
            Module("${room.name} · ${part.title}", section(views, heading, part.body, room.name))
        }
    }

    private fun more(plan: Plan, words: Words): List<Module> {
        if (!plan.hasMore) return emptyList()
        val weather = plan.weather.firstOrNull()?.let { "<p>${show(it.entityId, "weather")}</p>" }.orEmpty()
        val modules = mutableListOf(Module("${words.more} · ${words.header}", head(MORE, weather, words.more)))
        if (plan.people.isNotEmpty()) {
            val home = "<p>${count(plan.people, words.nobodyHome, words.atHome)}</p>"
            modules += Module("${words.people} · ${words.header}", head(PEOPLE, home, words.people))
        }
        fun part(name: String, title: String, body: List<String>, views: List<String> = listOf(MORE), where: String? = null, headIn: String? = null) {
            modules += Module(name, section(views, escape(title), body, where, headIn))
        }
        if (plan.weather.isNotEmpty()) {
            val forecast = "<h3>${escape(words.nextDays)}</h3>\n<div class=\"days\"${attr("data-forecast", plan.weather.first().entityId)}></div>"
            part(words.weather, words.weather, listOf(Cards.grid(plan.weather.map { Cards.tile(it, it.friendlyName, wide = true) }), forecast))
        }
        if (plan.people.isNotEmpty()) {
            val tiles = Cards.grid(plan.people.map { Cards.tile(it, it.friendlyName) })
            part(words.people, words.people, listOf(tiles), listOf(MORE, PEOPLE), headIn = MORE)
        }
        if (plan.calendars.isNotEmpty()) {
            part(words.calendar, words.calendar, listOf(Cards.grid(plan.calendars.map { Cards.tile(it, it.friendlyName, wide = true) })))
        }
        for (list in plan.todos) part(list.friendlyName, list.friendlyName, listOf(Cards.todo(list)), where = words.todoList)
        for (rest in plan.elsewhere.parts(words, view = null)) part("${words.more} · ${rest.title}", rest.title, rest.body)
        return modules
    }

    private fun fixed(plan: Plan, words: Words): List<Module> {
        fun key(view: String, tint: String, title: String, icon: String, counted: List<EntityState>) =
            "<a class=\"$tint\" href=\"#$view\" data-view-link=\"$view\"${attr("aria-label", title)}>${icon(icon)}" +
                "<span class=\"badge\"${attr("data-count", ids(counted))}></span></a>"
        val keys = listOfNotNull(
            key(MEDIA, "media", words.media, "music", plan.players).takeIf { plan.hasMedia },
            key(LIGHTS, "lamp", words.lights, "bulb", plan.lights).takeIf { plan.hasLights },
            "<a href=\"#$FAVORITES\" data-view-link=\"$FAVORITES\"${attr("aria-label", words.favorites)}>${icon("star")}</a>",
            "<button class=\"malu-settings\"${attr("aria-label", words.settings)}>${icon("gear")}</button>",
        )
        return listOfNotNull(
            Module(
                words.moreInfo,
                "<section class=\"info\" data-view=\"$INFO\">\n" +
                    "  <a href=\"#$INFO\" data-view-link=\"$INFO\" hidden tabindex=\"-1\" aria-hidden=\"true\"></a>\n" +
                    "  <header class=\"greeting\"><p class=\"info-where\"></p><h1 class=\"info-name\"></h1></header>\n" +
                    "  <div class=\"info-body\"></div>\n" +
                    "</section>",
            ),
            Module(
                words.miniPlayer,
                "<aside class=\"mini\"${attr("aria-label", words.playback)} hidden>\n" +
                    "  <div class=\"mini-track\"></div>\n" +
                    "  <div class=\"mini-dots\" hidden></div>\n" +
                    "</aside>",
            ).takeIf { plan.hasMedia },
            Module(words.menu, keys.joinToString("\n", "<nav class=\"menu-bar\"${attr("aria-label", words.mainMenu)}>\n", "\n</nav>") { "  $it" }),
        )
    }

    private class Words(texts: Cards.Texts) {
        val back = texts.string(R.string.example_back)
        val top = texts.string(R.string.example_top)
        val greeting = texts.string(R.string.example_greeting)
        val rooms = texts.string(R.string.example_rooms)
        val header = texts.string(R.string.example_header)
        val favorites = texts.string(R.string.example_favorites)
        val lights = texts.string(R.string.example_lights)
        val media = texts.string(R.string.example_media)
        val climate = texts.string(R.string.example_climate)
        val devices = texts.string(R.string.example_devices)
        val cameras = texts.string(R.string.example_cameras)
        val scenes = texts.string(R.string.example_scenes)
        val more = texts.string(R.string.example_more)
        val weather = texts.string(R.string.example_weather)
        val people = texts.string(R.string.example_people)
        val calendar = texts.string(R.string.example_calendar)
        val moreInfo = texts.string(R.string.example_more_info)
        val miniPlayer = texts.string(R.string.example_mini_player)
        val menu = texts.string(R.string.example_menu)
        val mainMenu = texts.string(R.string.example_main_menu)
        val settings = texts.string(R.string.example_settings)
        val playback = texts.string(R.string.example_playback)
        val volume = texts.volume
        val edit = texts.string(R.string.example_edit)
        val editFavorites = texts.string(R.string.example_edit_favorites)
        val favoritesHint = texts.string(R.string.example_favorites_hint)
        val search = texts.string(R.string.example_search)
        val searchDevices = texts.string(R.string.example_search_devices)
        val clearSearch = texts.string(R.string.example_clear_search)
        val nothingFound = texts.string(R.string.example_nothing_found)
        val close = texts.string(R.string.example_popup_close)
        val allLightsOff = texts.string(R.string.example_all_lights_off)
        val nothingPlaying = texts.string(R.string.example_nothing_playing)
        val noReadingsFirst = texts.string(R.string.example_no_readings_first)
        val noReadingsSecond = texts.string(R.string.example_no_readings_second)
        val nextDays = texts.string(R.string.example_next_days)
        val atHome = texts.string(R.string.example_at_home)
        val nobodyHome = texts.string(R.string.example_nobody_home)
        val todoList = texts.string(R.string.example_todo_list)
        val player = texts.string(R.string.example_player)
        val source = texts.string(R.string.example_source)
        val bluetooth = texts.string(R.string.example_bluetooth)
        val groupSpeakers = texts.string(R.string.example_group_speakers)
        val together = texts.string(R.string.example_together)
        val chooseSpeaker = texts.string(R.string.example_choose_speaker)
        val party = texts.string(R.string.example_party)
        val shuffle = texts.string(R.string.example_shuffle)
        val previous = texts.string(R.string.example_previous)
        val play = texts.string(R.string.example_play)
        val next = texts.string(R.string.example_next)
        val repeat = texts.string(R.string.example_repeat)
        val quieter = texts.string(R.string.example_quieter)
        val louder = texts.string(R.string.example_louder)
    }

    private class Room(val view: String, val name: String, val area: Area?, val contents: Contents) {
        fun status(humidity: Boolean = true): List<String> = listOfNotNull(
            contents.reading(contents.temperature, "current_temperature", "temp"),
            contents.reading(contents.humidity, "current_humidity", "pct").takeIf { humidity },
            contents.counted.takeIf { it.isNotEmpty() }?.let { "<span${attr("data-count", ids(it))}></span>" },
        )
    }

    /** A part of a room's view or of the view with more; a room's [inLights] part, its lamps, also shows among all lights. */
    private class Part(val title: String, val body: List<String>, val inLights: Boolean = false)

    /** What a room, or the rest of the home, shows: at most [most] of each kind, named without the place's own name. */
    private class Contents(
        private val entities: List<EntityState>,
        val place: String,
        area: Area?,
        private val siblings: Map<String, List<EntityState>>,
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
        val openings = named(entities.filter { it.domain == "binary_sensor" && it.deviceClass() in OPENINGS })
        val devices = (DEVICES + listOfNotNull("automation".takeIf { automations })).flatMap(::of)
        val cameras = of("camera")
        private val others = listOf(media, lights, scenes, climates, airs, openings, devices, cameras)
        val empty = others.all { it.isEmpty() } && temperatures.isEmpty() && humidities.isEmpty()

        val counted = lights + media + (airs + devices).filter { it.domain in COUNTED }

        /**
         * The readings an area goes by: the sensors it names, else its first ones. Outside areas a sensor may stand
         * anywhere, so none speaks for the place.
         */
        val temperature = area?.let { room -> temperatures.firstOrNull { it.entityId == room.temperature } ?: temperatures.firstOrNull() }
        val humidity = area?.let { room -> humidities.firstOrNull { it.entityId == room.humidity } ?: humidities.firstOrNull() }

        fun name(entity: EntityState) = shortName(entity.friendlyName, place)

        /** What a tile's more-info view also shows: a thermostat's room readings, a vacuum's battery and maps. */
        fun info(entity: EntityState): List<EntityState> =
            if (entity.domain == "climate") listOfNotNull(temperature, humidity) else siblings[entity.entityId].orEmpty()

        private fun grid(list: List<EntityState>) = Cards.grid(list.map { Cards.tile(it, name(it), info = info(it)) })

        /** The place a favorite from the rest of the home names: the part it shows in. */
        fun partOf(entity: EntityState, words: Words) = when (entity.domain) {
            "light" -> words.lights
            "media_player" -> words.media
            "climate", "fan", "humidifier" -> words.climate
            else -> words.devices
        }

        fun favorites() = lights + media + climates + airs + devices

        /** The parts of a room's [view], or of the rest of the home without one. */
        fun parts(words: Words, view: String?): List<Part> = listOfNotNull(
            Part(words.media, listOf(mediaGrid(words))).takeIf { media.isNotEmpty() },
            Part(if (lights.isEmpty()) words.scenes else words.lights, lightParts(words, view), inLights = lights.isNotEmpty())
                .takeIf { lights.isNotEmpty() || scenes.isNotEmpty() },
            Part(words.devices, listOf(grid(devices))).takeIf { devices.isNotEmpty() },
            climate(head = view != null).takeIf { it.isNotEmpty() }?.let { Part(words.climate, listOf(grid(it))) },
            Part(words.cameras, cameras.map { Cards.camera(it, name(it)) }).takeIf { cameras.isNotEmpty() },
        )

        /**
         * Each player with a volume first, beside it; the other players and the Bluetooth sources follow, so that none
         * pushes a volume off its player's row.
         */
        private fun mediaGrid(words: Words): String {
            val (paired, single) = media.partition { it.hasVolume() }
            val sources = media.mapNotNull { player ->
                player.bluetooth()?.let { Cards.source(player, it, if (media.size > 1) name(player) else words.source) }
            }
            return Cards.grid(
                paired.flatMap { listOf(Cards.tile(it, name(it)), Cards.volume(it, words.volume)) } + single.map { Cards.tile(it, name(it)) } + sources,
            )
        }

        /** Among all lights a room shows its lamps; its scenes stay in its own view. */
        private fun lightParts(words: Words, view: String?): List<String> {
            val only = view?.let { attr("data-in", it) }.orEmpty()
            return when {
                scenes.isEmpty() -> listOf(grid(lights))
                lights.isEmpty() -> listOf(Cards.scenes(scenes.map { it to name(it) }))
                else -> listOf(grid(lights), "<h3$only>${escape(words.scenes)}</h3>", Cards.scenes(scenes.map { it to name(it) }, view))
            }
        }

        /** The readings that the head shows get no tile, unless the place has nothing else to show. */
        private fun climate(head: Boolean): List<EntityState> {
            val readings = temperatures + humidities
            val tiled = if (head && others.any { it.isNotEmpty() }) readings - setOfNotNull(temperature, humidity) else readings
            return climates + openings + airs + tiled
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
        val lights = interleave(places.map { it.lights }).take(START_FAVORITES - others.size)
        return (lights + others).map { it.entityId }
    }

    private fun <T> interleave(lists: List<List<T>>): List<T> {
        val result = mutableListOf<T>()
        var index = 0
        while (lists.any { it.size > index }) {
            lists.forEach { if (it.size > index) result += it[index] }
            index++
        }
        return result
    }

    private fun greeting(plan: Plan, words: Words): String {
        val inRooms = plan.rooms.map { it.contents }
        val sensors = listOf(
            "data-temperature" to ids(inRooms.flatMap { it.temperatures }),
            "data-humidity" to ids(inRooms.flatMap { it.humidities }),
            "data-windows" to ids(inRooms.flatMap { contents -> contents.openings.filter { it.deviceClass() == "window" } }),
            "data-vacuums" to ids(plan.shown.filter { it.domain == "vacuum" }),
            "data-people" to ids(plan.people),
            "data-outside" to plan.weather.firstOrNull()?.entityId.orEmpty(),
            "data-home" to plan.home,
        ).filter { it.second.isNotEmpty() }.joinToString("") { (key, value) -> attr(key, value) }
        return "<header class=\"greeting\" data-view=\"$START\">\n" +
            "  <p${attr("data-today", plan.calendars.firstOrNull()?.entityId)}></p>\n" +
            "  <h1 class=\"climate\"$sensors><span><span class=\"word\">${escape(words.noReadingsFirst)}</span><span class=\"warmth\"></span></span>" +
            "<span class=\"around\">${escape(words.noReadingsSecond)}</span></h1>\n" +
            "</header>"
    }

    private fun faces(people: List<EntityState>, words: Words): String {
        val faces = people.take(MOST_FACES).joinToString("\n") { person ->
            val name = person.friendlyName.trim()
            val initial = name.take(if (name.firstOrNull()?.isHighSurrogate() == true) 2 else 1).uppercase()
            "    <span class=\"face\"${attr("data-person", person.entityId)}>${escape(initial)}<img alt=\"\"></span>"
        }
        return "  <a class=\"people\" href=\"#$PEOPLE\" data-view-link=\"$PEOPLE\"${attr("aria-label", words.people)}>\n$faces\n  </a>"
    }

    /** The page fills in the area's picture later; until then, and without one, the room shows its tone. */
    private fun roomCard(room: Room): String {
        val area = room.area?.let { attr("data-area", it.id) }.orEmpty()
        val tone = Cards.tone(room.area?.id ?: room.name)
        val status = room.status(humidity = false)
        val line = if (status.isEmpty()) "" else "<span class=\"status\">${status.joinToString(" · ")}</span>"
        return "  <a class=\"room\"${attr("href", "#${room.view}")}${attr("data-view-link", room.view)}$area>\n" +
            "    <span class=\"picture\"${attr("style", "--tone: var(--room-$tone)")} aria-hidden=\"true\"><img alt=\"\" decoding=\"async\"></span>\n" +
            "    <span class=\"text\"><span class=\"name\">${escape(room.name)}</span>$line</span>\n" +
            "  </a>"
    }

    private fun head(view: String, line: String, title: String) =
        "<header class=\"greeting\"${attr("data-view", view)}>\n" + (if (line.isEmpty()) "" else "  $line\n") + "  <h1>${escape(title)}</h1>\n</header>"

    /** [where] names the place that the more-info view of its cards shows. */
    private fun section(views: List<String>, heading: String?, body: List<String>, where: String? = null, headIn: String? = null): String = buildString {
        append("<section").append(attr("data-view", views.joinToString(" ")))
        if (where != null) append(attr("data-where", where))
        append(">\n")
        if (heading != null) {
            append("  <div class=\"section-head\"")
            if (headIn != null) append(attr("data-in", headIn))
            append("><h2>").append(heading).append("</h2></div>\n")
        }
        body.forEach { append(it.prependIndent("  ")).append('\n') }
        append("</section>")
    }

    /** A heading that reads differently in each view, such as the room's name among all lights and "Lights" in the room. */
    private fun titles(vararg titles: Pair<String, String>) = titles.joinToString("") { (view, title) -> "<span${attr("data-in", view)}>${escape(title)}</span>" }

    private fun count(entities: List<EntityState>, none: String, unit: String? = null) =
        "<span${attr("data-count", ids(entities))}${attr("data-none", none)}${unit?.let { attr("data-unit", it) }.orEmpty()}></span>"

    private fun icon(name: String, extra: String = "") = "<svg class=\"icon${if (extra.isEmpty()) "" else " $extra"}\"><use href=\"#$name\"/></svg>"

    private fun ids(entities: List<EntityState>) = entities.joinToString(" ") { it.entityId }

    /** A name without the name of the place it stands in, such as "Ceiling" for "Kitchen ceiling" in the kitchen. */
    internal fun shortName(name: String, place: String): String {
        if (place.isBlank()) return name
        val left = name.replace(Regex("(?iu)(^|\\s)${Regex.escape(place)}(?=[\\s:,·–-]|$)"), " ")
            .trim(' ', ':', ',', '·', '–', '-').replace(Regex("\\s+"), " ")
        return if (left.isEmpty()) name else left.replaceFirstChar { it.uppercaseChar() }
    }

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
    private const val MOST_FACES = 5
    private const val MOST_ELSEWHERE = 12
    private val DEVICES = listOf("switch", "input_boolean", "cover", "vacuum", "lock", "script")
    private val COUNTED = setOf("switch", "input_boolean", "fan", "humidifier")
}

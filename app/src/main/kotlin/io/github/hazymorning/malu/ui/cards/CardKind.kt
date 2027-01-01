package io.github.hazymorning.malu.ui.cards

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ui.theme.Icons

/** A kind of card to add, made for one of the devices of its [domains]; without any, it only needs a name. */
enum class CardKind(@StringRes val title: Int, val domains: Set<String> = emptySet()) {
    LIGHT(R.string.card_light, setOf("light")),
    SWITCH(R.string.card_switch, setOf("switch", "input_boolean", "fan", "automation", "siren", "humidifier")),
    THERMOSTAT(R.string.card_thermostat, setOf("climate")),
    READING(R.string.card_reading, setOf("sensor", "binary_sensor")),
    STARTER(R.string.card_starter, setOf("scene", "script")),
    MEDIA(R.string.card_media, setOf("media_player")),
    CAMERA(R.string.card_camera, setOf("camera")),
    HEADING(R.string.card_heading),
    OWN(R.string.card_own),
    ;

    val icon: ImageVector
        get() = when (this) {
            LIGHT -> Icons.Lightbulb
            SWITCH -> Icons.TurnOn
            THERMOSTAT -> Icons.Thermostat
            READING -> Icons.Sensors
            STARTER -> Icons.Scene
            MEDIA -> Icons.MusicNote
            CAMERA -> Icons.Videocam
            HEADING -> Icons.Title
            OWN -> Icons.Code
        }
}

package io.github.hazymorning.malu.ui.navigation

import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.cards.CardKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PanesTest {
    @Test
    fun theListAloneShowsHomeAssistantBesideIt() {
        assertEquals(Route.Connection, pageBeside(listOf(Route.Settings)))
    }

    @Test
    fun thePageOnTheListShowsBesideIt() {
        for (page in listOf(Route.Connection, Route.Fonts, Route.Backup, Route.Blocks(BlockKind.STYLE), Route.Licences)) {
            assertEquals(page, pageBeside(listOf(Route.Settings, page)))
        }
    }

    @Test
    fun deeperScreensCoverTheWindow() {
        assertNull(pageBeside(emptyList()))
        assertNull(pageBeside(listOf(Route.Settings, Route.Blocks(BlockKind.MODULE), Route.Editor("a"))))
        assertNull(pageBeside(listOf(Route.Settings, Route.Blocks(BlockKind.MODULE), Route.AddCard(CardKind.LIGHT))))
        assertNull(pageBeside(listOf(Route.Settings, Route.Connection, Route.Login())))
        assertNull(pageBeside(listOf(Route.Editor("a"))))
    }

    @Test
    fun onlySettingsPagesGoBesideTheList() {
        assertNull(pageBeside(listOf(Route.Settings, Route.AddCard(CardKind.LIGHT))))
        assertNull(pageBeside(listOf(Route.Fonts)))
    }
}

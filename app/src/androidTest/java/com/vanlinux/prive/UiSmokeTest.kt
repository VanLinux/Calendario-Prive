package com.vanlinux.prive

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vanlinux.prive.data.*
import com.vanlinux.prive.security.DevicePolicy
import com.vanlinux.prive.ui.AppRoot
import com.vanlinux.prive.ui.ExternalActions
import com.vanlinux.prive.ui.JournalSession
import com.vanlinux.prive.ui.longLabel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class UiSmokeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun calendarOpensEmptyDateAndDashboardUsesSyntheticRecords() {
        val app = ApplicationProvider.getApplicationContext<PriveApp>()
        val directory = java.nio.file.Files.createTempDirectory(app.cacheDir.toPath(), "synthetic-ui-").toFile()
        val dbKey = ByteArray(32).also(SecureRandom()::nextBytes)
        val photoKey = ByteArray(32).also(SecureRandom()::nextBytes)
        val db = JournalDatabase.open(app, dbKey, File(directory, "synthetic.db"))
        val session = JournalSession(app, db, dbKey, photoKey, Journal())
        val today = LocalDate.now()
        try {
            runBlocking {
                val a = Person(alias = "Álex · muestra")
                val b = Person(alias = "Sam · muestra", color = 1)
                val place = Place(name = "Lugar de muestra")
                val activity = ActivityType(name = "Actividad A")
                session.repository.savePerson(a)
                session.repository.savePerson(b)
                session.repository.savePlace(place)
                session.repository.saveActivity(activity)
                session.repository.saveEntry(Entry(
                    Encounter(date = today.minusDays(1).toString(), placeId = place.id,
                        rating = 5, protection = Protection.YES), setOf(a.id, b.id), setOf(activity.id)))
                session.repository.saveEntry(Entry(
                    Encounter(date = today.minusDays(3).toString(), protection = Protection.NO),
                    setOf(a.id), setOf(activity.id)))
                session.repository.options(Options(appearance = Appearance.DARK))
            }
            compose.setContent { AppRoot(session, DevicePolicy(), ExternalActions({}, { it() }, {}, {})) }
            compose.waitUntil(15_000) { session.journal.value.encounters.size == 2 }
            compose.onNodeWithContentDescription("${today.longLabel()}, hoy").assertExists()
            screenshot(app, "01-calendario")
            compose.onNodeWithContentDescription("${today.longLabel()}, hoy").performClick()
            compose.onNodeWithText("Nuevo encuentro").assertExists()
            assertEquals(today, session.draft?.encounter?.day())
            screenshot(app, "02-encuentro")
            compose.onNodeWithText("Guardar encuentro").performScrollTo().performClick()
            compose.onNodeWithText("Agrega al menos una persona.").assertExists()
            compose.onNodeWithContentDescription("Regresar").performScrollTo().performClick()
            compose.onNodeWithText("Descartar").performClick()
            compose.onNodeWithText("Personas").performClick()
            compose.onNodeWithText("Álex · muestra").assertExists()
            screenshot(app, "03-personas")
            compose.onNodeWithText("Estadísticas").performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("Encuentros").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Encuentros").performScrollTo().assertExists()
            screenshot(app, "04-estadisticas")
        } finally {
            session.close()
        }
    }

    private fun screenshot(context: PriveApp, name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        context.cacheDir.resolve("ui-$name.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}

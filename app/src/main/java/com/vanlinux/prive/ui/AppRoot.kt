package com.vanlinux.prive.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*
import com.vanlinux.prive.data.Journal
import com.vanlinux.prive.domain.Filters
import com.vanlinux.prive.domain.Span
import com.vanlinux.prive.security.DevicePolicy

private enum class Destination(val label: String, val icon: ImageVector) {
    CALENDAR("Calendario", Icons.Filled.DateRange), PEOPLE("Personas", Icons.Filled.Person),
    STATS("Estadísticas", Icons.AutoMirrored.Filled.List), SETTINGS("Ajustes", Icons.Filled.Settings)
}

@Composable
fun AppRoot(session: JournalSession, policy: DevicePolicy, external: ExternalActions) {
    val journal by session.journal.collectAsStateWithLifecycle()
    val progress by session.progress.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val selected = backStack?.destination?.route ?: Destination.CALENDAR.name
    val snackbar = remember { SnackbarHostState() }
    val notice = session.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            session.notice = null
        }
    }

    fun switch(destination: Destination) {
        nav.navigate(destination.name) {
            popUpTo(Destination.CALENDAR.name) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    PriveTheme(journal.options) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 720.dp
            Scaffold(
                bottomBar = {
                    if (!wide && session.draft == null && session.entryId == null) {
                        NavigationBar {
                            Destination.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = selected == item.name,
                                    onClick = { switch(item) },
                                    icon = { Icon(item.icon, null) }, label = { Text(item.label) }
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Row(Modifier.fillMaxSize().padding(padding).imePadding()) {
                    if (wide && session.draft == null && session.entryId == null) {
                        NavigationRail {
                            Spacer(Modifier.height(16.dp))
                            for (item in Destination.entries) {
                                NavigationRailItem(selected == item.name, { switch(item) },
                                    icon = { Icon(item.icon, null) }, label = { Text(item.label) })
                            }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val entry = journal.entryById[session.entryId]
                        val overlay = session.draft != null || entry != null
                        val background = if (overlay) Modifier.clearAndSetSemantics { } else Modifier
                        Box(Modifier.fillMaxSize().then(background)) {
                            NavHost(nav, startDestination = Destination.CALENDAR.name) {
                                composable(Destination.CALENDAR.name) { CalendarPage(journal, session, wide) }
                                composable(Destination.PEOPLE.name) {
                                    PeoplePage(journal, session, external) { id ->
                                        session.filters = Filters(span = Span.ALL, people = setOf(id))
                                        switch(Destination.STATS)
                                    }
                                }
                                composable(Destination.STATS.name) { StatsPage(journal, session) }
                                composable(Destination.SETTINGS.name) { SettingsPage(journal, session, policy, external) }
                            }
                        }
                        if (entry != null && session.draft == null) {
                            BackHandler { session.entryId = null }
                            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                EntryDetails(entry, journal, session, close = { session.entryId = null })
                            }
                        }
                        if (session.draft != null) {
                            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                EntryEditor(journal, session, external)
                            }
                        }
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(8.dp))
                    }
                }
            }
            if (progress != null) {
                val label = checkNotNull(progress)
                val cancellable = label.contains("respaldo", true) || label.contains("copia", true) ||
                    label.contains("archivo", true) || label.startsWith("Restaurando") ||
                    label.startsWith("Autenticando") || label.startsWith("Verificando")
                AlertDialog(onDismissRequest = {}, text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(25.dp), strokeWidth = 3.dp)
                        Text(label)
                    }
                }, confirmButton = {
                    if (cancellable) TextButton(session::cancelOperation) { Text("Cancelar") }
                })
            }
        }
    }
}

package gr.erevos.calendar.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.DayItem
import gr.erevos.calendar.data.Kind
import java.time.LocalDate

sealed interface Screen {
    data object Home : Screen
    data object Calendar : Screen
    data object Shopping : Screen
    data object Bills : Screen
    data object More : Screen
    data class EditEvent(
        val id: String? = null,
        val date: String? = null,
        val category: Category? = null,
        val doctorId: String? = null,
    ) : Screen
    data class EditBill(val id: String? = null) : Screen
    data object Doctors : Screen
    data class DoctorDetail(val id: String) : Screen
    data class EditDoctor(val id: String? = null) : Screen
    data class Todos(val add: Boolean = false) : Screen
    data object Notes : Screen
    data class EditNote(val id: String? = null) : Screen
    data object Family : Screen
    data object Devices : Screen
    data object Settings : Screen
    data object Search : Screen
}

private val TABS: List<Screen> = listOf(Screen.Home, Screen.Calendar, Screen.Shopping, Screen.Bills, Screen.More)

class Nav {
    var stack: List<Screen> by mutableStateOf(listOf(Screen.Home))
        private set

    /** Shared UI state between screens. */
    var calendarDate: LocalDate by mutableStateOf(LocalDate.now())
    var shopListId: String? by mutableStateOf(null)

    val current: Screen get() = stack.last()

    fun push(s: Screen) {
        stack = stack + s
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack = stack.dropLast(1)
        return true
    }

    fun tab(s: Screen) {
        stack = listOf(s)
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }

/** Opens whatever a calendar line points to. */
fun Nav.open(item: DayItem) {
    when (item.kind) {
        Kind.EVENT -> push(Screen.EditEvent(id = item.refId))
        Kind.BILL -> push(Screen.EditBill(item.refId))
        Kind.TODO -> push(Screen.Todos())
        Kind.MEMBER -> push(Screen.Family)
    }
}

@Composable
fun ErevosRoot() {
    val themeMode by Graph.prefs.theme.collectAsState()
    val dark = when (themeMode) {
        1 -> false
        2 -> isSystemInDarkTheme()
        else -> true
    }
    ErevosTheme(dark) {
        val family by Graph.prefs.family.collectAsState()
        if (family == null) OnboardingScreen() else MainApp()
    }
}

@Composable
internal fun MainApp(nav: Nav = remember { Nav() }) {
    val ctx = LocalContext.current

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Graph.prefs.askedNotifications &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Graph.prefs.askedNotifications = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = nav.stack.size > 1 || nav.current != Screen.Home) {
        if (!nav.pop()) nav.tab(Screen.Home)
    }

    CompositionLocalProvider(LocalNav provides nav) {
        val cur = nav.current
        val isTab = cur in TABS
        Scaffold(
            bottomBar = { if (isTab) BottomBar(nav, cur) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
        ) { pad ->
            Box(
                Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                key(cur) {
                    when (cur) {
                        Screen.Home -> HomeScreen()
                        Screen.Calendar -> CalendarScreen()
                        Screen.Shopping -> ShoppingScreen()
                        Screen.Bills -> BillsScreen()
                        Screen.More -> MoreScreen()
                        is Screen.EditEvent -> EventEditScreen(cur)
                        is Screen.EditBill -> BillEditScreen(cur.id)
                        Screen.Doctors -> DoctorsScreen()
                        is Screen.DoctorDetail -> DoctorDetailScreen(cur.id)
                        is Screen.EditDoctor -> DoctorEditScreen(cur.id)
                        is Screen.Todos -> TodosScreen(cur.add)
                        Screen.Notes -> NotesScreen()
                        is Screen.EditNote -> NoteEditScreen(cur.id)
                        Screen.Family -> FamilyScreen()
                        Screen.Devices -> DevicesScreen()
                        Screen.Settings -> SettingsScreen()
                        Screen.Search -> SearchScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(nav: Nav, cur: Screen) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        TabItem(nav, cur, Screen.Home, Icons.Filled.Home, "Αρχική")
        TabItem(nav, cur, Screen.Calendar, Icons.Filled.CalendarMonth, "Ημερολόγιο")
        TabItem(nav, cur, Screen.Shopping, Icons.Filled.ShoppingCart, "Ψώνια")
        TabItem(nav, cur, Screen.Bills, Icons.Filled.Receipt, "Λογαριασμοί")
        TabItem(nav, cur, Screen.More, Icons.Filled.Apps, "Άλλα")
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(nav: Nav, cur: Screen, target: Screen, icon: ImageVector, label: String) {
    NavigationBarItem(
        selected = cur == target,
        onClick = { nav.tab(target) },
        icon = { Icon(icon, contentDescription = label) },
        label = { FitText(label) },
        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
    )
}

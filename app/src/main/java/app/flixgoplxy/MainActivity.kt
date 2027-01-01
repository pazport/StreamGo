package app.flixgoplxy

import app.flixgoplxy.ui.components.LocalPosterInfo
import app.flixgoplxy.BuildConfig
import app.flixgoplxy.ui.components.WhatsNewDialog
import app.flixgoplxy.data.WhatsNew
import app.flixgoplxy.data.MetadataCache
import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.screens.DetailsScreen
import app.flixgoplxy.ui.screens.PersonScreen
import app.flixgoplxy.ui.screens.CollectionScreen
import app.flixgoplxy.ui.screens.DownloadsScreen
import app.flixgoplxy.ui.screens.HomeScreen
import app.flixgoplxy.ui.screens.LibraryScreen
import app.flixgoplxy.ui.screens.Logo
import app.flixgoplxy.ui.screens.SearchScreen
import app.flixgoplxy.ui.screens.ServerPickerScreen
import app.flixgoplxy.ui.screens.SettingsScreen
import app.flixgoplxy.ui.screens.SignInScreen
import app.flixgoplxy.ui.screens.ServerChooserScreen
import app.flixgoplxy.ui.screens.ServerKind
import app.flixgoplxy.ui.screens.JellyfinSignInScreen
import app.flixgoplxy.ui.screens.AccountButton
import app.flixgoplxy.ui.screens.SwitchUserScreen
import androidx.compose.foundation.layout.fillMaxWidth
import kotlinx.coroutines.launch
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.theme.FlixTheme
import app.flixgoplxy.ui.theme.flixBackdrop
import app.flixgoplxy.ui.components.BarItem
import app.flixgoplxy.ui.components.CompactBottomBar
import app.flixgoplxy.update.UpdateState
import app.flixgoplxy.ui.screens.UpdateActions
import app.flixgoplxy.ui.screens.updateStatusText

class MainActivity : ComponentActivity() {
    /** Back from the player, or from another app: what's watched may have changed meanwhile. */
    override fun onRestart() {
        super.onRestart()
        (application as app.flixgoplxy.FlixApp).watchChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.flixgoplxy.update.UpdatedReceiver.clearNotification(this)
        val app = application as app.flixgoplxy.FlixApp
        setContent {
            val settings by app.settings.flow.collectAsState(initial = null)
            val themeId = settings?.theme
            FlixTheme(themeId) {
                // Status/navigation bar icons dark on the light theme, light on the dark ones.
                val dark = Flix.palette.dark
                LaunchedEffect(dark) {
                    val style = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalPosterInfo provides (settings?.posterInfo ?: true)
                ) {
                    Box(Modifier.fillMaxSize().flixBackdrop()) { Root() }
                }
            }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Home", Icons.Filled.Home),
    Library("library", "Library", Icons.Filled.VideoLibrary),
    Search("search", "Search", Icons.Filled.Search),
    Downloads("downloads", "Downloads", Icons.Filled.Download),
    Settings("settings", "Settings", Icons.Filled.Settings),
}

@Composable
private fun Root() {
    val app = app()
    val settings by app.settings.flow.collectAsState(initial = null)
    val nav = rememberNavController()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        app.settings.current() // makes sure a client id exists
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // After an update: what changed since the version last seen, once.
    var whatsNew by remember { mutableStateOf<List<WhatsNew.Release>>(emptyList()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        val current = BuildConfig.VERSION_NAME
        val last = app.settings.current().lastSeenVersion
        whatsNew = WhatsNew.onStart(
            WhatsNew.bundled(context), last, current,
            isUpdate = WhatsNew.isUpdate(context),
        )
        if (whatsNew.isEmpty()) app.settings.setLastSeenVersion(current)
    }
    if (whatsNew.isNotEmpty()) WhatsNewDialog(whatsNew, onDismiss = {
        whatsNew = emptyList()
        scope.launch { app.settings.setLastSeenVersion(BuildConfig.VERSION_NAME) }
    })

    val s = settings
    if (s == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Flix.Primary) }
        return
    }
    // The beta build starts by asking which kind of server (Plex, Jellyfin or Emby).
    val signInRoute = if (BuildConfig.MULTI_SERVER) "choose" else "signin"
    // Chosen once when the app starts: the service used last when it's signed in (with a
    // server), else the Plex / Emby / Jellyfin choice. Switch servers changes it later.
    val start = remember { when {
        s.isSignedIn && s.hasServer -> Tab.Home.route
        BuildConfig.MULTI_SERVER -> "choose"
        !s.isSignedIn -> signInRoute
        !s.hasServer -> "servers"
        else -> Tab.Home.route
    } }

    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = Tab.entries.any { it.route == route }

    fun open(m: Metadata) {
        if (m.type == "collection" || m.type == "playlist") {
            nav.navigate("collection/${m.ratingKey}?title=${android.net.Uri.encode(m.title)}&playlist=${m.type == "playlist"}")
            return
        }
        MetadataCache.seed(m)
        nav.navigate("details/${m.ratingKey}")
    }
    fun resetTo(dest: String) = nav.navigate(dest) { popUpTo(0) { inclusive = true } }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = Flix.TextPrimary,
        topBar = {
            androidx.compose.foundation.layout.Column {
                if (showBar) androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 30.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Logo()
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    AccountButton(
                        onSwitchUser = {
                            // Jellyfin and Emby: signing in as someone else on the same server.
                            if (s.isJellyfin) scope.launch {
                                app.settings.signOut(); MetadataCache.clear(); app.clearSaved()
                                resetTo("jfsignin/${s.serverKind}")
                            } else nav.navigate("switch-user")
                        },
                        onSettings = { nav.navigateTab(Tab.Settings.route) },
                        onSignOut = { scope.launch { app.settings.signOut(); MetadataCache.clear(); app.clearSaved(); resetTo(signInRoute) } },
                        // Beta: Plex, Emby or Jellyfin, each still signed in from last time.
                        onSwitchServers = if (BuildConfig.MULTI_SERVER) ({ MetadataCache.clear(); resetTo("choose") }) else null,
                        service = ServerKind.of(s.serverKind).label,
                        serverLabel = if (BuildConfig.MULTI_SERVER) "${ServerKind.of(s.serverKind).label} · ${s.serverName ?: ""}".trimEnd(' ', '·') else null,
                    )
                }
                if (showBar) UpdateBanner()
            }
        },
        bottomBar = {
            if (showBar) CompactBottomBar(
                Tab.entries.map { tab -> BarItem(tab.label, tab.icon, route == tab.route) { nav.navigateTab(tab.route) } }
            )
        },
    ) { padding ->
        NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
            composable("signin") { SignInScreen(onSignedIn = { resetTo("servers") }) }
            composable("choose") {
                var signedIn by remember { androidx.compose.runtime.mutableStateOf<Map<String, String>?>(null) }
                var last by remember { androidx.compose.runtime.mutableStateOf(ServerKind.Plex) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    last = ServerKind.of(app.settings.lastService())
                    signedIn = app.settings.signedInServices()
                }
                if (signedIn != null) ServerChooserScreen(
                    signedIn = signedIn!!,
                    start = last,
                    onPick = { kind ->
                        scope.launch {
                            // That service's own sign-in from last time, or signing in to it.
                            app.settings.switchService(kind.id)
                            MetadataCache.clear()
                            val now = app.settings.current()
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                                when {
                                    now.isSignedIn && now.hasServer -> resetTo(Tab.Home.route)
                                    kind != ServerKind.Plex -> nav.navigate("jfsignin/${kind.id}")
                                    now.isSignedIn -> nav.navigate("servers")
                                    else -> nav.navigate("signin")
                                }
                            }
                        }
                    },
                )
            }
            composable("jfsignin/{kind}") { entry ->
                JellyfinSignInScreen(
                    ServerKind.of(entry.arguments?.getString("kind")),
                    onSignedIn = { resetTo(Tab.Home.route) },
                    onBack = { if (!nav.popBackStack()) resetTo("choose") },
                )
            }
            composable("switch-user") {
                SwitchUserScreen(
                    onSwitched = { sameServer -> resetTo(if (sameServer) Tab.Home.route else "servers") },
                    onOtherAccount = { scope.launch { app.settings.signOut(); MetadataCache.clear(); app.clearSaved(); resetTo(signInRoute) } },
                    onBack = { nav.popBackStack() },
                )
            }
            composable("servers") { ServerPickerScreen(onPicked = { resetTo(Tab.Home.route) }, onSignOut = { resetTo(signInRoute) }) }
            composable(Tab.Home.route) { HomeScreen(::open) }
            composable(Tab.Library.route) { LibraryScreen(::open) }
            composable(Tab.Search.route) { SearchScreen(::open) }
            composable(Tab.Downloads.route) { DownloadsScreen() }
            composable(Tab.Settings.route) {
                SettingsScreen(onChangeServer = { nav.navigate(if (s.isJellyfin) "choose" else "servers") }, onSwitchService = { resetTo("choose") }, onSignOut = { resetTo(signInRoute) })
            }
            composable("details/{key}") { entry ->
                DetailsScreen(
                    entry.arguments?.getString("key") ?: "", ::open,
                    onPerson = { p -> if (p.id != null) nav.navigate("person/${p.kind}/${p.id}?name=${android.net.Uri.encode(p.name)}") },
                    onBack = { nav.popBackStack() },
                )
            }
            composable("collection/{key}?title={title}&playlist={playlist}") { entry ->
                CollectionScreen(
                    playlist = entry.arguments?.getString("playlist") == "true",
                    title = entry.arguments?.getString("title") ?: "",
                    ratingKey = entry.arguments?.getString("key") ?: "",
                    onOpen = ::open,
                    onBack = { nav.popBackStack() },
                )
            }
            composable("person/{kind}/{id}?name={name}") { entry ->
                PersonScreen(
                    name = entry.arguments?.getString("name") ?: "",
                    kind = entry.arguments?.getString("kind") ?: "actor",
                    id = entry.arguments?.getString("id")?.toLongOrNull() ?: 0L,
                    onOpen = ::open,
                    onBack = { nav.popBackStack() },
                )
            }
        }
    }
}

/** Shown on the main tabs when an update needs the user. */
@Composable
private fun UpdateBanner() {
    val app = app()
    if (app.isStoreBuild) return
    val state by app.updates.state.collectAsState()
    val show = state is UpdateState.Available ||
        state is UpdateState.NeedsPermission ||
        state is UpdateState.SignedDifferently
    if (!show) return
    androidx.compose.material3.Surface(
        color = Flix.SurfaceHigh,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    ) {
        androidx.compose.foundation.layout.Column(Modifier.padding(12.dp)) {
            Text(updateStatusText(state), color = Flix.TextPrimary)
            UpdateActions(state, Modifier.padding(top = 8.dp))
        }
    }
}

private fun NavHostController.navigateTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}


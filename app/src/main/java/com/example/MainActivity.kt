package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.VideoHistoryRepository
import com.example.data.local.ClipCraftDatabase
import com.example.data.remote.FirestoreVideoRepository
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.authStateFlow
import com.example.firebase.configureAppCheck
import com.example.firebase.guestModeFlow
import com.example.firebase.onGoogleSignInClicked
import com.example.firebase.setGuestMode
import com.example.firebase.signOutUser
import com.example.media.AiStoryboardService
import com.example.media.Mp4VideoRenderer
import com.example.media.NarrationTtsController
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CreateScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.theme.ClipCraftTheme
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.PlayerViewModel
import com.example.viewmodel.StudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

const val ROUTE_CREATE = "create"
const val ROUTE_HISTORY = "history"
const val ROUTE_PLAYER = "player/{clipId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            ClipCraftTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ClipCraftAppRoot()
                }
            }
        }
    }
}

@Composable
private fun ClipCraftAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    val guestMode by context.guestModeFlow()
        .collectAsStateWithLifecycle(initialValue = false)

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    scope.launch { context.setGuestMode(false) }
                },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null && !guestMode) {
        AuthScreen(
            onGoogleSignInSuccess = {
                scope.launch { context.setGuestMode(false) }
            },
            onContinueAsGuest = {
                scope.launch { context.setGuestMode(true) }
            }
        )
    } else {
        val sessionKey = user?.uid ?: "guest"
        key(sessionKey) {
            StudioShell(
                currentUser = user,
                sessionKey = sessionKey,
                onSignInClick = { onError ->
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            scope.launch { context.setGuestMode(false) }
                        },
                        onAuthError = onError,
                        scope = scope
                    )
                },
                onSignOutClick = {
                    if (user != null) {
                        signOutUser(credentialManager, scope) {
                            scope.launch { context.setGuestMode(false) }
                        }
                    } else {
                        scope.launch { context.setGuestMode(false) }
                    }
                }
            )
        }
    }
}

@Composable
private fun StudioShell(
    currentUser: FirebaseUser?,
    sessionKey: String,
    onSignInClick: ((String) -> Unit) -> Unit,
    onSignOutClick: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isPlayerRoute = currentRoute?.startsWith("player/") == true

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showAccountDialog by remember { mutableStateOf(false) }

    val studioViewModel: StudioViewModel = viewModel(
        key = "studio_$sessionKey",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dao = ClipCraftDatabase.getInstance(app).videoClipDao()
                val repo = VideoHistoryRepository(dao, FirestoreVideoRepository(db))
                StudioViewModel(
                    aiStoryboardService = AiStoryboardService(),
                    mp4Renderer = Mp4VideoRenderer(app),
                    historyRepository = repo,
                    currentUserId = currentUser?.uid
                )
            }
        }
    )

    val historyViewModel: HistoryViewModel = viewModel(
        key = "history_$sessionKey",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dao = ClipCraftDatabase.getInstance(app).videoClipDao()
                val repo = VideoHistoryRepository(dao, FirestoreVideoRepository(db))
                HistoryViewModel(
                    historyRepository = repo,
                    currentUserId = currentUser?.uid
                )
            }
        }
    )

    val draft by studioViewModel.draft.collectAsStateWithLifecycle()
    val generationState by studioViewModel.generationState.collectAsStateWithLifecycle()
    val readyClipId by studioViewModel.readyClipId.collectAsStateWithLifecycle()

    LaunchedEffect(readyClipId) {
        val clipId = readyClipId
        if (!clipId.isNullOrBlank()) {
            studioViewModel.consumeReadyClip()
            navController.navigate("player/$clipId")
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (!isPlayerRoute) {
                    StudioTopBar(
                        currentUser = currentUser,
                        onAccountClick = {
                            if (currentUser == null) {
                                onSignInClick { errMsg ->
                                    scope.launch { snackbarHostState.showSnackbar(errMsg) }
                                }
                            } else {
                                showAccountDialog = true
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !isPlayerRoute) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_CREATE,
                            onClick = {
                                navController.navigate(ROUTE_CREATE) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.MovieCreation,
                                    contentDescription = "Create"
                                )
                            },
                            label = { Text("Create") },
                            modifier = Modifier.testTag("nav_create")
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_HISTORY,
                            onClick = {
                                navController.navigate(ROUTE_HISTORY) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "History"
                                )
                            },
                            label = { Text("History") },
                            modifier = Modifier.testTag("nav_history")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && !isPlayerRoute) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_CREATE,
                            onClick = {
                                navController.navigate(ROUTE_CREATE) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.MovieCreation,
                                    contentDescription = "Create"
                                )
                            },
                            label = { Text("Create") },
                            modifier = Modifier.testTag("rail_create")
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_HISTORY,
                            onClick = {
                                navController.navigate(ROUTE_HISTORY) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "History"
                                )
                            },
                            label = { Text("History") },
                            modifier = Modifier.testTag("rail_history")
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_CREATE,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_CREATE) {
                        CreateScreen(
                            draft = draft,
                            generationState = generationState,
                            onPromptChange = studioViewModel::updatePrompt,
                            onSelectStyle = studioViewModel::selectStyle,
                            onSelectDuration = studioViewModel::selectDuration,
                            onSelectAspectRatio = studioViewModel::selectAspectRatio,
                            onGenerateClick = studioViewModel::generateVideo,
                            onDismissError = studioViewModel::dismissError
                        )
                    }

                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            viewModel = historyViewModel,
                            onOpenClip = { clipId ->
                                navController.navigate("player/$clipId")
                            },
                            onCreateFirstClick = {
                                navController.navigate(ROUTE_CREATE) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable(
                        route = ROUTE_PLAYER,
                        arguments = listOf(navArgument("clipId") { type = NavType.StringType })
                    ) { entry ->
                        val clipId = entry.arguments?.getString("clipId").orEmpty()
                        val playerViewModel: PlayerViewModel = viewModel(
                            key = "player_${sessionKey}_$clipId",
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY])
                                    val databaseId = app.getString(R.string.firestore_database_id)
                                    val db = FirebaseFirestore.getInstance(databaseId)
                                    val dao = ClipCraftDatabase.getInstance(app).videoClipDao()
                                    val repo = VideoHistoryRepository(dao, FirestoreVideoRepository(db))
                                    PlayerViewModel(
                                        clipId = clipId,
                                        historyRepository = repo,
                                        ttsController = NarrationTtsController(app),
                                        currentUserId = currentUser?.uid
                                    )
                                }
                            }
                        )
                        PlayerScreen(
                            viewModel = playerViewModel,
                            onBackClick = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    if (showAccountDialog) {
        AlertDialog(
            onDismissRequest = { showAccountDialog = false },
            title = { Text("Google Account") },
            text = {
                Text(
                    text = "Signed in as ${currentUser?.displayName ?: currentUser?.email ?: "Google User"}. Your video metadata syncs to Firestore in addition to local storage."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAccountDialog = false
                        onSignOutClick()
                    }
                ) {
                    Icon(imageVector = Icons.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccountDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun StudioTopBar(
    currentUser: FirebaseUser?,
    onAccountClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(999.dp))
                .clickable(onClick = onAccountClick)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("account_status_pill"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (currentUser != null) Icons.Rounded.Person else Icons.Rounded.Login,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = currentUser?.displayName?.split(" ")?.firstOrNull()
                    ?: currentUser?.email?.substringBefore("@")
                    ?: "Guest • Sign in",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

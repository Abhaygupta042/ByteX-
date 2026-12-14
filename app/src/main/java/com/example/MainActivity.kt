package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Dataset
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.firebase.LipiGuruRepository
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BenchmarkScreen
import com.example.ui.screens.FlywheelExplorerScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.TeacherAnalyticsScreen
import com.example.ui.theme.ArGreenBorder
import com.example.ui.theme.ArGreenSurface
import com.example.ui.theme.ArGreenText
import com.example.ui.theme.InkIndigo
import com.example.ui.theme.LipiGuruTheme
import com.example.viewmodel.DataUiState
import com.example.viewmodel.LipiGuruViewModel
import com.example.viewmodel.LipiTab
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            LipiGuruTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    LipiGuruRoot()
                }
            }
        }
    }
}

@Composable
private fun LipiGuruRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            LipiGuruMainShell(
                currentUserId = uid,
                userDisplayName = user.displayName ?: "Educator"
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LipiGuruMainShell(
    currentUserId: String,
    userDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: LipiGuruViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                LipiGuruViewModel(
                    application = app,
                    repository = LipiGuruRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
    val studentName by viewModel.studentName.collectAsStateWithLifecycle()
    val subject by viewModel.subject.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val selectedBlockId by viewModel.selectedBlockId.collectAsStateWithLifecycle()
    val showCleanedImage by viewModel.showCleanedImage.collectAsStateWithLifecycle()
    val lowBandwidthMode by viewModel.lowBandwidthMode.collectAsStateWithLifecycle()
    val verifyingBlock by viewModel.verifyingBlock.collectAsStateWithLifecycle()
    val speakingId by viewModel.speakingId.collectAsStateWithLifecycle()
    val scansState by viewModel.scansState.collectAsStateWithLifecycle()
    val errorEventsState by viewModel.errorEventsState.collectAsStateWithLifecycle()
    val flywheelState by viewModel.flywheelState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val flywheelCount = (flywheelState as? DataUiState.Success)?.data?.size ?: 0
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Handle system back button cleanly when on non-Scanner tabs
    BackHandler(enabled = selectedTab != LipiTab.SCANNER) {
        viewModel.selectTab(LipiTab.SCANNER)
    }

    val navItems = listOf(
        Triple(LipiTab.SCANNER, "Scan", Icons.Rounded.DocumentScanner),
        Triple(LipiTab.ANALYTICS, "Analytics", Icons.Rounded.AutoGraph),
        Triple(LipiTab.FLYWHEEL, "Flywheel", Icons.Rounded.Dataset),
        Triple(LipiTab.BENCHMARK, "Benchmark", Icons.Rounded.Compare)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Column {
                            Text(
                                text = "LipiGuru",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = InkIndigo
                            )
                            Text(
                                text = "Hi, ${userDisplayName.substringBefore(" ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        // Real-Time Header Counter: "Flywheel Verified Samples: X"
                        Surface(
                            onClick = { viewModel.selectTab(LipiTab.FLYWHEEL) },
                            shape = CircleShape,
                            color = ArGreenSurface,
                            border = BorderStroke(1.dp, ArGreenBorder.copy(alpha = 0.6f)),
                            modifier = Modifier.testTag("flywheel_live_counter")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Loop,
                                    contentDescription = "Flywheel verified samples",
                                    tint = ArGreenBorder,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Flywheel: $flywheelCount",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ArGreenText,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                viewModel.stopSpeaking()
                                signOutUser(credentialManager, scope)
                            },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Sign out"
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        LipiTab.SCANNER -> ScannerScreen(
                            analysisState = analysisState,
                            selectedLanguage = selectedLanguage,
                            studentName = studentName,
                            subject = subject,
                            selectedBlockId = selectedBlockId,
                            showCleanedImage = showCleanedImage,
                            lowBandwidthMode = lowBandwidthMode,
                            verifyingBlock = verifyingBlock,
                            speakingId = speakingId,
                            onSelectLanguage = viewModel::selectLanguage,
                            onUpdateStudentName = viewModel::updateStudentName,
                            onUpdateSubject = viewModel::updateSubject,
                            onAnalyzeBitmap = viewModel::analyzeCapturedBitmap,
                            onAnalyzeSample = viewModel::analyzeSampleNotebook,
                            onRetry = viewModel::retryLastAnalysis,
                            onToggleCleaned = viewModel::toggleImageCleanupView,
                            onToggleLowBandwidthMode = viewModel::toggleLowBandwidthMode,
                            onSelectBlock = viewModel::selectBlock,
                            onOpenVerify = viewModel::openMicroCropVerification,
                            onDismissVerify = viewModel::dismissMicroCropVerification,
                            onConfirmMicroCrop = viewModel::confirmMicroCrop,
                            onSpeakFeedback = viewModel::speakFeedback
                        )

                        LipiTab.ANALYTICS -> TeacherAnalyticsScreen(
                            scansState = scansState,
                            errorEventsState = errorEventsState,
                            flywheelState = flywheelState,
                            onToggleErrorResolved = viewModel::toggleErrorResolved,
                            onJumpToScanner = { viewModel.selectTab(LipiTab.SCANNER) }
                        )

                        LipiTab.FLYWHEEL -> FlywheelExplorerScreen(
                            flywheelState = flywheelState,
                            onJumpToScanner = { viewModel.selectTab(LipiTab.SCANNER) }
                        )

                        LipiTab.BENCHMARK -> BenchmarkScreen(
                            onRunLiveSample = viewModel::analyzeSampleNotebook
                        )
                    }
                }
            }
        }
    }
}

package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ads.UnityAdFlowPolicy
import com.example.domain.model.ConnectionState
import com.example.domain.smart.SmartAutoSelector
import com.example.notifications.VyroxPushScheduler
import com.example.ui.components.VyroxFloatingBottomNav
import com.example.ui.navigation.VyroxRoutes
import com.example.ui.screens.ActivityHistoryScreen
import com.example.ui.screens.ConnectionDetailsScreen
import com.example.ui.screens.ConnectionErrorScreen
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.NetworkDiagnosticsScreen
import com.example.ui.screens.NotificationCenterScreen
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.screens.ServerSelectionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.TermsOfServiceScreen
import com.example.ui.theme.VyroxTheme
import com.example.ui.viewmodel.UiOneShotEvent
import com.example.ui.viewmodel.VyroxViewModel
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class MainActivity : ComponentActivity() {

    private var pendingFromVpnNotification = mutableStateOf(false)
    private var pendingOpenHomeForStop = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureNotificationIntent(intent)
        setContent {
            VyroxVpnApp(
                openedFromVpnNotification = pendingFromVpnNotification.value,
                openHomeForStop = pendingOpenHomeForStop.value,
                onConsumeNotificationIntent = {
                    pendingFromVpnNotification.value = false
                    pendingOpenHomeForStop.value = false
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationIntent(intent)
    }

    private fun captureNotificationIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_FROM_VPN_NOTIFICATION, false)) {
            pendingFromVpnNotification.value = true
            intent.removeExtra(EXTRA_FROM_VPN_NOTIFICATION)
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_HOME_FOR_STOP, false)) {
            pendingOpenHomeForStop.value = true
            intent.removeExtra(EXTRA_OPEN_HOME_FOR_STOP)
        }
    }

    companion object {
        const val EXTRA_FROM_VPN_NOTIFICATION = "extra_from_vpn_notification"
        const val EXTRA_OPEN_HOME_FOR_STOP = "extra_open_home_for_stop"
    }
}

@Composable
fun VyroxVpnApp(
    viewModel: VyroxViewModel = viewModel(),
    openedFromVpnNotification: Boolean = false,
    openHomeForStop: Boolean = false,
    onConsumeNotificationIntent: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
    val directoryNotice by viewModel.directoryNotice.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()

    val isUnityAdsReady by viewModel.unityAdManager.isInitialized.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.unityAdManager.initialize()
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: VyroxRoutes.SPLASH
    val showBottomBar = currentRoute in VyroxRoutes.bottomNavRoutes

    LaunchedEffect(openedFromVpnNotification, openHomeForStop, currentRoute) {
        if ((openedFromVpnNotification || openHomeForStop) && currentRoute != VyroxRoutes.SPLASH) {
            if (currentRoute != VyroxRoutes.HOME) {
                val popped = navController.popBackStack(VyroxRoutes.HOME, inclusive = false)
                if (!popped) {
                    navController.navigate(VyroxRoutes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            val shouldPromptStop = openHomeForStop && viewModel.connectionState.value is ConnectionState.Connected
            onConsumeNotificationIntent()
            if (shouldPromptStop) {
                snackbarHostState.showSnackbar("Tap STOP to disconnect VPN")
            }
        }
    }

    fun navigateToTab(targetRoute: String) {
        if (targetRoute == VyroxRoutes.HOME) {
            val poppedToHome = navController.popBackStack(VyroxRoutes.HOME, inclusive = false)
            if (!poppedToHome) {
                navController.navigate(VyroxRoutes.HOME) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
            return
        }
        if (currentRoute == targetRoute) return
        navController.navigate(targetRoute) {
            popUpTo(VyroxRoutes.HOME) { inclusive = false }
            launchSingleTop = true
        }
    }

    fun navigateBack() {
        if (!navController.popBackStack()) {
            navigateToTab(VyroxRoutes.HOME)
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val granted = result.resultCode == Activity.RESULT_OK
        viewModel.onAndroidVpnPermissionResult(granted)
        if (navController.currentDestination?.route == VyroxRoutes.VPN_PERMISSION) {
            navigateToTab(VyroxRoutes.HOME)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setConnectionNotifications(granted)
    }

    val dailyPushPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.markNotificationPromptShown()
        viewModel.setDailyPushNotifications(granted)
    }

    val testPushPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.markNotificationPromptShown()
        if (granted) {
            viewModel.sendPreviewPushNotification()
        } else {
            viewModel.setDailyPushNotifications(false)
        }
    }

    LaunchedEffect(currentRoute, settings.dailyPushNotifications, settings.notificationPromptShown) {
        if (currentRoute == VyroxRoutes.HOME &&
            settings.dailyPushNotifications &&
            !settings.notificationPromptShown &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !VyroxPushScheduler.hasNotificationPermission(context)
        ) {
            viewModel.markNotificationPromptShown()
            dailyPushPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun launchAndroidVpnConsent() {
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            viewModel.onAndroidVpnPermissionResult(true)
            if (navController.currentDestination?.route == VyroxRoutes.VPN_PERMISSION) {
                navigateToTab(VyroxRoutes.HOME)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiOneShotEvent.RequestAndroidVpnConsent -> launchAndroidVpnConsent()
                is UiOneShotEvent.ShowMessage -> launch {
                    snackbarHostState.showSnackbar(event.text)
                }
                is UiOneShotEvent.NavigateToError -> navController.navigate(VyroxRoutes.CONNECTION_ERROR) {
                    launchSingleTop = true
                }
                is UiOneShotEvent.ShowPostConnectInterstitial -> {
                    viewModel.unityAdManager.showPostConnectInterstitial(activity) { outcome ->
                        if (UnityAdFlowPolicy.shouldDisconnectAfterConnectInterstitial(outcome)) {
                            viewModel.onPostConnectInterstitialSkipped()
                        }
                    }
                }
                is UiOneShotEvent.ShowDisconnectRewardedAd -> {
                    viewModel.unityAdManager.showDisconnectRewardedAd(activity) { outcome ->
                        if (UnityAdFlowPolicy.shouldReconnectAfterDisconnectRewarded(outcome)) {
                            viewModel.onDisconnectRewardedAdSkipped(event.serverToRestoreIfSkipped)
                        }
                    }
                }
            }
        }
    }

    val eligibleCount = remember(servers) {
        SmartAutoSelector.filterEligible(servers, System.currentTimeMillis()).size
    }
    val activeServer = remember(
        connectionState,
        servers,
        settings.selectedServerId,
        settings.smartAutoEnabled,
        settings.preferredCountryCode
    ) {
        viewModel.getActiveOrPreferredServer()
    }

    VyroxTheme(themeMode = settings.themeMode) {
        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = VyroxRoutes.SPLASH,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(VyroxRoutes.SPLASH) {
                    SplashScreen(
                        onFinished = {
                            if (!settings.onboardingCompleted) {
                                viewModel.completeOnboarding()
                            }
                            navController.navigate(VyroxRoutes.HOME) {
                                popUpTo(VyroxRoutes.SPLASH) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(VyroxRoutes.HOME) {
                    HomeDashboardScreen(
                        activity = activity,
                        connectionState = connectionState,
                        settings = settings,
                        activeServer = activeServer,
                        approvedServerCount = eligibleCount,
                        directoryState = directoryState,
                        isUnityAdsReady = isUnityAdsReady,
                        onPowerClick = { viewModel.onPowerButtonClicked() },
                        onRefreshServers = { viewModel.refreshServers(manual = true) },
                        onOpenDetails = {
                            navController.navigate(VyroxRoutes.CONNECTION_DETAILS) {
                                launchSingleTop = true
                            }
                        },
                        onOpenServers = { navigateToTab(VyroxRoutes.SERVERS) },
                        onOpenNotifications = {
                            navController.navigate(VyroxRoutes.NOTIFICATIONS) {
                                launchSingleTop = true
                            }
                        },
                        onOpenErrorDetails = {
                            navController.navigate(VyroxRoutes.CONNECTION_ERROR) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(VyroxRoutes.SERVERS) {
                    ServerSelectionScreen(
                        servers = servers,
                        settings = settings,
                        directoryState = directoryState,
                        directoryNotice = directoryNotice,
                        onRefresh = { viewModel.refreshServers(manual = true) },
                        onSelectSmartAuto = {
                            viewModel.selectSmartAutoAndPrepareSwitch()
                            navigateToTab(VyroxRoutes.HOME)
                        },
                        onSelectServer = { selected ->
                            viewModel.selectServerAndPrepareSwitch(selected)
                            navigateToTab(VyroxRoutes.HOME)
                        }
                    )
                }

                composable(VyroxRoutes.CONNECTION_DETAILS) {
                    ConnectionDetailsScreen(
                        connectionState = connectionState,
                        isSmartAuto = settings.smartAutoEnabled,
                        activeServer = activeServer,
                        onSwitchServer = { viewModel.switchToNextSmartServer() },
                        onDisconnect = { viewModel.disconnectVpn() },
                        onBack = { navigateBack() }
                    )
                }

                composable(VyroxRoutes.ACTIVITY) {
                    ActivityHistoryScreen(
                        history = history,
                        onClearHistory = { viewModel.clearHistory() }
                    )
                }

                composable(VyroxRoutes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        availableCountries = remember(servers) {
                            servers.map { it.countryCode to it.countryName }
                                .distinctBy { it.first }
                                .sortedBy { it.second }
                        },
                        onSetThemeMode = { viewModel.setThemeMode(it) },
                        onSetAutoConnect = { viewModel.setAutoConnect(it) },
                        onSetAutoReconnect = { viewModel.setAutoReconnect(it) },
                        onSetKillSwitch = { viewModel.setKillSwitchEnabled(it) },
                        onSetStartOnBoot = { viewModel.setStartOnBoot(it) },
                        onSetConnectionNotifications = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !VyroxPushScheduler.hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setConnectionNotifications(enabled)
                            }
                        },
                        onSetDailyPushNotifications = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !VyroxPushScheduler.hasNotificationPermission(context)
                            ) {
                                dailyPushPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setDailyPushNotifications(enabled)
                            }
                        },
                        onSendSampleNotification = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !VyroxPushScheduler.hasNotificationPermission(context)
                            ) {
                                testPushPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.sendPreviewPushNotification()
                            }
                        },
                        onSetSmartAuto = { viewModel.setSmartAutoEnabled(it) },
                        onSetAutoRefresh = { viewModel.setAutoRefreshServers(it) },
                        onSetPreferredCountry = { viewModel.setPreferredCountryCode(it) },
                        onSetProtocol = { viewModel.setSelectedProtocol(it) },
                        onSetHaptic = { viewModel.setHapticFeedback(it) },
                        onSetSoundEffects = { viewModel.setSoundEffects(it) },
                        onSetDataWarning = { viewModel.setDataUsageWarning(it) },
                        onClearHistory = { viewModel.clearHistory() },
                        onOpenServers = { navigateToTab(VyroxRoutes.SERVERS) },
                        onOpenDiagnostics = {
                            navController.navigate(VyroxRoutes.DIAGNOSTICS) { launchSingleTop = true }
                        },
                        onOpenPrivacyPolicy = {
                            navController.navigate(VyroxRoutes.PRIVACY_POLICY) { launchSingleTop = true }
                        },
                        onOpenTerms = {
                            navController.navigate(VyroxRoutes.TERMS_OF_SERVICE) { launchSingleTop = true }
                        },
                        onOpenHelp = {
                            navController.navigate(VyroxRoutes.HELP_SUPPORT) { launchSingleTop = true }
                        }
                    )
                }

                composable(VyroxRoutes.NOTIFICATIONS) {
                    NotificationCenterScreen(
                        notifications = notifications,
                        onClearAll = { viewModel.clearNotifications() },
                        onBack = { navigateBack() }
                    )
                }

                composable(VyroxRoutes.DIAGNOSTICS) {
                    NetworkDiagnosticsScreen(
                        diagnostics = diagnostics,
                        onRunTest = { viewModel.runDiagnostics() },
                        onOpenHelp = {
                            navController.navigate(VyroxRoutes.HELP_SUPPORT) { launchSingleTop = true }
                        },
                        onBack = { navigateBack() }
                    )
                }

                composable(VyroxRoutes.CONNECTION_ERROR) {
                    ConnectionErrorScreen(
                        connectionState = connectionState,
                        onRetry = {
                            viewModel.initiateConnectFlow(isAutoRetry = false)
                            navigateToTab(VyroxRoutes.HOME)
                        },
                        onSwitchSmartServer = {
                            viewModel.switchToNextSmartServer()
                            navigateToTab(VyroxRoutes.HOME)
                        },
                        onChangeServer = { navigateToTab(VyroxRoutes.SERVERS) },
                        onOpenDiagnostics = {
                            navController.navigate(VyroxRoutes.DIAGNOSTICS) { launchSingleTop = true }
                        },
                        onBack = { navigateBack() }
                    )
                }

                composable(VyroxRoutes.PRIVACY_POLICY) {
                    PrivacyPolicyScreen(onBack = { navigateBack() })
                }

                composable(VyroxRoutes.TERMS_OF_SERVICE) {
                    TermsOfServiceScreen(onBack = { navigateBack() })
                }

                composable(VyroxRoutes.HELP_SUPPORT) {
                    HelpSupportScreen(
                        onOpenDiagnostics = {
                            navController.navigate(VyroxRoutes.DIAGNOSTICS) { launchSingleTop = true }
                        },
                        onBack = { navigateBack() }
                    )
                }
            }

            if (showBottomBar) {
                VyroxFloatingBottomNav(
                    currentRoute = currentRoute,
                    onNavigate = { targetRoute -> navigateToTab(targetRoute) },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (showBottomBar) 88.dp else 16.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}

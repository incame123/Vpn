package com.example.ui.navigation

object VyroxRoutes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val VPN_PERMISSION = "vpn_permission"
    const val HOME = "home"
    const val SERVERS = "servers"
    const val CONNECTION_DETAILS = "connection_details"
    const val ACTIVITY = "activity"
    const val SETTINGS = "settings"
    const val NOTIFICATIONS = "notifications"
    const val DIAGNOSTICS = "diagnostics"
    const val CONNECTION_ERROR = "connection_error"
    const val PRIVACY_POLICY = "privacy_policy"
    const val TERMS_OF_SERVICE = "terms_of_service"
    const val HELP_SUPPORT = "help_support"

    val bottomNavRoutes = setOf(HOME, SERVERS, ACTIVITY, SETTINGS)
}

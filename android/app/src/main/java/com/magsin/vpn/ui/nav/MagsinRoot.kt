package com.magsin.vpn.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.magsin.vpn.ui.account.AccountScreen
import com.magsin.vpn.ui.home.HomeScreen
import com.magsin.vpn.ui.login.LoginScreen
import com.magsin.vpn.ui.root.RootViewModel
import com.magsin.vpn.ui.servers.ServersScreen
import com.magsin.vpn.ui.theme.MagsinAccent
import com.magsin.vpn.ui.theme.MagsinAccentLight
import com.magsin.vpn.ui.theme.MagsinBackground
import com.magsin.vpn.ui.theme.MagsinBackgroundTop
import com.magsin.vpn.ui.theme.MagsinTextSecondary

/**
 * Login gate: a valid token goes straight to Home, otherwise Login.
 * The decision is driven by the session flow, so a revoked token anywhere in
 * the app returns the user to Login automatically.
 */
@Composable
fun MagsinRoot(
    rootViewModel: RootViewModel = hiltViewModel(),
) {
    val loggedIn by rootViewModel.isLoggedIn.collectAsStateWithLifecycle()
    val pendingInvite by rootViewModel.pendingInviteCode.collectAsStateWithLifecycle()

    if (loggedIn) {
        // A link tapped while already signed in goes straight to the invite form.
        MainScaffold(pendingInvite = pendingInvite)
    } else {
        LoginScreen(onLoggedIn = { /* session flow switches the tree */ })
    }
}

@Composable
private fun MainScaffold(pendingInvite: String?) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(pendingInvite) {
        if (pendingInvite == null) return@LaunchedEffect
        if (currentRoute == Routes.ACCOUNT) return@LaunchedEffect
        navController.navigate(Routes.ACCOUNT) { launchSingleTop = true }
    }

    // One slow, soft gradient behind every screen keeps the brand consistent.
    val background = Brush.verticalGradient(
        colors = listOf(MagsinBackgroundTop, MagsinBackground, MagsinBackground),
    )

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(
                containerColor = MagsinBackground.copy(alpha = 0.97f),
                tonalElevation = 0.dp,
                windowInsets = WindowInsets.navigationBars,
            ) {
                BottomTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val label = tab.label()
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (currentRoute == tab.route) return@NavigationBarItem
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) {
                                    tab.selectedIcon
                                } else {
                                    tab.unselectedIcon
                                },
                                contentDescription = label,
                            )
                        },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MagsinAccentLight,
                            selectedTextColor = MagsinAccentLight,
                            unselectedIconColor = MagsinTextSecondary,
                            unselectedTextColor = MagsinTextSecondary,
                            indicatorColor = MagsinAccent.copy(alpha = 0.20f),
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background),
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(bottom = 4.dp),
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenServers = {
                            navController.navigate(Routes.SERVERS) {
                                launchSingleTop = true
                            }
                        },
                    )
                }

                composable(Routes.SERVERS) {
                    ServersScreen()
                }

                composable(Routes.ACCOUNT) {
                    AccountScreen(
                        onLoggedOut = { /* session flow switches the tree */ },
                    )
                }
            }
        }
    }
}

package com.magsin.vpn.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.magsin.vpn.ui.i18n.MagsinStrings
import com.magsin.vpn.ui.i18n.strings

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val SERVERS = "servers"
    const val ACCOUNT = "account"
}

enum class BottomTab(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(Routes.HOME, Icons.Filled.Shield, Icons.Outlined.Shield),
    SERVERS(Routes.SERVERS, Icons.Filled.Public, Icons.Outlined.Public),
    ACCOUNT(Routes.ACCOUNT, Icons.Filled.Person, Icons.Outlined.Person);

    /** tabLabel */
    @Composable
    fun label(s: MagsinStrings = strings): String = when (this) {
        HOME -> s.navHome
        SERVERS -> s.navServers
        ACCOUNT -> s.navAccount
    }
}

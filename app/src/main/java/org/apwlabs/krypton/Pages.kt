package org.apwlabs.krypton

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.runtime.Composable

@Composable
fun Pages(vm: VaultViewModel, biometric: (Boolean) -> Unit, reauth: () -> Unit) {
    ReauthHost(vm, reauth)
    BackupHost(vm)
    BackHandler(vm.page != Page.Home) {
        vm.page = if (vm.page == Page.About) Page.Settings else Page.Home
    }
    AnimatedContent(vm.page, label = "page", transitionSpec = {
        val forward = targetState != Page.Home
        (fadeIn() + slideInHorizontally { if (forward) it / 5 else -it / 5 }) togetherWith (fadeOut() + slideOutHorizontally { if (forward) -it / 5 else it / 5 })
    }) { page ->
        when (page) {
            Page.Home -> Dashboard(vm, biometric)
            is Page.Password -> PasswordPage(vm, page.item)
            Page.Settings -> SettingsPage(vm, biometric)
            Page.About -> AboutPage(vm)
            is Page.Link -> LinkPage(vm, page.item)
            is Page.Document -> DocumentPage(vm, page.item)
        }
    }
}
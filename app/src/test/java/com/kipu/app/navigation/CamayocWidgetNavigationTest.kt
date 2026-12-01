package com.kipu.app.navigation

import androidx.lifecycle.ViewModelStore
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CamayocWidgetNavigationTest {
    @Test
    fun askOpensChatWithoutLaunchingPicker() {
        val nav = testNavController()

        assertTrue(nav.openCamayocWidgetTarget("camayoc/ask"))
        assertEquals(ASSISTANT_ROUTE, nav.currentDestination?.route?.substringBefore('?'))
        assertEquals(false, nav.currentBackStackEntry?.savedStateHandle?.get<Boolean>(PICK_CAMAYOC_RECEIPT))
    }

    @Test
    fun scanQueuesPickerAndReusesAnAlreadyOpenChat() {
        val nav = testNavController()
        assertTrue(nav.openCamayocWidgetTarget("camayoc/ask"))
        val chat = nav.currentBackStackEntry

        assertTrue(nav.openCamayocWidgetTarget("camayoc/scan"))
        assertSame(chat, nav.currentBackStackEntry)
        assertEquals(true, chat?.savedStateHandle?.get<Boolean>(PICK_CAMAYOC_RECEIPT))

        assertTrue(nav.openCamayocWidgetTarget("camayoc/ask"))
        assertEquals(false, chat?.savedStateHandle?.get<Boolean>(PICK_CAMAYOC_RECEIPT))
    }

    @Test
    fun expenseOpensManualMovementDialogFromTheMoneyTab() {
        val nav = testNavController()
        nav.selectRootTab(RootTab.MOVEMENTS)

        assertTrue(nav.openCamayocWidgetTarget("camayoc/expense"))
        assertEquals("movements/new", nav.currentDestination?.route?.substringBefore('?'))
        assertEquals(RootTab.MONEY, nav.dashboardEntryOrNull()?.savedStateHandle?.get<Int>(ROOT_TAB_KEY))
    }

    @Test
    fun unrelatedWidgetTargetsStayAvailableToTheExistingDispatcher() {
        val nav = testNavController()

        assertFalse(nav.openCamayocWidgetTarget("register"))
        assertFalse(nav.openCamayocWidgetTarget("camayoc/scan/extra"))
        assertEquals(ACCOUNTS_DASHBOARD_ROUTE, nav.currentDestination?.route)
    }

    private fun testNavController(): TestNavHostController =
        TestNavHostController(ApplicationProvider.getApplicationContext()).apply {
            setViewModelStore(ViewModelStore())
            navigatorProvider.addNavigator(ComposeNavigator())
            navigatorProvider.addNavigator(DialogNavigator())
            graph = createGraph(startDestination = ACCOUNTS_DASHBOARD_ROUTE) {
                composable(ACCOUNTS_DASHBOARD_ROUTE) {}
                assistantDestinations(this@apply)
                manualMovementDestination(this@apply, session = mockk(), onMessage = {})
            }
        }
}

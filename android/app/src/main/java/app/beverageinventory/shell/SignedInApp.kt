package app.beverageinventory.shell

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.beverageinventory.R
import app.beverageinventory.count.CountRoute
import app.beverageinventory.count.DiscardCountDialog
import app.beverageinventory.history.AddProductRoute
import app.beverageinventory.history.CountDetailRoute
import app.beverageinventory.history.CountEditRoute
import app.beverageinventory.history.CountHistoryRoute
import app.beverageinventory.navigation.AccountKey
import app.beverageinventory.navigation.AddProductKey
import app.beverageinventory.navigation.AppNavDisplay
import app.beverageinventory.navigation.CountDetailKey
import app.beverageinventory.navigation.CountEditKey
import app.beverageinventory.navigation.CountKey
import app.beverageinventory.navigation.DeviceQueueKey
import app.beverageinventory.navigation.HistoryKey
import app.beverageinventory.navigation.OrderKey
import app.beverageinventory.navigation.OrdersKey
import app.beverageinventory.navigation.ProductEditorKey
import app.beverageinventory.navigation.StaffKey
import app.beverageinventory.navigation.SupplierEditorKey
import app.beverageinventory.navigation.SupplierProductsKey
import app.beverageinventory.navigation.SuppliersKey
import app.beverageinventory.navigation.TabNavigation
import app.beverageinventory.navigation.ThemeKey
import app.beverageinventory.navigation.rememberTabNavigation
import app.beverageinventory.order.OrderRoute
import app.beverageinventory.order.OrdersRoute
import app.beverageinventory.product.ProductEditorRoute
import app.beverageinventory.product.SupplierProductsActions
import app.beverageinventory.product.SupplierProductsRoute
import app.beverageinventory.queue.DeviceQueueRoute
import app.beverageinventory.session.AppUiState
import app.beverageinventory.session.SignOutDialog
import app.beverageinventory.session.SignOutViewModel
import app.beverageinventory.settings.ThemeRoute
import app.beverageinventory.staff.StaffRoute
import app.beverageinventory.supplier.SupplierEditorRoute
import app.beverageinventory.supplier.SuppliersRoute
import java.util.UUID

/** The app of the signed-in [user], with the warning of the sign-out over it. */
@Composable
fun SignedInRoute(
    user: AppUiState.SignedIn,
    sync: SyncIndicatorViewModel = hiltViewModel(),
    signOut: SignOutViewModel = hiltViewModel(),
) {
    val syncState by sync.uiState.collectAsStateWithLifecycle()
    val signOutState by signOut.uiState.collectAsStateWithLifecycle()
    SignedInApp(username = user.username, isManager = user.isManager, sync = syncState, onSignOut = signOut::onSignOut)
    signOutState.pendingToConfirm?.let {
        SignOutDialog(pending = it, onConfirm = signOut::onConfirm, onDismiss = signOut::onDismiss)
    }
}

/**
 * The app once signed in: the tabs of the role, under the bar with the sync
 * indicator and the avatar, and the screens opened over them under a bar with their title.
 *
 * [dataEntries] are the screens that read the data of the app or of the server. They get their
 * ViewModels from Hilt, so a test of the shell alone gives others.
 */
@Composable
fun SignedInApp(
    username: String,
    isManager: Boolean,
    sync: SyncIndicatorUiState,
    onSignOut: () -> Unit,
    dataEntries: EntryProviderScope<NavKey>.(TabNavigation) -> Unit = {
        catalogEntries(isManager, it)
        countEntries(it)
        orderEntries(it)
        historyEntries(it)
        entry<DeviceQueueKey> { DeviceQueueRoute() }
        entry<StaffKey> { StaffRoute() }
        entry<ThemeKey> { ThemeRoute() }
    },
) {
    val tabs = AppTab.of(isManager)
    val navigation = rememberTabNavigation(tabs.map { it.key })
    val openedTitle = openedTitle(navigation.current)
    // Android ends the app here, and before Android 12 the typed count with it. Back on the count then asks.
    BackHandler(enabled = navigation.unsavedCount && navigation.current == tabs.first().key) { navigation.select(CountKey) }
    var signingOut by rememberSaveable { mutableStateOf(false) }
    val systemBack = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (openedTitle == null) {
                TabTopBar(
                    username = username,
                    sync = sync,
                    onQueue = { navigation.open(DeviceQueueKey) },
                    onAccount = { navigation.open(AccountKey) },
                    onSignOut = { if (navigation.unsavedCount) signingOut = true else onSignOut() },
                )
            } else {
                OpenedTopBar(openedTitle, onBack = { navigation.close { systemBack?.onBackPressed() } })
            }
        },
        bottomBar = {
            if (openedTitle == null) TabBar(tabs, selected = navigation.tab, onSelect = navigation::select)
        },
    ) { innerPadding ->
        AppNavDisplay(
            entries = navigation.entries(
                entryProvider {
                    dataEntries(navigation)
                    entry<AccountKey> {
                        AccountScreen(
                            username = username,
                            isManager = isManager,
                            onTheme = { navigation.open(ThemeKey) },
                            onStaff = { navigation.open(StaffKey) },
                        )
                    }
                },
            ),
            onBack = navigation::back,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
        )
    }
    if (signingOut) {
        DiscardCountDialog(
            onConfirm = {
                signingOut = false
                onSignOut()
            },
            onDismiss = { signingOut = false },
        )
    }
}

/** The supplier list, the products of each supplier and, for the manager, the editors of both. */
private fun EntryProviderScope<NavKey>.catalogEntries(isManager: Boolean, navigation: TabNavigation) {
    entry<SuppliersKey> {
        SuppliersRoute(
            isManager = isManager,
            onNew = { navigation.open(SupplierEditorKey(supplierId = null)) },
            onOpen = { navigation.open(SupplierProductsKey(it.toString())) },
        )
    }
    entry<SupplierEditorKey> { key ->
        SupplierEditorRoute(
            supplierId = key.supplierId?.let(UUID::fromString),
            onFinished = { navigation.finish(key) },
        )
    }
    entry<SupplierProductsKey> { key ->
        SupplierProductsRoute(
            supplierId = UUID.fromString(key.supplierId),
            isManager = isManager,
            actions = SupplierProductsActions(
                onEditSupplier = { navigation.open(SupplierEditorKey(key.supplierId)) },
                onNew = { navigation.open(ProductEditorKey(key.supplierId, productId = null)) },
                onEdit = { navigation.open(ProductEditorKey(key.supplierId, it.toString())) },
            ),
            onGone = { navigation.finish(key) },
        )
    }
    entry<ProductEditorKey> { key ->
        ProductEditorRoute(
            supplierId = UUID.fromString(key.supplierId),
            productId = key.productId?.let(UUID::fromString),
            onFinished = { navigation.finish(key) },
        )
    }
}

/** The count of the whole stock, the same for both roles. */
private fun EntryProviderScope<NavKey>.countEntries(navigation: TabNavigation) {
    entry<CountKey> {
        CountRoute(onUnsavedChange = { navigation.unsavedCount = it }, onLeave = navigation::back)
    }
}

/** The counts, and the order from each one. Only the manager has the tab that leads here. */
private fun EntryProviderScope<NavKey>.orderEntries(navigation: TabNavigation) {
    entry<OrdersKey> {
        OrdersRoute(onOpen = { navigation.open(OrderKey(it.toString())) })
    }
    entry<OrderKey> { key ->
        OrderRoute(countId = UUID.fromString(key.countId), onLeave = { navigation.finish(key) })
    }
}

/** The history of the reports, each report of it and, for its author and the manager, its edits. */
private fun EntryProviderScope<NavKey>.historyEntries(navigation: TabNavigation) {
    entry<HistoryKey> {
        CountHistoryRoute(onOpen = { navigation.open(CountDetailKey(it.toString())) })
    }
    entry<CountDetailKey> { key ->
        CountDetailRoute(
            countId = UUID.fromString(key.countId),
            onEdit = { navigation.open(CountEditKey(key.countId, it.toString())) },
            onAddProduct = { navigation.open(AddProductKey(key.countId)) },
        )
    }
    entry<AddProductKey> { key ->
        AddProductRoute(
            countId = UUID.fromString(key.countId),
            onPick = { navigation.open(CountEditKey(key.countId, it.toString())) },
            onFinished = { navigation.finish(key) },
        )
    }
    entry<CountEditKey> { key ->
        CountEditRoute(
            countId = UUID.fromString(key.countId),
            productId = UUID.fromString(key.productId),
            onFinished = {
                navigation.finish(key)
                // A product that was picked is in the report by now, so the edit goes back to the report.
                navigation.finish(AddProductKey(key.countId))
            },
        )
    }
}

/** The title of a screen opened over the tabs, or null for a tab. */
@StringRes
private fun openedTitle(key: NavKey): Int? = when (key) {
    DeviceQueueKey -> R.string.device_queue_title
    AccountKey -> R.string.account_title
    ThemeKey -> R.string.theme_title
    StaffKey -> R.string.staff_title
    is SupplierEditorKey -> if (key.supplierId == null) R.string.supplier_new else R.string.supplier_edit
    is SupplierProductsKey -> R.string.products_title
    is OrderKey -> R.string.order_title
    is CountDetailKey -> R.string.history_detail_title
    is CountEditKey -> R.string.history_edit_title
    is AddProductKey -> R.string.history_add_product
    is ProductEditorKey -> if (key.productId == null) R.string.product_new else R.string.product_edit
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabTopBar(
    username: String,
    sync: SyncIndicatorUiState,
    onQueue: () -> Unit,
    onAccount: () -> Unit,
    onSignOut: () -> Unit,
) {
    TopAppBar(
        // The tab bar already names the screen, so the indicator gets the room of the title.
        title = { SyncIndicator(sync, onClick = onQueue) },
        actions = { AccountPanel(username, onAccount, onSignOut) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenedTopBar(@StringRes title: Int, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
            }
        },
    )
}

@Composable
private fun TabBar(tabs: List<AppTab>, selected: NavKey, onSelect: (NavKey) -> Unit) {
    NavigationBar {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = tab.key == selected,
                onClick = { onSelect(tab.key) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { TabLabel(stringResource(tab.label)) },
            )
        }
    }
}

/**
 * Montserrat is wide: on a phone of 360dp, "Fornecedores" does not fit in a
 * quarter of the width. It shrinks a little instead of being cut; the other
 * labels keep their size. On 320dp with large text it is still cut: any
 * smaller would undo the size the user chose, and the icon and the screen
 * reader still tell the tab.
 */
@Composable
private fun TabLabel(text: String) {
    Text(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = LocalTextStyle.current.fontSize),
    )
}

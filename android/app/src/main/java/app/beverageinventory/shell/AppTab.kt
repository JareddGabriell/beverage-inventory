package app.beverageinventory.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import app.beverageinventory.R
import app.beverageinventory.navigation.CountKey
import app.beverageinventory.navigation.HistoryKey
import app.beverageinventory.navigation.OrdersKey
import app.beverageinventory.navigation.SuppliersKey

/** The tabs of the app, in their order. */
enum class AppTab(
    val key: NavKey,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    private val managerOnly: Boolean = false,
) {
    Suppliers(SuppliersKey, R.string.tab_suppliers, R.drawable.ic_tab_suppliers),
    Count(CountKey, R.string.tab_count, R.drawable.ic_tab_count),
    Orders(OrdersKey, R.string.tab_orders, R.drawable.ic_tab_orders, managerOnly = true),
    History(HistoryKey, R.string.tab_history, R.drawable.ic_tab_history),
    ;

    companion object {
        fun of(isManager: Boolean): List<AppTab> = entries.filter { isManager || !it.managerOnly }
    }
}

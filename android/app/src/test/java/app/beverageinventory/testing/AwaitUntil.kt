package app.beverageinventory.testing

import app.cash.turbine.ReceiveTurbine

/**
 * The first item that [matches]. Room answers each query on its own, so a
 * state made of several can change more than once for one write.
 */
suspend fun <T> ReceiveTurbine<T>.awaitUntil(matches: (T) -> Boolean): T {
    var item = awaitItem()
    while (!matches(item)) item = awaitItem()
    return item
}

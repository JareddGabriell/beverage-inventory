package app.beverageinventory.data.local

import java.time.Instant

/**
 * This time, or 1 ms after the [stored] version when that is later. The
 * server ignores a change that is not newer than its version
 * (last-write-wins), and the newest edit of a count gives its units, so what
 * was changed after the clock of the phone moved back would be lost.
 *
 * LANDMINE: 1 ms is the precision of the stored and the sent times. A
 * smaller step would be cut off, and the change would be a duplicate.
 */
internal fun Instant.newerThan(stored: Instant?): Instant =
    if (stored == null) this else maxOf(this, stored.plusMillis(1))

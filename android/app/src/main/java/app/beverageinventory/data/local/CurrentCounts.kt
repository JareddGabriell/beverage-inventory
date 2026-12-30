package app.beverageinventory.data.local

import app.beverageinventory.domain.CurrentUnits
import app.beverageinventory.domain.UnitsEdit
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// The units of a count as they are now, for everything that reads them (#133).
// LANDMINE: never read stock_count_item.quantity for a screen: it is what was
// counted, before the edits.

/**
 * The products of a count with their current units, by name. Those an edit
 * added are there, and those this phone does not have come last.
 */
internal fun CountDao.observeLines(countId: UUID): Flow<List<CountLine>> = observeLineRows(countId)
    .map { rows ->
        rows.groupBy(CountLineRow::productId).values.mapNotNull { ofProduct ->
            val line = ofProduct.first()
            currentUnits(line.counted, ofProduct.map(CountLineRow::edit))
                ?.let { CountLine(line.productId, line.product, it, line.note) }
        }
    }
    .distinctUntilChanged()

/**
 * The latest count of each product with its current units there, products
 * deleted or never counted left out. Of two counts made at the same time, it
 * is the one the history ([CountDao.observeSummaries]) lists first.
 */
internal fun CountDao.observeLastCounts(): Flow<List<LastCount>> = observeLastCountRows()
    .map { rows ->
        rows.groupBy(LastCountRow::productId).values.mapNotNull { ofProduct ->
            val last = ofProduct.first()
            currentUnits(last.counted, ofProduct.map(LastCountRow::edit))?.let { LastCount(last.productId, it, last.countedAt) }
        }
    }
    .distinctUntilChanged()

private fun currentUnits(counted: Int?, edits: List<EditRow?>): Int? =
    CurrentUnits.of(counted, edits.filterNotNull().map { UnitsEdit(it.id, it.units, it.editedAt, it.refused) })

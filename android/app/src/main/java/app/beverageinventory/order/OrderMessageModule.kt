package app.beverageinventory.order

import android.content.Context
import androidx.annotation.StringRes
import app.beverageinventory.R
import app.beverageinventory.domain.OrderMessage
import app.beverageinventory.domain.OrderMessageTexts
import app.beverageinventory.domain.PackageNames
import app.beverageinventory.domain.PackageType
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock

/** The message of an order, with its approved texts from strings.xml. */
@Module
@InstallIn(SingletonComponent::class)
object OrderMessageModule {

    // getString without arguments keeps the format specifiers, which OrderMessage fills in.
    @Provides
    fun orderMessage(@ApplicationContext context: Context, clock: Clock): OrderMessage = OrderMessage(
        OrderMessageTexts(
            header = context.getString(R.string.order_message_header),
            itemLine = context.getString(R.string.order_message_item),
            packages = context.getString(R.string.order_message_packages),
            units = context.getString(R.string.order_message_units),
            names = mapOf(
                PackageType.BOX to context.names(R.string.order_message_box, R.string.order_message_boxes),
                PackageType.BUNDLE to context.names(R.string.order_message_bundle, R.string.order_message_bundles),
                PackageType.CRATE to context.names(R.string.order_message_crate, R.string.order_message_crates),
            ),
            closing = context.getString(R.string.order_message_closing),
        ),
        clock,
    )

    // LANDMINE: not a plurals resource. Android picks its form by the language
    // of the phone, and the message is in pt-BR on every phone: one set to
    // Japanese, which has a single form, would write "1 caixas".
    private fun Context.names(@StringRes one: Int, @StringRes many: Int) = PackageNames(getString(one), getString(many))
}

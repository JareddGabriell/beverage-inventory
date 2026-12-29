package app.beverageinventory.order

import android.content.Context
import app.beverageinventory.R
import app.beverageinventory.domain.OrderMessage
import app.beverageinventory.domain.OrderMessageTexts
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
            closing = context.getString(R.string.order_message_closing),
        ),
        clock,
    )
}

package app.beverageinventory.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.EDITED_AT
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.RestaurantSettingsEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.FakeAuthServer.Companion.status
import app.beverageinventory.data.session.SessionFakes
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Sending the outbox to POST /sync/push, on an in-memory Room database and a MockWebServer. */
@RunWith(AndroidJUnit4::class)
class OutboxSenderTest {

    @get:Rule
    val phone = SyncPhone()

    private val manager = UUID.randomUUID()
    private val staff = UUID.randomUUID()

    @Test
    fun theQueueGoesInOneVersionedBatchInTheOrderItWasMade() = runTest {
        phone.signIn(manager, role = "manager")
        val supplier = aSupplier()
        phone.catalog.saveSupplier(supplier, manager)
        val count = phone.count(manager)
        val queued = phone.queue()

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pushes.map { it.version }).containsExactly("v2")
        val items = phone.pushes.single().items
        assertThat(items.map { it.type }).containsExactly("SUPPLIER", "COUNT")
        assertThat(items.map { it.id() }).containsExactly(supplier.id.toString(), count.toString())
        assertThat(items.map { it.payload }).isEqualTo(queued.map { Json.parseToJsonElement(it.payload).jsonObject })
    }

    /**
     * An entry queued before #123, with the minimum and the target stock. It
     * goes as it was written, and again after a lost answer: the server
     * ignores the two fields.
     */
    @Test
    fun aProductQueuedByAnOlderBuildIsStillSent() = runTest {
        phone.signIn(manager, role = "manager")
        val product = UUID.randomUUID()
        val payload = """{"id":"$product","supplierId":"${UUID.randomUUID()}","name":"Suco de uva","description":null,""" +
            """"packageType":"BUNDLE","unitsPerPackage":6,"minStock":10,"targetStock":24,""" +
            """"updatedAt":"2026-03-14T12:00:00Z","deletedAt":null}"""
        phone.database.outboxDao().insert(
            OutboxEntryEntity(
                entityType = OutboxEntityType.PRODUCT,
                entityId = product,
                payload = payload,
                authorId = manager,
                createdAt = EDITED_AT,
            ),
        )
        phone.losesAnswers = true
        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)

        phone.losesAnswers = false
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        val written = Json.parseToJsonElement(payload).jsonObject
        assertThat(phone.pushes.map { it.items.single().payload }).containsExactly(written, written)
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun anAcknowledgedEntryLeavesTheQueueWhateverTheAcknowledgement() = runTest {
        phone.signIn(staff)
        repeat(3) { phone.count(staff) }
        val answers = ArrayDeque(listOf("applied", "duplicate", "stale"))
        phone.resultOf = { it.answered(answers.removeFirst()) }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun aRefusedEntryStaysAsRejectedWithItsReasonAndIsNotSentAgain() = runTest {
        phone.signIn(staff)
        phone.catalog.saveSupplier(aSupplier(), staff)
        phone.count(staff)
        phone.resultOf = {
            if (it.type == "COUNT") {
                it.answered("invalid", "NO_ITEMS")
            } else {
                it.answered("forbidden", "STAFF_CANNOT_EDIT_CATALOG")
            }
        }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        phone.sender.send()

        assertThat(phone.queue().map { it.status to it.rejectionReason }).containsExactly(
            OutboxStatus.REJECTED to "STAFF_CANNOT_EDIT_CATALOG",
            OutboxStatus.REJECTED to "NO_ITEMS",
        )
        assertThat(phone.pushes.size).isEqualTo(1)
    }

    @Test
    fun aLostAcknowledgementIsSentAgainAndTheDuplicateLeavesTheQueue() = runTest {
        phone.signIn(staff)
        val count = phone.count(staff)
        phone.losesAnswers = true

        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)
        assertThat(phone.pendingIds()).containsExactly(count)

        phone.losesAnswers = false
        val answers = mutableListOf<String>()
        phone.results = { results -> results.onEach { answers += it.result } }
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(answers).containsExactly("duplicate")
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun onlyTheEntriesThatWereAcknowledgedLeaveTheQueue() = runTest {
        phone.signIn(staff)
        repeat(2) { phone.count(staff) }
        val last = phone.count(staff)
        phone.results = { it.dropLast(1) }

        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)

        assertThat(phone.pendingIds()).containsExactly(last)
    }

    /** Taking a result for the wrong entry would delete a count that the server does not have. */
    @Test
    fun aResultForAnotherItemAcknowledgesNothing() = runTest {
        phone.signIn(staff)
        val counts = List(2) { phone.count(staff) }
        phone.results = { it.reversed() }

        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)

        assertThat(phone.pendingIds()).isEqualTo(counts)
    }

    /** A newer server may answer something this build does not know. */
    @Test
    fun anUnknownResultKeepsTheEntryPending() = runTest {
        phone.signIn(staff)
        val count = phone.count(staff)
        phone.resultOf = { it.answered("postponed") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)

        assertThat(phone.pendingIds()).containsExactly(count)
    }

    @Test
    fun aServerErrorOrAnUnreadableAnswerKeepsTheQueue() = runTest {
        phone.signIn(staff)
        val count = phone.count(staff)
        val captivePortal = MockResponse.Builder().addHeader("Content-Type", "text/html").body("<html>").build()

        for (answer in listOf(status(503), status(400), captivePortal)) {
            phone.pushAnswer = { answer }
            assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)
            assertThat(phone.pendingIds()).containsExactly(count)
        }
    }

    /** The server refuses a push of more than 200 items as a whole. */
    @Test
    fun aLongQueueGoesInBatchesOf200() = runTest {
        phone.signIn(staff)
        val counts = List(201) { phone.count(staff).toString() }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pushedIds()).containsExactly(counts.take(200), counts.drop(200))
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun anExpiredAccessTokenIsRefreshedAndTheQueueGoesWithTheNewOne() = runTest {
        phone.signIn(staff)
        phone.count(staff)
        phone.auth.current = phone.auth.current!!.copy(accessToken = SessionFakes.secret())

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.auth.refreshes.get()).isEqualTo(1)
        assertThat(phone.auth.requests.last().headers["Authorization"])
            .isEqualTo("Bearer ${phone.auth.current!!.accessToken}")
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun withNobodySignedInNothingIsSentAndTheQueueStays() = runTest {
        val count = phone.count(staff)

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.auth.requests).isEmpty()
        assertThat(phone.pendingIds()).containsExactly(count)
    }

    /** The periodic work and the one of a new change can run at the same time. */
    @Test
    fun twoRunsAtOnceSendTheQueueOnce() = runTest {
        phone.signIn(staff)
        phone.count(staff)
        // The first push gives a second one the time to arrive, which must not happen.
        val bothArrived = CountDownLatch(2)
        phone.onPush = {
            bothArrived.countDown()
            bothArrived.await(300, TimeUnit.MILLISECONDS)
        }

        val results = List(2) { async { phone.sender.send() } }.awaitAll()

        assertThat(results).containsExactly(SendResult.Done, SendResult.Done)
        assertThat(phone.pushes.size).isEqualTo(1)
    }

    // The manager's catalog edits on a shared phone (#59).

    @Test
    fun theManagersCatalogEditsWaitWhileStaffIsSignedInAndTheRestGoes() = runTest {
        val supplier = aSupplier()
        val product = aProduct(supplier.id)
        phone.catalog.saveSupplier(supplier, manager)
        phone.catalog.saveProduct(product, manager)
        val managersCount = phone.count(manager)
        val staffCount = phone.count(staff)
        phone.signIn(staff)

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pushedIds()).containsExactly(listOf(managersCount.toString(), staffCount.toString()))
        assertThat(phone.pendingIds()).containsExactly(supplier.id, product.id)
    }

    @Test
    fun theWaitingCatalogEditsGoOnceTheManagerSignsIn() = runTest {
        val supplier = aSupplier()
        phone.catalog.saveSupplier(supplier, manager)
        phone.signIn(staff)
        phone.sender.send()
        assertThat(phone.pushes).isEmpty()

        phone.signIn(manager, role = "manager")

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.pushedIds()).containsExactly(listOf(supplier.id.toString()))
        assertThat(phone.queue()).isEmpty()
    }

    /** The server cannot know the product yet: rejecting the count would lose it. */
    @Test
    fun aCountOfAProductThatWaitsForTheManagerWaitsToo() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, manager)
        val count = phone.count(staff, productId = product.id)
        phone.signIn(staff)
        phone.resultOf = { it.answered("invalid", "UNKNOWN_PRODUCT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.pushedIds()).containsExactly(listOf(count.toString()))
        assertThat(phone.pendingIds()).containsExactly(product.id, count)

        phone.resultOf = phone::appliedOnce
        phone.signIn(manager, role = "manager")
        phone.sender.send()
        assertThat(phone.pushedIds().last()).containsExactly(product.id.toString(), count.toString())
        assertThat(phone.queue()).isEmpty()
    }

    /** A count of the whole stock has products the server knows, too (#118). */
    @Test
    fun aCountOfTheWholeStockWaitsForItsOneProductThatWaitsForTheManager() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, manager)
        val count = aCount(authorId = staff)
        phone.counts.saveCount(count, listOf(anItem(count.id), anItem(count.id, productId = product.id), anItem(count.id)))
        phone.signIn(staff)
        phone.resultOf = { it.answered("invalid", "UNKNOWN_PRODUCT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pendingIds()).containsExactly(product.id, count.id)
    }

    /** A queue filled before #118 goes as it is: the server ignores the supplier of the count. */
    @Test
    fun aCountQueuedByAnOlderBuildIsSentAsItWasQueuedAndStillWaitsForItsProduct() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, manager)
        val count = UUID.randomUUID()
        val payload = """{"id":"$count","supplierId":"${product.supplierId}","authorId":"$staff",""" +
            """"countedAt":"2026-03-14T12:00:00Z","items":[{"id":"${UUID.randomUUID()}",""" +
            """"productId":"${product.id}","quantity":7,"note":null}]}"""
        phone.database.outboxDao().insert(
            OutboxEntryEntity(
                entityType = OutboxEntityType.COUNT,
                entityId = count,
                payload = payload,
                authorId = staff,
                createdAt = EDITED_AT,
            ),
        )
        phone.signIn(staff)
        phone.resultOf = { it.answered("invalid", "UNKNOWN_PRODUCT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pushes.single().items.single().payload).isEqualTo(Json.parseToJsonElement(payload).jsonObject)
        assertThat(phone.pendingIds()).containsExactly(product.id, count)
    }

    @Test
    fun aCountRefusedForAnotherReasonIsRejectedEvenWithItsProductWaiting() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, manager)
        phone.count(staff, productId = product.id)
        val ofUnknownProduct = phone.count(staff)
        phone.signIn(staff)
        phone.resultOf = {
            val unknown = it.id() == ofUnknownProduct.toString()
            it.answered("invalid", if (unknown) "UNKNOWN_PRODUCT" else "COUNTED_AT_IN_FUTURE")
        }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.queue().map { it.rejectionReason })
            .containsExactly(null, "COUNTED_AT_IN_FUTURE", "UNKNOWN_PRODUCT")
    }

    /**
     * A request of the manager that gets a 401 after staff signed in goes
     * again with the staff token (SessionRepository.refresh), and is refused.
     */
    @Test
    fun aRefusalAfterTheUserChangedRejectsNothing() = runTest {
        phone.signIn(manager, role = "manager")
        val supplier = aSupplier()
        phone.catalog.saveSupplier(supplier, manager)
        phone.onPush = { runBlocking { phone.signIn(staff) } }
        phone.resultOf = { it.answered("forbidden", "STAFF_CANNOT_EDIT_CATALOG") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)

        assertThat(phone.pendingIds()).containsExactly(supplier.id)
    }

    // Edits, orders and settings (#133).

    @Test
    fun theManagerSendsEverythingInTheOrderItWasMade() = runTest {
        phone.signIn(manager, role = "manager")
        val count = phone.count(manager)
        phone.edit(count, manager)
        phone.order(count, manager)
        phone.settings.save("Olá!", EDITED_AT, manager)

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pushes.single().items.map { it.type }).containsExactly("COUNT", "COUNT_EDIT", "ORDER", "SETTINGS")
        assertThat(phone.queue()).isEmpty()
    }

    /** The server goes by who sends, and would refuse them for good. */
    @Test
    fun whatStaffCannotSendWaitsForItsAuthorOrTheManager() = runTest {
        val count = phone.count(staff)
        val ofStaff = phone.edit(count, staff)
        val ofTheManager = phone.edit(count, manager)
        val order = phone.order(count, manager)
        phone.settings.save("Olá!", EDITED_AT, manager)
        val other = UUID.randomUUID()

        phone.signIn(other)
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.pushedIds()).containsExactly(listOf("$count"))

        phone.signIn(staff)
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.pushedIds().last()).containsExactly("$ofStaff")
        assertThat(phone.pendingIds()).containsExactly(ofTheManager, order, RestaurantSettingsEntity.ID)

        phone.signIn(manager, role = "manager")
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.pushedIds().last()).containsExactly("$ofTheManager", "$order", "${RestaurantSettingsEntity.ID}")
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun theManagerSendsTheEditOfStaff() = runTest {
        val edit = phone.edit(phone.count(staff), staff)
        phone.signIn(manager, role = "manager")

        phone.sender.send()

        assertThat(phone.pushedIds().single().last()).isEqualTo("$edit")
        assertThat(phone.queue()).isEmpty()
    }

    /** The count waits for a product of the manager, so the server does not have it yet. */
    @Test
    fun anEditOfACountThatWaitsForTheManagerWaitsWithIt() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, manager)
        val count = phone.count(staff, productId = product.id)
        val edit = phone.edit(count, staff)
        phone.signIn(staff)
        phone.resultOf = { it.answered("invalid", if (it.type == "COUNT") "UNKNOWN_PRODUCT" else "UNKNOWN_COUNT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.pendingIds()).containsExactly(product.id, count, edit)
        assertThat(phone.sender.entriesWaitingForManager.value.size).isEqualTo(2)

        phone.resultOf = phone::appliedOnce
        phone.signIn(manager, role = "manager")
        phone.sender.send()
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun anEditThatAddsAProductThatWaitsForTheManagerWaitsToo() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, manager)
        val count = phone.count(staff)
        val edit = phone.edit(count, staff, productId = product.id)
        phone.signIn(staff)
        phone.resultOf = { if (it.type == "COUNT") phone.appliedOnce(it) else it.answered("invalid", "UNKNOWN_PRODUCT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pendingIds()).containsExactly(product.id, edit)
    }

    /** The answer about the count does not match it, so it goes again, and the rest with it. */
    @Test
    fun anEditAndAnOrderOfACountThatIsNotSettledYetAreSentAgainWithIt() = runTest {
        phone.signIn(manager, role = "manager")
        val count = phone.count(manager)
        val edit = phone.edit(count, manager)
        val order = phone.order(count, manager)
        phone.resultOf = { if (it.type == "COUNT") it.answered("postponed") else it.answered("invalid", "UNKNOWN_COUNT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)
        assertThat(phone.pendingIds()).containsExactly(count, edit, order)

        phone.resultOf = phone::appliedOnce
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
        assertThat(phone.queue()).isEmpty()
    }

    /** A refused count never goes again, so what belongs to it would wait forever. */
    @Test
    fun theEditOfARefusedCountIsRefusedToo() = runTest {
        phone.signIn(staff)
        phone.edit(phone.count(staff), staff)
        phone.resultOf = { it.answered("invalid", if (it.type == "COUNT") "COUNTED_AT_IN_FUTURE" else "UNKNOWN_COUNT") }

        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.queue().map { it.rejectionReason }).containsExactly("COUNTED_AT_IN_FUTURE", "UNKNOWN_COUNT")
    }

    /** The answer to the first push is lost, and the second one tells that the server has them. */
    @Test
    fun aResendOfEditsOrdersAndSettingsEmptiesTheQueue() = runTest {
        phone.signIn(manager, role = "manager")
        val count = phone.count(manager)
        phone.edit(count, manager)
        phone.order(count, manager)
        phone.settings.save("Olá!", EDITED_AT, manager)
        phone.losesAnswers = true
        assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)
        assertThat(phone.queue().size).isEqualTo(4)

        phone.losesAnswers = false
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        assertThat(phone.pushes[1]).isEqualTo(phone.pushes[0])
        assertThat(phone.queue()).isEmpty()
    }
}

package app.beverageinventory.data.sync

import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.RestaurantSettingsEntity
import app.beverageinventory.data.local.StockCountEditEntity
import app.beverageinventory.data.local.StockCountEntity
import app.beverageinventory.data.local.StockCountItemEntity
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.local.SupplierOrderEntity
import app.beverageinventory.data.local.SupplierOrderItemEntity
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.local.toPayload
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

// Rows as GET /sync/pull sends them: the push payload of their type, with
// the null fields written out, as the server's JSON does.

fun SupplierEntity.pulled() = PulledChange("SUPPLIER", Json.encodeToJsonElement(toPayload()).jsonObject)

fun ProductEntity.pulled() = PulledChange("PRODUCT", Json.encodeToJsonElement(toPayload()).jsonObject)

fun StockCountEntity.pulled(items: List<StockCountItemEntity>) =
    PulledChange("COUNT", Json { encodeDefaults = true }.encodeToJsonElement(toPayload(items)).jsonObject)

fun StockCountEditEntity.pulled() = PulledChange("COUNT_EDIT", Json.encodeToJsonElement(toPayload()).jsonObject)

fun SupplierOrderEntity.pulled(items: List<SupplierOrderItemEntity>) =
    PulledChange("ORDER", Json.encodeToJsonElement(toPayload(items)).jsonObject)

fun RestaurantSettingsEntity.pulled() = PulledChange("SETTINGS", Json.encodeToJsonElement(toPayload()).jsonObject)

fun UserEntity.pulled() = PulledChange(
    "USER",
    buildJsonObject {
        put("id", id.toString())
        put("username", username)
        put("active", active)
    },
)

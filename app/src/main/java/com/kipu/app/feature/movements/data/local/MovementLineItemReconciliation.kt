package com.kipu.app.feature.movements.data.local

import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.movements.data.remote.RemoteMovementLineItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private const val PREVIOUS_LINE_ITEMS = "previous_unsent_line_items"

@Serializable
private data class UnsentLineItemSnapshot(val requestId: String, val rows: List<RemoteMovementLineItem>)

/** The revision receipt can retain a local fallback without changing either wire payload or Room schema. */
internal suspend fun savePreviousUnsentLineItems(
    db: KipuDatabase, owner: String, id: String, replacementId: String,
) {
    val items = db.movementLineItemDao()
    val previous = items.command(owner, id)?.takeIf { it.errorCode == null } ?: return
    val movement = db.movementDao()
    val receipt = checkNotNull(movement.getReceipt(owner, replacementId))
    val body = receipt.responsePayload?.let { Json.parseToJsonElement(it) as JsonObject } ?: JsonObject(emptyMap())
    val snapshot = UnsentLineItemSnapshot(previous.requestId, items.list(owner, id).map {
        RemoteMovementLineItem(it.position, it.description, it.quantity, it.amountMinor, it.currency)
    })
    movement.insertOrUpdateReceipt(receipt.copy(responsePayload = JsonObject(
        body + (PREVIOUS_LINE_ITEMS to Json.encodeToJsonElement(UnsentLineItemSnapshot.serializer(), snapshot)),
    ).toString()))
}

/** Caller owns the Room transaction; do not touch a newer or unrelated receipt edit. */
internal suspend fun reconcileRejectedLineItems(db: KipuDatabase, command: MovementOutboxEntity) {
    if (command.commandType != "REVISE_TRANSACTION") return
    val items = db.movementLineItemDao()
    val owner = command.userId
    val id = command.aggregateId
    if (items.command(owner, id)?.requestId != command.idempotencyKey) return
    val movement = db.movementDao()
    val receipt = movement.getReceipt(owner, command.idempotencyKey)
    val body = receipt?.responsePayload?.let { Json.parseToJsonElement(it) as? JsonObject }
    val snapshot = body?.get(PREVIOUS_LINE_ITEMS)?.let {
        Json.decodeFromJsonElement(UnsentLineItemSnapshot.serializer(), it)
    }
    items.delete(owner, id)
    items.acknowledge(owner, id, command.idempotencyKey)
    if (snapshot != null) {
        items.insert(snapshot.rows.map {
            MovementLineItemEntity(owner, id, it.position, it.description, it.quantity, it.amountMinor, it.currency)
        })
        items.enqueue(MovementLineItemCommand(owner, id, snapshot.requestId))
        movement.insertOrUpdateReceipt(checkNotNull(receipt).copy(responsePayload = JsonObject(
            checkNotNull(body) - PREVIOUS_LINE_ITEMS,
        ).toString()))
    }
}

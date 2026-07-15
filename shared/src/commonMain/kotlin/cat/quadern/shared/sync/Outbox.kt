package cat.quadern.shared.sync

import cat.quadern.shared.api.ApiException
import cat.quadern.shared.api.QuadernClient
import cat.quadern.shared.model.ActivityCreate
import cat.quadern.shared.storage.StateStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

/** UUID v4 sense dependències (per a la idempotència de la sincronització). */
fun uuid4(): String {
    val bytes = Random.nextBytes(16)
    bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
    bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
    val hex = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
        "${hex.substring(16, 20)}-${hex.substring(20)}"
}

@Serializable
data class PendingActivity(
    val clientId: String,
    val payload: ActivityCreate,
    var lastError: String? = null,
)

data class SyncResult(val synced: Int, val pending: Int)

/**
 * Cua offline-first: les activitats es desen SEMPRE en local primer i se
 * sincronitzen quan hi ha xarxa. El servidor deduplica per `client_id`
 * (idempotència), així que reintentar un enviament mai crea duplicats.
 */
class Outbox(private val storeKey: String = "quadern_outbox") {
    private val json = Json { ignoreUnknownKeys = true }
    private var items: MutableList<PendingActivity> = load()

    private fun load(): MutableList<PendingActivity> {
        val raw = StateStore.load(storeKey) ?: return mutableListOf()
        return try {
            json.decodeFromString<List<PendingActivity>>(raw).toMutableList()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun persist() {
        StateStore.save(storeKey, json.encodeToString(items.toList()))
    }

    fun pending(): List<PendingActivity> = items.toList()

    fun enqueue(payload: ActivityCreate): PendingActivity {
        val clientId = payload.clientId ?: uuid4()
        val item = PendingActivity(clientId, payload.copy(clientId = clientId))
        items.add(item)
        persist()
        return item
    }

    fun remove(clientId: String) {
        items.removeAll { it.clientId == clientId }
        persist()
    }

    /**
     * Intenta enviar tota la cua. Els errors de validació (4xx) es conserven amb
     * `lastError` perquè l'usuari els corregeixi o esborri; els errors de xarxa
     * es reintentaran al proper sync.
     */
    suspend fun syncAll(client: QuadernClient): SyncResult {
        var synced = 0
        val remaining = mutableListOf<PendingActivity>()
        for (item in items) {
            try {
                client.addActivity(item.payload)
                synced++
            } catch (e: ApiException) {
                item.lastError = when {
                    e.status == 401 -> "Sessió caducada; torna a entrar."
                    e.status in 400..499 -> "Rebutjada: ${e.message}"
                    else -> "Error del servidor (${e.status})"
                }
                remaining.add(item)
            } catch (e: Exception) {
                item.lastError = "Sense connexió"
                remaining.add(item)
            }
        }
        items = remaining
        persist()
        return SyncResult(synced, items.size)
    }
}

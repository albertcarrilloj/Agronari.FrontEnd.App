package cat.quadern.shared.sync

import cat.quadern.shared.api.QuadernClient
import cat.quadern.shared.model.CampOut
import cat.quadern.shared.model.VehicleOut
import cat.quadern.shared.storage.StateStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class SyncState(
    val cursor: String? = null,
    val camps: List<CampOut> = emptyList(),
    val vehicles: List<VehicleOut> = emptyList(),
)

data class FullSyncResult(
    val pushed: Int,
    val pendingPush: Int,
    val pulled: Boolean,
    val offline: Boolean,
)

/**
 * Orquestra la sincronització bidireccional:
 *  1. PUSH: envia l'outbox (idempotent per client_id).
 *  2. PULL: baixa els canvis des del cursor i actualitza la cache local
 *     (merge per id; el servidor mana — last-write-wins).
 * La cache persistida fa que camps i vehicles funcionin sense connexió.
 * L'estat es guarda per tenant per no barrejar explotacions.
 */
class SyncManager(
    private val client: QuadernClient,
    private val outbox: Outbox,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var state = SyncState()
    private var loadedTenant: String? = null

    private fun storeKey() = "sync_state_${client.tenantId ?: "?"}"

    private fun ensureLoaded() {
        if (loadedTenant == client.tenantId) return
        state = StateStore.load(storeKey())?.let {
            try {
                json.decodeFromString<SyncState>(it)
            } catch (_: Exception) {
                SyncState()
            }
        } ?: SyncState()
        loadedTenant = client.tenantId
    }

    private fun persist() {
        StateStore.save(storeKey(), json.encodeToString(state))
    }

    val lastSync: String?
        get() {
            ensureLoaded()
            return state.cursor
        }

    /** Camps de la cache local (funciona offline). */
    fun cachedCamps(): List<CampOut> {
        ensureLoaded()
        return state.camps
    }

    fun cachedVehicles(): List<VehicleOut> {
        ensureLoaded()
        return state.vehicles
    }

    /** Push de l'outbox + pull incremental. Mai llança: retorna estat. */
    suspend fun fullSync(): FullSyncResult {
        ensureLoaded()
        val push = outbox.syncAll(client)
        return try {
            val changes = client.syncChanges(state.cursor)
            val camps =
                if (changes.full) changes.camps
                else mergeById(state.camps, changes.camps) { it.id }
            val vehicles =
                if (changes.full) changes.vehicles
                else mergeById(state.vehicles, changes.vehicles) { it.id }
            state = SyncState(
                cursor = changes.serverTime,
                camps = camps.filter { it.active },
                vehicles = vehicles.filter { it.active },
            )
            persist()
            FullSyncResult(push.synced, push.pending, pulled = true, offline = false)
        } catch (_: Exception) {
            FullSyncResult(push.synced, push.pending, pulled = false, offline = true)
        }
    }

    private fun <T> mergeById(old: List<T>, changed: List<T>, id: (T) -> String): List<T> {
        if (changed.isEmpty()) return old
        val changedIds = changed.map(id).toSet()
        return old.filterNot { id(it) in changedIds } + changed
    }
}

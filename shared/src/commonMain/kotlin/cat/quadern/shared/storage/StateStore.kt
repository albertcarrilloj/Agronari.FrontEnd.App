package cat.quadern.shared.storage

/**
 * Emmagatzematge clau-valor persistent multiplataforma (SharedPreferences a
 * Android, NSUserDefaults a iOS). Suficient per a la cua offline de Fase 1;
 * quan el volum creixi, migrar a SQLDelight.
 */
expect object StateStore {
    fun save(key: String, value: String)
    fun load(key: String): String?
}

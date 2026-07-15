package cat.quadern.shared.storage

import platform.Foundation.NSUserDefaults

actual object StateStore {
    private val defaults = NSUserDefaults.standardUserDefaults

    actual fun save(key: String, value: String) {
        defaults.setObject(value, forKey = key)
    }

    actual fun load(key: String): String? = defaults.stringForKey(key)
}

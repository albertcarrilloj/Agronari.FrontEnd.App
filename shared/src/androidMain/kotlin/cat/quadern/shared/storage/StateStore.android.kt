package cat.quadern.shared.storage

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

@SuppressLint("StaticFieldLeak")
actual object StateStore {
    private var prefs: SharedPreferences? = null

    /** Cal cridar-ho un cop a l'arrencada (Application/Activity). */
    fun init(context: Context) {
        prefs = context.applicationContext
            .getSharedPreferences("quadern_state", Context.MODE_PRIVATE)
    }

    actual fun save(key: String, value: String) {
        prefs?.edit()?.putString(key, value)?.apply()
    }

    actual fun load(key: String): String? = prefs?.getString(key, null)
}

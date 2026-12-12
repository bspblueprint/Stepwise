package com.stepwise.app.data.account

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class UserAccount(
    val id: String,
    val name: String,
    val lockEnabled: Boolean,
    val createdAt: Long,
) {
    val firstName: String get() = name.trim().substringBefore(' ')
}

/**
 * Local accounts on this phone, identified by name only. No server, no phone number.
 * Each account has its own Room database and settings file, so logs are stored per user.
 */
@Singleton
class AccountManager @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)

    private val _accounts = MutableStateFlow(load())
    val accounts: StateFlow<List<UserAccount>> = _accounts.asStateFlow()

    private val _activeUser = MutableStateFlow(_accounts.value.firstOrNull { it.id == prefs.getString(KEY_ACTIVE, null) })
    val activeUser: StateFlow<UserAccount?> = _activeUser.asStateFlow()

    val activeUserId: String? get() = _activeUser.value?.id

    fun findByName(name: String): UserAccount? =
        _accounts.value.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    /** Creates the account and signs it in. Returns null if that name is already used on this phone. */
    fun createAccount(name: String, lockEnabled: Boolean): UserAccount? {
        if (findByName(name) != null) return null
        val account = UserAccount(
            id = UUID.randomUUID().toString().take(12),
            name = name.trim(),
            lockEnabled = lockEnabled,
            createdAt = System.currentTimeMillis(),
        )
        save(_accounts.value + account)
        signIn(account.id)
        return account
    }

    fun signIn(id: String) {
        prefs.edit().putString(KEY_ACTIVE, id).commit()
        _activeUser.value = _accounts.value.firstOrNull { it.id == id }
    }

    fun signOut() {
        prefs.edit().remove(KEY_ACTIVE).commit()
        _activeUser.value = null
    }

    fun setLockEnabled(id: String, enabled: Boolean) {
        save(_accounts.value.map { if (it.id == id) it.copy(lockEnabled = enabled) else it })
        if (_activeUser.value?.id == id) _activeUser.value = _activeUser.value?.copy(lockEnabled = enabled)
    }

    fun rename(id: String, name: String) {
        save(_accounts.value.map { if (it.id == id) it.copy(name = name.trim()) else it })
        if (_activeUser.value?.id == id) _activeUser.value = _activeUser.value?.copy(name = name.trim())
    }

    /** Removes the account entry. The caller deletes that user's database and settings files. */
    fun remove(id: String) {
        save(_accounts.value.filterNot { it.id == id })
        if (_activeUser.value?.id == id) signOut()
    }

    private fun load(): List<UserAccount> {
        val raw = prefs.getString(KEY_USERS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                UserAccount(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    lockEnabled = o.optBoolean("lock", false),
                    createdAt = o.optLong("created", 0L),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<UserAccount>) {
        val array = JSONArray()
        list.forEach { a ->
            array.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("lock", a.lockEnabled)
                    .put("created", a.createdAt)
            )
        }
        prefs.edit().putString(KEY_USERS, array.toString()).commit()
        _accounts.value = list
    }

    companion object {
        private const val KEY_USERS = "users"
        private const val KEY_ACTIVE = "active_user"

        fun isValidName(input: String): Boolean = input.trim().length in 2..40
    }
}

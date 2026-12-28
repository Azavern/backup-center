package id.azavern.backupcenter

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class Profile(val name: String, val email: String, val expiresAt: Long)

data class Registry(
    val profiles: List<Profile> = emptyList(),
    val active: String? = null,
    val primary: String? = null
)

data class Quota(val used: Long, val limit: Long?)

class Accounts internal constructor(
    private val vault: AccountVault,
    private val readDocument: (String) -> String,
    private val api: AccountApi,
    private val now: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(
        AccountVault(context),
        AccountDocuments(context.applicationContext.contentResolver)::read,
        GoogleAccountApi()
    )

    fun registry(): Registry = accountAttempt(R.string.account_vault_error) {
        val root = load()
        val accounts = root.getJSONObject("profiles")
        val profiles = accounts.keys().asSequence().sorted().map { name ->
            val item = accounts.getJSONObject(name)
            Profile(name, item.getString("email"), item.getLong("expiry_date"))
        }.toList()
        if (profiles.isEmpty()) return Registry()
        val active = root.getString("active")
        val primary = root.getString("primary")
        check(accounts.has(active) && accounts.has(primary))
        Registry(profiles, active, primary)
    }

    fun add(name: String, credentials: String, token: String, primary: Boolean) = withAccount(name) {
        if (load().getJSONObject("profiles").has(name)) throw Problem(R.string.account_duplicate)
        val item = accountAttempt(R.string.account_client_error) {
            val source = JSONObject(readDocument(credentials))
            val client = source.optJSONObject("installed") ?: source.getJSONObject("web")
            JSONObject().apply {
                put("client_id", client.requiredText("client_id"))
                if (client.has("client_secret")) put("client_secret", client.requiredText("client_secret"))
            }
        }
        accountAttempt(R.string.account_token_error) {
            val source = JSONObject(readDocument(token))
            item.put("refresh_token", source.requiredText("refresh_token"))
        }

        // Use a newly issued token so even a still-valid imported token cannot mask a mismatched client.
        renew(item)
        edit { root, accounts ->
            if (accounts.has(name)) throw Problem(R.string.account_duplicate)
            if (accounts.length() == 0) root.put("active", name)
            if (primary || accounts.length() == 0) root.put("primary", name)
            accounts.put(name, item)
        }
    }

    fun select(name: String) = withAccount(name) {
        verifiedAbout(name)
        edit { root, _ -> root.put("active", name) }
    }

    fun setPrimary(name: String) = withAccount(name) {
        edit { root, accounts ->
            if (!accounts.has(name)) throw Problem(R.string.account_missing)
            root.put("primary", name)
        }
    }

    fun remove(name: String) = withAccount(name) {
        edit { root, accounts ->
            if (accounts.remove(name) == null) throw Problem(R.string.account_missing)
            val current = root.getString("active")
            val next = root.getString("primary").takeIf { it != name }
                ?: current.takeIf { it != name }
                ?: accounts.keys().asSequence().minOrNull()
            root.put("primary", next)
            if (current == name) root.put("active", next)
        }
    }

    fun quota(name: String): Quota = withAccount(name) {
        val about = verifiedAbout(name)
        accountAttempt(R.string.account_quota_error) {
            val quota = about.getJSONObject("storageQuota")
            val used = quota.getLong("usage")
            val limit = if (quota.isNull("limit")) null else quota.getLong("limit")
            require(used >= 0 && (limit == null || limit >= 0))
            Quota(used, limit)
        }
    }

    fun access(name: String, force: Boolean = false): String = withAccount(name) {
        val item = account(name)
        if (force || expired(item)) renewAndSave(name, item)
        item.requiredText("access_token")
    }

    private fun expired(item: JSONObject) = item.getLong("expiry_date") <= now() + 60_000

    private fun verifiedAbout(name: String): JSONObject {
        val item = account(name)
        if (!expired(item)) {
            val about = api.about(item.requiredText("access_token"))
            if (about != null) {
                verify(item, about)
                return about
            }
        }
        return renewAndSave(name, item)
    }

    private fun renewAndSave(name: String, item: JSONObject): JSONObject {
        val about = renew(item)
        edit { _, accounts ->
            if (!accounts.has(name)) throw Problem(R.string.account_missing)
            accounts.put(name, item)
        }
        return about
    }

    private fun renew(item: JSONObject): JSONObject = accountAttempt(R.string.account_refresh_error) {
        val requestedAt = now()
        val response = api.refresh(
            item.requiredText("client_id"), item.opt("client_secret") as? String, item.requiredText("refresh_token")
        )
        val access = response.requiredText("access_token")
        val seconds = response.getLong("expires_in")
        require(seconds > 0)
        val about = api.about(access) ?: throw Problem(R.string.account_refresh_error)
        val email = verify(item, about)
        item.put("email", email)
        item.put("access_token", access)
        item.put("expiry_date", Math.addExact(requestedAt, Math.multiplyExact(1000L, seconds)))
        if (response.has("refresh_token")) item.put("refresh_token", response.requiredText("refresh_token"))
        about
    }

    private fun verify(item: JSONObject, about: JSONObject): String =
        accountAttempt(R.string.account_identity_error) {
            val email = about.getJSONObject("user").requiredText("emailAddress")
            require(EMAIL.matches(email))
            if (item.has("email") && !email.equals(item.getString("email"), ignoreCase = true)) {
                throw Problem(R.string.account_identity_changed)
            }
            email
        }

    private fun account(name: String) = load().getJSONObject("profiles").optJSONObject(name)
        ?: throw Problem(R.string.account_missing)

    private fun load(): JSONObject {
        val raw = vault.read(REGISTRY)
            ?: return JSONObject().put("version", 1).put("profiles", JSONObject())
        return JSONObject(raw).also {
            require(it.getInt("version") == 1 && it.optJSONObject("profiles") != null)
        }
    }

    // Only the short read-modify-write is shared. Network and picker I/O hold a per-account lock.
    private fun edit(change: (JSONObject, JSONObject) -> Unit) = synchronized(registryLock) {
        val root = load()
        change(root, root.getJSONObject("profiles"))
        vault.write(REGISTRY, root.toString())
    }

    private inline fun <T> withAccount(name: String, operation: () -> T): T {
        if (!NAME.matches(name)) throw Problem(R.string.account_name_error)
        return accountAttempt(R.string.account_vault_error) {
            synchronized(accountLocks.computeIfAbsent(name) { Any() }) { operation() }
        }
    }

    private fun JSONObject.requiredText(key: String): String {
        val value = get(key) as String
        require(value.isNotBlank() && value.none { it.isISOControl() })
        return value
    }

    private companion object {
        const val REGISTRY = "accounts.v1"
        val NAME = Regex("[A-Za-z][A-Za-z0-9_-]{0,31}")
        val EMAIL = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
        val registryLock = Any()
        val accountLocks = ConcurrentHashMap<String, Any>()
    }
}

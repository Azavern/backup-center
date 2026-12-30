package id.azavern.backupcenter

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

internal fun interface DeviceTokens {
    fun authorize(email: String, rejectedToken: String?): String
}

data class Registry(
    val profiles: List<Profile> = emptyList(),
    val active: String? = null,
    val primary: String? = null
) {
    fun display(name: String): String = profiles.firstOrNull { it.name == name }?.displayName ?: name
}

data class Quota(val used: Long, val limit: Long?)

class Accounts internal constructor(
    private val vault: AccountVault,
    private val readDocument: (String) -> String,
    private val api: AccountApi,
    private val deviceTokens: DeviceTokens = DeviceTokens { _, _ -> throw Problem(R.string.google_reconnect) },
    private val readImage: (String) -> String = { throw Problem(R.string.profile_photo_error) },
    private val downloadImage: (String) -> String = { throw Problem(R.string.profile_download_error) },
    private val now: () -> Long = System::currentTimeMillis
) {
    internal constructor(context: Context, authorization: GoogleAuthorization) : this(
        AccountVault(context),
        AccountDocuments(context.applicationContext.contentResolver)::read,
        GoogleAccountApi(),
        authorization,
        AccountPhotos(context.applicationContext.contentResolver)::local,
        AccountPhotos(context.applicationContext.contentResolver)::remote
    )

    private class Session(val token: String, val checkAfter: Long)
    private val gates = ConcurrentHashMap<String, ServiceGate>()
    internal fun gateFor(name: String) = gates.computeIfAbsent(name) { ServiceGate(vault, it) }

    private val sessions = ConcurrentHashMap<String, Session>()
    private val missingAccess = MutableStateFlow(emptySet<String>())
    val disconnected = missingAccess.asStateFlow()

    fun registry(): Registry = accountAttempt(R.string.account_vault_error) {
        val root = synchronized(registryLock) {
            load().also { data ->
                val profiles = data.getJSONObject("profiles")
                missingAccess.value = profiles.keys().asSequence()
                    .filter { profiles.getJSONObject(it).optBoolean("needsAuth") }.toSet()
            }
        }
        val accounts = root.getJSONObject("profiles")
        val profiles = accounts.keys().asSequence().sorted().map { name ->
            accounts.getJSONObject(name).toProfile(name, api.profileClock)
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
        gateFor(name).check()
        renew(item)
        edit { root, accounts ->
            if (accounts.has(name)) throw Problem(R.string.account_duplicate)
            if (accounts.length() == 0) root.put("active", name)
            if (primary || accounts.length() == 0) root.put("primary", name)
            accounts.put(name, item)
        }
    }

    fun connectGoogle(token: String, primary: Boolean, reconnect: String? = null) {
        val login = gateFor(reconnect ?: "@login")
        login.check()
        val about = try {
            api.about(token) ?: throw Problem(R.string.google_reconnect)
        } catch (error: DriveFailure) {
            login.report(error)
            throw error
        }
        val item = JSONObject().put("google", true)
        val email = verify(item, about)
        item.put("email", email)
        val profiles = registry().profiles
        val existing = profiles.firstOrNull { it.google && it.email.equals(email, ignoreCase = true) }
        if (reconnect != null && existing?.name != reconnect) throw Problem(R.string.account_identity_changed)
        // An imported profile for the same address keeps its own name, credentials and settings.
        val name = existing?.name ?: googleName(email, profiles.map { it.name }.toSet())
        withAccount(name) {
            gateFor(name).check()
            val current = load().getJSONObject("profiles").optJSONObject(name)
            if (current == null && reconnect != null) throw Problem(R.string.account_missing)
            if (current != null && (!current.optBoolean("google") ||
                    !current.getString("email").equals(email, ignoreCase = true))) throw Problem(R.string.account_duplicate)
            val data = current ?: item
            initializeDefaults(data, token)
            data.remove("needsAuth")
            edit { root, rows ->
                if (rows.length() == 0) root.put("active", name)
                if (primary || rows.length() == 0) root.put("primary", name)
                rows.put(name, data)
            }
            missingAccess.update { it - name }
            sessions[name] = Session(token, now() + RECHECK_MS)
        }
    }

    private fun googleName(email: String, taken: Set<String>): String {
        val prefix = email.substringBefore('@').filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
            .take(24).takeIf { it.firstOrNull()?.isLetter() == true } ?: "Google"
        if (prefix !in taken) return prefix
        return generateSequence(2) { it + 1 }.map { "${prefix}_$it" }.first { it !in taken }
    }

    fun select(name: String): Quota? = withAccount(name) {
        val about = verifiedAbout(name)
        edit { root, _ -> root.put("active", name) }
        try {
            quotaFrom(about)
        } catch (_: Problem) {
            null
        }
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
        gateFor(name).clear()
        gates.remove(name)
        sessions.remove(name)
        missingAccess.update { it - name }
        Unit
    }

    fun quota(name: String): Quota = withAccount(name) {
        quotaFrom(verifiedAbout(name))
    }

    private fun quotaFrom(about: JSONObject) =
        accountAttempt(R.string.account_quota_error) {
            val quota = about.getJSONObject("storageQuota")
            val used = quota.getLong("usage")
            val limit = if (quota.isNull("limit")) null else quota.getLong("limit")
            require(used >= 0 && (limit == null || limit >= 0))
            Quota(used, limit)
        }

    fun readPhoto(uri: String): String = readImage(uri)

    fun saveProfile(name: String, changes: ProfileChanges) = withAccount(name) {
        edit { _, rows ->
            val row = rows.optJSONObject(name) ?: throw Problem(R.string.account_missing)
            if (row.optBoolean("needsAuth")) throw Problem(R.string.google_reconnect)
            row.applyChanges(name, changes)
        }
    }

    fun refreshProfile(name: String) = withAccount(name) {
        val item = account(name)
        if (!item.optBoolean("google")) throw Problem(R.string.account_identity_error)
        if (item.optBoolean("needsAuth")) throw Problem(R.string.google_reconnect)
        val clock = api.profileClock ?: throw Problem(R.string.profile_time_error)
        if (clock.now() == null) verifiedAbout(name)
        val last = item.optLong("profileUpdated")
        // Authorizing a legacy profile can populate its defaults as part of this call.
        if (last == 0L && account(name).has("profileUpdated")) return@withAccount
        clock.check(last)
        val token = access(name)
        val current = account(name)
        if (last == 0L && current.has("profileUpdated")) return@withAccount
        clock.check(current.optLong("profileUpdated"))
        val requested = clock.now() ?: throw Problem(R.string.profile_time_error)
        // Reserve the daily request before network I/O, including interrupted requests.
        edit { _, rows -> rows.getJSONObject(name).put("profileUpdated", requested) }
        val defaults = defaults(item, token)
        edit { _, rows -> rows.getJSONObject(name).put("defaults", defaults) }
    }

    // Older Google profiles get their initial defaults on their first silent authorization.
    private fun initializeDefaults(item: JSONObject, token: String): Boolean {
        if (item.has("profileUpdated")) return false
        val stamp = api.profileClock?.now() ?: return false
        item.put("profileUpdated", stamp)
        try {
            item.put("defaults", defaults(item, token))
        } catch (failure: Problem) {
            // A failed optional lookup should not prevent login. Never ignore identity changes.
            if (failure.messageId == R.string.account_identity_changed ||
                failure.messageId == R.string.google_reconnect) throw failure
        }
        return true
    }

    private fun defaults(item: JSONObject, token: String): JSONObject {
        val response = api.profile(token) ?: throw Problem(R.string.google_reconnect)
        verify(item, response)
        val user = response.getJSONObject("user")
        val display = (user.opt("displayName") as? String)?.trim()?.takeIf { it.validProfileLabel() }
        val url = (user.opt("photoLink") as? String)?.takeIf { it.isNotBlank() }
        val photo = try {
            url?.let(downloadImage)
        } catch (failure: Problem) {
            if (failure.messageId != R.string.profile_download_error) throw failure
            item.optJSONObject("defaults")?.opt("photo") as? String
        }
        return JSONObject().put("name", display).put("photo", photo)
    }

    fun access(name: String, force: Boolean = false): String = withAccount(name) {
        gateFor(name).check()
        val item = account(name)
        if (item.optBoolean("google")) {
            val session = sessions[name]
            if (!force && session != null && session.checkAfter > now()) return@withAccount session.token
            return@withAccount googleSession(name, item, if (force) session?.token else null).first
        }
        if (force || expired(item)) renewAndSave(name, item)
        item.requiredText("access_token")
    }

    private fun googleSession(name: String, item: JSONObject, rejected: String?): Pair<String, JSONObject> {
        // A failed refresh must not make a rejected token usable again.
        sessions.remove(name)
        val token = deviceTokens.authorize(item.getString("email"), rejected)
        val about = api.about(token) ?: if (rejected == null) return googleSession(name, item, token)
            else throw Problem(R.string.google_reconnect)
        verify(item, about)
        if (initializeDefaults(item, token) || item.optBoolean("needsAuth")) {
            item.remove("needsAuth")
            edit { _, rows -> rows.put(name, item) }
            missingAccess.update { it - name }
        }
        sessions[name] = Session(token, now() + RECHECK_MS)
        return token to about
    }

    private fun expired(item: JSONObject) = item.getLong("expiry_date") <= now() + 60_000

    private fun verifiedAbout(name: String): JSONObject {
        gateFor(name).check()
        val item = account(name)
        if (item.optBoolean("google")) {
            val previous = sessions[name]
            if (previous != null && previous.checkAfter > now()) {
                api.about(previous.token)?.let { verify(item, it); return it }
                return googleSession(name, item, previous.token).second
            }
            return googleSession(name, item, null).second
        }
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
            synchronized(accountLocks.computeIfAbsent(name) { Any() }) {
                try {
                    operation()
                } catch (failure: DriveFailure) {
                    gateFor(name).report(failure)
                    throw failure
                } catch (failure: Problem) {
                    if (failure.messageId == R.string.google_reconnect ||
                        failure.messageId == R.string.google_permission) markDisconnected(name)
                    throw failure
                }
            }
        }
    }

    private fun markDisconnected(name: String) {
        sessions.remove(name)
        if (name in missingAccess.value) return
        if (load().getJSONObject("profiles").optJSONObject(name)?.optBoolean("google") != true) return
        edit { _, profiles -> profiles.getJSONObject(name).put("needsAuth", true) }
        missingAccess.update { it + name }
    }

    private fun JSONObject.requiredText(key: String): String {
        val value = get(key) as String
        require(value.isNotBlank() && value.none { it.isISOControl() })
        return value
    }

    private companion object {
        const val RECHECK_MS = 45 * 60 * 1000L
        const val REGISTRY = "accounts.v1"
        val NAME = Regex("[A-Za-z][A-Za-z0-9_-]{0,31}")
        val EMAIL = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
        val registryLock = Any()
        val accountLocks = ConcurrentHashMap<String, Any>()
    }
}

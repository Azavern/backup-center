package id.azavern.backupcenter

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class Retention(val days: Int) {
    OFF(0), DAY(1), WEEK(7), MONTH(30), QUARTER(90);

    fun expired(job: JobEntry, now: Long): Boolean =
        this != OFF && job.status != "running" && job.time <= now - TimeUnit.DAYS.toMillis(days.toLong())
}

data class History(val entries: List<JobEntry> = emptyList(), val retention: Retention = Retention.OFF) {
    companion object { const val LIMIT = 20 }
}

internal class JobHistory(
    private val vault: AccountVault,
    private val interrupted: String,
    private val now: () -> Long = System::currentTimeMillis
) {
    private fun key(account: String) = "history.v1.$account"

    private fun load(account: String): History = accountAttempt(R.string.history_read_error) {
        val data = vault.read(key(account)) ?: return History()
        // Older installs stored just the array. Keep it readable without a destructive migration.
        val root = if (data.trimStart().startsWith("[")) null else JSONObject(data)
        val days = root?.getInt("days") ?: 0
        val retention = Retention.entries.single { it.days == days }
        val rows = root?.getJSONArray("jobs") ?: JSONArray(data)
        val jobs = List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            JobEntry(row.getString("kind"), row.getLong("time"), row.getString("status"),
                row.opt("error") as? String)
        }
        History(jobs, retention)
    }

    fun update(
        account: String, live: JobEntry?, record: JobEntry? = null,
        retention: Retention? = null, clear: Boolean = false
    ): History {
        val old = load(account)
        val policy = retention ?: old.retention
        val time = now()
        val jobs = buildList {
            if (record != null) add(record)
            for (job in old.entries) {
                if (size >= History.LIMIT) break
                if (job.time == record?.time) continue
                val entry = if (job.status == "running" && job != live)
                    job.copy(status = "failed", error = interrupted) else job
                if (entry == live || (!clear && !policy.expired(entry, time))) add(entry)
            }
        }
        val result = History(jobs, policy)
        if (old != result) save(account, result)
        return result
    }

    fun erase(account: String) = vault.erase(key(account))

    private fun save(account: String, history: History) {
        if (history.entries.isEmpty() && history.retention == Retention.OFF) return erase(account)
        val rows = JSONArray()
        history.entries.forEach { job ->
            rows.put(JSONObject().put("kind", job.kind).put("time", job.time)
                .put("status", job.status).put("error", job.error))
        }
        val data = JSONObject().put("days", history.retention.days).put("jobs", rows)
        vault.write(key(account), data.toString())
    }
}

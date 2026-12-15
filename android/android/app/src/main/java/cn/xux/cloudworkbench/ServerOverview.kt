package cn.xux.cloudworkbench

import org.json.JSONObject

internal const val OVERVIEW_MAX_AGE_MS = 45_000L

internal data class OverviewService(val name: String, val state: String) {
    val order: Int get() = when (state) {
        "failed" -> 0
        "inactive", "unknown", "not-found", "maintenance" -> 1
        "active" -> 3
        else -> 2
    }
}

internal data class OverviewIncident(val service: OverviewService, val observedAt: Long)

internal class ServerOverview private constructor(val metrics: JSONObject, val sampledAt: Long,
    val services: List<OverviewService>, val incidents: List<OverviewIncident>?) {
    fun remainingMs(now: Long): Long {
        val age = now - sampledAt
        if (age < -5_000L || age >= OVERVIEW_MAX_AGE_MS) return 0L
        return OVERVIEW_MAX_AGE_MS - age.coerceAtLeast(0L)
    }

    companion object {
        fun parse(sample: JSONObject): ServerOverview {
            val timestamp = sample.getLong("timestamp")
            require(timestamp > 0)
            val load = sample.getJSONArray("load").getDouble(0)
            require(load.isFinite() && load >= 0.0)
            fun checkCapacity(name: String, field: String) {
                val values = sample.getJSONObject(name)
                val total = values.getDouble("total")
                require(total.isFinite() && total > 0 && values.getDouble(field) in 0.0..total)
                if (values.has("used")) require(values.getDouble("used") in 0.0..total)
            }
            checkCapacity("memory", "used")
            checkCapacity("disk", "available")
            val swap = sample.getJSONObject("swap").getDouble("used")
            require(swap.isFinite() && swap >= 0)
            require(sample.getInt("cpus") > 0 && sample.getLong("uptime") >= 0)
            fun service(entry: JSONObject) = OverviewService(entry.getString("name"), entry.getString("state"))
                .also { require(it.name.isNotBlank() && it.state.isNotBlank()) }
            val services = sample.getJSONArray("services").objects().map(::service)
            require(services.isNotEmpty() && services.distinctBy { it.name }.size == services.size)
            val incidents = sample.optJSONArray("incidents")?.objects()?.map {
                OverviewIncident(service(it), it.getLong("observedAt"))
            }
            val keys = listOf("timestamp", "load", "memory", "disk", "swap", "cpus", "uptime", "services", "incidents")
            val cache = JSONObject().apply { keys.forEach { key -> sample.opt(key)?.let { put(key, it) } } }
            return ServerOverview(cache, timestamp, services, incidents)
        }
    }
}

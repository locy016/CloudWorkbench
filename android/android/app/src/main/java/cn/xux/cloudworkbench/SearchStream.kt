package cn.xux.cloudworkbench

import org.json.JSONArray
import org.json.JSONObject

internal class SearchStream {
    private var page: JSONObject? = null

    fun accept(frame: JSONObject): JSONObject {
        if (frame.getString("type") == "page") {
            require(page == null && frame.getInt("version") == 2)
            page = frame
            return frame
        }
        val previous = requireNotNull(page)
        require(frame.getString("type") == "patch" && frame.getInt("baseRevision") == previous.getInt("revision"))
        // Copy the containers being changed; earlier revisions can still be on the UI thread.
        fun copyWith(old: JSONObject, changes: JSONObject) = JSONObject().apply {
            for (key in old.keys()) put(key, old.get(key))
            for (key in changes.keys()) put(key, changes.get(key))
        }
        val next = copyWith(previous, frame.getJSONObject("changed"))
        val canvas = copyWith(previous.getJSONObject("canvas"), frame.getJSONObject("canvas"))
        next.put("canvas", canvas)
        val tables = frame.getJSONObject("tables")
        for (key in tables.keys()) {
            require(key in setOf("articles", "evidence", "blocks"))
            val container = if (key == "articles") next else canvas
            val rows = container.getJSONArray(key).objects().associateBy { it.getString("id") }.toMutableMap()
            val delta = tables.getJSONObject(key)
            for (value in delta.getJSONArray("upsert").objects()) rows[value.getString("id")] = value
            val order = delta.getJSONArray("order")
            container.put(key, JSONArray().apply {
                for (i in 0 until order.length()) put(rows.getValue(order.getString(i)))
            })
        }
        next.put("revision", frame.getInt("revision")).put("complete", frame.getBoolean("complete"))
        page = next
        return next
    }
}

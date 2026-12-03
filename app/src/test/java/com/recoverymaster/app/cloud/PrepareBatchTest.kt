package com.recoverymaster.app.cloud

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepareBatchTest {
    private fun row(vararg kv: Pair<String, Any?>) = JSONObject().apply { kv.forEach { (k, v) -> put(k, v) } }

    @Test fun everyRowGetsEveryField() {
        // put(k, null) removes the field — exactly what happens for a contact with no name.
        val out = prepareBatch(JSONArray().put(row("device_id" to "d", "contact_id" to "a", "name" to "A"))
            .put(row("device_id" to "d", "contact_id" to "b", "name" to null)), "device_id,contact_id")
        assertEquals(2, out.length())
        val keys = (0 until out.length()).map { out.getJSONObject(it).keySet() }
        assertEquals(keys[0], keys[1])
        assertTrue(out.getJSONObject(1).isNull("name"))
        assertTrue(out.toString().contains("\"name\":null"))
    }

    @Test fun duplicatePrimaryKeysKeepTheLastRow() {
        val out = prepareBatch(JSONArray()
            .put(row("device_id" to "d", "contact_id" to "c", "name" to "old"))
            .put(row("device_id" to "d", "contact_id" to "x", "name" to "X"))
            .put(row("device_id" to "d", "contact_id" to "c", "name" to "new")), "device_id,contact_id")
        assertEquals(2, out.length())
        val names = (0 until out.length()).associate { out.getJSONObject(it).getString("contact_id") to out.getJSONObject(it).getString("name") }
        assertEquals("new", names["c"])
    }

    @Test fun noConflictColumnsKeepsAllRows() {
        val out = prepareBatch(JSONArray().put(row("lat" to 1.0)).put(row("lat" to 1.0)), null)
        assertEquals(2, out.length())
    }
}

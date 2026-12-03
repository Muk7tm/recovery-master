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

class CleanTextTest {
    @Test fun removesNulAndBrokenEmojiButKeepsRealEmoji() {
        assertEquals("ab", cleanText("a\u0000b"))
        assertEquals("x😀y", cleanText("x😀y"))
        assertEquals("xy", cleanText("x\uD83Dy"))      // lone high surrogate
        assertEquals("xy", cleanText("x\uDE00y"))      // lone low surrogate
        assertEquals("مرحبا", cleanText("مرحبا"))
    }

    @Test fun cleansNestedValues() {
        val rows = JSONArray().put(JSONObject().put("body", "hi\u0000").put("phones", JSONArray().put(JSONObject().put("label", "w\u0000"))))
        val out = prepareBatch(rows, null).toString()
        assertTrue(!out.contains("\\u0000"))
        assertTrue(out.contains("\"body\":\"hi\""))
    }
}

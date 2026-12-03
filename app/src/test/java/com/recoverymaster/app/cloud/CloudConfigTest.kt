package com.recoverymaster.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudConfigTest {
    // Same shape as the file the Firebase console downloads (values are made up).
    private val sample = """
    {
      "project_info": {
        "project_number": "123456789012",
        "project_id": "my-backup",
        "storage_bucket": "my-backup.firebasestorage.app"
      },
      "client": [
        {
          "client_info": {
            "mobilesdk_app_id": "1:123456789012:android:aaaa",
            "android_client_info": { "package_name": "com.other.app" }
          },
          "api_key": [ { "current_key": "key-other" } ]
        },
        {
          "client_info": {
            "mobilesdk_app_id": "1:123456789012:android:bbbb",
            "android_client_info": { "package_name": "com.recoverymaster.app" }
          },
          "oauth_client": [],
          "api_key": [ { "current_key": "key-ours" } ],
          "services": { "appinvite_service": { "other_platform_oauth_client": [] } }
        }
      ],
      "configuration_version": "1"
    }
    """.trimIndent()

    @Test
    fun picksTheClientMatchingThePackage() {
        val c = CloudConfig.parse(sample, "com.recoverymaster.app")
        assertEquals("my-backup", c.projectId)
        assertEquals("1:123456789012:android:bbbb", c.appId)
        assertEquals("key-ours", c.apiKey)
        assertEquals("my-backup.firebasestorage.app", c.storageBucket)
        assertEquals("123456789012", c.senderId)
    }

    @Test
    fun fallsBackToFirstClient() {
        assertEquals("key-other", CloudConfig.parse(sample, "com.unknown").apiKey)
    }

    @Test
    fun rejectsGarbage() {
        assertThrows(IllegalArgumentException::class.java) { CloudConfig.parse("hello", "x") }
        assertThrows(IllegalArgumentException::class.java) { CloudConfig.parse("{}", "x") }
    }

    @Test
    fun rejectsProjectWithoutStorage() {
        val noBucket = sample.replace("\"my-backup.firebasestorage.app\"", "\"\"")
        assertThrows(IllegalArgumentException::class.java) { CloudConfig.parse(noBucket, "com.recoverymaster.app") }
    }
}

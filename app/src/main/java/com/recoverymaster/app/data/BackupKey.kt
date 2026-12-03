package com.recoverymaster.app.data

import java.security.SecureRandom

/**
 * The backup key replaces an account: all data lives under backups/{key} in the cloud,
 * and the security rules only let someone in who knows the exact key (the list of keys
 * can't be read). 32 characters = 160 random bits, which can't be guessed.
 * If the key is lost, it can be read in the Firebase console (it is the folder name).
 */
object BackupKey {
    // Crockford base32: no I, L, O, U, so it is hard to misread when typing it back in.
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LENGTH = 32

    fun generate(): String {
        val random = SecureRandom()
        return (1..LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
    }

    /** Accepts any spacing, dashes and case; fixes O→0 and I/L→1. Returns null if it isn't a valid key. */
    fun normalize(input: String): String? {
        val k = input.uppercase()
            .filter { it.isLetterOrDigit() }
            .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }
            .joinToString("")
        return k.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }

    /** XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX */
    fun format(key: String): String = key.chunked(4).joinToString("-")
}

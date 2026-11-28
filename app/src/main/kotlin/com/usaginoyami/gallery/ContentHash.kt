package com.usaginoyami.gallery

import android.content.Context
import android.net.Uri
import java.security.MessageDigest

/** Hash do conteúdo de um arquivo do MediaStore (para achar duplicadas de verdade, não só parecidas). */
object ContentHash {
    fun sha256(context: Context, uri: String): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(Uri.parse(uri))
        if (input == null) {
            null
        } else {
            input.use {
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        null
    }
}

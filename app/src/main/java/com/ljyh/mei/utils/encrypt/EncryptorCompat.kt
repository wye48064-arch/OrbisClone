package com.ljyh.mei.utils.encrypt

import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JCA replacement for MeiloX's Encryptor.kt / RSA.kt (originally korlibs-crypto).
 * Identical wire output: AES-CBC PKCS7 for weapi, AES-ECB PKCS7 for eapi, RSA modPow for encSecKey.
 */
private const val presetKey = "0CoJUm6Qyw8W8jud"
private const val iv = "0102030405060708"
private const val eapiKey = "e82ckenh8dichen8"
private const val CHARS = "0123456789ABCDEF"
private val CHAR_POOL = ('a'..'z') + ('A'..'Z') + ('0'..'9')
private val secureRandom = java.security.SecureRandom()

private fun ByteArray.toLowerHex(): String = joinToString("") { "%02x".format(it) }

private fun aesCbc(data: ByteArray, key: ByteArray, ivBytes: ByteArray, encrypt: Boolean): ByteArray {
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ivBytes))
    return cipher.doFinal(data)
}

private fun aesEcb(data: ByteArray, key: ByteArray, encrypt: Boolean): ByteArray {
    val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
    cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
    return cipher.doFinal(data)
}

private fun md5Hex(text: String): String =
    MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8)).toLowerHex()

fun encryptWeAPI(data: String): WeApi {
    val key = createRandomKey()
    val first = aesCbc(data.toByteArray(Charsets.UTF_8), presetKey.toByteArray(Charsets.UTF_8), iv.toByteArray(Charsets.UTF_8), true)
    val firstB64 = Base64.getEncoder().encodeToString(first)
    val second = aesCbc(firstB64.toByteArray(Charsets.UTF_8), key.toByteArray(Charsets.UTF_8), iv.toByteArray(Charsets.UTF_8), true)
    return WeApi(
        params = Base64.getEncoder().encodeToString(second),
        encSecKey = rsaEncrypt(key),
    )
}

fun decryptEApiBytes(data: ByteArray): ByteArray =
    aesEcb(data, eapiKey.toByteArray(Charsets.UTF_8), false)

fun decryptEApi(data: ByteArray): String = String(decryptEApiBytes(data), Charsets.UTF_8)

fun encryptEApi(url: String, data: String): EApi {
    val digest = md5Hex("nobody${url}use${data}md5forencrypt")
    val payload = "$url-36cd479b6b5-$data-36cd479b6b5-$digest".toByteArray(Charsets.UTF_8)
    return EApi(params = aesEcb(payload, eapiKey.toByteArray(Charsets.UTF_8), true).toLowerHex())
}

fun createRandomKey(length: Int = 16): String = buildString {
    repeat(length) { append(CHAR_POOL[secureRandom.nextInt(CHAR_POOL.size)]) }
}

fun encryptId(id: String): String {
    val keyBytes = "3go8&$8*3*3h0k(2)2".toByteArray(Charsets.UTF_8)
    val idBytes = id.toByteArray(Charsets.UTF_8)
    val xored = ByteArray(idBytes.size) { i -> (idBytes[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte() }
    val digest = MessageDigest.getInstance("MD5").digest(xored)
    return Base64.getEncoder().encodeToString(digest).replace("/", "_").replace("+", "-")
}

fun generateRandomMac(): String {
    val parts = Array(6) {
        val hi = CHARS[secureRandom.nextInt(CHARS.length)]
        val lo = CHARS[secureRandom.nextInt(CHARS.length)]
        "$hi$lo"
    }
    val firstByte = parts[0].toInt(16) and 0xFE
    parts[0] = firstByte.toString(16).uppercase().padStart(2, '0')
    return parts.joinToString(":")
}

data class WeApi(
    val params: String,
    val encSecKey: String,
)

data class EApi(
    val params: String,
)

private const val pubKey = "010001"
private const val modulus =
    "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"

fun rsaEncrypt(text: String): String {
    val reversed = StringBuilder(text).reverse().toString()
    val biText = BigInteger(reversed.toByteArray(Charsets.UTF_8).toLowerHex(), 16)
    val biEx = BigInteger(pubKey, 16)
    val biMod = BigInteger(modulus, 16)
    val biRet = biText.modPow(biEx, biMod)
    return biRet.toString(16).padStart(256, '0')
}

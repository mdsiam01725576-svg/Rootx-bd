package com.example.hardware

import android.content.Context
import android.util.Base64
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * Generates and persists a real 2048-bit RSA ADB authentication keypair
 * in app-private storage so target Android devices remember "Always allow".
 */
class AdbKeyManager(context: Context) {
    private val privFile = File(context.filesDir, "rootx_adb_key.pk8")
    private val pubFile = File(context.filesDir, "rootx_adb_key.x509")

    @Volatile
    private var cachedPair: KeyPair? = null

    fun getKeyPair(): KeyPair {
        cachedPair?.let { return it }
        synchronized(this) {
            cachedPair?.let { return it }
            val loaded = runCatching {
                if (privFile.exists() && pubFile.exists()) {
                    val kf = KeyFactory.getInstance("RSA")
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                    val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                    KeyPair(pub, priv)
                } else null
            }.getOrNull()

            val pair = loaded ?: run {
                val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
                val fresh = gen.generateKeyPair()
                runCatching {
                    privFile.writeBytes(fresh.private.encoded)
                    pubFile.writeBytes(fresh.public.encoded)
                }
                fresh
            }
            cachedPair = pair
            return pair
        }
    }

    /**
     * Signs an ADB 20-byte AUTH_TOKEN with PKCS#1 v1.5 SHA-1 DigestInfo padding.
     */
    fun signToken(token: ByteArray): ByteArray {
        val priv = getKeyPair().private as RSAPrivateKey
        val digestInfo = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2B, 0x0E,
            0x03, 0x02, 0x1A, 0x05, 0x00, 0x04, 0x14
        )
        val payloadLen = digestInfo.size + token.size
        val keySize = 256 // 2048-bit modulus
        val padded = ByteArray(keySize)
        padded[0] = 0x00
        padded[1] = 0x01
        val padEnd = keySize - payloadLen - 1
        for (i in 2 until padEnd) {
            padded[i] = 0xFF.toByte()
        }
        padded[padEnd] = 0x00
        System.arraycopy(digestInfo, 0, padded, padEnd + 1, digestInfo.size)
        System.arraycopy(token, 0, padded, padEnd + 1 + digestInfo.size, token.size)

        val sigInt = BigInteger(1, padded).modPow(priv.privateExponent, priv.modulus)
        return toFixedBigEndian(sigInt, keySize)
    }

    /**
     * Encodes the public key into Android adbd's 524-byte RSAPublicKey struct (Base64 + identifier).
     */
    fun getAdbPublicKeyPayload(): ByteArray {
        val pub = getKeyPair().public as RSAPublicKey
        val modulus = pub.modulus
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0 = modulus.mod(r32)
        val n0Inv = n0.modInverse(r32).negate().mod(r32)
        val r = BigInteger.ONE.shiftLeft(2048)
        val rr = r.multiply(r).mod(modulus)

        val nBytesLE = toFixedLittleEndian(modulus, 256)
        val rrBytesLE = toFixedLittleEndian(rr, 256)

        val struct = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(64) // len in uint32_t words
            putInt(n0Inv.toInt())
            put(nBytesLE)
            put(rrBytesLE)
            putInt(pub.publicExponent.toInt())
        }.array()

        val encoded = Base64.encodeToString(struct, Base64.NO_WRAP) + " rootx-bd@android\u0000"
        return encoded.toByteArray(StandardCharsets.US_ASCII)
    }

    private fun toFixedBigEndian(value: BigInteger, size: Int): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(size)
        if (raw.size >= size) {
            System.arraycopy(raw, raw.size - size, out, 0, size)
        } else {
            System.arraycopy(raw, 0, out, size - raw.size, raw.size)
        }
        return out
    }

    private fun toFixedLittleEndian(value: BigInteger, size: Int): ByteArray {
        val be = toFixedBigEndian(value, size)
        val le = ByteArray(size)
        for (i in 0 until size) {
            le[i] = be[size - 1 - i]
        }
        return le
    }
}

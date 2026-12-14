package com.photobank.vault

import java.security.MessageDigest

object BankProtocol {
    const val PORT = 8788
    const val PIN_HEADER = "X-PhotoBank-Pin"
    const val NAME_HEADER = "X-PhotoBank-Name"
    const val FOLDER = "PhotoBank"

    val brokers = listOf(
        "tcp://broker.emqx.io:1883",
        "tcp://broker.hivemq.com:1883",
    )

    fun topic(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pin.trim().toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(20)
        return "photobank/$hex"
    }

    fun newPin(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..8).map { alphabet.random() }.joinToString("")
    }
}

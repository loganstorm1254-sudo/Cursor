package com.photobank.vault

import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject

class BankAnnouncer {
    private val clients = mutableListOf<MqttClient>()

    fun publish(pin: String, cloudUrl: String, localUrl: String) {
        close()
        val payload = JSONObject()
            .put("url", cloudUrl)
            .put("local", localUrl)
            .put("updated", System.currentTimeMillis())
            .toString()
        val topic = BankProtocol.topic(pin)
        for (broker in BankProtocol.brokers) {
            try {
                val client = MqttClient(broker, "bank-" + System.currentTimeMillis() + "-" + broker.hashCode(), MemoryPersistence())
                val options = MqttConnectOptions().apply {
                    isCleanSession = true
                    connectionTimeout = 8
                    keepAliveInterval = 30
                }
                client.connect(options)
                val message = MqttMessage(payload.toByteArray()).apply {
                    qos = 1
                    isRetained = true
                }
                client.publish(topic, message)
                clients += client
            } catch (_: Exception) {
                // Another broker may still be reachable.
            }
        }
        if (clients.isEmpty()) error("Could not announce the bank")
    }

    fun close() {
        clients.forEach { client ->
            try {
                client.disconnect()
                client.close()
            } catch (_: Exception) {
            }
        }
        clients.clear()
    }
}

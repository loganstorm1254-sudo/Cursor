package com.photobank.drop

import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object BankFinder {
    fun find(pin: String): String? {
        val found = AtomicReference<String?>(null)
        val latch = CountDownLatch(1)
        val topic = DropProtocol.topic(pin)
        val threads = DropProtocol.brokers.map { broker ->
            Thread {
                var client: MqttClient? = null
                try {
                    client = MqttClient(broker, "drop-" + System.nanoTime(), MemoryPersistence())
                    client.connect(
                        MqttConnectOptions().apply {
                            isCleanSession = true
                            connectionTimeout = 8
                        },
                    )
                    client.subscribe(topic) { _, message ->
                        val url = JSONObject(String(message.payload)).optString("url")
                        if (url.startsWith("http")) {
                            found.compareAndSet(null, url.trimEnd('/'))
                            latch.countDown()
                        }
                    }
                    latch.await(10, TimeUnit.SECONDS)
                } catch (_: Exception) {
                } finally {
                    try {
                        client?.disconnect()
                        client?.close()
                    } catch (_: Exception) {
                    }
                }
            }.also { it.start() }
        }
        latch.await(12, TimeUnit.SECONDS)
        threads.forEach { it.join(500) }
        return found.get()
    }
}

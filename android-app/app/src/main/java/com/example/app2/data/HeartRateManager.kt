package com.example.app2.data

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class HeartRateManager(private val context: Context) : DataClient.OnDataChangedListener {

    private val _heartRate = MutableStateFlow<Double>(0.0)
    val heartRate: StateFlow<Double> = _heartRate.asStateFlow()

    fun startListening() {
        Wearable.getDataClient(context).addListener(this)
        Log.d("HeartRateManager", "Started listening for wearable data")
    }

    fun stopListening() {
        Wearable.getDataClient(context).removeListener(this)
        Log.d("HeartRateManager", "Stopped listening for wearable data")
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        dataEvents.forEach { event ->
            if (event.type == DataEvent.TYPE_CHANGED) {
                if (event.dataItem.uri.path == "/my_pulse_data") {
                    try {
                        val dataMapItem = DataMapItem.fromDataItem(event.dataItem)
                        val receivedHeartRate = dataMapItem.dataMap.getDouble("nabiz")
                        Log.d("HeartRateManager", "Received BPM: $receivedHeartRate")
                        _heartRate.value = receivedHeartRate
                    } catch (e: Exception) {
                        Log.e("HeartRateManager", "Error parsing data", e)
                    }
                }
            }
        }
    }
}

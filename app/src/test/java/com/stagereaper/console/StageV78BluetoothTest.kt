package com.stagereaper.console

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8b-1: aviso de atraso com a saída em Bluetooth. */
class StageV78BluetoothTest {
    @Test
    fun onlyBluetoothRoutesShowTheNotice() {
        listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26, 27).forEach { assertTrue("$it", MetronomePerf.isBluetooth(it)) }
        listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES).forEach { assertFalse("$it", MetronomePerf.isBluetooth(it)) }
        assertEquals("Saída Bluetooth: atraso alto", BluetoothNotice.TEXT)
    }

    @Test
    fun dismissedNoticeComesBackOnTheNextConnection() {
        assertFalse(BluetoothNotice.visible(null, null))
        assertTrue(BluetoothNotice.visible(7, null))
        assertFalse(BluetoothNotice.visible(7, 7))
        assertEquals(7, BluetoothNotice.dismissedAfter(active = 7, dismissed = 7))
        assertNull("saiu da rota: o próximo aviso aparece", BluetoothNotice.dismissedAfter(active = null, dismissed = 7))
        assertTrue("outro aparelho avisa de novo", BluetoothNotice.visible(9, 7))
    }
}

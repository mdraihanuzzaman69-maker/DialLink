package com.example.sip

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Zero-permission incoming call camera flash alert using CameraManager.setTorchMode (API 23+).
 * No CAMERA runtime permission is required.
 */
class FlashAlertHelper(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var flashJob: Job? = null
    @Volatile
    private var torchCameraId: String? = null

    private fun findTorchCameraId(cm: CameraManager): String? {
        torchCameraId?.let { return it }
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull().also { torchCameraId = it }
    }

    fun startFlashing() {
        if (flashJob?.isActive == true) return
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val camId = findTorchCameraId(cm) ?: return
        flashJob = scope.launch {
            try {
                while (isActive) {
                    runCatching { cm.setTorchMode(camId, true) }
                    delay(180L)
                    runCatching { cm.setTorchMode(camId, false) }
                    delay(220L)
                    runCatching { cm.setTorchMode(camId, true) }
                    delay(180L)
                    runCatching { cm.setTorchMode(camId, false) }
                    delay(1_100L)
                }
            } finally {
                runCatching { cm.setTorchMode(camId, false) }
            }
        }
    }

    fun stopFlashing() {
        flashJob?.cancel()
        flashJob = null
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val camId = torchCameraId ?: return
        runCatching { cm.setTorchMode(camId, false) }
    }
}

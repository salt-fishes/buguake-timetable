package com.buguake.timetable.ui.theme

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.atan2

/**
 * 手持倾角（度，限幅 ±[maxDegrees]）：加速度计读数做 EMA（α = 0.5）平滑后取 atan2。
 *
 * 纪律：
 * - 只在 [enabled] 且系统动画开启时注册，离开组合立即注销（不做常驻监听）；
 * - 限幅 + EMA 双保险，避免手抖导致投影跳变；
 * - 加速度计无需权限，但属于后台传感器，注册范围必须跟随页面生命周期。
 */
@Composable
fun rememberTiltDegrees(enabled: Boolean, maxDegrees: Float = 6f): Float {
    if (!enabled || !AppMotion.enabled) return 0f
    val context = LocalContext.current
    var angle by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) return@DisposableEffect onDispose {}
        var gx = 0f
        var gy = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // EMA 平滑：α = 0.5
                gx = gx * 0.5f + event.values[0] * 0.5f
                gy = gy * 0.5f + event.values[1] * 0.5f
                // 竖持时 gx≈0、gy≈9.8 → atan2 ≈ 90°，把 90° 视为 0 基准
                val deg = Math.toDegrees(atan2(gy.toDouble(), gx.toDouble())).toFloat() - 90f
                // 每 10° 倾角到达限幅：幅度克制，纸面是一张真实平面
                angle = (deg / 10f).coerceIn(-1f, 1f) * maxDegrees
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    return angle
}

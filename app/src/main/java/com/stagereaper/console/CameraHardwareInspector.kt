package com.stagereaper.console

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Size
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class VideoResolutionOption(
    val width: Int,
    val height: Int,
    val label: String,
    val shortBadge: String,
    val supportedFps: List<Int>
)

data class CameraLensDescriptor(
    val cameraId: String,
    val isFront: Boolean,
    val isLogicalMultiCam: Boolean,
    val shortLabel: String,
    val displayName: String,
    val focalLengthMm: Float,
    val aperture: Float,
    val sensorOrientation: Int,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val quickZoomStops: List<Float>,
    val hasFlash: Boolean,
    val hasOis: Boolean,
    val hasEis: Boolean,
    val minEvStep: Int,
    val maxEvStep: Int,
    val evStepSize: Float,
    val maxAfRegions: Int,
    val maxAeRegions: Int,
    val resolutions: List<VideoResolutionOption>
) {
    fun bestDefaultResolution(): VideoResolutionOption {
        return resolutions.firstOrNull { it.width == 1920 && it.height == 1080 }
            ?: resolutions.firstOrNull { it.width == 1280 && it.height == 720 }
            ?: resolutions.firstOrNull()
            ?: VideoResolutionOption(1920, 1080, "1080p Full HD", "1080p", listOf(30))
    }

    fun pickBestPreviewSize(targetWidth: Int, targetHeight: Int, rawPreviewSizes: List<Size>): Size {
        if (rawPreviewSizes.isEmpty()) return Size(targetWidth, targetHeight)
        val targetRatio = targetWidth.toFloat() / maxOf(1, targetHeight).toFloat()

        val sameRatio = rawPreviewSizes.filter { sz ->
            val r = sz.width.toFloat() / maxOf(1, sz.height).toFloat()
            abs(r - targetRatio) <= 0.05f && sz.width <= 1920 && sz.height <= 1080
        }
        val pool = sameRatio.ifEmpty {
            rawPreviewSizes.filter { it.width <= 1920 && it.height <= 1080 }.ifEmpty { rawPreviewSizes }
        }
        return pool.minByOrNull {
            abs(it.width - minOf(targetWidth, 1920)) + abs(it.height - minOf(targetHeight, 1080))
        } ?: Size(1280, 720)
    }
}

data class CameraHardwareProfile(
    val lenses: List<CameraLensDescriptor>,
    val supportsHevcEncoder: Boolean
) {
    fun defaultBackLens(): CameraLensDescriptor? =
        lenses.firstOrNull { !it.isFront && it.isLogicalMultiCam }
            ?: lenses.firstOrNull { !it.isFront }

    fun defaultFrontLens(): CameraLensDescriptor? =
        lenses.firstOrNull { it.isFront }
}

object CameraHardwareInspector {

    fun inspectAllCameras(context: Context): CameraHardwareProfile {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return CameraHardwareProfile(emptyList(), checkHevcHardwareSupport())

        val result = mutableListOf<CameraLensDescriptor>()
        val ids = try {
            manager.cameraIdList.toList()
        } catch (_: Exception) {
            emptyList()
        }

        var backPrimaryFocal = 0f
        for (id in ids) {
            val chars = try {
                manager.getCameraCharacteristics(id)
            } catch (_: Exception) {
                continue
            }
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
            if (facing == CameraCharacteristics.LENS_FACING_BACK && backPrimaryFocal <= 0f) {
                val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                if (focals != null && focals.isNotEmpty()) {
                    backPrimaryFocal = focals[0]
                }
            }
        }
        if (backPrimaryFocal <= 0f) backPrimaryFocal = 5.4f

        val seenSignatures = mutableSetOf<String>()

        for (id in ids) {
            val chars = try {
                manager.getCameraCharacteristics(id)
            } catch (_: Exception) {
                continue
            }

            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
            if (facing != CameraCharacteristics.LENS_FACING_BACK &&
                facing != CameraCharacteristics.LENS_FACING_FRONT
            ) {
                continue
            }

            val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT
            val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val isLogicalMulti = capabilities.contains(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA
            )

            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
            val recorderSizes = map.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
            val textureSizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
            val candidateSizes = if (recorderSizes.isNotEmpty()) recorderSizes else textureSizes
            if (candidateSizes.isEmpty()) continue

            val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val focalMm = if (focals != null && focals.isNotEmpty()) focals[0] else backPrimaryFocal

            val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            val aperture = if (apertures != null && apertures.isNotEmpty()) apertures[0] else 1.8f

            val sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: if (isFront) 270 else 90

            val (minZoom, maxZoom) = extractZoomRange(chars)
            val quickStops = buildQuickZoomStops(isFront, isLogicalMulti, minZoom, maxZoom)

            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

            val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
            val hasOis = oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)

            val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0)
            val hasEis = eisModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)

            val evRange: Range<Int>? = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            val evStepRational = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
            val minEv = evRange?.lower ?: -12
            val maxEv = evRange?.upper ?: 12
            val evStep = evStepRational?.toFloat()?.takeIf { it > 0f } ?: (1f / 6f)

            val maxAf = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
            val maxAe = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0

            val aeFpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList().orEmpty()
            val highSpeedSizes = try {
                map.highSpeedVideoSizes?.toList().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }

            val resolutions = buildVideoResolutions(
                candidateSizes = candidateSizes,
                recorderSizes = recorderSizes,
                aeFpsRanges = aeFpsRanges,
                highSpeedSizes = highSpeedSizes,
                map = map
            )
            if (resolutions.isEmpty()) continue

            val (shortLabel, displayName) = classifyLensLabel(
                isFront = isFront,
                isLogicalMulti = isLogicalMulti,
                focalMm = focalMm,
                backPrimaryFocal = backPrimaryFocal,
                aperture = aperture
            )

            val signature = "${facing}_${isLogicalMulti}_${shortLabel}"
            if (!seenSignatures.add(signature)) continue

            result.add(
                CameraLensDescriptor(
                    cameraId = id,
                    isFront = isFront,
                    isLogicalMultiCam = isLogicalMulti,
                    shortLabel = shortLabel,
                    displayName = displayName,
                    focalLengthMm = focalMm,
                    aperture = aperture,
                    sensorOrientation = sensorOrientation,
                    minZoomRatio = minZoom,
                    maxZoomRatio = maxZoom,
                    quickZoomStops = quickStops,
                    hasFlash = hasFlash,
                    hasOis = hasOis,
                    hasEis = hasEis,
                    minEvStep = minEv,
                    maxEvStep = maxEv,
                    evStepSize = evStep,
                    maxAfRegions = maxAf,
                    maxAeRegions = maxAe,
                    resolutions = resolutions
                )
            )
        }

        val sorted = result.sortedWith(
            compareBy<CameraLensDescriptor>(
                { it.isFront },
                { !it.isLogicalMultiCam },
                { it.focalLengthMm }
            )
        )

        return CameraHardwareProfile(
            lenses = sorted,
            supportsHevcEncoder = checkHevcHardwareSupport()
        )
    }

    private fun extractZoomRange(chars: CameraCharacteristics): Pair<Float, Float> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val range = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (range != null) {
                val lo = range.lower.coerceIn(0.4f, 1.0f)
                val hi = range.upper.coerceIn(1.0f, 30.0f)
                return lo to hi
            }
        }
        val maxDigital = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
        return 1.0f to maxDigital.coerceIn(1.0f, 12.0f)
    }

    private fun buildQuickZoomStops(
        isFront: Boolean,
        isLogicalMulti: Boolean,
        minZoom: Float,
        maxZoom: Float
    ): List<Float> {
        if (isFront) {
            val stops = mutableListOf<Float>()
            if (minZoom <= 0.85f) stops.add((minZoom * 10f).roundToInt() / 10f)
            stops.add(1.0f)
            if (maxZoom >= 1.5f) stops.add(1.5f)
            return stops.distinct()
        }

        val candidates = if (isLogicalMulti) {
            listOf(minZoom, 1.0f, 2.0f, 3.0f, 5.0f, 10.0f)
        } else {
            listOf(1.0f, 2.0f, 3.0f)
        }

        val valid = candidates.mapNotNull { z ->
            val rounded = (z * 10f).roundToInt() / 10f
            if (rounded in (minZoom - 0.02f)..(maxZoom + 0.02f)) {
                rounded.coerceIn(minZoom, maxZoom)
            } else {
                null
            }
        }.distinct()

        return valid.ifEmpty { listOf(1.0f) }
    }

    private fun classifyLensLabel(
        isFront: Boolean,
        isLogicalMulti: Boolean,
        focalMm: Float,
        backPrimaryFocal: Float,
        aperture: Float
    ): Pair<String, String> {
        val fStr = String.format(Locale.US, "f/%.1f", aperture)
        if (isFront) {
            return "Frontal" to "Frontal Selfie ($fStr)"
        }
        if (isLogicalMulti) {
            return "Auto" to "Traseira Multi-Lente ($fStr)"
        }
        val ratio = focalMm / maxOf(0.1f, backPrimaryFocal)
        return when {
            ratio < 0.78f -> "0.6x" to "Ultrawide 0.6x ($fStr)"
            ratio > 2.2f -> "3x" to "Telephoto 3x ($fStr)"
            else -> "1x" to "Principal 1x ($fStr)"
        }
    }

    private fun buildVideoResolutions(
        candidateSizes: List<Size>,
        recorderSizes: List<Size>,
        aeFpsRanges: List<Range<Int>>,
        highSpeedSizes: List<Size>,
        map: StreamConfigurationMap
    ): List<VideoResolutionOption> {
        val targets = listOf(
            Triple(3840, 2160, "4K UHD" to "4K"),
            Triple(1920, 1080, "1080p Full HD" to "1080p"),
            Triple(1280, 720, "720p HD" to "720p")
        )

        val maxStandardFps = aeFpsRanges.maxOfOrNull { it.upper } ?: 30
        val has24 = aeFpsRanges.any { it.upper >= 24 }
        val has30 = aeFpsRanges.any { it.upper >= 30 }

        val options = mutableListOf<VideoResolutionOption>()
        for ((w, h, labels) in targets) {
            val exactMatch = candidateSizes.firstOrNull { it.width == w && it.height == h } ?: continue

            val minFrameDurationNs = try {
                val targetForDuration = recorderSizes.firstOrNull { it.width == w && it.height == h } ?: exactMatch
                map.getOutputMinFrameDuration(MediaRecorder::class.java, targetForDuration)
            } catch (_: Exception) {
                0L
            }

            val maxSustainableFps = if (minFrameDurationNs > 0L) {
                (1_000_000_000.0 / minFrameDurationNs.toDouble()).toInt()
            } else {
                maxStandardFps
            }

            val has60Standard = maxStandardFps >= 60 && maxSustainableFps >= 58
            val has60HighSpeed = highSpeedSizes.any { it.width == w && it.height == h } &&
                (try {
                    map.getHighSpeedVideoFpsRangesFor(exactMatch)?.any { it.upper >= 60 } == true
                } catch (_: Exception) {
                    false
                })

            val fpsList = buildList {
                if (has24) add(24)
                if (has30 || isEmpty()) add(30)
                if (has60Standard || has60HighSpeed) add(60)
            }.distinct()

            options.add(
                VideoResolutionOption(
                    width = w,
                    height = h,
                    label = labels.first,
                    shortBadge = labels.second,
                    supportedFps = fpsList
                )
            )
        }

        if (options.isEmpty()) {
            val fallback = candidateSizes
                .filter { it.width in 640..3840 && it.height in 480..2160 }
                .maxByOrNull { it.width * it.height }
            if (fallback != null) {
                options.add(
                    VideoResolutionOption(
                        width = fallback.width,
                        height = fallback.height,
                        label = "${fallback.width}x${fallback.height}",
                        shortBadge = "${fallback.height}p",
                        supportedFps = if (maxStandardFps >= 60) listOf(30, 60) else listOf(30)
                    )
                )
            }
        }

        return options
    }

    private fun checkHevcHardwareSupport(): Boolean {
        return try {
            val list = MediaCodecList(MediaCodecList.ALL_CODECS)
            list.codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any {
                    it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
                }
            }
        } catch (_: Exception) {
            false
        }
    }
}

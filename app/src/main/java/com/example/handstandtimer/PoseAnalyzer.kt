package com.example.handstandtimer

import android.graphics.PointF
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Runs pose detection at a low frame rate and reports, per analysed frame,
 * whether the person is in a handstand. Frames are never stored.
 *
 * Pose models are trained mostly on upright people, so when the first pass
 * does not clearly show an upright person we also run the detector on a copy
 * of the frame rotated by 180 degrees (where a handstand looks upright).
 */
class PoseAnalyzer(
    private val onResult: (timeMs: Long, isHandstand: Boolean, skeleton: SkeletonFrame) -> Unit,
) : ImageAnalysis.Analyzer {

    /** Set when the front camera is used (its preview is mirrored, the analysis image is not). */
    @Volatile var mirrored = false

    private enum class Posture { HANDSTAND, UPRIGHT, UNKNOWN }

    private val detector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
            .build()
    )

    private var lastAnalysedMs = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        try {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastAnalysedMs < FRAME_INTERVAL_MS) return
            lastAnalysedMs = nowElapsed

            val media = image.image ?: return
            val rotation = image.imageInfo.rotationDegrees

            val sideways = rotation == 90 || rotation == 270
            val w = if (sideways) image.height else image.width
            val h = if (sideways) image.width else image.height
            val skeletons = mutableListOf<Skeleton>()

            val firstPose = process(InputImage.fromMediaImage(media, rotation))
            skeletonOf(firstPose, w, h, flipped = false)?.let(skeletons::add)
            val first = evaluate(firstPose, flipped = false)
            val result = when (first) {
                Posture.HANDSTAND -> true
                Posture.UPRIGHT -> false
                Posture.UNKNOWN -> {
                    val secondPose = process(InputImage.fromMediaImage(media, (rotation + 180) % 360))
                    skeletonOf(secondPose, w, h, flipped = true)?.let(skeletons::add)
                    evaluate(secondPose, flipped = true) == Posture.HANDSTAND
                }
            }
            Log.d(TAG, "first=$first -> handstand=$result")
            onResult(System.currentTimeMillis(), result, SkeletonFrame(w.toFloat() / h, skeletons))
        } catch (e: Exception) {
            Log.w(TAG, "analysis failed", e)
        } finally {
            image.close()
        }
    }

    private fun process(input: InputImage): Pose = Tasks.await(detector.process(input))

    /** Converts a pose to normalised coordinates in the original (un-rotated-by-us) frame. */
    private fun skeletonOf(pose: Pose, w: Int, h: Int, flipped: Boolean): Skeleton? {
        val points = HashMap<Int, SkeletonPoint>()
        for (lm in pose.allPoseLandmarks) {
            if (lm.inFrameLikelihood < MIN_LIKELIHOOD) continue
            var x = lm.position.x / w
            var y = lm.position.y / h
            if (flipped) { x = 1f - x; y = 1f - y }
            if (mirrored) x = 1f - x
            points[lm.landmarkType] = SkeletonPoint(x, y)
        }
        return if (points.isEmpty()) null else Skeleton(points, flipped)
    }

    /**
     * [flipped] = the pose came from the 180-degree rotated frame, so "down" in the
     * original camera image is "up" in the pose coordinates.
     */
    private fun evaluate(pose: Pose, flipped: Boolean): Posture {
        val sign = if (flipped) -1f else 1f

        fun point(left: Int, right: Int): PointF? {
            val a = pose.getPoseLandmark(left)
            val b = pose.getPoseLandmark(right)
            val good = listOfNotNull(a, b).filter { it.inFrameLikelihood >= MIN_LIKELIHOOD }
            if (good.isEmpty()) return null
            // x = horizontal position, y = "down" coordinate in the original camera view
            return PointF(good.map { it.position.x }.average().toFloat(),
                sign * good.map { it.position.y }.average().toFloat())
        }

        val shoulder = point(PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER)
        val hip = point(PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP)
        val ankle = point(PoseLandmark.LEFT_ANKLE, PoseLandmark.RIGHT_ANKLE)
        val wrist = point(PoseLandmark.LEFT_WRIST, PoseLandmark.RIGHT_WRIST)
        if (shoulder == null || hip == null || ankle == null) return Posture.UNKNOWN

        // Torso length is the unit all other distances are measured in.
        val torso = hypot(shoulder.x - hip.x, shoulder.y - hip.y)
        if (torso < 1f) return Posture.UNKNOWN

        // In the "down" coordinate, larger y = lower in the real world.
        val hipAboveShoulders = (shoulder.y - hip.y) / torso      // > 0: hips higher than shoulders
        val anklesAboveHips = (hip.y - ankle.y) / torso           // > 0: ankles higher than hips
        val tiltRatio = abs(shoulder.x - hip.x) / torso           // 0 = perfectly vertical torso
        val handsBelowShoulders = if (wrist != null) (wrist.y - shoulder.y) / torso else null

        Log.d(TAG, "flipped=$flipped hipsUp=%.2f anklesUp=%.2f tilt=%.2f hands=%s".format(
            hipAboveShoulders, anklesAboveHips, tiltRatio, handsBelowShoulders?.let { "%.2f".format(it) }))

        val inverted = anklesAboveHips > MIN_ANKLES_ABOVE_HIPS &&
            hipAboveShoulders > MIN_HIPS_ABOVE_SHOULDERS &&
            tiltRatio < MAX_TILT &&
            handsBelowShoulders != null && handsBelowShoulders > MIN_HANDS_BELOW_SHOULDERS
        if (inverted) return Posture.HANDSTAND

        val upright = anklesAboveHips < -MIN_ANKLES_ABOVE_HIPS && hipAboveShoulders < -MIN_HIPS_ABOVE_SHOULDERS
        return if (upright && !flipped) Posture.UPRIGHT else Posture.UNKNOWN
    }

    companion object {
        private const val TAG = "Handstand"

        /** ~5 frames per second keeps battery use and heat low. */
        const val FRAME_INTERVAL_MS = 200L

        // Detection thresholds, all relative to torso length. Tune with `adb logcat -s Handstand`.
        private const val MIN_LIKELIHOOD = 0.3f
        private const val MIN_ANKLES_ABOVE_HIPS = 0.8f
        private const val MIN_HIPS_ABOVE_SHOULDERS = 0.5f
        private const val MAX_TILT = 1.0f
        private const val MIN_HANDS_BELOW_SHOULDERS = 0.2f
    }
}

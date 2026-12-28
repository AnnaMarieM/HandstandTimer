package com.example.handstandtimer

import com.google.mlkit.vision.pose.PoseLandmark

/** Landmark position, normalised 0..1 within the upright camera frame (top-left origin). */
data class SkeletonPoint(val x: Float, val y: Float)

/**
 * One detected pose. [fromFlippedPass] is true when it came from the extra
 * 180-degree-rotated detection run (already mapped back to the original frame).
 */
data class Skeleton(val landmarks: Map<Int, SkeletonPoint>, val fromFlippedPass: Boolean)

/** All poses found in one analysed frame. [aspect] = frame width / height (after rotation). */
data class SkeletonFrame(val aspect: Float, val skeletons: List<Skeleton>)

/** Pairs of landmark types to connect with a line. */
val SKELETON_BONES: List<Pair<Int, Int>> = listOf(
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
    PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
    PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
    PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
    PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
    PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE,
)
